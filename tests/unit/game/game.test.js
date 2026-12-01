import { test } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import { Game, giftTier, heroStats, normalizeText, xpToNext, gearCost } from '../../../src/server/game/game.js';
import { mapGift, mapUser } from '../../../src/server/tiktok.js';

const config = () => JSON.parse(fs.readFileSync(new URL('../../../assets/data/game_config.json', import.meta.url), 'utf8'));

/** RNG determinístico (LCG). */
function seeded(seed = 42) {
  let s = seed;
  return () => ((s = (s * 1664525 + 1013904223) % 4294967296) / 4294967296);
}

function memStore() {
  const data = {};
  return { data, load: (id) => data[id], save: (p) => { data[p.id] = { ...p }; } };
}

const user = (n) => ({ id: `u${n}`, name: `User${n}`, avatar: '' });
const newGame = (extra = {}) => new Game({ config: config(), rng: seeded(), ...extra });

test('normalizeText remove acentos e caixa', () => {
  assert.equal(normalizeText('  CLÉRIGO '), 'clerigo');
});

test('fórmulas de progressão', () => {
  const c = config();
  assert.equal(xpToNext(1, c.progression), 40);
  assert.equal(xpToNext(4, c.progression), 320);
  assert.equal(gearCost(0, c.progression), 100);
  assert.equal(gearCost(1, c.progression), 220);
  const s1 = heroStats('guerreiro', 1, 0, c);
  const s2 = heroStats('guerreiro', 2, 1, c);
  assert.equal(s1.maxHp, 160);
  assert.ok(s2.maxHp > s1.maxHp && s2.atk > s1.atk);
});

test('giftTier escolhe o maior tier atingido', () => {
  const c = config();
  assert.equal(giftTier(1, c).effect, 'heal');
  assert.equal(giftTier(5, c).effect, 'revive');
  assert.equal(giftTier(99, c).effect, 'meteor');
  assert.equal(giftTier(100, c).effect, 'dragon');
  assert.equal(giftTier(5000, c).effect, 'legendary');
  assert.equal(giftTier(0, c), null);
});

test('comentário qualquer faz o espectador entrar (auto-join)', () => {
  const g = newGame();
  g.handleEvent({ type: 'chat', user: user(1), text: 'oi gente' });
  assert.equal(g.heroes.size, 1);
});

test('comando de classe escolhe e troca a classe', () => {
  const g = newGame();
  g.handleEvent({ type: 'chat', user: user(1), text: 'quero ser MAGO' });
  assert.equal(g.heroes.get('u1').cls, 'mago');
  g.handleEvent({ type: 'chat', user: user(1), text: 'clérigo' });
  assert.equal(g.heroes.get('u1').cls, 'clerigo');
});

test('ataque forte respeita cooldown', () => {
  const g = newGame();
  g.handleEvent({ type: 'chat', user: user(1), text: 'guerreiro' });
  const h = g.heroes.get('u1');
  assert.equal(g.powerStrike(h), true);
  assert.equal(g.powerStrike(h), false);
  g.tick(g.cfg.skills.power_strike_cooldown_ms);
  assert.equal(g.powerStrike(h), true);
});

test('grupo cheio manda novos para a fila e promove ao sair', () => {
  const c = config();
  c.party.max_active_heroes = 2;
  const g = new Game({ config: c, rng: seeded() });
  for (let i = 1; i <= 3; i++) g.handleEvent({ type: 'join', user: user(i) });
  assert.equal(g.heroes.size, 2);
  assert.equal(g.reserve.length, 1);
  g.removeHero('u1');
  assert.ok(g.heroes.has('u3'));
  assert.equal(g.reserve.length, 0);
});

test('likes enchem a fúria e ativam dano dobrado', () => {
  const g = newGame();
  g.handleEvent({ type: 'join', user: user(1) });
  const needed = Math.ceil(100 / g.cfg.crowd.rage_per_like);
  g.handleEvent({ type: 'like', user: user(1), count: needed });
  assert.ok(g.rageUntil > g.time);
  assert.equal(g.damageMult(), g.cfg.crowd.rage_damage_mult);
});

test('presente de meteoro causa dano em todos os inimigos', () => {
  const g = newGame();
  g.handleEvent({ type: 'join', user: user(1) });
  const before = g.enemies.map((e) => e.hp);
  g.handleEvent({ type: 'gift', user: user(1), diamonds: 20, count: 1, giftName: 'Perfume' });
  g.enemies.forEach((e, i) => assert.ok(e.hp < before[i]));
});

test('presente de ressurreição revive todos', () => {
  const g = newGame();
  g.handleEvent({ type: 'join', user: user(1) });
  g.handleEvent({ type: 'join', user: user(2) });
  const h2 = g.heroes.get('u2');
  h2.dead = true;
  h2.hp = 0;
  g.handleEvent({ type: 'gift', user: user(1), diamonds: 5, count: 1 });
  assert.equal(h2.dead, false);
  assert.equal(h2.hp, h2.maxHp);
});

