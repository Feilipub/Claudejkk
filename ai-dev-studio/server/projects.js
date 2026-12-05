// Projects: one directory, one git repository, one memory and one history each.
// Nothing is shared between projects; every path below hangs off the project's own folder.
import fs from 'node:fs';
import path from 'node:path';
import { HOME, id, now, readJson, writeJson, exec, redact } from './util.js';
import * as g from './git.js';
import { vault } from './vault.js';

const ROOT = path.join(HOME, 'projects');
export const IMPORT_DIR = path.join(HOME, 'import');

export const dirOf = (pid) => {
  if (!/^p[a-f0-9]{10}$/.test(pid)) throw new Error('Projeto inválido.');
  return path.join(ROOT, pid);
};
export const repoOf = (pid) => path.join(dirOf(pid), 'repo');
export const homeOf = (pid) => path.join(dirOf(pid), 'home');
export const memoryOf = (pid) => path.join(dirOf(pid), 'memory');
export const runsOf = (pid) => path.join(dirOf(pid), 'runs');
export const worktreesOf = (pid) => path.join(dirOf(pid), 'worktrees');

export function get(pid) {
  const p = readJson(path.join(dirOf(pid), 'project.json'));
  if (!p) throw new Error('Projeto não encontrado.');
  return p;
}
export function save(p) { p.updatedAt = now(); writeJson(path.join(dirOf(p.id), 'project.json'), p); return p; }

export function list() {
  if (!fs.existsSync(ROOT)) return [];
  return fs.readdirSync(ROOT).map((d) => readJson(path.join(ROOT, d, 'project.json'))).filter(Boolean)
    .sort((a, b) => (b.updatedAt || '').localeCompare(a.updatedAt || ''));
}

function scaffold(name, description, extra = {}) {
  const p = { id: id('p'), name: String(name || '').trim().slice(0, 80) || 'Projeto sem nome', description: String(description || '').slice(0, 2000),
    createdAt: now(), archived: false, version: 0, origin: 'novo',
    settings: { testCommand: '', buildCommand: '', setupCommand: '', planApproval: 'large', maxParallel: 3 }, ...extra };
  for (const d of [repoOf(p.id), homeOf(p.id), memoryOf(p.id), runsOf(p.id)]) fs.mkdirSync(d, { recursive: true });
  return p;
}

export async function create({ name, description }) {
  const p = scaffold(name, description);
  const repo = repoOf(p.id);
  await g.init(repo);
  fs.writeFileSync(path.join(repo, 'README.md'), `# ${p.name}\n\n${p.description || ''}\n`);
  await g.commitAll(repo, 'chore: projeto criado no AI Dev Studio');
  await g.tag(repo, 'v0', 'HEAD', 'Projeto criado');
  save(p);
  await scan(p.id);
  return p;
}

