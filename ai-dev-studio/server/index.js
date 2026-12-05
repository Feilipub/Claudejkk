#!/usr/bin/env node
// AI Dev Studio server: HTTP API, live event stream and the static web app.
// Binds to 127.0.0.1 unless STUDIO_HOST says otherwise, because this process
// can run commands. Every API call except setup/login needs the owner's session.
import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import { fileURLToPath } from 'node:url';
import { HOME, redact, exec } from './util.js';
import { vault } from './vault.js';
import * as providers from './providers.js';
import * as P from './projects.js';
import * as g from './git.js';
import * as cto from './cto.js';
import { describeOffices } from './offices.js';
import { runCommand, classify, jail, isolationReport } from './sandbox.js';

const WEB = path.join(path.dirname(fileURLToPath(import.meta.url)), '..', 'web');
const PORT = Number(process.env.STUDIO_PORT || process.env.PORT || 4780);
// On a public host, the first visitor must not be able to claim the studio: creating the owner then needs this token.
const SETUP_TOKEN = process.env.STUDIO_SETUP_TOKEN || '';
const HOST = process.env.STUDIO_HOST || '127.0.0.1';
const SESSION_MS = 12 * 3600 * 1000;

const sessions = new Map();
let failures = 0; let lockedUntil = 0;

class HttpError extends Error { constructor(status, message) { super(message); this.status = status; } }
const bad = (m) => new HttpError(400, m);
/** Refs come from the browser and go to git as arguments: only plain ref characters, never a leading dash. */
const safeRef = (r) => { if (r == null || r === '') return null; if (!/^[A-Za-z0-9][A-Za-z0-9._\/-]{0,120}$/.test(r) || r.includes('..')) throw bad('Versão inválida.'); return r; };

function cookie(req, name) {
  const m = (req.headers.cookie || '').split(';').map((c) => c.trim().split('=')).find(([k]) => k === name);
  return m ? m[1] : null;
}
function authed(req) {
  const t = cookie(req, 'studio');
  const exp = t && sessions.get(t);
  if (!exp || exp < Date.now()) { if (t) sessions.delete(t); return false; }
  return true;
}
function openSession(res, req) {
  const t = crypto.randomBytes(32).toString('hex');
  sessions.set(t, Date.now() + SESSION_MS);
  res.setHeader('Set-Cookie', `studio=${t}; HttpOnly; SameSite=Strict; Path=/; Max-Age=${SESSION_MS / 1000}${req?.headers['x-forwarded-proto'] === 'https' ? '; Secure' : ''}`);
}

async function body(req, limit = 4_000_000) {
  const chunks = []; let size = 0;
  for await (const c of req) { size += c.length; if (size > limit) throw new HttpError(413, 'Corpo da requisição grande demais.'); chunks.push(c); }
  if (!chunks.length) return {};
  try { return JSON.parse(Buffer.concat(chunks).toString('utf8')); } catch { throw bad('JSON inválido.'); }
}

function send(res, status, data) {
  const text = JSON.stringify(data);
  res.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' });
  res.end(text);
}

// ---- Live stream (server-sent events) ---------------------------------------------
const streams = new Set();
function broadcast(type, data) {
  const msg = `event: ${type}\ndata: ${JSON.stringify(data)}\n\n`;
  for (const res of streams) { try { res.write(msg); } catch { streams.delete(res); } }
}
cto.bus.on('event', (ev) => broadcast('event', ev));
cto.bus.on('run', (r) => broadcast('run', r));
cto.bus.on('agents', () => broadcast('agents', cto.activeAgents()));
setInterval(() => broadcast('ping', {}), 25_000).unref();

// ---- Views ------------------------------------------------------------------------------
const runSummary = (r) => ({ id: r.id, project: r.project, kind: r.kind, kindLabel: cto.KINDS[r.kind], request: r.request.slice(0, 200), state: r.state, createdAt: r.createdAt, endedAt: r.endedAt || null,
  usd: r.usd, tasks: r.tasks.length, done: r.tasks.filter((t) => t.status === 'done').length, validation: r.validation, version: r.version || null, error: r.error || null,
  pending: r.approvals.filter((a) => a.status === 'pending').length });