test('dragão fica ativo pelo tempo configurado', () => {
  const g = newGame();
  g.handleEvent({ type: 'gift', user: user(1), diamonds: 100, count: 1 });
  assert.ok(g.dragon);
  g.tick(g.cfg.gifts.dragon_duration_ms + 1);
  assert.equal(g.dragon, null);
});

test('matar todos os inimigos avança a onda', () => {
  const g = newGame();
  g.handleEvent({ type: 'join', user: user(1) });
  for (const e of g.enemies) g.hitEnemy(e, e.hp * 10, g.heroes.get('u1'));
  g.tick(100);
  g.tick(2000);
  assert.equal(g.wave, 2);
});

test('derrotar o chefe leva para a próxima região', () => {
  const g = newGame();
  g.handleEvent({ type: 'join', user: user(1) });
  g.wave = g.cfg.enemies.waves_per_zone - 1;
  g.startWave();
  assert.ok(g.enemies[0].boss);
  g.hitEnemy(g.enemies[0], 1e12, g.heroes.get('u1'));
  assert.equal(g.heroes.get('u1').bossKills, 1);
  g.tick(100);
  g.tick(2000);
  assert.equal(g.zoneIndex, 1);
  assert.equal(g.wave, 1);
});

test('wipe volta para o início da região e revive o grupo', () => {
  const g = newGame();
  g.handleEvent({ type: 'join', user: user(1) });
  g.wave = 5;
  const h = g.heroes.get('u1');
  h.dead = true;
  h.hp = 0;
  h.deadUntil = Infinity;
  g.tick(50);
  assert.ok(g.wipeUntil > 0);
  g.tick(g.cfg.party.wipe_respawn_seconds * 1000 + 1);
  assert.equal(g.wave, 1);
  assert.equal(h.dead, false);
});

test('progresso persiste entre sessões via store', () => {
  const store = memStore();
  const g1 = newGame({ store });
  g1.handleEvent({ type: 'chat', user: user(1), text: 'arqueiro' });
  g1.gainXp(g1.heroes.get('u1'), 500);
  g1.saveAll();
  const g2 = newGame({ store });
  g2.handleEvent({ type: 'join', user: user(1) });
  const h = g2.heroes.get('u1');
  assert.ok(h.level > 1);
  assert.equal(h.cls, 'arqueiro');
});

test('upgrade gasta ouro e aumenta o equipamento', () => {
  const g = newGame();
  g.handleEvent({ type: 'join', user: user(1) });
  const h = g.heroes.get('u1');
  assert.equal(g.tryUpgrade(h), false);
  h.gold = 1000;
  assert.equal(g.tryUpgrade(h), true);
  assert.equal(h.gear, 1);
  assert.equal(h.gold, 900);
});

test('simulação longa é estável (sem NaN, sem exceções)', () => {
  const g = newGame();
  const rng = seeded(7);
  for (let i = 0; i < 6000; i++) {
    const u = user(Math.floor(rng() * 25));
    const r = rng();
    if (r < 0.1) g.handleEvent({ type: 'chat', user: u, text: ['a', 's', 'mago', '3', 'oi'][Math.floor(rng() * 5)] });
    else if (r < 0.15) g.handleEvent({ type: 'like', user: u, count: 5 });
    else if (r < 0.152) g.handleEvent({ type: 'gift', user: u, diamonds: [1, 5, 20, 100, 500][Math.floor(rng() * 5)], count: 1 });
    g.tick(50);
    g.drainEvents();
  }
  for (const h of g.heroes.values()) assert.ok(Number.isFinite(h.hp) && Number.isFinite(h.atk));
  for (const e of g.enemies) assert.ok(Number.isFinite(e.hp));
  assert.ok(g.globalWave >= 1);
});

test('mapGift ignora eventos intermediários de combo', () => {
  const u = { displayId: 'ana', nickname: 'Ana', avatarThumb: { urlList: ['http://x/a.jpg'] } };
  assert.deepEqual(mapUser(u), { id: 'ana', name: 'Ana', avatar: 'http://x/a.jpg' });
  assert.equal(mapGift({ user: u, gift: { type: 1, diamondCount: 1, name: 'Rosa' }, repeatEnd: 0, repeatCount: 3 }), null);
  const ev = mapGift({ user: u, gift: { type: 1, diamondCount: 1, name: 'Rosa' }, repeatEnd: 1, repeatCount: 3 });
  assert.equal(ev.count, 3);
  assert.equal(ev.diamonds, 1);
  const big = mapGift({ user: u, gift: { type: 2, diamondCount: 500, name: 'Leão' }, repeatEnd: 0, repeatCount: 1 });
  assert.equal(big.diamonds, 500);
});
