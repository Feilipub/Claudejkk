// The CTO: turns one owner request into a plan, hands tasks to the offices,
// keeps agents from colliding, and refuses to call anything done before it was
// reviewed, tested and approved.
//
// Isolation model: the project's `main` branch is never touched while agents work.
// Each run has an integration branch; each task has its own branch and worktree
// cut from it. A task's work reaches the integration branch only after the review
// office approves it, and reaches `main` only after tests pass and the owner approves.
import fs from 'node:fs';
import path from 'node:path';
import { EventEmitter } from 'node:events';
import { id, now, readJson, writeJson, redact, redactDeep, extractJson, tail, Mutex } from './util.js';
import * as g from './git.js';
import * as P from './projects.js';
import * as providers from './providers.js';
import { runAgent } from './engine.js';
import { runCommand, classify } from './sandbox.js';
import { OFFICES, CTO, office, pickAgent, bump } from './offices.js';

export const STATES = ['ANALYZING', 'PLANNING', 'ASSIGNING TASKS', 'CODING', 'REVIEWING', 'DEBUGGING', 'TESTING', 'BUILDING', 'WAITING FOR APPROVAL', 'COMPLETED'];
const TERMINAL = new Set(['COMPLETED', 'FAILED', 'CANCELLED', 'INTERRUPTED']);
export const KINDS = {
  create: 'Criar aplicativo do zero', feature: 'Adicionar funcionalidade', fix: 'Corrigir bug', update: 'Mega atualização',
  modernize: 'Modernização visual', performance: 'Melhorar desempenho', restructure: 'Reestruturar código', ai: 'Integrar IA', audit: 'Auditoria completa',
};
const MAX_REWORK = 2;
const MAX_DEBUG = 2;

export const bus = new EventEmitter();
bus.setMaxListeners(200);
const live = new Map();          // runId -> { abort, waiters: Map, merge: Mutex }
const busy = new Set();          // agent ids working right now, across all projects
const working = new Map();       // agentId -> { run, project, task, title, doing, since }

// ---- Persistence and events -----------------------------------------------------
const runFile = (pid, rid) => path.join(P.runsOf(pid), `${rid}.json`);
const eventsFile = (pid, rid) => path.join(P.runsOf(pid), `${rid}.events.jsonl`);

function save(run) {
  run.updatedAt = now();
  writeJson(runFile(run.project, run.id), run);
  bus.emit('run', { project: run.project, id: run.id, state: run.state });
}

function emit(run, type, data = {}) {
  const ev = redactDeep({ at: now(), run: run.id, project: run.project, type, ...data });
  fs.appendFileSync(eventsFile(run.project, run.id), `${JSON.stringify(ev)}\n`);
  bus.emit('event', ev);
}

function setState(run, state, note = '') {
  if (run.state === state) return;
  run.state = state;
  run.stateLog.push({ state, at: now(), note });
  emit(run, 'state', { state, note });
  save(run);
}

export function get(pid, rid) {
  if (!/^r[a-f0-9]{10}$/.test(rid)) throw new Error('Pedido inválido.');
  const run = readJson(runFile(pid, rid));
  if (!run) throw new Error('Pedido não encontrado.');
  return run;
}

export function list(pid) {
  const dir = P.runsOf(pid);
  if (!fs.existsSync(dir)) return [];
  return fs.readdirSync(dir).filter((f) => /^r[a-f0-9]{10}\.json$/.test(f)).map((f) => readJson(path.join(dir, f))).filter(Boolean)
    .sort((a, b) => b.createdAt.localeCompare(a.createdAt));
}

export function events(pid, rid, after = 0) {
  get(pid, rid);
  let lines = [];
  try { lines = fs.readFileSync(eventsFile(pid, rid), 'utf8').split('\n').filter(Boolean); } catch { /* none yet */ }
  return { total: lines.length, events: lines.slice(after).map((l) => JSON.parse(l)) };
}

export const activeAgents = () => [...working.entries()].map(([agent, w]) => ({ agent, ...w }));

export function pendingApprovals() {
  const out = [];
  for (const p of P.list()) for (const run of list(p.id)) {
    if (TERMINAL.has(run.state)) continue;
    for (const a of run.approvals.filter((x) => x.status === 'pending')) out.push({ ...a, run: run.id, project: p.id, projectName: p.name, request: run.request.slice(0, 140) });
  }
  return out;
}

/** After a restart no agent process survives. Runs that were mid-flight are marked so, never shown as still working. */
export function recover() {
  for (const p of P.list()) for (const run of list(p.id)) {
    if (TERMINAL.has(run.state) || live.has(run.id)) continue;
    const final = run.approvals.find((a) => a.status === 'pending' && a.type === 'final');
    if (run.state === 'WAITING FOR APPROVAL' && final) continue; // a final approval needs no live agent
    for (const a of run.approvals) if (a.status === 'pending') a.status = 'expired';
    for (const t of run.tasks) if (!['done', 'failed', 'pending', 'blocked'].includes(t.status)) t.status = 'pending';
    run.state = 'INTERRUPTED';
    run.error = 'O estúdio foi reiniciado enquanto este pedido estava em andamento. Use “Retomar”: as tarefas já integradas são mantidas.';
    run.stateLog.push({ state: 'INTERRUPTED', at: now(), note: 'reinício do servidor' });
    writeJson(runFile(run.project, run.id), run);
  }
}

// ---- Approvals --------------------------------------------------------------------
function askOwner(run, approval) {
  const a = { id: id('a'), at: now(), status: 'pending', ...approval };
  run.approvals.push(a);
  emit(run, 'approval', { approval: a.id, kind: a.type, title: a.title });
  save(run);
  return new Promise((resolve) => { live.get(run.id).waiters.set(a.id, resolve); });
}