function projectView(p) {
  const runs = cto.list(p.id);
  const m = P.memory(p.id);
  return { ...p, facts: m.facts, runs: runs.map(runSummary), active: runs.find((r) => !['COMPLETED', 'FAILED', 'CANCELLED', 'INTERRUPTED'].includes(r.state))?.id || null };
}

function hq() {
  const projects = P.list();
  const all = projects.flatMap((p) => cto.list(p.id).map((r) => ({ ...runSummary(r), projectName: p.name })));
  const prov = providers.describe();
  return {
    projects: projects.map((p) => ({ id: p.id, name: p.name, description: p.description, archived: p.archived, version: p.version, updatedAt: p.updatedAt, stack: P.memory(p.id).facts?.stack || [] })),
    active: all.filter((r) => !['COMPLETED', 'FAILED', 'CANCELLED', 'INTERRUPTED'].includes(r.state)),
    recent: all.sort((a, b) => b.createdAt.localeCompare(a.createdAt)).slice(0, 8),
    agents: cto.activeAgents(),
    approvals: cto.pendingApprovals(),
    usage: providers.usageSummary(),
    limits: prov.limits,
    system: { isolation: isolationReport(), providers: prov.providers.map((x) => ({ id: x.id, name: x.name, status: x.status })), vault: vault.unlocked() ? 'aberto' : 'bloqueado',
      host: HOST, exposed: HOST !== '127.0.0.1' && HOST !== 'localhost', node: process.version, home: HOME },
  };
}