/** Import from a git URL, an uploaded zip, or a folder placed in the studio's import directory. */
export async function importProject({ name, description, gitUrl, token, folder, zipPath }) {
  const p = scaffold(name, description, { origin: gitUrl ? 'git' : zipPath ? 'zip' : 'pasta' });
  const repo = repoOf(p.id);
  try {
    if (gitUrl) {
      if (!/^(https?:\/\/|git@|ssh:\/\/|file:\/\/)/.test(gitUrl)) throw new Error('URL de repositório inválida.');
      fs.rmSync(repo, { recursive: true, force: true });
      await g.clone(gitUrl, repo, token || null);
      p.remote = { url: redact(gitUrl), branch: await g.currentBranch(repo) };
      if (token) vault.set(`git:${p.id}`, token);
      // The studio works on `main`; keep the upstream branch name for pushes.
      if (p.remote.branch !== 'main') await g.git(repo, ['checkout', '-q', '-B', 'main']);
    } else {
      let src;
      if (zipPath) {
        const tmp = path.join(dirOf(p.id), 'unzip');
        fs.mkdirSync(tmp, { recursive: true });
        const r = await exec('unzip', ['-q', '-o', zipPath, '-d', tmp], { timeout: 300_000 });
        if (r.code > 1) throw new Error(`Não foi possível abrir o zip: ${r.out.trim().slice(-200)}`);
        const top = fs.readdirSync(tmp).filter((n) => n !== '__MACOSX');
        src = top.length === 1 && fs.statSync(path.join(tmp, top[0])).isDirectory() ? path.join(tmp, top[0]) : tmp;
      } else {
        fs.mkdirSync(IMPORT_DIR, { recursive: true });
        src = path.resolve(IMPORT_DIR, String(folder || ''));
        if (!src.startsWith(IMPORT_DIR + path.sep) || !fs.existsSync(src)) throw new Error(`A pasta precisa estar dentro de ${IMPORT_DIR}.`);
      }
      fs.rmSync(repo, { recursive: true, force: true });
      fs.cpSync(src, repo, { recursive: true, verbatimSymlinks: true });
      if (zipPath) fs.rmSync(path.join(dirOf(p.id), 'unzip'), { recursive: true, force: true });
      dropOutsideLinks(repo);
      if (!fs.existsSync(path.join(repo, '.git'))) await g.init(repo);
      else await g.git(repo, ['checkout', '-q', '-B', 'main']);
    }
    await g.commitAll(repo, 'chore: projeto importado para o AI Dev Studio');
    if (!(await g.head(repo))) await g.commitAll(repo, 'chore: projeto importado para o AI Dev Studio', { allowEmpty: true });
    await g.tag(repo, 'v0', 'HEAD', 'Estado importado');
    save(p);
    await scan(p.id);
    return p;
  } catch (e) {
    fs.rmSync(dirOf(p.id), { recursive: true, force: true });
    throw e;
  }
}

/** An imported tree may carry symlinks that point outside it; those are removed so nothing can read through them. */
function dropOutsideLinks(root) {
  const base = fs.realpathSync(root);
  const walk = (dir) => {
    for (const d of fs.readdirSync(dir, { withFileTypes: true })) {
      const full = path.join(dir, d.name);
      if (d.isSymbolicLink()) {
        let real = null; try { real = fs.realpathSync(full); } catch { /* dangling */ }
        if (!real || (real !== base && !real.startsWith(base + path.sep))) fs.rmSync(full, { force: true });
      } else if (d.isDirectory() && d.name !== '.git') walk(full);
    }
  };
  walk(base);
}

export async function duplicate(pid, name) {
  const src = get(pid);
  const p = scaffold(name || `${src.name} (cópia)`, src.description, { origin: `cópia de ${src.name}`, settings: { ...src.settings } });
  fs.rmSync(repoOf(p.id), { recursive: true, force: true });
  await g.clone(repoOf(pid), repoOf(p.id));
  await g.git(repoOf(p.id), ['remote', 'remove', 'origin'], { allowFail: true });
  fs.cpSync(memoryOf(pid), memoryOf(p.id), { recursive: true });
  await g.tag(repoOf(p.id), 'v0', 'HEAD', `Cópia de ${src.name}`);
  save(p);
  return p;
}

// ---- Code intelligence: the project's own memory ------------------------------
const SKIP = /(^|\/)(node_modules|\.git|build|dist|out|target|\.gradle|\.idea|\.venv|venv|__pycache__|\.next|vendor|Pods)(\/|$)/;
const LANG = { js: 'JavaScript', mjs: 'JavaScript', cjs: 'JavaScript', jsx: 'JavaScript', ts: 'TypeScript', tsx: 'TypeScript', kt: 'Kotlin', kts: 'Kotlin', java: 'Java', py: 'Python', go: 'Go', rs: 'Rust', swift: 'Swift', dart: 'Dart', cs: 'C#', cpp: 'C++', cc: 'C++', c: 'C', h: 'C/C++', rb: 'Ruby', php: 'PHP', html: 'HTML', css: 'CSS', scss: 'CSS', vue: 'Vue', svelte: 'Svelte', gd: 'GDScript', sql: 'SQL', sh: 'Shell' };

