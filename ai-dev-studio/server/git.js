// Git operations the studio relies on: one repository per project, one worktree
// and branch per agent task, tags as checkpoints, and non-destructive rollback.
import fs from 'node:fs';
import path from 'node:path';
import { exec, redact } from './util.js';

const IDENT = ['-c', 'user.name=AI Dev Studio', '-c', 'user.email=studio@localhost', '-c', 'commit.gpgsign=false', '-c', 'tag.gpgsign=false', '-c', 'core.hooksPath=/dev/null'];

export async function git(cwd, args, opts = {}) {
  const r = await exec('git', [...IDENT, ...(opts.config || []), ...args], { cwd, timeout: opts.timeout ?? 120_000, env: { ...process.env, GIT_TERMINAL_PROMPT: '0', ...(opts.env || {}) } });
  if (r.code !== 0 && !opts.allowFail) throw new Error(`git ${args.slice(0, 2).join(' ')}: ${redact(r.out).trim().slice(-600)}`);
  return { code: r.code, out: r.out };
}

export async function init(repo) {
  fs.mkdirSync(repo, { recursive: true });
  await git(repo, ['init', '-q', '-b', 'main']);
}

export async function head(repo, ref = 'HEAD') {
  const r = await git(repo, ['rev-parse', '--verify', '-q', ref], { allowFail: true });
  return r.code === 0 ? r.out.trim() : null;
}

export async function currentBranch(repo) {
  return (await git(repo, ['rev-parse', '--abbrev-ref', 'HEAD'], { allowFail: true })).out.trim();
}

/** Stage everything and commit. Returns the new sha, or null when there was nothing to commit. */
export async function commitAll(repo, message, { allowEmpty = false } = {}) {
  await git(repo, ['add', '-A']);
  const st = await git(repo, ['status', '--porcelain']);
  if (!st.out.trim() && !allowEmpty) return null;
  await git(repo, ['commit', '-q', '--no-verify', ...(allowEmpty ? ['--allow-empty'] : []), '-m', message]);
  return head(repo);
}

export async function addWorktree(repo, dir, branch, from) {
  fs.mkdirSync(path.dirname(dir), { recursive: true });
  await git(repo, ['worktree', 'add', '-q', '-B', branch, dir, from]);
}

export async function removeWorktree(repo, dir) {
  await git(repo, ['worktree', 'remove', '--force', dir], { allowFail: true });
  fs.rmSync(dir, { recursive: true, force: true });
  await git(repo, ['worktree', 'prune'], { allowFail: true });
}

/** Files changed between two refs: [{ status, path }]. */
export async function changed(repo, from, to = '') {
  const r = await git(repo, ['diff', '--name-status', '--no-renames', from, ...(to ? [to] : [])], { allowFail: true });
  return r.out.trim().split('\n').filter(Boolean).map((l) => { const [status, ...p] = l.split('\t'); return { status, path: p.join('\t') }; });
}

export async function diff(repo, from, to = '', file = null, maxChars = 400_000) {
  const r = await git(repo, ['diff', '--no-color', '--no-renames', from, ...(to ? [to] : []), ...(file ? ['--', file] : [])], { allowFail: true });
  return r.out.length > maxChars ? `${r.out.slice(0, maxChars)}\n…(diff cortado em ${maxChars} caracteres)` : r.out;
}

export async function stat(repo, from, to = '') {
  const r = await git(repo, ['diff', '--shortstat', from, ...(to ? [to] : [])], { allowFail: true });
  return r.out.trim();
}

/** Merge `branch` into the branch checked out in `dir`. On conflict the merge is aborted and { ok:false, conflicts } is returned. */
export async function merge(dir, branch, message) {
  const r = await git(dir, ['merge', '--no-ff', '--no-verify', '-m', message, branch], { allowFail: true });
  if (r.code === 0) return { ok: true };
  const c = await git(dir, ['diff', '--name-only', '--diff-filter=U'], { allowFail: true });
  await git(dir, ['merge', '--abort'], { allowFail: true });
  return { ok: false, conflicts: c.out.trim().split('\n').filter(Boolean), detail: r.out.trim().slice(-800) };
}

export async function tag(repo, name, ref = 'HEAD', message = '') {
  await git(repo, ['tag', '-f', '-a', name, ref, '-m', message || name]);
}

export async function tags(repo, pattern) {
  const r = await git(repo, ['for-each-ref', '--sort=-creatordate', '--format=%(refname:short)\t%(objectname:short)\t%(creatordate:iso-strict)\t%(contents:subject)', `refs/tags/${pattern}`], { allowFail: true });
  return r.out.trim().split('\n').filter(Boolean).map((l) => { const [name, sha, date, subject] = l.split('\t'); return { name, sha, date, subject }; });
}

export async function log(repo, ref = 'HEAD', n = 60) {
  const r = await git(repo, ['log', `-${n}`, '--format=%h\t%cI\t%an\t%s', ref], { allowFail: true });
  return r.out.trim().split('\n').filter(Boolean).map((l) => { const [sha, date, author, ...s] = l.split('\t'); return { sha, date, author, subject: s.join('\t') }; });
}

export async function files(repo, ref = null) {
  const r = ref
    ? await git(repo, ['ls-tree', '-r', '--name-only', ref], { allowFail: true })
    : await git(repo, ['ls-files', '--cached', '--others', '--exclude-standard'], { allowFail: true });
  return r.out.split('\n').filter(Boolean);
}

export async function show(repo, ref, file) {
  const r = await git(repo, ['show', `${ref}:${file}`], { allowFail: true });
  return r.code === 0 ? r.out : null;
}

/**
 * Roll the main branch back to `ref` without losing anything: the current tip is
 * tagged as a backup first, then the tree is reset. The backup tag is returned.
 */
export async function rollback(repo, ref, label) {
  const backup = `backup/${label}`;
  await commitAll(repo, 'chore(studio): salvar alterações não commitadas antes do rollback');
  await tag(repo, backup, 'HEAD', `Estado antes do rollback para ${ref}`);
  await git(repo, ['reset', '-q', '--hard', ref]);
  return backup;
}

/** Clone with an optional token sent as an HTTP header, so it never lands in the URL, the config or a log. */
export async function clone(url, dir, token = null) {
  fs.mkdirSync(path.dirname(dir), { recursive: true });
  const config = token ? ['-c', `http.extraheader=Authorization: Basic ${Buffer.from(`x-access-token:${token}`).toString('base64')}`] : [];
  const r = await exec('git', [...config, 'clone', '-q', '--', url, dir], { timeout: 600_000, env: { ...process.env, GIT_TERMINAL_PROMPT: '0' } });
  if (r.code !== 0) throw new Error(`Falha ao clonar: ${redact(r.out).trim().slice(-500)}`);
}

export async function push(repo, remote, branch, token = null) {
  const config = token ? ['-c', `http.extraheader=Authorization: Basic ${Buffer.from(`x-access-token:${token}`).toString('base64')}`] : [];
  const r = await git(repo, ['push', remote, `${branch}:${branch}`, '--follow-tags'], { config, allowFail: true, timeout: 300_000 });
  return { ok: r.code === 0, out: redact(r.out).trim().slice(-800) };
}
