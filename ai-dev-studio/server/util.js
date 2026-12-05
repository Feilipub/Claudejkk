// Shared helpers: ids, atomic JSON files, process execution and secret redaction.
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import { spawn } from 'node:child_process';

export const HOME = path.resolve(process.env.STUDIO_HOME || path.join(process.env.HOME || '.', '.ai-dev-studio'));

export const id = (prefix = '') => prefix + crypto.randomBytes(5).toString('hex');
export const now = () => new Date().toISOString();

export function readJson(file, fallback = null) {
  try { return JSON.parse(fs.readFileSync(file, 'utf8')); } catch { return fallback; }
}

/** Write through a temp file and rename, so a crash never leaves half a file. */
export function writeJson(file, value, mode = 0o600) {
  fs.mkdirSync(path.dirname(file), { recursive: true });
  const tmp = `${file}.${process.pid}.${crypto.randomBytes(3).toString('hex')}.tmp`;
  fs.writeFileSync(tmp, JSON.stringify(value, null, 2), { mode });
  fs.renameSync(tmp, file);
}

// ---- Secret redaction -------------------------------------------------------
// Every secret the vault decrypts is registered here; every log line, event and
// command output goes through redact() before it is stored or sent to a browser.
const secrets = new Set();
const PATTERNS = [
  /sk-ant-[A-Za-z0-9_-]{16,}/g,
  /sk-[A-Za-z0-9_-]{20,}/g,
  /gh[pousr]_[A-Za-z0-9]{20,}/g,
  /github_pat_[A-Za-z0-9_]{20,}/g,
  /AKIA[0-9A-Z]{16}/g,
  /AIza[0-9A-Za-z_-]{30,}/g,
  /(Bearer|Basic)\s+[A-Za-z0-9._~+/=-]{20,}/g,
  /-----BEGIN [A-Z ]*PRIVATE KEY-----[\s\S]*?-----END [A-Z ]*PRIVATE KEY-----/g,
];

export function registerSecret(value) {
  if (typeof value === 'string' && value.length >= 6) secrets.add(value);
}

export function redact(text) {
  if (typeof text !== 'string' || !text) return text;
  let out = text;
  for (const s of secrets) if (out.includes(s)) out = out.split(s).join('«segredo»');
  for (const p of PATTERNS) out = out.replace(p, '«segredo»');
  return out;
}

export function redactDeep(value) {
  if (typeof value === 'string') return redact(value);
  if (Array.isArray(value)) return value.map(redactDeep);
  if (value && typeof value === 'object') {
    const o = {};
    for (const [k, v] of Object.entries(value)) o[k] = redactDeep(v);
    return o;
  }
  return value;
}

// ---- Process execution ------------------------------------------------------
/**
 * Run a program without a shell. Resolves with { code, out, timedOut }; never rejects.
 * Output is capped so a runaway build cannot exhaust memory.
 */
export function exec(cmd, args = [], opts = {}) {
  const { cwd, env, timeout = 120_000, input, onData, maxBytes = 2_000_000, signal } = opts;
  return new Promise((resolve) => {
    let out = '';
    let timedOut = false;
    let child;
    try {
      child = spawn(cmd, args, { cwd, env: env || process.env, stdio: ['pipe', 'pipe', 'pipe'], detached: true });
    } catch (e) {
      return resolve({ code: 127, out: String(e.message), timedOut: false });
    }
    const kill = () => { try { process.kill(-child.pid, 'SIGKILL'); } catch { try { child.kill('SIGKILL'); } catch { /* gone */ } } };
    const timer = timeout > 0 ? setTimeout(() => { timedOut = true; kill(); }, timeout) : null;
    if (signal) {
      if (signal.aborted) kill();
      else signal.addEventListener('abort', kill, { once: true });
    }
    const take = (chunk) => {
      const s = chunk.toString('utf8');
      if (out.length < maxBytes) out += s.slice(0, maxBytes - out.length);
      if (onData) { try { onData(s); } catch { /* listener errors never break the run */ } }
    };
    child.stdout.on('data', take);
    child.stderr.on('data', take);
    child.on('error', (e) => { if (timer) clearTimeout(timer); resolve({ code: 127, out: out + String(e.message), timedOut }); });
    child.on('close', (code) => { if (timer) clearTimeout(timer); resolve({ code: code ?? (timedOut ? 124 : 1), out, timedOut }); });
    if (input != null) child.stdin.write(input);
    child.stdin.end();
  });
}

export function tail(text, chars = 6000) {
  if (!text) return '';
  return text.length <= chars ? text : `…(${text.length - chars} caracteres omitidos)…\n${text.slice(-chars)}`;
}

/** Pull the first JSON object out of a model reply (fenced or bare). Returns null when there is none. */
export function extractJson(text) {
  if (!text) return null;
  const fenced = [...text.matchAll(/```(?:json)?\s*([\s\S]*?)```/g)].map((m) => m[1]);
  const candidates = [...fenced.reverse(), text];
  for (const c of candidates) {
    const start = c.indexOf('{');
    if (start < 0) continue;
    for (let end = c.lastIndexOf('}'); end > start; end = c.lastIndexOf('}', end - 1)) {
      try { return JSON.parse(c.slice(start, end + 1)); } catch { /* try a shorter slice */ }
    }
  }
  return null;
}

export class Mutex {
  #tail = Promise.resolve();
  run(fn) {
    const next = this.#tail.then(fn, fn);
    this.#tail = next.catch(() => {});
    return next;
  }
}
