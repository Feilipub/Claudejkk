// Command policy and path jail for everything an agent or the terminal runs.
//
// Two layers, and the difference matters:
//   1. This file is a POLICY layer: it keeps file tools inside the project
//      directory, strips credentials from the environment, classifies commands
//      and stops risky ones until the owner approves.
//   2. Kernel-level isolation comes from where the studio itself runs. Running
//      it in the provided container (see Dockerfile) is what stops a hostile
//      build script from reaching the rest of the machine. A string classifier
//      alone is not a security boundary, and the UI says which layer is active.
import fs from 'node:fs';
import path from 'node:path';
import { exec, redact } from './util.js';

/** Resolve `rel` inside `root`, refusing anything that escapes it (including through symlinks). */
export function jail(root, rel) {
  const base = fs.realpathSync(root);
  const target = path.resolve(base, String(rel || '.'));
  if (target !== base && !target.startsWith(base + path.sep)) throw new Error(`Caminho fora do projeto: ${rel}`);
  // Check the deepest existing ancestor so a symlink cannot point outside.
  let probe = target;
  while (!fs.existsSync(probe)) probe = path.dirname(probe);
  const real = fs.realpathSync(probe);
  if (real !== base && !real.startsWith(base + path.sep)) throw new Error(`Caminho fora do projeto (link simbólico): ${rel}`);
  if (path.relative(base, target).split(path.sep)[0] === '.git') throw new Error('A pasta .git é controlada pelo estúdio.');
  return target;
}

