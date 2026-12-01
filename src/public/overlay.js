/**
 * Overlay do Reinos da Live — desenha o estado recebido do servidor em um
 * canvas vertical 1080x1920 (formato TikTok). Toda a lógica de jogo fica no
 * servidor; aqui só existe layout, animação e efeitos.
 *
 * Parâmetros de URL: ?transparent=1 (fundo transparente), ?ws=ws://host:porta/ws
 */
const W = 1080;
const H = 1920;
const canvas = document.getElementById('c');
const ctx = canvas.getContext('2d');
const params = new URLSearchParams(location.search);
if (params.get('transparent') === '1') document.body.classList.add('transparent');

const FONT_TITLE = '"Lilita One", "Nunito", sans-serif';
const FONT = '"Nunito", system-ui, sans-serif';

let state = null;
/** Config de gameplay enviada pelo servidor (assets/data/game_config.json). */
let gameCfg = null;
const heroFx = new Map();   // id -> {lunge, flash, x, y}
const enemyFx = new Map();  // id -> {shake, flash, x, y, dying}
const floaters = [];        // números de dano
const particles = [];
const banners = [];         // anúncios grandes
const giftAlerts = [];
let shake = 0;
let meteorTime = 0;
const avatarCache = new Map();

// ───────────── layout ─────────────
function fit() {
  const s = Math.min(innerWidth / W, innerHeight / H);
  canvas.style.width = `${W * s}px`;
  canvas.style.height = `${H * s}px`;
}
addEventListener('resize', fit);
fit();

const ENEMY_TOP = 330;
const ENEMY_BOTTOM = 830;
const HERO_TOP = 960;
const HERO_COLS = 6;
const HERO_CELL_W = W / HERO_COLS;
const HERO_CELL_H = 128;

function heroPos(i, total) {
  const row = Math.floor(i / HERO_COLS);
  const inRow = Math.min(HERO_COLS, total - row * HERO_COLS);
  const col = i % HERO_COLS;
  const offset = (W - inRow * HERO_CELL_W) / 2;
  return { x: offset + col * HERO_CELL_W + HERO_CELL_W / 2, y: HERO_TOP + row * HERO_CELL_H + 50 };
}

function enemyPos(i, total, boss) {
  if (boss) return { x: W / 2, y: (ENEMY_TOP + ENEMY_BOTTOM) / 2 + 10 };
  const perRow = Math.min(4, total);
  const row = Math.floor(i / 4);
  const inRow = Math.min(4, total - row * 4);
  const col = i % 4;
  const cw = W / Math.max(perRow, 1);
  const offset = (W - inRow * cw) / 2;
  return { x: offset + col * cw + cw / 2, y: ENEMY_TOP + 120 + row * 230 };
}

// ───────────── rede ─────────────
function connect() {
  const url = params.get('ws') || `${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/ws`;
  const ws = new WebSocket(url);
  ws.onmessage = (m) => {
    const msg = JSON.parse(m.data);
    if (msg.type === 'config') gameCfg = msg;
    if (msg.type === 'state') {
      state = msg.state;
      for (const ev of msg.events) onEvent(ev);
    }
  };
  ws.onclose = () => setTimeout(connect, 1500);
}
connect();

function findHeroPos(id) {
  if (!state) return null;
  const i = state.heroes.findIndex((h) => h.id === id);
  return i < 0 ? null : heroPos(i, state.heroes.length);
}

function findEnemyPos(id) {
  if (!state) return null;
  const i = state.enemies.findIndex((e) => e.id === id);
  if (i < 0) return enemyFx.get(id) ?? null;
  const e = state.enemies[i];
  return enemyPos(i, state.enemies.length, e.boss);
}

function floater(x, y, text, color, size = 44) {
  floaters.push({ x: x + (Math.random() - 0.5) * 60, y, text, color, size, life: 1 });
  if (floaters.length > 120) floaters.shift();
}

function burst(x, y, color, n = 14, speed = 9) {
  for (let i = 0; i < n; i++) {
    const a = Math.random() * Math.PI * 2;
    const v = speed * (0.4 + Math.random());
    particles.push({ x, y, vx: Math.cos(a) * v, vy: Math.sin(a) * v - 3, life: 1, color, r: 4 + Math.random() * 6 });
  }
  if (particles.length > 600) particles.splice(0, particles.length - 600);
}

