// AI providers: configuration, honest connection status, model lists, usage limits.
//
// A provider is "connected" only after a real call to it succeeded. A saved key
// that was never verified shows as "chave salva, não verificada".
import path from 'node:path';
import fs from 'node:fs';
import Anthropic from '@anthropic-ai/sdk';
import { HOME, readJson, writeJson, exec, redact, now } from './util.js';
import { vault } from './vault.js';

const FILE = path.join(HOME, 'providers.json');
const USAGE = path.join(HOME, 'usage.jsonl');

// USD per million tokens. Anthropic list prices; anything not listed has an unknown
// cost until the owner types a price in, and the UI shows "custo desconhecido".
const PRICES = {
  'claude-fable-5-2': [8, 40], 'claude-fable-5-1': [10, 50], 'claude-fable-5': [10, 50],
  'claude-opus-5-5': [4, 20], 'claude-opus-5': [5, 25], 'claude-opus-4-8': [5, 25], 'claude-opus-4-7': [5, 25], 'claude-opus-4-6': [5, 25],
  'claude-sonnet-5-5': [2, 10], 'claude-sonnet-5': [2, 10], 'claude-sonnet-4-6': [3, 15],
  'claude-haiku-5-5': [0.1, 0.5], 'claude-haiku-4-5': [1, 5],
};

const DEFAULTS = {
  providers: {
    'claude-code': { kind: 'claude-code', name: 'Claude Code (CLI local)', defaultModel: 'claude-opus-5-5', status: 'unchecked' },
    anthropic: { kind: 'anthropic', name: 'Claude API (Anthropic)', defaultModel: 'claude-opus-5-5', status: 'unchecked' },
    openai: { kind: 'openai', name: 'OpenAI', baseUrl: 'https://api.openai.com/v1', defaultModel: '', status: 'unchecked' },
  },
  order: ['claude-code', 'anthropic', 'openai'],
  offices: {},          // officeId -> { provider, model }
  limits: { dailyUsd: 20, runUsd: 5, turnTimeoutSec: 900 },
  prices: {},           // model -> [in, out] set by the owner
};

export function config() {
  const c = readJson(FILE, null) || structuredClone(DEFAULTS);
  for (const [k, v] of Object.entries(DEFAULTS.providers)) if (!c.providers[k]) c.providers[k] = structuredClone(v);
  c.limits = { ...DEFAULTS.limits, ...(c.limits || {}) };
  c.offices ||= {}; c.prices ||= {}; c.order ||= Object.keys(c.providers);
  return c;
}
export function save(c) { writeJson(FILE, c); }

const keyName = (pid) => `provider:${pid}`;

/** What the UI shows. `status` is one of: connected, saved, not_configured, error, locked. */
export function describe() {
  const c = config();
  const list = Object.entries(c.providers).map(([pid, p]) => {
    const needsKey = p.kind !== 'claude-code';
    const hasKey = needsKey ? vault.has(keyName(pid)) : null;
    let status = p.status === 'connected' ? 'connected' : p.status === 'error' ? 'error' : 'not_configured';
    if (needsKey && !hasKey) status = 'not_configured';
    else if (needsKey && hasKey && p.status !== 'connected' && p.status !== 'error') status = 'saved';
    if (needsKey && hasKey && !vault.unlocked()) status = 'locked';
    return {
      id: pid, kind: p.kind, name: p.name, baseUrl: p.baseUrl || null, defaultModel: p.defaultModel || '',
      status, error: p.error || null, checkedAt: p.checkedAt || null, models: p.models || [],
      key: needsKey ? vault.describe(keyName(pid)) : null, detail: p.detail || null,
    };
  });
  return { providers: list, order: c.order, offices: c.offices, limits: c.limits, prices: { ...Object.fromEntries(Object.entries(PRICES)), ...c.prices } };
}

export function setKey(pid, value) {
  const c = config();
  if (!c.providers[pid]) throw new Error('Provedor desconhecido.');
  if (value) vault.set(keyName(pid), value.trim()); else vault.delete(keyName(pid));
  c.providers[pid].status = 'unchecked'; delete c.providers[pid].error;
  save(c);
}