export async function decide(pid, rid, aid, approve, note = '') {
  const L = live.get(rid);
  const run = L?.run || get(pid, rid);
  const a = run.approvals.find((x) => x.id === aid);
  if (!a || a.status !== 'pending') throw new Error('Esta aprovação não está mais pendente.');
  a.status = approve ? 'approved' : 'rejected';
  a.decidedAt = now(); a.note = String(note || '').slice(0, 500);
  emit(run, 'decision', { approval: aid, kind: a.type, approved: !!approve, note: a.note });
  save(run);
  const waiter = L?.waiters.get(aid);
  if (waiter) { L.waiters.delete(aid); waiter(!!approve); return run; }
  // Final approval that outlived a restart: finish the delivery directly.
  if (a.type === 'final') {
    attach(run);
    (approve ? deliver(run) : Promise.resolve(finish(run, 'CANCELLED', 'O dono rejeitou a entrega. Nada foi integrado ao projeto.')))
      .catch((e) => finish(run, 'FAILED', String(e.message || e))).finally(() => live.delete(run.id));
  }
  return run;
}

function attach(run) {
  const L = { run, abort: new AbortController(), waiters: new Map(), merge: new Mutex() };
  live.set(run.id, L);
  return L;
}

export function cancel(pid, rid) {
  const L = live.get(rid);
  if (!L) { const run = get(pid, rid); if (!TERMINAL.has(run.state)) finish(run, 'CANCELLED', 'Cancelado pelo dono.'); return run; }
  L.cancelled = true;
  L.abort.abort();
  for (const [aid, w] of L.waiters) { const a = L.run.approvals.find((x) => x.id === aid); if (a) a.status = 'expired'; w(false); }
  L.waiters.clear();
  return L.run;
}

function finish(run, state, note = '') {
  if (state !== 'COMPLETED') run.error = note;
  for (const a of run.approvals) if (a.status === 'pending') a.status = 'expired';
  run.endedAt = now();
  setState(run, state, note);
  save(run);
}

// ---- Agents -------------------------------------------------------------------------
const mainWt = (run) => path.join(P.worktreesOf(run.project), run.id, '_main');
const taskWt = (run, t) => path.join(P.worktreesOf(run.project), run.id, t.id);
const mainBranch = (run) => `studio/${run.id}/main`;
const taskBranch = (run, t) => `studio/${run.id}/${t.id}`;

async function agentCall(run, { officeId, agent, task = null, cwd, mode, prompt, doing }) {
  const L = live.get(run.id);
  const o = office(officeId);
  const a = agent || pickAgent(officeId, busy);
  busy.add(a.id);
  working.set(a.id, { run: run.id, project: run.project, task: task?.id || null, title: task?.title || doing, doing, office: officeId, name: a.name, since: now(), last: '' });
  emit(run, 'agent', { kind: 'start', agent: a.id, name: a.name, office: officeId, task: task?.id, doing });
  bus.emit('agents');
  try {
    const r = await runAgent({
      office: officeId, agent: a.id, project: run.project, run: run.id, task: task?.id, cwd, homeDir: P.homeOf(run.project),
      mode: mode || o.mode, system: o.system, prompt, signal: L.abort.signal, runSpent: run.usd,
      emit: (e) => {
        const w = working.get(a.id);
        if (w) w.last = e.kind === 'read' ? `lendo ${e.path}` : e.kind === 'write' ? `${e.deleted ? 'excluindo' : 'editando'} ${e.path}` : e.kind === 'command' ? `executando ${String(e.command).slice(0, 80)}` : w.last;
        emit(run, 'agent', { ...e, text: e.text ? String(e.text).slice(0, 1200) : undefined, agent: a.id, name: a.name, office: officeId, task: task?.id });
      },
      approve: (command, reason) => askOwner(run, { type: 'command', title: `Comando de risco: ${reason}`, command, reason, agent: a.name, task: task?.id }),
    });
    if (r.usd) { run.usd += r.usd; bump(a.id, { usd: r.usd }); }
    else if (r.ok && r.usd == null) run.unknownCostCalls = (run.unknownCostCalls || 0) + 1;
    for (const d of r.denied || []) run.denied.push({ ...d, agent: a.name, task: task?.id });
    emit(run, 'agent', { kind: 'end', agent: a.id, name: a.name, office: officeId, task: task?.id, ok: r.ok, usd: r.usd ?? null, provider: r.provider, model: r.model, error: r.error });
    save(run);
    return { ...r, agent: a };
  } finally {
    busy.delete(a.id); working.delete(a.id); bus.emit('agents');
  }
}

// ---- Stage 1-2: analysis and plan -----------------------------------------------------
function planPrompt(run, project, facts) {
  const offices = OFFICES.filter((o) => o.id !== 'review').map((o) => `- ${o.id}: ${o.name} — ${o.mission}`).join('\n');
  return `${P.briefing(run.project)}

## Owner request (${KINDS[run.kind] || run.kind})
${run.request}

## What you must do now
Explore the project in the current directory with your read tools as much as you need (it may be nearly empty when the owner asks for a new product). Then produce the plan.

Offices you can assign tasks to:
${offices}
The Code Review office reviews every code task automatically, and the studio runs the tests and the build itself after coding; do not create tasks for those steps.

Planning rules:
- Use the smallest team that does the job well. A small fix is ONE task for ONE office. Only a large request uses many offices.
- Each task must be completable by one engineer in one sitting and have a result that can be verified.
- "files" lists the files or folders (folder paths end with "/") the task owns. Two tasks that can run at the same time must not own the same file. Put shared foundations (project skeleton, contracts) in an early task and make the others depend on it with "dependsOn".
- Preserve existing features. Do not plan a rewrite unless the owner asked for one.
- "type" is "code" for tasks that change files and "report" for read-only analysis that ends in a written report.${run.kind === 'audit' ? '\n- This is an AUDIT: every task is of type "report". Nothing is modified. Choose the offices whose expertise the audit needs.' : ''}
- If the change is non-trivial and the project has no automated tests covering it, include a task for the qa office to add tests that really run here.
- "testCommand" and "buildCommand" are the shell commands that verify the whole project after the work (for example "npm test"). Detected today: test="${facts?.commands?.test || ''}", build="${facts?.commands?.build || ''}". Use null when there is honestly nothing to run.
- Set "securityReview" or "performanceReview" to true only when the change really touches those concerns (auth, user input, secrets, storage / hot paths, startup, heavy data).

Reply with ONE JSON object in a \`\`\`json block and nothing after it:
{
  "summary": "what will be done and why, in Brazilian Portuguese, 2-5 sentences",
  "scope": "small" | "medium" | "large",
  "analysis": "what you found in the project that matters for this request (pt-BR)",
  "tasks": [ { "id": "T1", "title": "pt-BR", "office": "<office id>", "type": "code", "description": "precise instructions for the engineer, including relevant files and constraints", "files": ["src/x.js", "src/ui/"], "dependsOn": [], "acceptance": "how to verify the result" } ],
  "testCommand": "..." | null,
  "buildCommand": "..." | null,
  "securityReview": false,
  "performanceReview": false,
  "decisions": ["technical decisions worth remembering (pt-BR)"],
  "risks": ["pt-BR"]
}`;
}