function banner(text, color, big) {
  banners.push({ text, color, big, life: big ? 3.2 : 2.4 });
  if (banners.length > 4) banners.shift();
}

function onEvent(ev) {
  switch (ev.t) {
    case 'hit': {
      const p = findEnemyPos(ev.to);
      if (!p) break;
      const fx = enemyFx.get(ev.to) ?? {};
      fx.shake = ev.kind === 'basic' ? 6 : 14;
      fx.flash = 1;
      enemyFx.set(ev.to, { ...fx, x: p.x, y: p.y });
      const colors = { basic: '#ffffff', power: '#ffb74d', skill: '#e040fb', like: '#ff6b9d', meteor: '#ff7043', dragon: '#69f0ae' };
      floater(p.x, p.y - 60, `${ev.crit ? 'CRIT ' : ''}${ev.amt}`, ev.crit ? '#ffeb3b' : colors[ev.kind] ?? '#fff', ev.crit ? 58 : ev.kind === 'basic' ? 38 : 50);
      if (ev.from) {
        const h = heroFx.get(ev.from) ?? {};
        h.lunge = 1;
        heroFx.set(ev.from, h);
      }
      if (ev.kind !== 'basic' && ev.kind !== 'like') burst(p.x, p.y, colors[ev.kind], 10);
      if (ev.kind === 'meteor') { meteorTime = 1; shake = 18; }
      break;
    }
    case 'ehit': {
      const p = findHeroPos(ev.to);
      if (!p) break;
      const fx = heroFx.get(ev.to) ?? {};
      fx.flash = 1;
      heroFx.set(ev.to, fx);
      floater(p.x, p.y - 40, `-${ev.amt}`, '#ff5252', 34);
      break;
    }
    case 'heal': {
      const p = findHeroPos(ev.to);
      if (p) floater(p.x, p.y - 40, `+${ev.amt}`, '#69f0ae', 34);
      break;
    }
    case 'kill': {
      const p = findEnemyPos(ev.id);
      if (p) {
        burst(p.x, p.y, ev.boss ? '#ffd54a' : '#ff8a65', ev.boss ? 80 : 22, ev.boss ? 16 : 10);
        enemyFx.set(ev.id, { ...(enemyFx.get(ev.id) ?? {}), x: p.x, y: p.y, dying: 1 });
      }
      if (ev.boss) shake = 30;
      break;
    }
    case 'levelup': {
      const p = findHeroPos(ev.id);
      if (p) { floater(p.x, p.y - 60, `⬆${ev.level}`, '#ffd54a', 30); burst(p.x, p.y, '#ffd54a', 12, 5); }
      break;
    }
    case 'upgrade': {
      const p = findHeroPos(ev.id);
      if (p) { floater(p.x, p.y - 80, `🛡️ +${ev.gear}`, '#7fd3ff', 40); burst(p.x, p.y, '#7fd3ff', 18, 6); }
      break;
    }
    case 'skill': {
      const p = findHeroPos(ev.id);
      if (p) { floater(p.x, p.y - 90, ev.name, '#e040fb', 34); burst(p.x, p.y, '#e040fb', 20, 8); }
      if (ev.cls === 'mago') shake = Math.max(shake, 10);
      break;
    }
    case 'toast': {
      const p = findHeroPos(ev.id);
      if (p) floater(p.x, p.y - 90, ev.text, '#ffffff', 30);
      break;
    }
    case 'death': {
      const p = findHeroPos(ev.id);
      if (p) burst(p.x, p.y, '#888', 12, 5);
      break;
    }
    case 'revive': {
      const p = findHeroPos(ev.id);
      if (p) burst(p.x, p.y, '#ffffff', 16, 6);
      break;
    }
    case 'join': {
      setTimeout(() => {
        const p = findHeroPos(ev.id);
        if (p) burst(p.x, p.y, '#4fc3f7', 18, 6);
      }, 120);
      break;
    }
    case 'announce':
      banner(ev.text, ev.color, ev.big);
      break;
    case 'gift':
      giftAlerts.push({ ...ev, life: 4 });
      if (giftAlerts.length > 2) giftAlerts.shift();
      if (ev.effect === 'legendary') shake = 40;
      break;
    default:
      break;
  }
}

