// Agent execution. Three real engines behind one call:
//   - claude-code : spawns the Claude Code CLI headless inside the task worktree,
//                   using its own permission system (tool list, allow/deny rules).
//   - anthropic   : Messages API through the official SDK, with this file's tool loop.
//   - openai      : any OpenAI-compatible chat-completions endpoint, same tool loop.
// Every tool call touches real files in a real worktree or runs a real command.
// Nothing here fabricates progress: an event is emitted only when something happened.
import fs from 'node:fs';
import path from 'node:path';
import { spawn } from 'node:child_process';
import Anthropic from '@anthropic-ai/sdk';
import { redact, exec, tail } from './util.js';
import { jail, runCommand, classify } from './sandbox.js';
import * as providers from './providers.js';

const MAX_TURNS = 80;
const RESULT_CAP = 30_000;

// ---- Tools for the API engines ---------------------------------------------
const READ_TOOLS = [
  { name: 'list_dir', description: 'List files and folders of a directory inside the project. Use "." for the project root.', input_schema: { type: 'object', properties: { path: { type: 'string' } }, required: ['path'] } },
  { name: 'read_file', description: 'Read a text file of the project. Optional 1-based line offset and line limit for large files.', input_schema: { type: 'object', properties: { path: { type: 'string' }, offset: { type: 'integer' }, limit: { type: 'integer' } }, required: ['path'] } },
  { name: 'search', description: 'Search the project for a regular expression (git grep). Returns file:line:text matches.', input_schema: { type: 'object', properties: { pattern: { type: 'string' }, path: { type: 'string', description: 'Optional sub-directory or file' } }, required: ['pattern'] } },
];
const WRITE_TOOLS = [
  { name: 'write_file', description: 'Create a file or replace its whole content. Parent folders are created.', input_schema: { type: 'object', properties: { path: { type: 'string' }, content: { type: 'string' } }, required: ['path', 'content'] } },
  { name: 'edit_file', description: 'Replace one exact occurrence of old_text with new_text in a file. Fails when old_text is missing or not unique.', input_schema: { type: 'object', properties: { path: { type: 'string' }, old_text: { type: 'string' }, new_text: { type: 'string' } }, required: ['path', 'old_text', 'new_text'] } },
  { name: 'delete_file', description: 'Delete one file of the project. The deletion is shown to the owner before anything is merged.', input_schema: { type: 'object', properties: { path: { type: 'string' } }, required: ['path'] } },
  { name: 'run_command', description: 'Run a shell command in the project directory (build, test, lint, package install). Risky commands wait for the owner; some are blocked. Returns exit code and output.', input_schema: { type: 'object', properties: { command: { type: 'string' }, timeout_sec: { type: 'integer' } }, required: ['command'] } },
];

function validate(tool, input) {
  if (!input || typeof input !== 'object') return 'input must be an object';
  for (const k of tool.input_schema.required) if (input[k] == null) return `missing required field "${k}"`;
  for (const [k, v] of Object.entries(input)) {
    const t = tool.input_schema.properties[k]?.type;
    if (!t) return `unknown field "${k}"`;
    if (t === 'string' && typeof v !== 'string') return `field "${k}" must be a string`;
    if (t === 'integer' && !Number.isInteger(v)) return `field "${k}" must be an integer`;
  }
  return null;
}