export function addCustom({ name, baseUrl }) {
  if (!name || !/^https?:\/\//.test(baseUrl || '')) throw new Error('Informe um nome e uma URL base (http/https) compatível com a API da OpenAI.');
  const c = config();
  const pid = `custom-${name.toLowerCase().replace(/[^a-z0-9]+/g, '-').slice(0, 24)}`;
  c.providers[pid] = { kind: 'openai', name, baseUrl: baseUrl.replace(/\/+$/, ''), defaultModel: '', status: 'unchecked' };
  if (!c.order.includes(pid)) c.order.push(pid);
  save(c);
  return pid;
}

export function update(patch) {
  const c = config();
  if (patch.order) c.order = patch.order.filter((x) => c.providers[x]);
  if (patch.limits) c.limits = { ...c.limits, ...patch.limits };
  if (patch.offices) c.offices = { ...c.offices, ...patch.offices };
  if (patch.prices) c.prices = { ...c.prices, ...patch.prices };
  if (patch.provider && c.providers[patch.provider.id]) {
    const p = c.providers[patch.provider.id];
    if (patch.provider.defaultModel != null) p.defaultModel = patch.provider.defaultModel;
    if (patch.provider.baseUrl) { p.baseUrl = patch.provider.baseUrl.replace(/\/+$/, ''); p.status = 'unchecked'; }
    if (patch.provider.remove && patch.provider.id.startsWith('custom-')) { delete c.providers[patch.provider.id]; vault.delete(keyName(patch.provider.id)); c.order = c.order.filter((x) => x !== patch.provider.id); }
  }
  save(c);
}

export function anthropicClient(pid = 'anthropic') {
  const apiKey = vault.get(keyName(pid));
  if (!apiKey) throw new Error('Claude API sem chave configurada.');
  return new Anthropic({ apiKey, maxRetries: 2 });
}

export function openaiAuth(pid) {
  const c = config();
  const p = c.providers[pid];
  const apiKey = vault.get(keyName(pid));
  if (!apiKey) throw new Error(`${p?.name || pid} sem chave configurada.`);
  return { baseUrl: p.baseUrl, apiKey };
}

/** Make one real call to the provider and record the outcome. */
export async function test(pid) {
  const c = config();
  const p = c.providers[pid];
  if (!p) throw new Error('Provedor desconhecido.');
  let result;
  try {
    if (p.kind === 'claude-code') {
      const v = await exec('claude', ['--version'], { timeout: 20_000 });
      if (v.code !== 0) throw new Error('O comando `claude` não foi encontrado. Instale o Claude Code e faça login (`claude` → /login).');
      const r = await exec('claude', ['-p', 'Reply with exactly: OK', '--output-format', 'json', '--model', 'claude-haiku-5-5', '--tools', '', '--no-session-persistence'], { timeout: 120_000, cwd: HOME });
      let parsed = null; try { parsed = JSON.parse(r.out.trim().split('\n').pop()); } catch { /* not json */ }
      if (r.code !== 0 || !parsed || parsed.is_error) throw new Error(`O Claude Code respondeu com erro: ${redact(parsed?.result || r.out).trim().slice(-300)}`);
      result = { detail: v.out.trim(), models: Object.keys(PRICES) };
    } else if (p.kind === 'anthropic') {
      const client = anthropicClient(pid);
      const models = [];
      for await (const m of client.models.list()) { models.push(m.id); if (models.length >= 60) break; }
      result = { detail: `${models.length} modelos disponíveis`, models };
    } else {
      const { baseUrl, apiKey } = openaiAuth(pid);
      const r = await fetch(`${baseUrl}/models`, { headers: { Authorization: `Bearer ${apiKey}` }, signal: AbortSignal.timeout(30_000) });
      if (!r.ok) throw new Error(`HTTP ${r.status} em ${baseUrl}/models`);
      const body = await r.json();
      const models = (body.data || []).map((m) => m.id).filter(Boolean).sort();
      result = { detail: `${models.length} modelos disponíveis`, models };
    }
    Object.assign(p, { status: 'connected', checkedAt: now(), error: null, detail: result.detail, models: result.models });
    if (!p.defaultModel && result.models.length) p.defaultModel = result.models[0];
  } catch (e) {
    const msg = e instanceof Anthropic.AuthenticationError ? 'Chave recusada pela Anthropic (401).'
      : e instanceof Anthropic.PermissionDeniedError ? 'Chave sem permissão (403).'
        : e instanceof Anthropic.RateLimitError ? 'Limite de requisições atingido (429).'
          : e instanceof Anthropic.APIConnectionError ? 'Sem conexão com a API da Anthropic.'
            : redact(String(e.message || e));
    Object.assign(p, { status: 'error', checkedAt: now(), error: msg });
  }
  save(c);
  return describe().providers.find((x) => x.id === pid);
}

/**
 * Pick the provider and model for an office: the office's own choice first,
 * then the fallback order. Only connected providers are eligible.
 */
export function resolve(officeId, exclude = []) {
  const c = config();
  const ok = (pid) => c.providers[pid]?.status === 'connected' && !exclude.includes(pid)
    && (c.providers[pid].kind === 'claude-code' || (vault.unlocked() && vault.has(keyName(pid))));
  const pick = c.offices[officeId];
  if (pick?.provider && ok(pick.provider)) return { provider: pick.provider, kind: c.providers[pick.provider].kind, model: pick.model || c.providers[pick.provider].defaultModel };
  for (const pid of c.order) if (ok(pid) && c.providers[pid].defaultModel) return { provider: pid, kind: c.providers[pid].kind, model: c.providers[pid].defaultModel };
  return null;
}

// ---- Usage and cost ---------------------------------------------------------
export function priceOf(model) {
  const c = config();
  return c.prices[model] || PRICES[model] || null;
}

/** Cost in USD from token counts, or null when the model has no known price. */
export function estimateCost(model, u) {
  const p = priceOf(model);
  if (!p) return null;
  const input = (u.input || 0) + (u.cacheWrite || 0) * 1.25 + (u.cacheRead || 0) * 0.1;
  return (input * p[0] + (u.output || 0) * p[1]) / 1e6;
}

export function recordUsage(entry) {
  fs.mkdirSync(HOME, { recursive: true });
  fs.appendFileSync(USAGE, `${JSON.stringify({ at: now(), ...entry })}\n`, { mode: 0o600 });
}

export function usageSummary() {
  let lines = [];
  try { lines = fs.readFileSync(USAGE, 'utf8').split('\n').filter(Boolean).map((l) => JSON.parse(l)); } catch { /* none yet */ }
  const today = new Date().toISOString().slice(0, 10);
  const sum = (arr) => ({
    calls: arr.length,
    usd: arr.reduce((a, e) => a + (e.usd || 0), 0),
    unknownCostCalls: arr.filter((e) => e.usd == null).length,
    input: arr.reduce((a, e) => a + (e.input || 0), 0),
    output: arr.reduce((a, e) => a + (e.output || 0), 0),
  });
  const by = (key) => {
    const g = {};
    for (const e of lines) (g[e[key] || '—'] ||= []).push(e);
    return Object.fromEntries(Object.entries(g).map(([k, v]) => [k, sum(v)]));
  };
  return { today: sum(lines.filter((e) => e.at.startsWith(today))), total: sum(lines), byProvider: by('provider'), byOffice: by('office'), byProject: by('project') };
}

export function spentToday() { return usageSummary().today.usd; }
export function spentOnRun(runId) {
  let usd = 0;
  try { for (const l of fs.readFileSync(USAGE, 'utf8').split('\n')) if (l && l.includes(runId)) { const e = JSON.parse(l); if (e.run === runId) usd += e.usd || 0; } } catch { /* none */ }
  return usd;
}