// ───────────── desenho ─────────────
function avatar(url) {
  if (!url) return null;
  let img = avatarCache.get(url);
  if (!img) {
    img = new Image();
    img.referrerPolicy = 'no-referrer';
    img.src = url;
    avatarCache.set(url, img);
  }
  return img.complete && img.naturalWidth ? img : null;
}

function roundRect(x, y, w, h, r) {
  ctx.beginPath();
  ctx.moveTo(x + r, y);
  ctx.arcTo(x + w, y, x + w, y + h, r);
  ctx.arcTo(x + w, y + h, x, y + h, r);
  ctx.arcTo(x, y + h, x, y, r);
  ctx.arcTo(x, y, x + w, y, r);
  ctx.closePath();
}

function text(str, x, y, { size = 32, color = '#fff', font = FONT, align = 'center', stroke = 6, weight = 900 } = {}) {
  ctx.font = `${weight} ${size}px ${font}`;
  ctx.textAlign = align;
  ctx.textBaseline = 'middle';
  if (stroke) {
    ctx.lineWidth = stroke;
    ctx.strokeStyle = 'rgba(0,0,0,0.85)';
    ctx.lineJoin = 'round';
    ctx.strokeText(str, x, y);
  }
  ctx.fillStyle = color;
  ctx.fillText(str, x, y);
}

function bar(x, y, w, h, ratio, color, bg = 'rgba(0,0,0,0.6)') {
  roundRect(x, y, w, h, h / 2);
  ctx.fillStyle = bg;
  ctx.fill();
  if (ratio > 0) {
    roundRect(x, y, Math.max(h, w * Math.min(1, ratio)), h, h / 2);
    ctx.fillStyle = color;
    ctx.fill();
  }
}

function fmt(n) {
  if (n >= 1e6) return `${(n / 1e6).toFixed(1)}M`;
  if (n >= 1e3) return `${(n / 1e3).toFixed(1)}k`;
  return String(Math.round(n));
}

function drawBackground(t) {
  const [c1, c2] = state?.bg ?? ['#151a30', '#05060c'];
  const g = ctx.createLinearGradient(0, 0, 0, H);
  g.addColorStop(0, c1);
  g.addColorStop(1, c2);
  ctx.fillStyle = g;
  ctx.fillRect(0, 0, W, H);
  // estrelas/brilhos
  ctx.fillStyle = 'rgba(255,255,255,0.06)';
  for (let i = 0; i < 40; i++) {
    const x = (i * 263) % W;
    const y = ((i * 517) % 900) + Math.sin(t / 1000 + i) * 8;
    ctx.beginPath();
    ctx.arc(x, y, 2 + (i % 3), 0, Math.PI * 2);
    ctx.fill();
  }
  // chão das batalhas
  ctx.fillStyle = 'rgba(0,0,0,0.25)';
  ctx.beginPath();
  ctx.ellipse(W / 2, 760, 520, 90, 0, 0, Math.PI * 2);
  ctx.fill();
}

function drawHeader() {
  const s = state;
  ctx.fillStyle = 'rgba(0,0,0,0.45)';
  ctx.fillRect(0, 0, W, 200);
  text('⚔️ REINOS DA LIVE ⚔️', W / 2, 58, { size: 70, font: FONT_TITLE, color: '#ffd54a', stroke: 10, weight: 400 });
  text(`${s.zone}${s.cycle ? ` · Ciclo ${s.cycle + 1}` : ''}`, W / 2, 122, { size: 40, color: '#ffffff' });
  // progresso de ondas
  const n = s.wavesPerZone;
  const w = 58;
  const x0 = W / 2 - (n * w) / 2;
  for (let i = 0; i < n; i++) {
    const done = i < s.wave - 1;
    const cur = i === s.wave - 1;
    roundRect(x0 + i * w + 4, 152, w - 8, 26, 8);
    ctx.fillStyle = cur ? '#ffd54a' : done ? '#4caf50' : 'rgba(255,255,255,0.15)';
    ctx.fill();
    if (i === n - 1) text('👑', x0 + i * w + w / 2, 165, { size: 22, stroke: 0 });
  }
}