async function runTool(name, input, ctx) {
  const rel = (p) => path.relative(ctx.cwd, p) || '.';
  switch (name) {
    case 'list_dir': {
      const dir = jail(ctx.cwd, input.path);
      const items = fs.readdirSync(dir, { withFileTypes: true }).filter((d) => d.name !== '.git')
        .map((d) => (d.isDirectory() ? `${d.name}/` : d.name)).sort();
      ctx.emit({ kind: 'read', path: `${rel(dir)}/` });
      return items.join('\n') || '(empty)';
    }
    case 'read_file': {
      const file = jail(ctx.cwd, input.path);
      const st = fs.statSync(file);
      if (st.size > 2_000_000) return 'ERROR: file larger than 2 MB; use search or read a line range.';
      const lines = fs.readFileSync(file, 'utf8').split('\n');
      const from = Math.max(0, (input.offset || 1) - 1);
      const slice = lines.slice(from, from + (input.limit || 2000));
      ctx.emit({ kind: 'read', path: rel(file) });
      return slice.map((l, i) => `${from + i + 1}\t${l}`).join('\n');
    }
    case 'search': {
      const args = ['grep', '-n', '-I', '--untracked', '-E', '-e', input.pattern];
      if (input.path) args.push('--', path.relative(ctx.cwd, jail(ctx.cwd, input.path)) || '.');
      const r = await exec('git', args, { cwd: ctx.cwd, timeout: 30_000 });
      ctx.emit({ kind: 'read', path: `busca: ${input.pattern}` });
      return r.out.trim() || 'no matches';
    }
    case 'write_file': {
      const file = jail(ctx.cwd, input.path);
      fs.mkdirSync(path.dirname(file), { recursive: true });
      fs.writeFileSync(file, input.content);
      ctx.touched.add(rel(file));
      ctx.emit({ kind: 'write', path: rel(file) });
      return `wrote ${rel(file)} (${input.content.length} chars)`;
    }
    case 'edit_file': {
      const file = jail(ctx.cwd, input.path);
      const text = fs.readFileSync(file, 'utf8');
      const count = text.split(input.old_text).length - 1;
      if (count !== 1) return `ERROR: old_text occurs ${count} times in ${rel(file)}; it must occur exactly once.`;
      fs.writeFileSync(file, text.replace(input.old_text, () => input.new_text));
      ctx.touched.add(rel(file));
      ctx.emit({ kind: 'write', path: rel(file) });
      return `edited ${rel(file)}`;
    }
    case 'delete_file': {
      const file = jail(ctx.cwd, input.path);
      fs.rmSync(file);
      ctx.touched.add(rel(file));
      ctx.emit({ kind: 'write', path: rel(file), deleted: true });
      return `deleted ${rel(file)}`;
    }
    case 'run_command': {
      const c = classify(input.command);
      let approved = false;
      if (c.risk === 'high') {
        ctx.emit({ kind: 'approval', command: input.command, reason: c.reason });
        approved = await ctx.approve(input.command, c.reason);
        if (!approved) { ctx.denied.push({ command: input.command, reason: c.reason }); return `DENIED by the owner: ${c.reason}. Continue without this command or explain why it is needed.`; }
      }
      ctx.emit({ kind: 'command', command: input.command });
      const r = await runCommand(input.command, { cwd: ctx.cwd, homeDir: ctx.homeDir, approved, timeout: Math.min(input.timeout_sec || 300, 1800) * 1000, signal: ctx.signal });
      if (r.blocked) ctx.denied.push({ command: input.command, reason: r.risk.reason });
      ctx.emit({ kind: 'command-result', command: input.command, code: r.code, out: tail(r.out, 1500) });
      return `exit code ${r.code}${r.timedOut ? ' (timed out)' : ''}\n${tail(r.out, RESULT_CAP)}`;
    }
    default: return `ERROR: unknown tool ${name}`;
  }
}

async function callTool(tools, name, input, ctx) {
  const tool = tools.find((t) => t.name === name);
  if (!tool) return { text: `ERROR: unknown tool ${name}`, error: true };
  const bad = validate(tool, input);
  if (bad) return { text: `INVALID_JSON: ${bad}`, error: true };
  try {
    const out = await runTool(name, input, ctx);
    return { text: redact(out.length > RESULT_CAP ? `${out.slice(0, RESULT_CAP)}\n…(truncated)` : out), error: out.startsWith('ERROR') };
  } catch (e) {
    return { text: `ERROR: ${redact(String(e.message || e))}`, error: true };
  }
}

