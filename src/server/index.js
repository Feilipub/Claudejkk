/**
 * Servidor do Reinos da Live.
 *  - Serve o overlay (http://localhost:PORT/) e o painel (http://localhost:PORT/admin.html)
 *  - Roda a simulação e transmite o estado via WebSocket (/ws)
 *  - Conecta na live do TikTok e/ou no simulador de espectadores
 */
import fs from 'node:fs';
import http from 'node:http';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import express from 'express';
import { WebSocketServer } from 'ws';
import { Game } from './game/game.js';
import { JsonStore } from './store.js';
import { Simulator } from './simulator.js';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..', '..');
loadEnv(path.join(ROOT, '.env'));

const PORT = Number(process.env.PORT || 3000);
const ADMIN_TOKEN = process.env.ADMIN_TOKEN || '';
const config = JSON.parse(fs.readFileSync(path.join(ROOT, 'assets/data/game_config.json'), 'utf8'));
const store = new JsonStore(path.resolve(ROOT, process.env.SAVE_FILE || 'saves/players.json'));
let game = new Game({ config, store });
const sim = new Simulator((ev) => game.handleEvent(ev));
let tiktok = null;
let tiktokStatus = 'desconectado';
const logs = [];

function log(msg) {
  const line = `[${new Date().toLocaleTimeString('pt-BR')}] ${msg}`;
  logs.unshift(line);
  logs.length = Math.min(logs.length, 50);
  console.log(line);
}

/** Carrega KEY=VALUE de um arquivo .env sem dependências. */
function loadEnv(file) {
  if (!fs.existsSync(file)) return;
  for (const line of fs.readFileSync(file, 'utf8').split(/\r?\n/)) {
    const m = line.match(/^\s*([A-Z0-9_]+)\s*=\s*(.*)\s*$/);
    if (m && process.env[m[1]] === undefined) process.env[m[1]] = m[2].replace(/^["']|["']$/g, '');
  }
}

async function connectTikTok(username) {
  if (tiktok) tiktok.disconnect();
  if (!username) return;
  // import dinâmico: o servidor funciona (modo simulação) mesmo sem a lib instalada
  const { TikTokSource } = await import('./tiktok.js');
  tiktok = new TikTokSource(username, { signApiKey: process.env.SIGN_API_KEY || undefined });
  tiktok.on('event', (ev) => game.handleEvent(ev));
  tiktok.on('status', (s) => { tiktokStatus = s; log(`TikTok: ${s}`); });
  tiktok.on('log', log);
  tiktok.connect();
}

// ───────────── HTTP ─────────────
const app = express();
app.use(express.json());
app.use(express.static(path.join(ROOT, 'src/public')));

app.use('/api', (req, res, next) => {
  if (req.method === 'GET' && req.path === '/status') return next();
  if (ADMIN_TOKEN && req.get('x-admin-token') !== ADMIN_TOKEN && req.query.token !== ADMIN_TOKEN) {
    return res.status(401).json({ error: 'token inválido' });
  }
  next();
});

app.get('/api/status', (_req, res) => {
  res.json({
    tiktok: tiktokStatus,
    username: tiktok?.username ?? process.env.TIKTOK_USERNAME ?? '',
    simulating: sim.running,
    heroes: game.heroes.size,
    zone: game.zone.name,
    wave: game.wave,
    clients: wss.clients.size,
    allTime: store.top(10),
    logs: logs.slice(0, 15),
  });
});

app.post('/api/connect', (req, res) => {
  const username = String(req.body?.username ?? '').trim();
  if (!username) return res.status(400).json({ error: 'informe o @ da conta' });
  connectTikTok(username);
  res.json({ ok: true });
});

app.post('/api/disconnect', (_req, res) => {
  tiktok?.disconnect();
  tiktok = null;
  res.json({ ok: true });
});

app.post('/api/sim', (req, res) => {
  if (req.body?.on) sim.start(Number(req.body.interval) || 350);
  else sim.stop();
  log(`Simulação ${sim.running ? 'ligada' : 'desligada'}`);
  res.json({ simulating: sim.running });
});

app.post('/api/test', (req, res) => {
  const b = req.body ?? {};
  const name = String(b.name || 'Teste').slice(0, 24);
  const ev = { type: b.type, user: { id: `test_${name}`, name, avatar: '' }, text: b.text, count: Number(b.count) || 1, diamonds: Number(b.diamonds) || 1, giftName: b.giftName };
  game.handleEvent(ev);
  res.json({ ok: true });
});

app.post('/api/reset', (_req, res) => {
  game.saveAll();
  store.flush();
  game = new Game({ config, store });
  log('Mundo reiniciado');
  res.json({ ok: true });
});

// ───────────── WebSocket ─────────────
const server = http.createServer(app);
const wss = new WebSocketServer({ server, path: '/ws' });
wss.on('connection', (ws) => {
  ws.send(JSON.stringify({ type: 'config', classes: config.classes, zones: config.zones.map((z) => z.name), giftTiers: config.gifts.tiers, crowd: config.crowd }));
});

function broadcast(obj) {
  const data = JSON.stringify(obj);
  for (const c of wss.clients) if (c.readyState === 1) c.send(data);
}

// ───────────── Loop ─────────────
const { tick_ms: TICK, snapshot_ms: SNAP, save_every_ms: SAVE } = config.broadcast;
let last = Date.now();
setInterval(() => {
  const now = Date.now();
  game.tick(Math.min(250, now - last));
  last = now;
}, TICK);
setInterval(() => broadcast({ type: 'state', state: game.snapshot(), events: game.drainEvents() }), SNAP);
setInterval(() => { game.saveAll(); store.flush(); }, SAVE);

function shutdown() {
  game.saveAll();
  store.flush();
  process.exit(0);
}
process.on('SIGINT', shutdown);
process.on('SIGTERM', shutdown);

server.listen(PORT, () => {
  log(`Reinos da Live rodando!`);
  log(`  Overlay (OBS/TikTok LIVE Studio): http://localhost:${PORT}/`);
  log(`  Painel de controle:               http://localhost:${PORT}/admin.html`);
  if (process.env.TIKTOK_USERNAME) connectTikTok(process.env.TIKTOK_USERNAME);
  if (process.env.SIMULATE === '1' || process.argv.includes('--sim')) sim.start();
});