function drawHelp() {
  roundRect(20, 210, W - 40, 100, 22);
  ctx.fillStyle = 'rgba(0,0,0,0.55)';
  ctx.fill();
  text('Comente para jogar!', W / 2, 236, { size: 28, color: '#ffd54a', stroke: 4 });
  text('A = ataque  ·  S = especial  ·  3 = upgrade  ·  mago / guerreiro / arqueiro / clerigo', W / 2, 270, { size: 24, color: '#fff', stroke: 4 });
  const icons = { heal: '🌹', revive: '💫', meteor: '☄️', dragon: '🐉', legendary: '💎' };
  const short = { heal: 'cura', revive: 'reviver', meteor: 'meteoro', dragon: 'dragão', legendary: 'lendário' };
  const tiers = [...(gameCfg?.giftTiers ?? [])].sort((a, b) => a.min_diamonds - b.min_diamonds);
  const gifts = tiers.map((t) => `${icons[t.effect] ?? '🎁'} ${t.min_diamonds}+ ${short[t.effect] ?? t.effect}`).join('  ');
  text(`❤️ Likes = dano + Fúria   ${gifts}`, W / 2, 296, { size: 20, color: '#ffb3d1', stroke: 4 });
}

function drawEnemies(t, dt) {
  const s = state;
  const list = s.enemies;
  list.forEach((e, i) => {
    const p = enemyPos(i, list.length, e.boss);
    const fx = enemyFx.get(e.id) ?? {};
    fx.x = p.x; fx.y = p.y;
    enemyFx.set(e.id, fx);
    if (e.hp <= 0 && !(fx.dying > 0)) return;
    const sh = (fx.shake ?? 0) * (Math.random() - 0.5) * 2;
    fx.shake = Math.max(0, (fx.shake ?? 0) - dt * 40);
    const bob = Math.sin(t / 400 + i) * 8;
    const size = e.boss ? 300 : 140;
    ctx.save();
    if (e.hp <= 0) {
      fx.dying = Math.max(0, fx.dying - dt * 2);
      ctx.globalAlpha = fx.dying;
    }
    // sombra
    ctx.fillStyle = 'rgba(0,0,0,0.35)';
    ctx.beginPath();
    ctx.ellipse(p.x, p.y + size * 0.48, size * 0.42, size * 0.1, 0, 0, Math.PI * 2);
    ctx.fill();
    {
      // halo para destacar emojis escuros (aranha, lobo...) do fundo
      const rad = e.boss ? 240 : 95;
      const glow = ctx.createRadialGradient(p.x, p.y, 10, p.x, p.y, rad);
      glow.addColorStop(0, e.boss ? 'rgba(255,60,60,0.45)' : 'rgba(255,240,200,0.30)');
      glow.addColorStop(1, 'rgba(255,240,200,0)');
      ctx.fillStyle = glow;
      ctx.fillRect(p.x - rad, p.y - rad, rad * 2, rad * 2);
    }
    ctx.font = `${size}px serif`;
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    ctx.fillText(e.emoji, p.x + sh, p.y + bob);
    if ((fx.flash ?? 0) > 0) {
      ctx.globalAlpha = fx.flash * 0.6;
      ctx.globalCompositeOperation = 'lighter';
      ctx.fillText(e.emoji, p.x + sh, p.y + bob);
      ctx.globalCompositeOperation = 'source-over';
      fx.flash = Math.max(0, fx.flash - dt * 6);
    }
    ctx.restore();
    if (e.hp > 0 && !e.boss) {
      bar(p.x - 70, p.y + 82, 140, 16, e.hp / e.maxHp, '#ef5350');
      text(e.name, p.x, p.y + 112, { size: 24, color: '#ffcdd2', stroke: 4 });
    }
    if (e.boss && e.hp > 0) {
      text(`👑 ${e.name}`, W / 2, ENEMY_TOP + 20, { size: 46, color: '#ff8a80', stroke: 8, font: FONT_TITLE, weight: 400 });
      bar(80, ENEMY_TOP + 50, W - 160, 36, e.hp / e.maxHp, '#e53935');
      text(`${fmt(e.hp)} / ${fmt(e.maxHp)}`, W / 2, ENEMY_TOP + 68, { size: 26, stroke: 4 });
    }
  });
}