// ---- Engine: Anthropic Messages API -----------------------------------------
const FALLBACK_MODELS = /^claude-(fable-5-[12]|opus-5(-5)?|sonnet-5-5)$/;
const NO_EFFORT = /haiku-4-5|sonnet-4-5|opus-4-[0-4]|claude-3/;

async function runAnthropic(ctx, sel) {
  const client = providers.anthropicClient(sel.provider);
  const tools = (ctx.mode === 'write' ? [...READ_TOOLS, ...WRITE_TOOLS] : READ_TOOLS).map((t) => ({ ...t, eager_input_streaming: true }));
  const messages = [{ role: 'user', content: ctx.prompt }];
  const usage = { input: 0, output: 0, cacheRead: 0, cacheWrite: 0 };
  let useFallbacks = FALLBACK_MODELS.test(sel.model);
  let text = '';
  for (let turn = 0; turn < MAX_TURNS; turn++) {
    if (ctx.signal?.aborted) throw new Error('cancelado');
    const base = {
      model: sel.model, max_tokens: 64000, system: ctx.system, tools, messages,
      cache_control: { type: 'ephemeral' },
      ...(NO_EFFORT.test(sel.model) ? {} : { output_config: { effort: 'high' } }),
    };
    let msg;
    try {
      // A refused request is re-run on a fallback model inside the same call (server-side fallback).
      msg = useFallbacks
        ? await client.beta.messages.stream({ ...base, betas: ['server-side-fallback-2026-07-01'], fallbacks: 'default' }, { signal: ctx.signal }).finalMessage()
        : await client.messages.stream(base, { signal: ctx.signal }).finalMessage();
    } catch (e) {
      if (useFallbacks && e instanceof Anthropic.BadRequestError && /fallback/i.test(String(e.message))) { useFallbacks = false; turn--; continue; }
      throw e;
    }
    usage.input += msg.usage.input_tokens || 0; usage.output += msg.usage.output_tokens || 0;
    usage.cacheRead += msg.usage.cache_read_input_tokens || 0; usage.cacheWrite += msg.usage.cache_creation_input_tokens || 0;
    for (const b of msg.content) if (b.type === 'text' && b.text.trim()) { text = b.text; ctx.emit({ kind: 'text', text: b.text }); }
    if (msg.stop_reason === 'refusal') throw new Error(`O modelo recusou a tarefa (${msg.stop_details?.category || 'sem categoria'}).`);
    if (msg.stop_reason === 'max_tokens') throw new Error('A resposta foi cortada pelo limite de tokens antes de terminar.');
    messages.push({ role: 'assistant', content: msg.content });
    if (msg.stop_reason === 'pause_turn') continue;
    const calls = msg.content.filter((b) => b.type === 'tool_use');
    if (msg.stop_reason !== 'tool_use' || !calls.length) return { text, usage };
    const results = [];
    for (const call of calls) {
      const r = await callTool(tools, call.name, call.input, ctx);
      results.push({ type: 'tool_result', tool_use_id: call.id, content: r.text, ...(r.error ? { is_error: true } : {}) });
    }
    messages.push({ role: 'user', content: results });
  }
  throw new Error(`O agente não terminou em ${MAX_TURNS} turnos.`);
}