/** Commands the studio can really run for this tree, read from its own manifests. */
export function detectCommands(root) {
  const has = (f) => fs.existsSync(path.join(root, f));
  const out = { setup: '', test: '', build: '', stack: [] };
  if (has('package.json')) {
    const pkg = readJson(path.join(root, 'package.json'), {}) || {};
    out.stack.push('Node.js');
    const deps = { ...(pkg.dependencies || {}), ...(pkg.devDependencies || {}) };
    for (const [k, label] of [['react', 'React'], ['next', 'Next.js'], ['vue', 'Vue'], ['svelte', 'Svelte'], ['express', 'Express'], ['fastify', 'Fastify'], ['electron', 'Electron'], ['react-native', 'React Native'], ['typescript', 'TypeScript']]) if (deps[k]) out.stack.push(label);
    if (Object.keys(deps).length) out.setup = has('pnpm-lock.yaml') ? 'pnpm install' : has('yarn.lock') ? 'yarn install' : 'npm install --no-audit --no-fund';
    if (pkg.scripts?.test && !/no test specified/.test(pkg.scripts.test)) out.test = 'npm test';
    if (pkg.scripts?.build) out.build = 'npm run build';
  }
  const gradle = has('gradlew') ? './gradlew' : (has('build.gradle') || has('build.gradle.kts') || has('settings.gradle') || has('settings.gradle.kts')) ? 'gradle' : '';
  if (gradle) {
    const android = fs.existsSync(path.join(root, 'app', 'src', 'main', 'AndroidManifest.xml')) || has('AndroidManifest.xml');
    out.stack.push(android ? 'Android (Gradle)' : 'Gradle');
    out.test ||= `${gradle} test --console=plain -q`;
    out.build ||= android ? `${gradle} assembleDebug --console=plain -q` : `${gradle} build -x test --console=plain -q`;
  }
  if (has('pom.xml')) { out.stack.push('Maven'); out.test ||= 'mvn -q test'; out.build ||= 'mvn -q -DskipTests package'; }
  if (has('pyproject.toml') || has('requirements.txt') || has('setup.py') || has('pytest.ini')) {
    out.stack.push('Python');
    if (has('pytest.ini') || has('tests') || has('test')) out.test ||= 'python3 -m pytest -q';
  }
  if (has('go.mod')) { out.stack.push('Go'); out.test ||= 'go test ./...'; out.build ||= 'go build ./...'; }
  if (has('Cargo.toml')) { out.stack.push('Rust'); out.test ||= 'cargo test'; out.build ||= 'cargo build'; }
  if (has('pubspec.yaml')) { out.stack.push('Flutter/Dart'); out.test ||= 'flutter test'; }
  if (has('project.godot')) out.stack.push('Godot');
  if (has('Dockerfile')) out.stack.push('Docker');
  return out;
}