function drawCrowdBars(t) {
  const s = state;
  const y = 860;
  const raging = s.rageLeft > 0;
  text(raging ? `🔥 FÚRIA! ${Math.ceil(s.rageLeft / 1000)}s` : '🔥 Fúria da torcida (likes)', 60, y, { size: 28, align: 'left', color: raging ? '#ff7043' : '#ffccbc', stroke: 5 });
  const ratio = raging ? s.rageLeft / (gameCfg?.crowd.rage_duration_ms ?? s.rageLeft) : s.rage / 100;
  const pulse = raging ? 0.75 + Math.sin(t / 80) * 0.25 : 1;
  ctx.globalAlpha = pulse;
  bar(60, y + 22, W - 120, 26, ratio, raging ? '#ff3d00' : '#ff7043');
  ctx.globalAlpha = 1;
  const tags = [];
  if (s.shareLeft > 0) tags.push(`📣 +${Math.round(((gameCfg?.crowd.share_buff_mult ?? 1) - 1) * 100)}% dano ${Math.ceil(s.shareLeft / 1000)}s`);
  if (s.dragonLeft > 0) tags.push(`🐉 Dragão de ${s.dragonOwner} ${Math.ceil(s.dragonLeft / 1000)}s`);
  if (tags.length) text(tags.join('   '), W - 60, y, { size: 26, align: 'right', color: '#b9f6ca', stroke: 5 });
}

function drawDragon(t) {
  if (!(state.dragonLeft > 0)) return;
  const x = W / 2 + Math.sin(t / 700) * 380;
  const y = 470 + Math.cos(t / 450) * 60;
  ctx.save();
  ctx.font = '170px serif';
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.translate(x, y);
  if (Math.cos(t / 700) < 0) ctx.scale(-1, 1);
  ctx.fillText('🐉', 0, 0);
  ctx.restore();
  if (Math.random() < 0.3) burst(x, y + 40, '#69f0ae', 2, 4);
}

function drawHeroes(t, dt) {
  const list = state.heroes;
  if (!list.length) {
    text('Nenhum herói ainda...', W / 2, HERO_TOP + 120, { size: 48, color: '#fff' });
    text('Comente "entrar" para começar a aventura!', W / 2, HERO_TOP + 190, { size: 36, color: '#ffd54a' });
    return;
  }
  list.forEach((h, i) => {
    const p = heroPos(i, list.length);
    const fx = heroFx.get(h.id) ?? {};
    heroFx.set(h.id, fx);
    const lunge = (fx.lunge ?? 0);
    fx.lunge = Math.max(0, lunge - dt * 6);
    const y = p.y - Math.sin(lunge * Math.PI) * 22;
    const r = 42;
    ctx.save();
    if (h.dead) ctx.globalAlpha = 0.35;
    // aura de classe
    ctx.beginPath();
    ctx.arc(p.x, y, r + 6, 0, Math.PI * 2);
    ctx.fillStyle = h.taunt ? '#ff1744' : h.color;
    ctx.fill();
    if (h.gear > 0) {
      ctx.lineWidth = 3 + Math.min(h.gear, 10) * 0.6;
      ctx.strokeStyle = '#ffd54a';
      ctx.stroke();
    }
    // avatar
    ctx.save();
    ctx.beginPath();
    ctx.arc(p.x, y, r, 0, Math.PI * 2);
    ctx.clip();
    const img = avatar(h.avatar);
    if (img) ctx.drawImage(img, p.x - r, y - r, r * 2, r * 2);
    else {
      ctx.fillStyle = '#263238';
      ctx.fillRect(p.x - r, y - r, r * 2, r * 2);
      text((h.name[0] ?? '?').toUpperCase(), p.x, y + 2, { size: 44, stroke: 0, color: h.color });
    }
    if ((fx.flash ?? 0) > 0) {
      ctx.fillStyle = `rgba(255,0,0,${fx.flash * 0.5})`;
      ctx.fillRect(p.x - r, y - r, r * 2, r * 2);
      fx.flash = Math.max(0, fx.flash - dt * 5);
    }
    ctx.restore();
    // ícone de classe e nível
    text(h.icon, p.x + r - 4, y - r + 6, { size: 30, stroke: 0 });
    roundRect(p.x - r - 8, y + r - 22, 54, 26, 12);
    ctx.fillStyle = 'rgba(0,0,0,0.8)';
    ctx.fill();
    text(`${h.level}`, p.x - r + 19, y + r - 9, { size: 20, color: '#ffd54a', stroke: 0 });
    if (h.skillReady && !h.dead) {
      ctx.beginPath();
      ctx.arc(p.x - r + 2, y - r + 4, 8 + Math.sin(t / 200) * 2, 0, Math.PI * 2);
      ctx.fillStyle = '#e040fb';
      ctx.fill();
    }
    if (h.dead) text('💀', p.x, y, { size: 52, stroke: 0 });
    ctx.restore();
    // nome + hp
    const name = h.name.length > 11 ? `${h.name.slice(0, 10)}…` : h.name;
    text(name, p.x, p.y + r + 18, { size: 22, stroke: 4 });
    bar(p.x - 55, p.y + r + 34, 110, 10, h.hp / h.maxHp, h.hp / h.maxHp > 0.35 ? '#66bb6a' : '#ffa726');
  });
  if (state.reserve > 0) text(`+${state.reserve} na fila`, W - 40, HERO_TOP - 30, { size: 26, align: 'right', color: '#9ad' });
}