// Never allowed, for anyone.
const BLOCKED = [
  [/(^|[;&|]\s*)sudo\b/, 'sudo não é permitido'],
  [/\bsu\s+-?\s*\w*\s*(-c|$)/, 'troca de usuário não é permitida'],
  [/\brm\s+(-[a-zA-Z]*\s+)*(\/|~|\$HOME)(\s|$)/, 'apagar a raiz ou a pasta pessoal'],
  [/:\(\)\s*\{.*\};\s*:/, 'fork bomb'],
  [/\bmkfs\b|\bdd\s+if=.*of=\/dev\//, 'gravação direta em disco'],
  [/(~|\$HOME|\/root|\/home\/[^/\s]+)\/\.(ssh|aws|gnupg|config\/gcloud|netrc|docker|kube|claude|ai-dev-studio)\b/, 'acesso a credenciais pessoais'],
  [/\/etc\/(shadow|sudoers|passwd)\b/, 'arquivos de sistema'],
  [/\b(shutdown|reboot|halt|poweroff)\b/, 'desligar a máquina'],
  [/\bvault\.json\b/, 'acesso ao cofre do estúdio'],
];

// Allowed only after the owner approves this exact command.
const HIGH = [
  [/\brm\s+(-[a-zA-Z]*[rf][a-zA-Z]*\s+)+/, 'exclusão recursiva ou forçada de arquivos'],
  [/\bgit\s+push\b/, 'publicar commits em um repositório remoto'],
  [/\bgit\s+(reset\s+--hard|clean\s+-[a-zA-Z]*f|checkout\s+--\s|branch\s+-D|rebase|filter-branch)\b/, 'operação git destrutiva'],
  [/\b(npm|pnpm|yarn)\s+publish\b|\bcargo\s+publish\b|\btwine\s+upload\b|\bgem\s+push\b/, 'publicar um pacote'],
  [/\bgradle\w*\s+.*\b(publish|upload)\w*/i, 'publicar um artefato'],
  [/\b(vercel|netlify|firebase|fly|flyctl|heroku|railway|render|wrangler|serverless|sls|eb|amplify)\b.*\b(deploy|publish|release|up|push)\b/i, 'deploy'],
  [/\b(kubectl|helm)\s+(apply|delete|upgrade|install|rollout|scale)\b|\bterraform\s+(apply|destroy)\b|\bpulumi\s+(up|destroy)\b/, 'alterar infraestrutura'],
  [/\bdocker\s+(push|login|system\s+prune|rm|rmi|volume\s+rm)\b/, 'operação docker de risco'],
  [/\bgh\s+(release|pr\s+merge|repo\s+delete|secret)\b/, 'ação no GitHub'],
  [/\b(prisma\s+migrate\s+(deploy|reset)|prisma\s+db\s+push|alembic\s+(upgrade|downgrade)|rake\s+db:(migrate|drop|reset)|manage\.py\s+(migrate|flush)|knex\s+migrate|sequelize\s+db:migrate|flyway\s+(migrate|clean)|liquibase\s+(update|dropAll))\b/i, 'migração de banco de dados'],
  [/\b(DROP\s+(TABLE|DATABASE|SCHEMA)|TRUNCATE\s+TABLE|DELETE\s+FROM)\b/i, 'comando SQL destrutivo'],
  [/\b(psql|mysql|mongosh?|redis-cli|sqlcmd)\b.*(-h|--host|@|:\/\/)/i, 'conexão a um banco de dados externo'],
  [/\b(curl|wget)\b[^|;&]*\|\s*(ba|z|da)?sh\b/, 'executar script baixado da internet'],
  [/\bchmod\s+-R\b|\bchown\b/, 'alterar permissões em massa'],
  [/(^|\s)(\.env(\.\w+)?|[\w./-]*credentials[\w.-]*|[\w./-]*\.(pem|key|keystore|jks|p12))(\s|$)/i, 'arquivo de credenciais'],
  [/\b(aws|gcloud|az)\s+\w+/, 'comando de provedor de nuvem'],
  [/\b(kill|pkill|killall)\b/, 'encerrar processos'],
  [/\bcrontab\b|\bsystemctl\b|\bservice\s+\w+\s+(start|stop|restart)\b/, 'alterar serviços do sistema'],
];

/** Classify a shell command. `risk` is 'blocked', 'high' (needs owner approval) or 'ok'. */
export function classify(command) {
  const cmd = String(command || '').trim();
  if (!cmd) return { risk: 'blocked', reason: 'comando vazio' };
  for (const [re, reason] of BLOCKED) if (re.test(cmd)) return { risk: 'blocked', reason };
  for (const [re, reason] of HIGH) if (re.test(cmd)) return { risk: 'high', reason };
  return { risk: 'ok', reason: '' };
}

const PASS_ENV = ['PATH', 'LANG', 'LC_ALL', 'TERM', 'TZ', 'JAVA_HOME', 'ANDROID_HOME', 'ANDROID_SDK_ROOT', 'GRADLE_USER_HOME',
  'GOPATH', 'GOROOT', 'CARGO_HOME', 'RUSTUP_HOME', 'NODE_EXTRA_CA_CERTS', 'SSL_CERT_FILE', 'HTTPS_PROXY', 'HTTP_PROXY', 'NO_PROXY',
  'https_proxy', 'http_proxy', 'no_proxy', 'npm_config_cache', 'PIP_CACHE_DIR'];

/** The environment a project command sees: tool paths only, no API keys, its own HOME. */
export function cleanEnv(homeDir) {
  const env = { HOME: homeDir, CI: '1', GIT_TERMINAL_PROMPT: '0' };
  for (const k of PASS_ENV) if (process.env[k]) env[k] = process.env[k];
  // Build tools keep their caches outside the fake HOME so builds stay fast and offline-capable.
  const realHome = process.env.HOME || '';
  if (realHome) {
    if (!env.GRADLE_USER_HOME && fs.existsSync(path.join(realHome, '.gradle'))) env.GRADLE_USER_HOME = path.join(realHome, '.gradle');
    if (!env.npm_config_cache && fs.existsSync(path.join(realHome, '.npm'))) env.npm_config_cache = path.join(realHome, '.npm');
  }
  return env;
}

/**
 * Run a shell command inside a project directory under the policy.
 * `approved` must be true for a high-risk command; blocked commands never run.
 */
export async function runCommand(command, { cwd, homeDir, timeout = 300_000, approved = false, onData, signal } = {}) {
  const c = classify(command);
  if (c.risk === 'blocked') return { code: 126, out: `BLOQUEADO pela política do estúdio: ${c.reason}.`, blocked: true, risk: c };
  if (c.risk === 'high' && !approved) return { code: 126, out: `PRECISA DE APROVAÇÃO do dono: ${c.reason}.`, needsApproval: true, risk: c };
  fs.mkdirSync(homeDir, { recursive: true });
  const r = await exec('bash', ['-c', command], { cwd, env: cleanEnv(homeDir), timeout, onData: onData ? (s) => onData(redact(s)) : undefined, signal });
  return { code: r.code, out: redact(r.out), timedOut: r.timedOut, risk: c };
}

/** Which isolation layer is really active, for the system-state panel. */
export function isolationReport() {
  const inContainer = fs.existsSync('/.dockerenv') || fs.existsSync('/run/.containerenv') || !!process.env.STUDIO_IN_CONTAINER;
  return {
    policy: true,
    container: inContainer,
    summary: inContainer
      ? 'Política de comandos + contêiner: os agentes só alcançam o que existe dentro do contêiner.'
      : 'Somente política de comandos. Para isolamento de kernel, rode o estúdio no contêiner (docker compose up).',
  };
}