// ---- Engine: OpenAI-compatible chat completions -------------------------------
async function runOpenAI(ctx, sel) {
  const { baseUrl, apiKey } = providers.openaiAuth(sel.provider);
  const defs = ctx.mode === 'write' ? [...READ_TOOLS, ...WRITE_TOOLS] : READ_TOOLS;
  const tools = defs.map((t) => ({ type: 'function', function: { name: t.name, description: t.description, parameters: t.input_schema } }));
  const messages = [{ role: 'system', content: ctx.system }, { role: 'user', content: ctx.prompt }];
  const usage = { input: 0, output: 0 };
  let text = '';
  const timeoutMs = providers.config().limits.turnTimeoutSec * 1000;
  for (let turn = 0; turn < MAX_TURNS; turn++) {
    if (ctx.signal?.aborted) throw new Error('cancelado');
    const res = await fetch(`${baseUrl}/chat/completions`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${apiKey}` },
      body: JSON.stringify({ model: sel.model, messages, tools }),
      signal: ctx.signal ? AbortSignal.any([ctx.signal, AbortSignal.timeout(timeoutMs)]) : AbortSignal.timeout(timeoutMs),
    });
    if (!res.ok) {
      const err = new Error(`HTTP ${res.status} do provedor: ${redact((await res.text()).slice(0, 300))}`);
      err.provider = res.status === 401 || res.status === 403 || res.status === 429 || res.status >= 500;
      throw err;
    }
    const body = await res.json();
    const msg = body.choices?.[0]?.message;
    if (!msg) throw new Error('Resposta do provedor sem mensagem.');
    usage.input += body.usage?.prompt_tokens || 0; usage.output += body.usage?.completion_tokens || 0;
    if (msg.content && String(msg.content).trim()) { text = String(msg.content); ctx.emit({ kind: 'text', text }); }
    messages.push(msg);
    const calls = msg.tool_calls || [];
    if (!calls.length) return { text, usage };
    for (const call of calls) {
      let input = null;
      try { input = JSON.parse(call.function.arguments || '{}'); } catch { /* reported below */ }
      const r = input ? await callTool(defs, call.function.name, input, ctx) : { text: 'INVALID_JSON: arguments are not valid JSON' };
      messages.push({ role: 'tool', tool_call_id: call.id, content: r.text });
    }
  }
  throw new Error(`O agente não terminou em ${MAX_TURNS} turnos.`);
}

// ---- Engine: Claude Code CLI --------------------------------------------------
// Claude Code's own permission system does the enforcement here: the tool list
// limits what exists, allow rules name the commands that run without a prompt,
// deny rules win over everything, and in headless mode anything else is refused.
// Files outside the worktree are refused by Claude Code itself.
const CC_ALLOW = ['npm', 'npx', 'node', 'pnpm', 'yarn', 'bun', 'deno', 'python', 'python3', 'pip', 'pip3', 'pytest', 'uv', 'go', 'cargo', 'rustc',
  'gradle', './gradlew', 'mvn', './mvnw', 'make', 'cmake', 'tsc', 'java', 'javac', 'kotlinc', 'dotnet', 'flutter', 'dart', 'swift', 'php', 'composer', 'ruby', 'bundle',
  'ls', 'cat', 'head', 'tail', 'wc', 'mkdir', 'cp', 'mv', 'touch', 'echo', 'find', 'grep', 'rg', 'sed', 'awk', 'sort', 'uniq', 'diff', 'pwd', 'which', 'test', 'true', 'rm',
  'git status', 'git diff', 'git log', 'git show', 'git rm', 'git mv', 'git ls-files', 'git grep'].map((c) => `Bash(${c}:*)`);
const CC_DENY = ['git push', 'git reset', 'git clean', 'git rebase', 'git checkout', 'git commit', 'git merge', 'git worktree', 'git branch', 'git tag', 'git remote', 'git config',
  'rm -rf', 'rm -fr', 'rm -r', 'rm -R', 'sudo', 'npm publish', 'pnpm publish', 'yarn publish', 'cargo publish', 'curl', 'wget', 'ssh', 'scp', 'docker', 'kubectl', 'terraform',
  'npx vercel', 'npx netlify', 'npx firebase', 'npx wrangler', 'npx prisma migrate', 'python manage.py migrate', 'python3 manage.py migrate'].map((c) => `Bash(${c}:*)`);

function runClaudeCode(ctx, sel) {
  return new Promise((resolve, reject) => {
    const limits = providers.config().limits;
    const budget = Math.max(0.05, Math.min(limits.runUsd - (ctx.runSpent || 0), limits.dailyUsd - providers.spentToday()));
    const args = ['-p', '--output-format', 'stream-json', '--verbose', '--model', sel.model,
      '--permission-mode', ctx.mode === 'write' ? 'acceptEdits' : 'default',
      '--tools', ctx.mode === 'write' ? 'Read,Glob,Grep,Edit,Write,Bash' : 'Read,Glob,Grep',
      '--setting-sources', 'user', '--no-session-persistence', '--max-budget-usd', budget.toFixed(2),
      '--append-system-prompt', ctx.system];
    if (ctx.mode === 'write') args.push('--allowedTools', ...CC_ALLOW, '--disallowedTools', ...CC_DENY);
    let child;
    try { child = spawn('claude', args, { cwd: ctx.cwd, env: process.env, stdio: ['pipe', 'pipe', 'pipe'], detached: true }); } catch (e) { e.provider = true; return reject(e); }
    const kill = () => { try { process.kill(-child.pid, 'SIGKILL'); } catch { /* gone */ } };
    const timer = setTimeout(() => { timedOut = true; kill(); }, limits.turnTimeoutSec * 2000);
    let timedOut = false; let buf = ''; let err = ''; let final = null; let text = '';
    ctx.signal?.addEventListener('abort', kill, { once: true });
    const rel = (p) => (p && path.isAbsolute(p) ? path.relative(ctx.cwd, p) : p) || '.';
    const onLine = (line) => {
      let o; try { o = JSON.parse(line); } catch { return; }
      if (o.type === 'assistant') {
        for (const b of o.message?.content || []) {
          if (b.type === 'text' && b.text.trim()) { text = b.text; ctx.emit({ kind: 'text', text: b.text }); }
          if (b.type !== 'tool_use') continue;
          const i = b.input || {};
          if (b.name === 'Read') ctx.emit({ kind: 'read', path: rel(i.file_path) });
          else if (b.name === 'Glob' || b.name === 'Grep') ctx.emit({ kind: 'read', path: `busca: ${i.pattern || ''}` });
          else if (b.name === 'Edit' || b.name === 'Write') { ctx.pending.set(b.id, rel(i.file_path)); }
          else if (b.name === 'Bash') { ctx.pending.set(b.id, { command: i.command }); ctx.emit({ kind: 'command', command: i.command }); }
        }
      } else if (o.type === 'user') {
        for (const b of o.message?.content || []) {
          if (b?.type !== 'tool_result') continue;
          const p = ctx.pending.get(b.tool_use_id);
          if (p == null) continue;
          ctx.pending.delete(b.tool_use_id);
          const out = typeof b.content === 'string' ? b.content : (b.content || []).map((c) => c.text || '').join('\n');
          if (typeof p === 'string') { if (!b.is_error) { ctx.touched.add(p); ctx.emit({ kind: 'write', path: p }); } }
          else if (/denied|haven't granted/i.test(out) && b.is_error) { ctx.denied.push({ command: p.command, reason: classify(p.command).reason || 'fora da lista de comandos permitidos' }); ctx.emit({ kind: 'denied', command: p.command }); }
          else ctx.emit({ kind: 'command-result', command: p.command, code: b.is_error ? 1 : 0, out: tail(out, 1500) });
        }
      } else if (o.type === 'result') final = o;
    };
    child.stdout.on('data', (d) => { buf += d.toString('utf8'); let i; while ((i = buf.indexOf('\n')) >= 0) { onLine(buf.slice(0, i)); buf = buf.slice(i + 1); } });
    child.stderr.on('data', (d) => { if (err.length < 4000) err += d.toString('utf8'); });
    child.on('error', (e) => { clearTimeout(timer); e.provider = true; reject(e); });
    child.on('close', (code) => {
      clearTimeout(timer);
      if (buf.trim()) onLine(buf);
      if (ctx.signal?.aborted) return reject(new Error('cancelado'));
      if (timedOut) return reject(new Error('O agente passou do tempo limite.'));
      if (!final) { const e = new Error(`Claude Code terminou sem resultado (código ${code}): ${redact(err).trim().slice(-300)}`); e.provider = true; return reject(e); }
      const u = final.usage || {};
      const usage = { input: u.input_tokens || 0, output: u.output_tokens || 0, cacheRead: u.cache_read_input_tokens || 0, cacheWrite: u.cache_creation_input_tokens || 0 };
      if (final.is_error || final.subtype !== 'success') {
        const e = new Error(`Claude Code: ${redact(String(final.result || final.subtype)).slice(0, 400)}`);
        e.usage = usage; e.usd = final.total_cost_usd ?? null;
        e.provider = /api error|authentication|credit|overloaded|rate limit|usage limit|hit your .*limit/i.test(String(final.result || '')) && !/budget/i.test(String(final.subtype));
        return reject(e);
      }
      resolve({ text: final.result || text, usage, usd: final.total_cost_usd ?? null });
    });
    child.stdin.write(ctx.prompt);
    child.stdin.end();
  });
}

// ---- Public entry ---------------------------------------------------------------
/**
 * Run one agent to completion.
 * spec: { office, agent, project, run, task, cwd, homeDir, mode, system, prompt, emit, approve, signal, runSpent }
 * Resolves { ok, text, provider, model, usage, usd, touched, denied, error }.
 * A provider failure moves on to the next connected provider; a task failure does not.
 */
export async function runAgent(spec) {
  const limits = providers.config().limits;
  const tried = [];
  let lastError = 'Nenhum provedor de IA conectado. Abra Provedores, configure e teste um.';
  for (;;) {
    const sel = providers.resolve(spec.office, tried);
    if (!sel) return { ok: false, error: lastError, touched: [], denied: [] };
    if (providers.spentToday() >= limits.dailyUsd) return { ok: false, error: `Limite diário de custo atingido (US$ ${limits.dailyUsd}).`, touched: [], denied: [] };
    if ((spec.runSpent || 0) >= limits.runUsd) return { ok: false, error: `Limite de custo por pedido atingido (US$ ${limits.runUsd}).`, touched: [], denied: [] };
    const ctx = { ...spec, touched: new Set(), denied: [], pending: new Map(), emit: (e) => spec.emit?.({ ...e, provider: sel.provider, model: sel.model }), approve: spec.approve || (async () => false) };
    const record = (usage, usd, ok) => {
      const cost = usd ?? providers.estimateCost(sel.model, usage || {});
      providers.recordUsage({ provider: sel.provider, model: sel.model, office: spec.office, agent: spec.agent, project: spec.project, run: spec.run, task: spec.task, input: (usage?.input || 0) + (usage?.cacheRead || 0) + (usage?.cacheWrite || 0), output: usage?.output || 0, usd: cost, ok });
      return cost;
    };
    try {
      const r = sel.kind === 'claude-code' ? await runClaudeCode(ctx, sel) : sel.kind === 'anthropic' ? await runAnthropic(ctx, sel) : await runOpenAI(ctx, sel);
      const usd = record(r.usage, r.usd, true);
      return { ok: true, text: redact(r.text || ''), provider: sel.provider, model: sel.model, usage: r.usage, usd, touched: [...ctx.touched], denied: ctx.denied, failover: tried.slice() };
    } catch (e) {
      const usd = e.usage ? record(e.usage, e.usd, false) : null;
      const providerFault = e.provider || e instanceof Anthropic.AuthenticationError || e instanceof Anthropic.PermissionDeniedError
        || e instanceof Anthropic.RateLimitError || e instanceof Anthropic.InternalServerError || e instanceof Anthropic.APIConnectionError
        || e?.name === 'TimeoutError' || e?.cause?.code === 'ECONNREFUSED' || e?.cause?.code === 'ENOTFOUND';
      lastError = redact(String(e.message || e));
      if (spec.signal?.aborted || !providerFault) return { ok: false, error: lastError, provider: sel.provider, model: sel.model, usd, touched: [...ctx.touched], denied: ctx.denied };
      spec.emit?.({ kind: 'failover', provider: sel.provider, error: lastError });
      tried.push(sel.provider);
    }
  }
}