function drawBottom() {
  const s = state;
  const y0 = 1650;
  // ranking da sessão
  roundRect(20, y0, 520, 250, 20);
  ctx.fillStyle = 'rgba(0,0,0,0.55)';
  ctx.fill();
  text('🏆 TOP DANO', 280, y0 + 30, { size: 30, color: '#ffd54a', stroke: 4 });
  s.leaderboard.forEach((l, i) => {
    const medal = ['🥇', '🥈', '🥉', '4.', '5.'][i];
    const name = l.name.length > 12 ? `${l.name.slice(0, 11)}…` : l.name;
    text(`${medal} ${name}`, 44, y0 + 72 + i * 36, { size: 26, align: 'left', stroke: 4 });
    text(fmt(l.dmg), 516, y0 + 72 + i * 36, { size: 26, align: 'right', color: '#ffccbc', stroke: 4 });
  });
  // feed
  roundRect(560, y0, 500, 250, 20);
  ctx.fillStyle = 'rgba(0,0,0,0.55)';
  ctx.fill();
  s.feed.slice(0, 6).forEach((f, i) => {
    const str = f.text.length > 34 ? `${f.text.slice(0, 33)}…` : f.text;
    text(str, 580, y0 + 30 + i * 38, { size: 22, align: 'left', color: f.color, stroke: 4 });
  });
}

function drawFloaters(dt) {
  for (let i = floaters.length - 1; i >= 0; i--) {
    const f = floaters[i];
    f.life -= dt * 1.1;
    f.y -= dt * 90;
    if (f.life <= 0) { floaters.splice(i, 1); continue; }
    ctx.globalAlpha = Math.min(1, f.life * 2);
    text(f.text, f.x, f.y, { size: f.size, color: f.color, stroke: 6 });
  }
  ctx.globalAlpha = 1;
}

function drawParticles(dt) {
  for (let i = particles.length - 1; i >= 0; i--) {
    const p = particles[i];
    p.life -= dt * 1.4;
    p.x += p.vx;
    p.y += p.vy;
    p.vy += 0.35;
    if (p.life <= 0) { particles.splice(i, 1); continue; }
    ctx.globalAlpha = p.life;
    ctx.fillStyle = p.color;
    ctx.beginPath();
    ctx.arc(p.x, p.y, p.r * p.life, 0, Math.PI * 2);
    ctx.fill();
  }
  ctx.globalAlpha = 1;
}

function drawMeteors(dt) {
  if (meteorTime <= 0) return;
  meteorTime -= dt * 0.8;
  for (let i = 0; i < 9; i++) {
    const prog = 1 - meteorTime;
    const x = ((i * 137) % W) + prog * 200 - 100;
    const y = ENEMY_TOP - 200 + prog * 700 + (i % 3) * 60;
    ctx.font = '90px serif';
    ctx.textAlign = 'center';
    ctx.fillText('☄️', x, y);
  }
}