/** Deterministic scan of the repository: languages, folders, dependencies, commands. Stored as memory/facts.json. */
export async function scan(pid) {
  const repo = repoOf(pid);
  const all = (await g.files(repo)).filter((f) => !SKIP.test(f));
  const langs = {}; const folders = {}; let lines = 0;
  for (const f of all) {
    const ext = path.extname(f).slice(1).toLowerCase();
    const lang = LANG[ext];
    const top = f.includes('/') ? f.split('/')[0] : '(raiz)';
    folders[top] = (folders[top] || 0) + 1;
    if (!lang) continue;
    try {
      const st = fs.statSync(path.join(repo, f));
      if (st.size < 1_000_000) { const n = fs.readFileSync(path.join(repo, f), 'utf8').split('\n').length; lines += n; langs[lang] = (langs[lang] || 0) + n; }
    } catch { /* unreadable file */ }
  }
  const deps = [];
  const pkg = readJson(path.join(repo, 'package.json'));
  if (pkg) for (const [k, v] of Object.entries({ ...(pkg.dependencies || {}), ...(pkg.devDependencies || {}) })) deps.push(`${k}@${v}`);
  for (const f of ['requirements.txt', 'go.mod', 'Cargo.toml']) {
    try { deps.push(...fs.readFileSync(path.join(repo, f), 'utf8').split('\n').map((l) => l.trim()).filter((l) => l && !/^[#\[]|^(module|go|require|\)|name|version|edition)\b/.test(l)).slice(0, 40).map((l) => `${f}: ${l}`)); } catch { /* no such manifest */ }
  }
  const cmds = detectCommands(repo);
  const facts = { scannedAt: now(), files: all.length, lines, languages: Object.entries(langs).sort((a, b) => b[1] - a[1]).map(([name, n]) => ({ name, lines: n })),
    folders: Object.entries(folders).sort((a, b) => b[1] - a[1]).slice(0, 30).map(([name, n]) => ({ name, files: n })),
    dependencies: deps.slice(0, 120), stack: cmds.stack, commands: { setup: cmds.setup, test: cmds.test, build: cmds.build }, head: await g.head(repo) };
  writeJson(path.join(memoryOf(pid), 'facts.json'), facts);
  return facts;
}

const DOCS = { architecture: 'ARCHITECTURE.md', decisions: 'DECISIONS.md', issues: 'KNOWN_ISSUES.md', history: 'HISTORY.md', rules: 'RULES.md' };

export function memory(pid) {
  const dir = memoryOf(pid);
  const read = (f) => { try { return fs.readFileSync(path.join(dir, f), 'utf8'); } catch { return ''; } };
  return { facts: readJson(path.join(dir, 'facts.json'), null), ...Object.fromEntries(Object.entries(DOCS).map(([k, f]) => [k, read(f)])) };
}

export function writeDoc(pid, key, text) {
  if (!DOCS[key]) throw new Error('Documento desconhecido.');
  fs.mkdirSync(memoryOf(pid), { recursive: true });
  fs.writeFileSync(path.join(memoryOf(pid), DOCS[key]), redact(String(text)));
}

export function appendDoc(pid, key, text) {
  fs.mkdirSync(memoryOf(pid), { recursive: true });
  fs.appendFileSync(path.join(memoryOf(pid), DOCS[key]), redact(String(text)));
}

/** The context every agent of this project receives. Built only from this project's memory. */
export function briefing(pid) {
  const p = get(pid);
  const m = memory(pid);
  const f = m.facts;
  const cut = (s, n) => (s.length > n ? `${s.slice(0, n)}\n…(cortado)` : s);
  const parts = [`# Project: ${p.name}`, p.description ? `Description: ${p.description}` : ''];
  if (f) parts.push(`Stack: ${f.stack.join(', ') || 'not detected yet'}. Files: ${f.files}. Lines of code: ${f.lines}.`,
    `Languages: ${f.languages.map((l) => `${l.name} ${l.lines}`).join(', ') || '—'}`,
    `Top-level folders: ${f.folders.map((x) => `${x.name} (${x.files})`).join(', ') || '—'}`);
  if (m.rules.trim()) parts.push(`## Development rules set by the owner\n${cut(m.rules, 3000)}`);
  if (m.architecture.trim()) parts.push(`## Architecture notes (project memory)\n${cut(m.architecture, 6000)}`);
  if (m.decisions.trim()) parts.push(`## Decisions so far\n${cut(m.decisions.slice(-3000), 3000)}`);
  if (m.issues.trim()) parts.push(`## Known issues\n${cut(m.issues.slice(-2500), 2500)}`);
  if (m.history.trim()) parts.push(`## Recent update history\n${cut(m.history.slice(-2500), 2500)}`);
  return parts.filter(Boolean).join('\n');
}