// ---- Routes -------------------------------------------------------------------------------
async function api(req, res, url) {
  const m = req.method;
  const seg = url.pathname.split('/').filter(Boolean).slice(1); // after "api"
  const q = url.searchParams;

  if (seg[0] === 'state' && m === 'GET') return send(res, 200, { configured: vault.exists(), authed: authed(req), unlocked: vault.unlocked(), setupToken: !!SETUP_TOKEN && !vault.exists() });
  if (seg[0] === 'setup' && m === 'POST') {
    if (vault.exists()) throw new HttpError(409, 'O dono já foi configurado.');
    const b = await body(req);
    if (SETUP_TOKEN) {
      if (Date.now() < lockedUntil) throw new HttpError(429, 'Muitas tentativas. Aguarde 30 segundos.');
      const given = Buffer.from(String(b.token || '')); const want = Buffer.from(SETUP_TOKEN);
      if (given.length !== want.length || !crypto.timingSafeEqual(given, want)) { if (++failures >= 5) { failures = 0; lockedUntil = Date.now() + 30_000; } throw new HttpError(403, 'Código de instalação incorreto.'); }
    }
    vault.setup(b.passphrase);
    openSession(res, req);
    return send(res, 200, { ok: true });
  }
  if (seg[0] === 'login' && m === 'POST') {
    if (Date.now() < lockedUntil) throw new HttpError(429, 'Muitas tentativas. Aguarde 30 segundos.');
    if (!vault.unlock((await body(req)).passphrase)) {
      if (++failures >= 5) { failures = 0; lockedUntil = Date.now() + 30_000; }
      throw new HttpError(401, 'Senha incorreta.');
    }
    failures = 0;
    openSession(res, req);
    return send(res, 200, { ok: true });
  }
  if (!authed(req)) throw new HttpError(401, 'Entre com a senha do dono.');
  if (m !== 'GET' && m !== 'HEAD' && req.headers['sec-fetch-site'] && !['same-origin', 'none'].includes(req.headers['sec-fetch-site'])) throw new HttpError(403, 'Origem não permitida.');
  if (seg[0] === 'logout' && m === 'POST') { sessions.delete(cookie(req, 'studio')); return send(res, 200, { ok: true }); }

  if (seg[0] === 'stream' && m === 'GET') {
    res.writeHead(200, { 'Content-Type': 'text/event-stream', 'Cache-Control': 'no-store', Connection: 'keep-alive', 'X-Accel-Buffering': 'no' });
    res.write('retry: 3000\n\n');
    streams.add(res);
    req.on('close', () => streams.delete(res));
    return undefined;
  }
  if (seg[0] === 'hq' && m === 'GET') return send(res, 200, hq());
  if (seg[0] === 'offices' && m === 'GET') return send(res, 200, { offices: describeOffices(), assignments: providers.describe().offices, active: cto.activeAgents() });

  if (seg[0] === 'providers') {
    if (!seg[1] && m === 'GET') return send(res, 200, { ...providers.describe(), usage: providers.usageSummary() });
    if (!seg[1] && m === 'POST') { providers.update(await body(req)); return send(res, 200, providers.describe()); }
    if (seg[1] === 'custom' && m === 'POST') { providers.addCustom(await body(req)); return send(res, 200, providers.describe()); }
    if (seg[2] === 'key' && m === 'POST') { providers.setKey(seg[1], (await body(req)).key || ''); return send(res, 200, providers.describe()); }
    if (seg[2] === 'test' && m === 'POST') return send(res, 200, await providers.test(seg[1]));
  }

  if (seg[0] === 'projects') {
    if (!seg[1] && m === 'GET') return send(res, 200, { projects: P.list().map(projectView), importDir: P.IMPORT_DIR, kinds: cto.KINDS });
    if (!seg[1] && m === 'POST') { const b = await body(req); return send(res, 200, projectView(await P.create(b))); }
    if (seg[1] === 'import' && m === 'POST') return send(res, 200, projectView(await P.importProject(await body(req))));
    if (seg[1] === 'import-zip' && m === 'POST') {
      const tmp = path.join(HOME, `upload-${crypto.randomBytes(4).toString('hex')}.zip`);
      fs.mkdirSync(HOME, { recursive: true });
      let size = 0;
      const out = fs.createWriteStream(tmp, { mode: 0o600 });
      try {
        for await (const c of req) { size += c.length; if (size > 300_000_000) throw new HttpError(413, 'Zip maior que 300 MB.'); if (!out.write(c)) await new Promise((r) => out.once('drain', r)); }
        await new Promise((r) => out.end(r));
        return send(res, 200, projectView(await P.importProject({ name: q.get('name') || 'Projeto importado', description: q.get('description') || '', zipPath: tmp })));
      } finally { fs.rmSync(tmp, { force: true }); }
    }
    const pid = seg[1];
    const project = P.get(pid);
    const repo = P.repoOf(pid);
    const sub = seg[2];
    if (!sub && m === 'GET') return send(res, 200, projectView(project));
    if (!sub && m === 'PATCH') {
      const b = await body(req);
      if (typeof b.name === 'string' && b.name.trim()) project.name = b.name.trim().slice(0, 80);
      if (typeof b.description === 'string') project.description = b.description.slice(0, 2000);
      if (typeof b.archived === 'boolean') { if (b.archived && cto.activeRun(pid)) throw bad('Há um pedido em andamento neste projeto.'); project.archived = b.archived; }
      if (b.settings) {
        for (const k of ['testCommand', 'buildCommand', 'setupCommand']) if (typeof b.settings[k] === 'string') {
          if (b.settings[k] && classify(b.settings[k]).risk !== 'ok') throw bad(`O comando de ${k} não é permitido pela política: ${classify(b.settings[k]).reason}.`);
          project.settings[k] = b.settings[k].trim();
        }
        if (['always', 'large', 'never'].includes(b.settings.planApproval)) project.settings.planApproval = b.settings.planApproval;
        if (Number.isInteger(b.settings.maxParallel)) project.settings.maxParallel = Math.max(1, Math.min(6, b.settings.maxParallel));
      }
      return send(res, 200, projectView(P.save(project)));
    }
    if (sub === 'duplicate' && m === 'POST') return send(res, 200, projectView(await P.duplicate(pid, (await body(req)).name)));
    if (sub === 'memory' && m === 'GET') return send(res, 200, P.memory(pid));
    if (sub === 'memory' && m === 'PUT') { P.writeDoc(pid, seg[3], (await body(req)).text || ''); return send(res, 200, P.memory(pid)); }
    if (sub === 'scan' && m === 'POST') return send(res, 200, await P.scan(pid));

    if (sub === 'files' && m === 'GET') return send(res, 200, { files: await g.files(repo, safeRef(q.get('ref'))) });
    if (sub === 'file' && m === 'GET') {
      const ref = safeRef(q.get('ref')); const file = q.get('path') || '';
      if (ref) { const text = await g.show(repo, ref, file); if (text == null) throw new HttpError(404, 'Arquivo não existe nessa versão.'); return send(res, 200, { path: file, text: redact(text.slice(0, 600_000)) }); }
      const full = jail(repo, file);
      const st = fs.statSync(full);
      if (st.size > 1_500_000) throw bad('Arquivo grande demais para abrir no navegador.');
      const buf = fs.readFileSync(full);
      if (buf.subarray(0, 8000).includes(0)) return send(res, 200, { path: file, binary: true, bytes: st.size });
      return send(res, 200, { path: file, text: buf.toString('utf8') });
    }
    if (sub === 'file' && m === 'PUT') {
      const b = await body(req);
      const full = jail(repo, b.path);
      fs.mkdirSync(path.dirname(full), { recursive: true });
      fs.writeFileSync(full, String(b.content ?? ''));
      const sha = await g.commitAll(repo, `edit: ${b.path} (edição manual do dono)`);
      return send(res, 200, { ok: true, sha });
    }
    if (sub === 'versions' && m === 'GET') {
      return send(res, 200, { versions: await g.tags(repo, 'v*'), checkpoints: await g.tags(repo, 'checkpoint/*'), backups: await g.tags(repo, 'backup/*'), log: await g.log(repo, 'main', 60), head: await g.head(repo) });
    }
    if (sub === 'diff' && m === 'GET') {
      const from = safeRef(q.get('from')); const to = safeRef(q.get('to')) || 'main';
      if (!from || !(await g.head(repo, from)) || !(await g.head(repo, to))) throw bad('Versão desconhecida.');
      return send(res, 200, { files: await g.changed(repo, from, to), stat: await g.stat(repo, from, to), diff: redact(await g.diff(repo, from, to, q.get('path') || null)) });
    }
    if (sub === 'rollback' && m === 'POST') {
      const b = await body(req);
      if (cto.activeRun(pid)) throw bad('Há um pedido em andamento. Conclua ou cancele antes de reverter.');
      b.ref = safeRef(b.ref);
      if (!b.ref || !(await g.head(repo, b.ref))) throw bad('Versão desconhecida.');
      const backup = await g.rollback(repo, b.ref, new Date().toISOString().replace(/[-:.]/g, '').slice(0, 15));
      P.appendDoc(pid, 'history', `\n## Rollback — ${new Date().toISOString().slice(0, 10)}\nO dono reverteu o projeto para \`${b.ref}\`. O estado anterior ficou guardado em \`${backup}\`.\n`);
      await P.scan(pid);
      return send(res, 200, { ok: true, backup });
    }
    if (sub === 'terminal' && m === 'POST') {
      const b = await body(req);
      const c = classify(b.command);
      if (c.risk === 'high' && !b.confirm) return send(res, 200, { needsConfirm: true, reason: c.reason });
      const r = await runCommand(String(b.command || ''), { cwd: repo, homeDir: P.homeOf(pid), approved: !!b.confirm, timeout: 300_000 });
      return send(res, 200, { code: r.code, out: r.out.slice(-200_000), blocked: !!r.blocked, timedOut: !!r.timedOut });
    }
    if (sub === 'push' && m === 'POST') {
      const b = await body(req);
      if (!b.confirm) throw bad('Publicar no repositório remoto exige confirmação do dono.');
      const remote = (await g.git(repo, ['remote'], { allowFail: true })).out.trim().split('\n')[0];
      if (!remote) throw bad('Este projeto não tem repositório remoto conectado.');
      const token = vault.has(`git:${pid}`) ? vault.get(`git:${pid}`) : null;
      return send(res, 200, await g.push(repo, remote, 'main', token));
    }

    if (sub === 'runs') {
      const rid = seg[3];
      if (!rid && m === 'GET') return send(res, 200, { runs: cto.list(pid).map(runSummary) });
      if (!rid && m === 'POST') return send(res, 200, cto.start(pid, await body(req)));
      const run = cto.get(pid, rid);
      const act = seg[4];
      if (!act && m === 'GET') return send(res, 200, { ...run, kindLabel: cto.KINDS[run.kind], states: cto.STATES, projectName: project.name });
      if (act === 'events' && m === 'GET') return send(res, 200, cto.events(pid, rid, Number(q.get('after') || 0)));
      if (act === 'diff' && m === 'GET') {
        const branch = `studio/${rid}/main`;
        const to = (await g.head(repo, branch)) ? branch : run.version ? `v${run.version}` : null;
        if (!run.base || !to) return send(res, 200, { files: [], stat: '', diff: '' });
        return send(res, 200, { files: await g.changed(repo, run.base, to), stat: await g.stat(repo, run.base, to), diff: redact(await g.diff(repo, run.base, to, q.get('path') || null)) });
      }
      if (act === 'approvals' && m === 'POST') { const b = await body(req); return send(res, 200, runSummary(await cto.decide(pid, rid, seg[5], !!b.approve, b.note))); }
      if (act === 'cancel' && m === 'POST') return send(res, 200, runSummary(cto.cancel(pid, rid)));
      if (act === 'resume' && m === 'POST') return send(res, 200, runSummary(cto.resume(pid, rid)));
    }
  }
  throw new HttpError(404, 'Rota não encontrada.');
}