function drawBanners(dt) {
  let y = 640;
  for (let i = banners.length - 1; i >= 0; i--) {
    const b = banners[i];
    b.life -= dt;
    if (b.life <= 0) { banners.splice(i, 1); continue; }
    const a = Math.min(1, b.life * 2);
    const scale = b.big ? 1 + Math.max(0, b.life - (3.2 - 0.25)) * 2 : 1;
    ctx.globalAlpha = a;
    ctx.save();
    ctx.translate(W / 2, y);
    ctx.scale(scale, scale);
    roundRect(-500, -46, 1000, 92, 30);
    ctx.fillStyle = 'rgba(0,0,0,0.75)';
    ctx.fill();
    ctx.lineWidth = 4;
    ctx.strokeStyle = b.color;
    ctx.stroke();
    const size = b.text.length > 38 ? 32 : b.big ? 44 : 38;
    text(b.text, 0, 2, { size, color: b.color, stroke: 6 });
    ctx.restore();
    y -= 110;
  }
  ctx.globalAlpha = 1;
}

function drawGiftAlerts(dt) {
  // sobrepõe temporariamente o painel inferior (ranking/feed), nunca os heróis
  let y = 1660;
  for (let i = giftAlerts.length - 1; i >= 0; i--) {
    const g = giftAlerts[i];
    g.life -= dt;
    if (g.life <= 0) { giftAlerts.splice(i, 1); continue; }
    const slide = Math.min(1, (4 - g.life) * 4);
    const x = -560 + slide * 580;
    ctx.globalAlpha = Math.min(1, g.life * 2);
    roundRect(x, y, 600, 104, 52);
    const grad = ctx.createLinearGradient(x, 0, x + 600, 0);
    grad.addColorStop(0, '#ff4081');
    grad.addColorStop(1, '#7c4dff');
    ctx.fillStyle = grad;
    ctx.fill();
    const img = avatar(g.avatar);
    ctx.save();
    ctx.beginPath();
    ctx.arc(x + 50, y + 50, 38, 0, Math.PI * 2);
    ctx.clip();
    if (img) ctx.drawImage(img, x + 12, y + 12, 76, 76);
    else { ctx.fillStyle = '#fff3'; ctx.fillRect(x + 12, y + 12, 76, 76); text('🎁', x + 50, y + 52, { size: 40, stroke: 0 }); }
    ctx.restore();
    const name = g.name.length > 14 ? `${g.name.slice(0, 13)}…` : g.name;
    text(`${name} · ${g.gift} x${g.count}`, x + 100, y + 32, { size: 28, align: 'left', stroke: 4 });
    text(`${g.label}!`, x + 100, y + 70, { size: 30, align: 'left', color: '#ffeb3b', stroke: 5 });
    y += 116;
  }
  ctx.globalAlpha = 1;
}

function drawWipe() {
  if (!state.wiped) return;
  ctx.fillStyle = 'rgba(60,0,0,0.45)';
  ctx.fillRect(0, 0, W, H);
  text('O GRUPO CAIU...', W / 2, 560, { size: 80, font: FONT_TITLE, weight: 400, color: '#ff5252', stroke: 10 });
  text('Mande presentes ou likes para voltar mais forte!', W / 2, 650, { size: 34 });
}

let lastFrame = performance.now();
function frame(now) {
  const dt = Math.min(0.1, (now - lastFrame) / 1000);
  lastFrame = now;
  ctx.save();
  if (shake > 0) {
    ctx.translate((Math.random() - 0.5) * shake, (Math.random() - 0.5) * shake);
    shake = Math.max(0, shake - dt * 60);
  }
  drawBackground(now);
  if (state) {
    drawEnemies(now, dt);
    drawDragon(now);
    drawMeteors(dt);
    drawHeroes(now, dt);
    drawCrowdBars(now);
    drawHeader();
    drawHelp();
    drawBottom();
    drawParticles(dt);
    drawFloaters(dt);
    drawGiftAlerts(dt);
    drawBanners(dt);
    drawWipe();
  } else {
    text('Conectando ao servidor...', W / 2, H / 2, { size: 48 });
  }
  ctx.restore();
  requestAnimationFrame(frame);
}
requestAnimationFrame(frame);