function validatePlan(plan, kind) {
  if (!plan || typeof plan !== 'object' || !Array.isArray(plan.tasks) || !plan.tasks.length) return 'o plano não tem tarefas';
  if (plan.tasks.length > 14) return 'o plano tem tarefas demais (máximo 14)';
  const ids = new Set();
  for (const t of plan.tasks) {
    if (!t.id || !/^[A-Za-z0-9_-]{1,12}$/.test(String(t.id)) || ids.has(t.id) || t.id === '_main') return `id de tarefa inválido ou repetido: ${t.id}`;
    ids.add(t.id);
    if (!OFFICES.some((o) => o.id === t.office) || t.office === 'review') return `escritório desconhecido na tarefa ${t.id}: ${t.office}`;
    if (!t.title || !t.description) return `tarefa ${t.id} sem título ou descrição`;
    t.type = kind === 'audit' ? 'report' : (t.type === 'report' ? 'report' : 'code');
    t.files = Array.isArray(t.files) ? t.files.map(String) : [];
    t.dependsOn = Array.isArray(t.dependsOn) ? t.dependsOn.map(String) : [];
  }
  for (const t of plan.tasks) for (const d of t.dependsOn) if (!ids.has(d) || d === t.id) return `dependência inválida em ${t.id}: ${d}`;
  for (const k of ['testCommand', 'buildCommand']) if (plan[k] && classify(plan[k]).risk !== 'ok') plan[k] = null;
  plan.scope = ['small', 'medium', 'large'].includes(plan.scope) ? plan.scope : 'medium';
  return null;
}

async function analyzeAndPlan(run) {
  const project = P.get(run.project);
  setState(run, 'ANALYZING', 'Lendo o projeto e a memória.');
  const facts = await P.scan(run.project);
  emit(run, 'analysis', { files: facts.files, lines: facts.lines, stack: facts.stack });
  setState(run, 'PLANNING', 'O CTO está montando o plano.');
  let problem = '';
  for (let attempt = 0; attempt < 2; attempt++) {
    const r = await agentCall(run, { officeId: 'cto', agent: CTO.agents[0], cwd: P.repoOf(run.project), mode: 'read', doing: 'Planejando o pedido',
      prompt: planPrompt(run, project, facts) + (problem ? `\n\nYour previous reply was rejected: ${problem}. Reply again with a valid JSON plan.` : '') });
    if (!r.ok) throw new Error(`O CTO não conseguiu planejar: ${r.error}`);
    const plan = extractJson(r.text);
    problem = validatePlan(plan, run.kind);
    if (!problem) {
      run.plan = { summary: plan.summary || '', scope: plan.scope, analysis: plan.analysis || '', testCommand: plan.testCommand || null, buildCommand: plan.buildCommand || null,
        securityReview: !!plan.securityReview, performanceReview: !!plan.performanceReview, decisions: plan.decisions || [], risks: plan.risks || [] };
      run.tasks = plan.tasks.map((t) => ({ id: String(t.id), title: String(t.title), office: t.office, type: t.type, description: String(t.description), files: t.files, dependsOn: t.dependsOn,
        acceptance: String(t.acceptance || ''), status: 'pending', rework: 0 }));
      emit(run, 'plan', { summary: run.plan.summary, scope: run.plan.scope, tasks: run.tasks.map((t) => ({ id: t.id, title: t.title, office: t.office })) });
      save(run);
      return;
    }
  }
  throw new Error(`O CTO não produziu um plano válido: ${problem}`);
}