const MIME = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8', '.svg': 'image/svg+xml', '.png': 'image/png', '.json': 'application/json', '.webmanifest': 'application/manifest+json' };

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url, 'http://localhost');
  res.setHeader('X-Content-Type-Options', 'nosniff');
  res.setHeader('X-Frame-Options', 'DENY');
  res.setHeader('Referrer-Policy', 'no-referrer');
  try {
    if (url.pathname.startsWith('/api/')) return await api(req, res, url);
    const rel = url.pathname === '/' ? 'index.html' : url.pathname.slice(1);
    const file = path.resolve(WEB, rel);
    if (!file.startsWith(WEB + path.sep) || !fs.existsSync(file) || !fs.statSync(file).isFile()) { res.writeHead(404); return res.end('Not found'); }
    res.writeHead(200, { 'Content-Type': MIME[path.extname(file)] || 'application/octet-stream', 'Cache-Control': 'no-cache',
      'Content-Security-Policy': "default-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; connect-src 'self'; frame-ancestors 'none'" });
    return fs.createReadStream(file).pipe(res);
  } catch (e) {
    if (!e.status) console.error('[erro]', redact(String(e.stack || e)));
    if (!res.headersSent) send(res, e.status || 400, { error: redact(String(e.message || e)) });
    else res.end();
    return undefined;
  }
});

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  fs.mkdirSync(HOME, { recursive: true, mode: 0o700 });
  cto.recover();
  server.listen(PORT, HOST, async () => {
    const git = await exec('git', ['--version']);
    console.log(`AI Dev Studio em http://${HOST}:${PORT}`);
    console.log(`Dados: ${HOME}`);
    console.log(`Git: ${git.code === 0 ? git.out.trim() : 'NÃO ENCONTRADO — instale o git'}`);
    if (HOST !== '127.0.0.1' && HOST !== 'localhost') console.log('ATENÇÃO: o estúdio está exposto na rede. Use HTTPS (proxy reverso ou túnel) e uma senha forte.');
    if (!vault.exists()) console.log('Primeiro acesso: abra o endereço acima e crie a senha do dono.');
  });
}

export { server };