// ---- Stage 3-6: tasks ---------------------------------------------------------------------
const norm = (f) => String(f).replace(/^\.\//, '').replace(/\/+$/, '/');
function overlap(a, b) {
  if (!a.files.length || !b.files.length) return true; // a task that names no files is treated as owning everything
  for (const x of a.files.map(norm)) for (const y of b.files.map(norm)) {
    if (x === y) return true;
    if (x.endsWith('/') && y.startsWith(x)) return true;
    if (y.endsWith('/') && x.startsWith(y)) return true;
  }
  return false;
}

function taskPrompt(run, t, extra = '') {
  const others = run.tasks.filter((x) => x.id !== t.id).map((x) => `- ${x.id} [${x.office}] ${x.title} (${x.status})`).join('\n');
  return `${P.briefing(run.project)}

## Owner request
${run.request}

## Plan summary
${run.plan.summary}
Other tasks in this plan (handled by other engineers; do not do their work):
${others || '- none'}

## Your task ${t.id}: ${t.title}
${t.description}

Files you own: ${t.files.join(', ') || '(not specified — keep the change as small as the task allows)'}
Acceptance: ${t.acceptance || 'the described behaviour works and nothing else broke'}
${extra}
You are in an isolated git worktree of the project; work only here. Do not run git commit. Run the checks that prove your work (build, tests) when the project has them.
Finish with a short report in Brazilian Portuguese: what you changed, how you verified it (commands and outcomes), and anything you could not verify.`;
}

async function review(run, t, wt, base) {
  const diff = await g.diff(wt, base, 'HEAD', null, 90_000);
  const files = await g.changed(wt, base, 'HEAD');
  const r = await agentCall(run, { officeId: 'review', task: t, cwd: wt, mode: 'read', doing: `Revisando ${t.id}`,
    prompt: `${P.briefing(run.project)}

## Owner request
${run.request}

## Task under review — ${t.id}: ${t.title} (office: ${t.office})
${t.description}
Acceptance: ${t.acceptance}

## Files changed
${files.map((f) => `${f.status} ${f.path}`).join('\n')}

## Diff
\`\`\`diff
${diff}
\`\`\`

You are in the engineer's worktree and can read any file for context. Decide whether this work may be merged.
Reject only for problems that must be fixed before merging (wrong or missing behaviour, broken existing features, hidden errors, security problems, missing tests the task required, unrelated changes). List minor points as low severity without rejecting.
Reply with ONE JSON object in a \`\`\`json block:
{ "verdict": "approve" | "reject", "summary": "pt-BR, 1-3 sentences", "issues": [ { "severity": "high" | "medium" | "low", "file": "path", "note": "pt-BR, what is wrong and what to do" } ] }` });
  if (!r.ok) return { verdict: 'error', summary: r.error, issues: [], reviewer: r.agent };
  const v = extractJson(r.text);
  if (!v || !['approve', 'reject'].includes(v.verdict)) return { verdict: 'error', summary: 'O revisor não devolveu um veredito legível.', issues: [], reviewer: r.agent };
  bump(r.agent.id, { reviews: 1, reviewsRejected: v.verdict === 'reject' ? 1 : 0 });
  return { verdict: v.verdict, summary: String(v.summary || ''), issues: Array.isArray(v.issues) ? v.issues.slice(0, 30) : [], reviewer: r.agent };
}

/** One code task from worktree to merged: code -> review -> (rework -> review)* -> merge. */
async function codeTask(run, t) {
  const L = live.get(run.id);
  const repo = P.repoOf(run.project);
  const wt = taskWt(run, t);
  const agent = pickAgent(t.office, busy);
  t.agent = agent.id; t.agentName = agent.name; t.startedAt = now(); t.status = 'coding';
  emit(run, 'task', { task: t.id, status: 'coding', agent: agent.name, office: t.office });
  refresh(run);
  await g.removeWorktree(repo, wt);
  const base = await g.head(repo, mainBranch(run));
  await g.addWorktree(repo, wt, taskBranch(run, t), base);
  let r = await agentCall(run, { officeId: t.office, agent, task: t, cwd: wt, mode: 'write', prompt: taskPrompt(run, t), doing: t.title });
  bump(agent.id, { tasks: 1 });
  if (!r.ok) return failTask(run, t, r.error, agent);
  t.report = r.text; t.touched = r.touched;
  for (let round = 0; ; round++) {
    const sha = await g.commitAll(wt, `${t.office}: ${t.title} (${t.id})\n\nAgente: ${agent.name}\nPedido: ${run.id}`);
    const changes = await g.changed(wt, base, 'HEAD');
    t.changes = changes;
    if (!changes.length) {
      t.status = 'done'; t.noop = true; t.endedAt = now();
      emit(run, 'task', { task: t.id, status: 'done', note: 'O agente concluiu sem alterar arquivos.' });
      await g.removeWorktree(repo, wt); refresh(run); return;
    }
    if (sha) emit(run, 'commit', { task: t.id, sha: sha.slice(0, 8), files: changes.length });
    t.status = 'reviewing'; refresh(run);
    emit(run, 'task', { task: t.id, status: 'reviewing' });
    const v = await review(run, t, wt, base);
    t.review = { verdict: v.verdict, summary: v.summary, issues: v.issues, reviewer: v.reviewer?.name, round };
    emit(run, 'review', { task: t.id, verdict: v.verdict, summary: v.summary, issues: v.issues.length, reviewer: v.reviewer?.name });
    if (v.verdict === 'error') return failTask(run, t, `Revisão não concluída: ${v.summary}`, agent);
    if (v.verdict === 'approve') { bump(agent.id, round === 0 ? { firstPass: 1 } : { afterRework: 1 }); break; }
    if (round >= MAX_REWORK) { bump(agent.id, { rejected: 1 }); return failTask(run, t, `Rejeitada pela revisão após ${MAX_REWORK} rodadas de correção: ${v.summary}`, agent, true); }
    t.status = 'debugging'; t.rework = round + 1; bump(agent.id, { reworkRounds: 1 }); refresh(run);
    emit(run, 'task', { task: t.id, status: 'debugging', note: 'Corrigindo os pontos da revisão.' });
    r = await agentCall(run, { officeId: t.office, agent, task: t, cwd: wt, mode: 'write', doing: `Corrigindo ${t.id} após revisão`,
      prompt: taskPrompt(run, t, `\n## The reviewer REJECTED your previous work\n${v.summary}\n${v.issues.map((i) => `- [${i.severity}] ${i.file || ''}: ${i.note}`).join('\n')}\nYour earlier changes are still in this worktree. Fix every point above at its root.\n`) });
    if (!r.ok) return failTask(run, t, r.error, agent);
    t.report = r.text;
  }
  // Approved: integrate. Merges are serialised so two tasks never race on the integration branch.
  if (L.abort.signal.aborted) throw new Error('cancelado');
  const merged = await L.merge.run(async () => {
    let m = await g.merge(mainWt(run), taskBranch(run, t), `merge: ${t.title} (${t.id})`);
    if (m.ok) return m;
    // Another task changed the same lines first. The author resolves the conflict in its own worktree.
    emit(run, 'conflict', { task: t.id, files: m.conflicts });
    t.status = 'debugging'; refresh(run);
    await g.git(wt, ['merge', '--no-ff', '--no-commit', mainBranch(run)], { allowFail: true });
    const fix = await agentCall(run, { officeId: t.office, agent, task: t, cwd: wt, mode: 'write', doing: `Resolvendo conflito de ${t.id}`,
      prompt: taskPrompt(run, t, `\n## Merge conflict\nAnother engineer's approved work changed the same files: ${m.conflicts.join(', ')}. The files in this worktree now contain conflict markers (<<<<<<<, =======, >>>>>>>). Resolve every conflict keeping BOTH pieces of work functional, remove all markers, and re-run the checks.\n`) });
    if (!fix.ok) return { ok: false, detail: fix.error };
    const left = await g.git(wt, ['grep', '-l', '-E', '^(<<<<<<<|>>>>>>>) '], { allowFail: true });
    if (left.out.trim()) return { ok: false, detail: `Marcadores de conflito restantes em: ${left.out.trim()}` };
    await g.commitAll(wt, `merge: resolver conflito de ${t.id}`, { allowEmpty: true });
    const v = await review(run, t, wt, await g.head(repo, mainBranch(run)));
    emit(run, 'review', { task: t.id, verdict: v.verdict, summary: v.summary, issues: v.issues.length, reviewer: v.reviewer?.name, note: 'revisão da resolução de conflito' });
    if (v.verdict !== 'approve') return { ok: false, detail: `Resolução de conflito não aprovada: ${v.summary}` };
    m = await g.merge(mainWt(run), taskBranch(run, t), `merge: ${t.title} (${t.id})`);
    return m.ok ? m : { ok: false, detail: `Conflito persistente em ${m.conflicts.join(', ')}` };
  });
  if (!merged.ok) return failTask(run, t, merged.detail || 'Falha ao integrar.', agent);
  t.status = 'done'; t.endedAt = now();
  emit(run, 'merge', { task: t.id, files: t.changes.length });
  emit(run, 'task', { task: t.id, status: 'done' });
  await g.removeWorktree(repo, wt);
  await g.git(repo, ['branch', '-D', taskBranch(run, t)], { allowFail: true });
  refresh(run);
}

async function reportTask(run, t) {
  const agent = pickAgent(t.office, busy);
  t.agent = agent.id; t.agentName = agent.name; t.startedAt = now(); t.status = 'coding';
  emit(run, 'task', { task: t.id, status: 'analyzing', agent: agent.name, office: t.office });
  refresh(run);
  const r = await agentCall(run, { officeId: t.office, agent, task: t, cwd: mainWt(run), mode: 'read', doing: t.title,
    prompt: `${P.briefing(run.project)}\n\n## Owner request\n${run.request}\n\n## Your task ${t.id}: ${t.title}\n${t.description}\n\nThis is a read-only analysis: you cannot change files. Read the code that matters and write a report in Brazilian Portuguese (Markdown). For each finding give: severity (alta/média/baixa), file and line, what is wrong, the impact, and the concrete fix. Separate what you verified in the code from what you only suspect. Do not pad the list.` });
  bump(agent.id, { tasks: 1 });
  if (!r.ok) return failTask(run, t, r.error, agent);
  t.report = r.text; t.status = 'done'; t.endedAt = now();
  emit(run, 'task', { task: t.id, status: 'done' });
  refresh(run);
}

function failTask(run, t, error, agent, counted = false) {
  t.status = 'failed'; t.error = redact(String(error)); t.endedAt = now();
  if (agent && !counted) bump(agent.id, { failed: 1 });
  emit(run, 'task', { task: t.id, status: 'failed', error: t.error });
  refresh(run);
}

/** The run state mirrors what the team is doing right now. */
function refresh(run) {
  const s = new Set(run.tasks.map((t) => t.status));
  if (!['CODING', 'REVIEWING', 'DEBUGGING', 'ASSIGNING TASKS'].includes(run.state)) return save(run);
  setState(run, s.has('coding') ? 'CODING' : s.has('debugging') ? 'DEBUGGING' : s.has('reviewing') ? 'REVIEWING' : run.state);
  save(run);
}

async function prepareIntegration(run) {
  const repo = P.repoOf(run.project);
  const wt = mainWt(run);
  if (!run.base) run.base = await g.head(repo, 'main');
  const exists = await g.head(repo, mainBranch(run));
  await g.removeWorktree(repo, wt);
  if (exists) {
    fs.mkdirSync(path.dirname(wt), { recursive: true });
    await g.git(repo, ['worktree', 'add', '-q', wt, mainBranch(run)]);
    const m = await g.merge(wt, 'main', 'merge: trazer alterações recentes de main');
    if (!m.ok) throw new Error(`O projeto mudou em main e conflita com este pedido (${m.conflicts.join(', ')}). Cancele e refaça o pedido sobre a versão atual.`);
  } else await g.addWorktree(repo, wt, mainBranch(run), run.base);
  save(run);
}

async function runTasks(run) {
  const L = live.get(run.id);
  const project = P.get(run.project);
  const limit = Math.max(1, Math.min(6, project.settings.maxParallel || 3));
  setState(run, 'ASSIGNING TASKS', 'Distribuindo as tarefas pelos escritórios.');
  const running = new Map();
  const isDone = (tid) => run.tasks.find((x) => x.id === tid)?.status === 'done';
  for (;;) {
    if (L.abort.signal.aborted) { await Promise.allSettled(running.values()); throw new Error('cancelado'); }
    for (const t of run.tasks.filter((x) => x.status === 'pending')) {
      const deps = t.dependsOn.map((d) => run.tasks.find((x) => x.id === d));
      if (deps.some((d) => d && (d.status === 'failed' || d.status === 'blocked'))) { t.status = 'blocked'; t.error = 'Depende de uma tarefa que falhou.'; emit(run, 'task', { task: t.id, status: 'blocked' }); continue; }
      if (running.size >= limit || !t.dependsOn.every(isDone)) continue;
      const active = run.tasks.filter((x) => running.has(x.id));
      if (t.type === 'code' && active.some((x) => x.type === 'code' && overlap(x, t))) continue; // never two agents on the same files
      t.status = 'assigned';
      const job = (t.type === 'report' ? reportTask(run, t) : codeTask(run, t))
        .catch((e) => { if (!L.abort.signal.aborted) failTask(run, t, e.message || e); })
        .finally(() => running.delete(t.id));
      running.set(t.id, job);
    }
    save(run);
    if (!running.size) break;
    await Promise.race(running.values());
  }
  if (L.abort.signal.aborted) throw new Error('cancelado');
}

// ---- Stage 7-8: audits, tests, build ---------------------------------------------------
async function extraTask(run, spec) {
  const n = run.tasks.filter((x) => x.dynamic).length + 1;
  const t = { id: `F${n}`, type: 'code', files: [], dependsOn: [], acceptance: '', status: 'pending', rework: 0, dynamic: true, ...spec };
  run.tasks.push(t);
  emit(run, 'task', { task: t.id, status: 'created', title: t.title, office: t.office });
  setState(run, 'DEBUGGING', t.title);
  await codeTask(run, t);
  return t.status === 'done';
}

async function audits(run) {
  const wanted = [run.plan.securityReview && 'security', run.plan.performanceReview && 'performance'].filter(Boolean);
  if (!wanted.length) return;
  setState(run, 'REVIEWING', 'Auditoria final dos escritórios especializados.');
  const diff = await g.diff(mainWt(run), run.base, 'HEAD', null, 90_000);
  const results = await Promise.all(wanted.map((oid) => agentCall(run, { officeId: oid, cwd: mainWt(run), mode: 'read', doing: `Auditoria de ${office(oid).short}`,
    prompt: `${P.briefing(run.project)}\n\n## Owner request\n${run.request}\n\n## Integrated diff of this request\n\`\`\`diff\n${diff}\n\`\`\`\n\nAudit this change from your office's point of view. You can read any file. Report only real problems introduced or exposed by this change.\nReply with ONE JSON object in a \`\`\`json block:\n{ "summary": "pt-BR", "findings": [ { "severity": "high" | "medium" | "low", "file": "path", "note": "pt-BR: problem, impact and fix" } ] }` })));
  const high = [];
  wanted.forEach((oid, i) => {
    const r = results[i];
    const v = r.ok ? extractJson(r.text) : null;
    const a = { office: oid, ok: !!v, summary: v?.summary || r.error || 'Sem resultado legível.', findings: Array.isArray(v?.findings) ? v.findings.slice(0, 30) : [] };
    run.audits.push(a);
    emit(run, 'audit', { office: oid, summary: a.summary, findings: a.findings.length });
    high.push(...a.findings.filter((f) => f.severity === 'high').map((f) => ({ ...f, office: oid })));
  });
  save(run);
  if (high.length) {
    const ok = await extraTask(run, { office: high[0].office, title: 'Corrigir achados graves da auditoria',
      description: `The final audit found high-severity problems in the integrated change. Fix each one at its root:\n${high.map((f) => `- ${f.file || ''}: ${f.note}`).join('\n')}`, acceptance: 'every finding above is fixed and the project still builds and passes its tests' });
    if (!ok) throw new Error('Os achados graves da auditoria não foram corrigidos.');
  }
}

async function command(run, label, cmd, timeout) {
  const L = live.get(run.id);
  emit(run, label, { phase: 'start', command: cmd });
  const r = await runCommand(cmd, { cwd: mainWt(run), homeDir: P.homeOf(run.project), timeout, signal: L.abort.signal });
  emit(run, label, { phase: 'end', command: cmd, code: r.code, out: tail(r.out, 3000) });
  return r;
}

async function testStage(run) {
  const project = P.get(run.project);
  setState(run, 'TESTING', 'Executando os testes do projeto.');
  for (let round = 0; ; round++) {
    const det = P.detectCommands(mainWt(run));
    const setup = project.settings.setupCommand || det.setup;
    const test = project.settings.testCommand || run.plan.testCommand || det.test;
    if (!test) {
      run.tests = { command: null, passed: null, note: 'O projeto não tem comando de teste. Nada foi validado por testes.' };
      run.validation = 'no-tests';
      emit(run, 'test', { phase: 'none' });
      save(run); return;
    }
    let r = null;
    if (setup) {
      const s = await command(run, 'setup', setup, 900_000);
      if (s.code !== 0) r = { code: s.code, out: `A preparação do ambiente falhou (${setup}).\n${s.out}` };
    }
    r ||= await command(run, 'test', test, 1_200_000);
    run.tests = { command: test, passed: r.code === 0, code: r.code, out: tail(r.out, 6000), rounds: round + 1, at: now() };
    run.validation = r.code === 0 ? 'tests-passed' : 'tests-failed';
    save(run);
    if (r.code === 0) return;
    if (round >= MAX_DEBUG) throw new Error(`Os testes continuam falhando após ${MAX_DEBUG} rodadas de depuração. Nada foi integrado ao projeto.`);
    const ok = await extraTask(run, { office: 'debug', title: `Corrigir falha nos testes (rodada ${round + 1})`,
      description: `After integrating all tasks, the project's verification command fails.\nCommand: ${test}\nExit code: ${r.code}\nOutput (tail):\n${tail(r.out, 5000)}\n\nReproduce the failure, find the root cause and fix it. Do not delete, skip or weaken tests to get a pass, unless a test itself is wrong, in which case explain why.`,
      acceptance: `"${test}" exits with code 0` });
    if (!ok) throw new Error('A depuração da falha nos testes não foi concluída.');
    setState(run, 'TESTING', 'Reexecutando os testes após a correção.');
  }
}

async function buildStage(run) {
  const project = P.get(run.project);
  const cmd = project.settings.buildCommand || run.plan.buildCommand || P.detectCommands(mainWt(run)).build;
  if (!cmd) { run.build = { command: null, passed: null, note: 'O projeto não tem comando de build.' }; save(run); return; }
  setState(run, 'BUILDING', 'Gerando o build.');
  for (let round = 0; ; round++) {
    const r = await command(run, 'build', cmd, 1_800_000);
    const artifacts = r.code === 0 ? findArtifacts(mainWt(run)) : [];
    run.build = { command: cmd, passed: r.code === 0, code: r.code, out: tail(r.out, 6000), artifacts, at: now() };
    save(run);
    if (r.code === 0) return;
    if (round >= 1) throw new Error('O build continua falhando após a depuração. Nada foi integrado ao projeto.');
    const ok = await extraTask(run, { office: 'debug', title: 'Corrigir falha no build',
      description: `The build command fails after integrating all tasks.\nCommand: ${cmd}\nExit code: ${r.code}\nOutput (tail):\n${tail(r.out, 5000)}\n\nFind the root cause and fix it.`, acceptance: `"${cmd}" exits with code 0` });
    if (!ok) throw new Error('A depuração da falha no build não foi concluída.');
    setState(run, 'BUILDING', 'Refazendo o build após a correção.');
  }
}

function findArtifacts(root) {
  const out = [];
  const walk = (dir, depth) => {
    if (depth > 7 || out.length >= 20) return;
    let items = [];
    try { items = fs.readdirSync(dir, { withFileTypes: true }); } catch { return; }
    for (const d of items) {
      if (d.name === '.git' || d.name === 'node_modules') continue;
      const full = path.join(dir, d.name);
      if (d.isDirectory()) walk(full, depth + 1);
      else if (/\.(apk|aab|ipa|exe|dmg|jar|war|whl|tgz|zip)$/.test(d.name) && !/gradle-wrapper\.jar$/.test(d.name)) out.push({ path: path.relative(root, full), bytes: fs.statSync(full).size });
    }
  };
  walk(root, 0);
  return out;
}

// ---- Stage 9-10: owner approval and delivery -------------------------------------------
async function delivery(run) {
  const wt = mainWt(run);
  const files = await g.changed(wt, run.base, 'HEAD');
  run.delivery = { files, stat: await g.stat(wt, run.base, 'HEAD'), deleted: files.filter((f) => f.status === 'D').map((f) => f.path), head: await g.head(wt) };
  save(run);
  if (!files.length) return finish(run, 'COMPLETED', 'Concluído sem alterações no código.');
  setState(run, 'WAITING FOR APPROVAL', 'Aguardando o dono aprovar a entrega.');
  const ok = await askOwner(run, { type: 'final', title: 'Aprovar a entrega e integrar ao projeto',
    validation: run.validation, files: files.length, deleted: run.delivery.deleted, stat: run.delivery.stat });
  if (live.get(run.id)?.cancelled) throw new Error('cancelado');
  if (!ok) return finish(run, 'CANCELLED', 'O dono rejeitou a entrega. Nada foi integrado ao projeto; o trabalho continua guardado no branch do pedido.');
  await deliver(run);
}

/** Integrate into main, keeping a checkpoint of the state before, then update the project's memory. */
async function deliver(run) {
  const repo = P.repoOf(run.project);
  const project = P.get(run.project);
  await g.commitAll(repo, 'chore(studio): alterações manuais do dono');
  await g.tag(repo, `checkpoint/${run.id}`, 'HEAD', `Antes de: ${run.request.slice(0, 80)}`);
  const m = await g.merge(repo, mainBranch(run), `${KINDS[run.kind] || run.kind}: ${run.request.split('\n')[0].slice(0, 72)}\n\nPedido: ${run.id}\n${run.plan.summary}`);
  if (!m.ok) throw new Error(`O projeto mudou em main e conflita com a entrega (${m.conflicts.join(', ')}). Use “Retomar” para reintegrar sobre a versão atual.`);
  project.version = (project.version || 0) + 1;
  P.save(project);
  await g.tag(repo, `v${project.version}`, 'HEAD', run.plan.summary.slice(0, 200) || run.request.slice(0, 200));
  run.version = project.version; run.checkpoint = `checkpoint/${run.id}`;
  emit(run, 'delivered', { version: project.version, checkpoint: run.checkpoint });
  await g.removeWorktree(repo, mainWt(run));
  fs.rmSync(path.join(P.worktreesOf(run.project), run.id), { recursive: true, force: true });
  await remember(run, project);
  finish(run, 'COMPLETED', `Entregue como versão v${project.version}.`);
}

/** Write what happened into the project's own memory so a later session can pick it up. */
async function remember(run, project) {
  const facts = await P.scan(run.project);
  const v = run.validation === 'tests-passed' ? `testes passaram (\`${run.tests.command}\`)` : run.validation === 'no-tests' ? 'SEM testes automatizados — não validado por testes' : 'testes não executados';
  P.appendDoc(run.project, 'history', `\n## v${project.version} — ${now().slice(0, 10)} — ${KINDS[run.kind] || run.kind}\nPedido: ${run.request.split('\n')[0].slice(0, 200)}\n${run.plan.summary}\nTarefas: ${run.tasks.map((t) => `${t.id} ${t.title} [${t.office}${t.agentName ? `, ${t.agentName}` : ''}] ${t.status}`).join('; ')}\nValidação: ${v}. Build: ${run.build?.command ? (run.build.passed ? 'ok' : 'falhou') : 'não há'}. ${run.delivery?.stat || ''}\n`);
  if (run.plan.decisions.length) P.appendDoc(run.project, 'decisions', `\n### v${project.version} (${now().slice(0, 10)})\n${run.plan.decisions.map((d) => `- ${d}`).join('\n')}\n`);
  const open = [...run.tasks.flatMap((t) => (t.review?.issues || []).filter((i) => i.severity === 'low').map((i) => `- ${i.file || ''}: ${i.note} (revisão de ${t.id})`)),
    ...run.audits.flatMap((a) => a.findings.filter((f) => f.severity !== 'high').map((f) => `- [${a.office}/${f.severity}] ${f.file || ''}: ${f.note}`))];
  if (open.length) P.appendDoc(run.project, 'issues', `\n### Pontos em aberto após v${project.version}\n${open.join('\n')}\n`);
  // The architecture notes are rewritten by the Architects office when the change was more than a small fix.
  const mem = P.memory(run.project);
  if (run.plan.scope === 'small' && mem.architecture.trim()) return;
  try {
    const r = await agentCall(run, { officeId: 'architecture', cwd: P.repoOf(run.project), mode: 'read', doing: 'Atualizando a documentação de arquitetura',
      prompt: `${P.briefing(run.project)}\n\nThe project just reached version v${project.version} (${facts.files} files). Change delivered: ${run.plan.summary}\n\nRead the code and write the project's architecture notes for its long-term memory, in Brazilian Portuguese Markdown, at most 120 lines: purpose, technologies, folder structure and what lives where, main modules and how they talk, data and state, how to build / test / run, and conventions a new engineer must follow. Describe only what exists in the code now. Reply with the Markdown document only.` });
    if (r.ok && r.text.trim().length > 200) P.writeDoc(run.project, 'architecture', r.text.replace(/^```(?:markdown|md)?\n|\n```\s*$/g, ''));
  } catch { /* memory refresh never fails a delivered run */ }
}

// ---- Pipeline ------------------------------------------------------------------------------
async function pipeline(run) {
  const L = live.get(run.id);
  try {
    if (!run.plan) await analyzeAndPlan(run);
    const project = P.get(run.project);
    const hasCode = run.tasks.some((t) => t.type === 'code');
    const need = project.settings.planApproval === 'always' || (project.settings.planApproval === 'large' && run.plan.scope !== 'small');
    if (hasCode && need && !run.planApproved) {
      setState(run, 'WAITING FOR APPROVAL', 'Aguardando o dono aprovar o plano.');
      const ok = await askOwner(run, { type: 'plan', title: 'Aprovar o plano antes de modificar o projeto', scope: run.plan.scope, tasks: run.tasks.length });
      if (L.cancelled) throw new Error('cancelado');
      if (!ok) return finish(run, 'CANCELLED', 'O dono rejeitou o plano. Nada foi modificado.');
    }
    run.planApproved = true;
    await prepareIntegration(run);
    await runTasks(run);
    const failed = run.tasks.filter((t) => t.status === 'failed' || t.status === 'blocked');
    if (failed.length) throw new Error(`${failed.length} tarefa(s) não concluída(s): ${failed.map((t) => `${t.id} (${t.error || t.status})`).join('; ').slice(0, 600)}`);
    if (!hasCode) {
      const report = run.tasks.map((t) => `# ${t.title}\n_${office(t.office).name} — ${t.agentName}_\n\n${t.report || ''}`).join('\n\n---\n\n');
      run.report = report;
      P.appendDoc(run.project, 'issues', `\n## Auditoria de ${now().slice(0, 10)} (${run.id})\n${report}\n`);
      await g.removeWorktree(P.repoOf(run.project), mainWt(run));
      return finish(run, 'COMPLETED', 'Relatório concluído. Nenhum arquivo foi alterado.');
    }
    await audits(run);
    await testStage(run);
    await buildStage(run);
    await delivery(run);
  } catch (e) {
    if (L.cancelled || L.abort.signal.aborted) finish(run, 'CANCELLED', 'Cancelado pelo dono. Nada foi integrado ao projeto.');
    else { emit(run, 'error', { error: String(e.message || e) }); finish(run, 'FAILED', redact(String(e.message || e))); }
  } finally {
    live.delete(run.id);
  }
}

export function activeRun(pid) { return list(pid).find((r) => !TERMINAL.has(r.state)) || null; }

export function start(pid, { request, kind }) {
  const project = P.get(pid);
  if (project.archived) throw new Error('Projeto arquivado. Desarquive para fazer pedidos.');
  if (!String(request || '').trim()) throw new Error('Descreva o que você quer.');
  if (!KINDS[kind]) throw new Error('Tipo de pedido desconhecido.');
  if (activeRun(pid)) throw new Error('Este projeto já tem um pedido em andamento. Aguarde, aprove ou cancele antes de abrir outro, para que uma equipe não sobrescreva a outra.');
  if (!providers.resolve('cto')) throw new Error('Nenhum provedor de IA conectado. Abra “Provedores”, configure e teste um antes de fazer pedidos.');
  const run = { id: id('r'), project: pid, kind, request: String(request).trim().slice(0, 12_000), createdAt: now(), state: 'ANALYZING', stateLog: [{ state: 'ANALYZING', at: now(), note: '' }],
    plan: null, tasks: [], approvals: [], audits: [], denied: [], usd: 0, tests: null, build: null, validation: null, base: null };
  fs.mkdirSync(P.runsOf(pid), { recursive: true });
  save(run);
  emit(run, 'state', { state: 'ANALYZING' });
  attach(run);
  pipeline(run);
  P.save(project);
  return run;
}

/** Retry a failed or interrupted run: finished tasks stay integrated; the rest run again. */
export function resume(pid, rid) {
  const run = get(pid, rid);
  if (!['FAILED', 'INTERRUPTED'].includes(run.state)) throw new Error('Só é possível retomar pedidos que falharam ou foram interrompidos.');
  const other = activeRun(pid);
  if (other) throw new Error('Este projeto já tem outro pedido em andamento.');
  run.tasks = run.tasks.filter((t) => !(t.dynamic && t.status !== 'done'));
  for (const t of run.tasks) if (t.status !== 'done') { t.status = 'pending'; delete t.error; }
  run.error = null; run.endedAt = null;
  attach(run);
  setState(run, run.plan ? 'ASSIGNING TASKS' : 'ANALYZING', 'Retomado pelo dono.');
  pipeline(run);
  return run;
}
