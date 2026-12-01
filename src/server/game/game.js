/**
 * Reinos da Live — núcleo da simulação (server-authoritative).
 *
 * Não faz I/O: recebe eventos normalizados da live (chat, like, gift, follow,
 * share), avança o tempo via tick(dt) e expõe snapshot() + drainEvents() para
 * o overlay. RNG, store e config são injetados para que seja testável.
 */

/** @typedef {{id:string, name:string, avatar?:string}} LiveUser */
/**
 * @typedef {Object} LiveEvent
 * @property {'chat'|'like'|'gift'|'follow'|'share'|'join'} type
 * @property {LiveUser} user
 * @property {string} [text]       chat
 * @property {number} [count]      like count / gift repeat count
 * @property {number} [diamonds]   gift: diamantes por unidade
 * @property {string} [giftName]
 */

/** Remove acentos e normaliza para comparação de comandos. */
export function normalizeText(text) {
  return String(text ?? '')
    .normalize('NFD')
    .replace(/[̀-ͯ]/g, '')
    .toLowerCase()
    .trim();
}

/** XP necessário para sair do nível `level`. */
export function xpToNext(level, prog) {
  return Math.round(prog.xp_base * Math.pow(level, prog.xp_exponent));
}

/** Custo em ouro para subir do tier de equipamento `tier` para `tier+1`. */
export function gearCost(tier, prog) {
  return Math.round(prog.gear_cost_base * Math.pow(prog.gear_cost_mult, tier));
}

/** Estatísticas efetivas de um herói (nível + equipamento). */
export function heroStats(cls, level, gearTier, cfg) {
  const base = cfg.classes[cls];
  const p = cfg.progression;
  const gear = 1 + p.gear_bonus_per_tier * gearTier;
  return {
    maxHp: Math.round(base.hp * (1 + p.hp_per_level * (level - 1)) * gear),
    atk: base.atk * (1 + p.atk_per_level * (level - 1)) * gear,
    attackMs: base.attack_ms,
  };
}

/** Escala de dificuldade para o índice global de onda (1-based) e ciclo. */
export function waveScale(globalWave, cycle, cfg) {
  const e = cfg.enemies;
  const cycleMult = Math.pow(e.cycle_difficulty_mult, cycle);
  return {
    hp: e.base_hp * Math.pow(e.hp_growth_per_wave, globalWave - 1) * cycleMult,
    atk: e.base_atk * Math.pow(e.atk_growth_per_wave, globalWave - 1) * cycleMult,
  };
}

/** Escolhe o tier de presente para um total de diamantes. */
export function giftTier(totalDiamonds, cfg) {
  const tiers = [...cfg.gifts.tiers].sort((a, b) => b.min_diamonds - a.min_diamonds);
  return tiers.find((t) => totalDiamonds >= t.min_diamonds) ?? null;
}

export class Game {
  /**
   * @param {Object} opts
   * @param {Object} opts.config  conteúdo de assets/data/game_config.json
   * @param {() => number} [opts.rng]  gerador [0,1)
   * @param {{load(id:string):Object|undefined, save(p:Object):void}} [opts.store]
   */
  constructor({ config, rng = Math.random, store = null }) {
    this.cfg = config;
    this.rng = rng;
    this.store = store;
    this.time = 0;
    /** @type {Map<string, Object>} heróis ativos (ordem de entrada) */
    this.heroes = new Map();
    /** @type {string[]} fila de espera quando o grupo está cheio */
    this.reserve = [];
    this.reserveUsers = new Map();
    this.enemies = [];
    this.nextEnemyId = 1;
    this.zoneIndex = 0;
    this.cycle = 0;
    this.wave = 0;
    this.rage = 0;
    this.rageUntil = 0;
    this.shareBuffUntil = 0;
    this.dragon = null;
    this.wipeUntil = 0;
    this.waveDelayUntil = 0;
    this.events = [];
    this.session = { damage: new Map(), likes: 0, diamonds: 0, bossKills: 0 };
    this.feed = [];
    this.startWave();
  }

  // ───────────────────────────── helpers ─────────────────────────────

  get zone() {
    return this.cfg.zones[this.zoneIndex];
  }

  get globalWave() {
    return this.zoneIndex * this.cfg.enemies.waves_per_zone + this.wave;
  }

  emit(ev) {
    this.events.push(ev);
  }

  /** Retorna e limpa os eventos visuais acumulados desde a última chamada. */
  drainEvents() {
    const out = this.events;
    this.events = [];
    return out;
  }

  pushFeed(text, color = '#fff') {
    this.feed.unshift({ text, color, t: this.time });
    this.feed.length = Math.min(this.feed.length, 6);
  }

  announce(text, color = '#ffd54a', big = false) {
    this.emit({ t: 'announce', text, color, big });
  }

  aliveHeroes() {
    return [...this.heroes.values()].filter((h) => !h.dead);
  }

  aliveEnemies() {
    return this.enemies.filter((e) => e.hp > 0);
  }

  pick(arr) {
    return arr[Math.floor(this.rng() * arr.length)];
  }

  damageMult() {
    let m = 1;
    if (this.time < this.rageUntil) m *= this.cfg.crowd.rage_damage_mult;
    if (this.time < this.shareBuffUntil) m *= this.cfg.crowd.share_buff_mult;
    return m;
  }

  // ───────────────────────────── heroes ─────────────────────────────

  /** Cria/recupera o herói de um usuário. Retorna o herói ativo ou null se foi para a fila. */
  join(user, cls = null) {
    if (this.heroes.has(user.id)) {
      const h = this.heroes.get(user.id);
      h.lastSeen = this.time;
      if (user.avatar) h.avatar = user.avatar;
      if (cls && cls !== h.cls) this.changeClass(h, cls);
      return h;
    }
    if (this.heroes.size >= this.cfg.party.max_active_heroes) {
      if (!this.reserveUsers.has(user.id)) {
        this.reserve.push(user.id);
        this.reserveUsers.set(user.id, { user, cls });
        this.pushFeed(`${user.name} entrou na fila (#${this.reserve.length})`, '#9ad');
      }
      return null;
    }
    const saved = this.store?.load(user.id);
    const classes = Object.keys(this.cfg.classes);
    const chosen = cls ?? saved?.cls ?? this.pick(classes);
    const h = {
      id: user.id,
      name: user.name || saved?.name || 'Herói',
      avatar: user.avatar || saved?.avatar || '',
      cls: chosen,
      level: saved?.level ?? 1,
      xp: saved?.xp ?? 0,
      gold: saved?.gold ?? 0,
      gear: saved?.gear ?? 0,
      totalDamage: saved?.totalDamage ?? 0,
      kills: saved?.kills ?? 0,
      bossKills: saved?.bossKills ?? 0,
      dead: false,
      deadUntil: 0,
      nextAttack: this.time + this.rng() * 600,
      powerReadyAt: 0,
      skillReadyAt: 0,
      tauntUntil: 0,
      lastSeen: this.time,
    };
    this.recalc(h, true);
    this.heroes.set(h.id, h);
    this.emit({ t: 'join', id: h.id, name: h.name, cls: h.cls });
    this.pushFeed(`${h.name} entrou como ${this.cfg.classes[h.cls].label} Nv.${h.level}`, this.cfg.classes[h.cls].color);
    this.persist(h);
    return h;
  }

  recalc(h, fullHeal = false) {
    const s = heroStats(h.cls, h.level, h.gear, this.cfg);
    const ratio = h.maxHp ? h.hp / h.maxHp : 1;
    h.maxHp = s.maxHp;
    h.atk = s.atk;
    h.attackMs = s.attackMs;
    h.hp = fullHeal ? s.maxHp : Math.max(h.dead ? 0 : 1, Math.round(s.maxHp * ratio));
  }

  changeClass(h, cls) {
    h.cls = cls;
    this.recalc(h);
    this.emit({ t: 'class', id: h.id, cls });
    this.pushFeed(`${h.name} virou ${this.cfg.classes[cls].label}`, this.cfg.classes[cls].color);
    this.persist(h);
  }

  removeHero(id) {
    const h = this.heroes.get(id);
    if (!h) return;
    this.persist(h);
    this.heroes.delete(id);
    this.emit({ t: 'leave', id });
    this.promoteReserve();
  }

  promoteReserve() {
    while (this.heroes.size < this.cfg.party.max_active_heroes && this.reserve.length) {
      const id = this.reserve.shift();
      const entry = this.reserveUsers.get(id);
      this.reserveUsers.delete(id);
      if (entry) this.join(entry.user, entry.cls);
    }
  }

  persist(h) {
    if (!this.store) return;
    this.store.save({
      id: h.id, name: h.name, avatar: h.avatar, cls: h.cls, level: h.level, xp: h.xp,
      gold: h.gold, gear: h.gear, totalDamage: Math.round(h.totalDamage), kills: h.kills, bossKills: h.bossKills,
    });
  }

  gainXp(h, amount) {
    h.xp += amount;
    let leveled = false;
    while (h.xp >= xpToNext(h.level, this.cfg.progression)) {
      h.xp -= xpToNext(h.level, this.cfg.progression);
      h.level += 1;
      leveled = true;
    }
    if (leveled) {
      this.recalc(h, true);
      this.emit({ t: 'levelup', id: h.id, level: h.level });
      this.pushFeed(`⭐ ${h.name} subiu para Nv.${h.level}!`, '#ffd54a');
    }
  }

  /** Compra o próximo tier de equipamento se houver ouro. */
  tryUpgrade(h) {
    const p = this.cfg.progression;
    if (h.gear >= p.max_gear_tier) return false;
    const cost = gearCost(h.gear, p);
    if (h.gold < cost) {
      this.emit({ t: 'toast', id: h.id, text: `💰 ${h.gold}/${cost}` });
      return false;
    }
    h.gold -= cost;
    h.gear += 1;
    this.recalc(h);
    this.emit({ t: 'upgrade', id: h.id, gear: h.gear });
    this.pushFeed(`🛡️ ${h.name} equipou tier +${h.gear}`, '#7fd3ff');
    this.persist(h);
    return true;
  }

  healHero(h, amount) {
    if (h.dead) return;
    const before = h.hp;
    h.hp = Math.min(h.maxHp, h.hp + Math.round(amount));
    if (h.hp > before) this.emit({ t: 'heal', to: h.id, amt: h.hp - before });
  }

  reviveHero(h, hpPercent = 0.5) {
    if (!h.dead) return;
    h.dead = false;
    h.hp = Math.max(1, Math.round(h.maxHp * hpPercent));
    h.nextAttack = this.time + 300;
    this.emit({ t: 'revive', id: h.id });
  }

  // ───────────────────────────── combate ─────────────────────────────

  /** Aplica dano a um inimigo creditando o herói `src` (opcional). */
  hitEnemy(enemy, raw, src, kind = 'basic') {
    if (!enemy || enemy.hp <= 0) return 0;
    let amt = raw * this.damageMult();
    let crit = false;
    if (src && kind !== 'like' && this.rng() < this.cfg.skills.crit_chance) {
      amt *= this.cfg.skills.crit_mult;
      crit = true;
    }
    amt = Math.max(1, Math.round(amt));
    enemy.hp = Math.max(0, enemy.hp - amt);
    this.emit({ t: 'hit', from: src ? src.id : null, to: enemy.id, amt, crit, kind });
    if (src) {
      src.totalDamage += amt;
      this.session.damage.set(src.id, (this.session.damage.get(src.id) ?? 0) + amt);
    }
    if (enemy.hp <= 0) this.killEnemy(enemy, src);
    return amt;
  }

  killEnemy(enemy, killer) {
    const e = this.cfg.enemies;
    const mult = enemy.boss ? e.boss_reward_mult : 1;
    const scale = 1 + this.globalWave * 0.1;
    const xp = Math.round(e.xp_per_kill * mult * scale);
    const gold = Math.round(e.gold_per_kill * mult * scale);
    this.emit({ t: 'kill', id: enemy.id, boss: enemy.boss });
    if (killer) {
      killer.kills += 1;
      if (enemy.boss) killer.bossKills += 1;
      killer.gold += gold;
      this.gainXp(killer, xp);
    }
    for (const h of this.heroes.values()) {
      if (h === killer || h.dead) continue;
      this.gainXp(h, xp * this.cfg.progression.party_xp_share);
      h.gold += Math.round(gold * this.cfg.progression.party_xp_share);
    }
    if (enemy.boss) {
      this.session.bossKills += 1;
      this.announce(`👑 ${enemy.name} DERROTADO${killer ? ` por ${killer.name}` : ''}!`, '#ffd54a', true);
    }
  }

  frontEnemy() {
    return this.enemies.find((en) => en.hp > 0) ?? null;
  }

  heroAttack(h) {
    const target = this.frontEnemy();
    if (!target) return;
    this.hitEnemy(target, h.atk, h, 'basic');
  }

  powerStrike(h) {
    if (h.dead || this.time < h.powerReadyAt) return false;
    const target = this.frontEnemy();
    if (!target) return false;
    h.powerReadyAt = this.time + this.cfg.skills.power_strike_cooldown_ms;
    this.hitEnemy(target, h.atk * this.cfg.skills.power_strike_mult, h, 'power');
    return true;
  }

  useSkill(h) {
    const s = this.cfg.skills;
    if (h.dead || this.time < h.skillReadyAt) return false;
    const alive = this.aliveEnemies();
    if (h.cls !== 'clerigo' && !alive.length) return false;
    h.skillReadyAt = this.time + s.skill_cooldown_ms;
    this.emit({ t: 'skill', id: h.id, cls: h.cls, name: this.cfg.classes[h.cls].skill });
    switch (h.cls) {
      case 'guerreiro':
        h.tauntUntil = this.time + s.warrior_taunt_ms;
        this.hitEnemy(alive[0], h.atk * s.warrior_skill_mult, h, 'skill');
        break;
      case 'mago':
        for (const en of alive) this.hitEnemy(en, h.atk * s.mage_skill_mult, h, 'skill');
        break;
      case 'arqueiro':
        for (let i = 0; i < s.archer_skill_hits; i++) {
          const pool = this.aliveEnemies();
          if (!pool.length) break;
          this.hitEnemy(this.pick(pool), h.atk * s.archer_skill_mult, h, 'skill');
        }
        break;
      case 'clerigo': {
        for (const ally of this.aliveHeroes()) this.healHero(ally, ally.maxHp * s.cleric_heal_percent);
        const fallen = [...this.heroes.values()].find((x) => x.dead);
        if (fallen) this.reviveHero(fallen, s.cleric_heal_percent);
        break;
      }
      default:
        break;
    }
    return true;
  }

  enemyAttack(enemy) {
    const alive = this.aliveHeroes();
    if (!alive.length) return;
    const taunters = alive.filter((h) => this.time < h.tauntUntil);
    const n = enemy.boss ? this.cfg.enemies.boss_targets : 1;
    for (let i = 0; i < n; i++) {
      const pool = taunters.length ? taunters : this.aliveHeroes();
      if (!pool.length) break;
      const target = this.pick(pool);
      let amt = enemy.atk;
      if (this.time < target.tauntUntil) amt *= 1 - this.cfg.skills.warrior_taunt_damage_reduction;
      amt = Math.max(1, Math.round(amt));
      target.hp = Math.max(0, target.hp - amt);
      this.emit({ t: 'ehit', from: enemy.id, to: target.id, amt });
      if (target.hp <= 0) {
        target.dead = true;
        target.deadUntil = this.time + this.cfg.party.revive_seconds * 1000;
        this.emit({ t: 'death', id: target.id });
      }
    }
  }

  // ───────────────────────────── ondas ─────────────────────────────

  startWave() {
    const e = this.cfg.enemies;
    this.wave += 1;
    if (this.wave > e.waves_per_zone) {
      this.wave = 1;
      this.zoneIndex += 1;
      if (this.zoneIndex >= this.cfg.zones.length) {
        this.zoneIndex = 0;
        this.cycle += 1;
        this.announce(`🌀 NOVO CICLO ${this.cycle + 1}! Os monstros ficaram mais fortes!`, '#ff6bd6', true);
      }
      this.announce(`🗺️ Nova região: ${this.zone.name}`, '#7fd3ff', true);
    }
    const scale = waveScale(this.globalWave, this.cycle, this.cfg);
    const party = Math.max(1, this.heroes.size);
    const partyMult = 1 + e.party_hp_scale * (party - 1);
    this.enemies = [];
    if (this.wave === e.waves_per_zone) {
      const [name, emoji] = this.zone.boss;
      const hp = Math.round(scale.hp * e.boss_hp_mult * partyMult);
      this.enemies.push({ id: `e${this.nextEnemyId++}`, name, emoji, hp, maxHp: hp, atk: scale.atk * e.boss_atk_mult, boss: true, nextAttack: this.time + 1500 });
      this.announce(`⚠️ CHEFE: ${name}!`, '#ff5252', true);
    } else {
      const count = Math.min(e.max_count, e.min_count + Math.floor(this.wave / 2) + Math.floor(party / 6));
      for (let i = 0; i < count; i++) {
        const [name, emoji] = this.pick(this.zone.enemies);
        const hp = Math.round(scale.hp * (0.8 + this.rng() * 0.4) * (1 + (partyMult - 1) / 2));
        this.enemies.push({ id: `e${this.nextEnemyId++}`, name, emoji, hp, maxHp: hp, atk: scale.atk, boss: false, nextAttack: this.time + 800 + this.rng() * e.attack_ms });
      }
    }
    this.emit({ t: 'wave', wave: this.wave, zone: this.zone.name });
  }

  wipe() {
    this.announce('💀 O grupo caiu! Recuando para o início da região...', '#ff5252', true);
    this.wave = 0;
    this.enemies = [];
    this.wipeUntil = this.time + this.cfg.party.wipe_respawn_seconds * 1000;
  }

  // ───────────────────────────── entrada da live ─────────────────────────────

  /** Classifica um comentário em comando. */
  parseCommand(text) {
    const c = this.cfg.commands;
    const norm = normalizeText(text);
    const first = norm.split(/\s+/)[0] ?? '';
    const words = norm.split(/\s+/);
    for (const w of words) {
      const cls = c.class_aliases[w.replace(/^!/, '')];
      if (cls) return { cmd: 'class', cls };
    }
    if (c.attack.includes(first)) return { cmd: 'attack' };
    if (c.skill.includes(first)) return { cmd: 'skill' };
    if (c.upgrade.includes(first)) return { cmd: 'upgrade' };
    if (c.status.includes(first)) return { cmd: 'status' };
    if (c.join.includes(first)) return { cmd: 'join' };
    return { cmd: 'chat' };
  }

  /** Ponto de entrada único para eventos da live. */
  handleEvent(ev) {
    if (!ev?.user?.id) return;
    const user = { id: String(ev.user.id), name: ev.user.name || 'Anônimo', avatar: ev.user.avatar || '' };
    const existing = this.heroes.get(user.id);
    if (existing) existing.lastSeen = this.time;

    switch (ev.type) {
      case 'join':
        this.join(user);
        break;
      case 'chat':
        this.handleChat(user, ev.text ?? '');
        break;
      case 'like':
        this.handleLike(user, Math.max(1, ev.count ?? 1));
        break;
      case 'gift':
        this.handleGift(user, ev);
        break;
      case 'follow': {
        const h = this.join(user);
        if (h) {
          this.reviveHero(h, 1);
          this.healHero(h, h.maxHp * this.cfg.crowd.follow_potion_heal_percent);
          h.gold += this.cfg.crowd.follow_gold;
        }
        this.announce(`💖 ${user.name} seguiu! Poção + ${this.cfg.crowd.follow_gold} ouro`, '#ff7eb6');
        break;
      }
      case 'share':
        this.join(user);
        this.shareBuffUntil = this.time + this.cfg.crowd.share_buff_ms;
        this.announce(`📣 ${user.name} compartilhou! Grupo +${Math.round((this.cfg.crowd.share_buff_mult - 1) * 100)}% dano`, '#7fd3ff');
        break;
      default:
        break;
    }
  }

  handleChat(user, text) {
    const { cmd, cls } = this.parseCommand(text);
    let h = this.heroes.get(user.id);
    const wantsJoin = cmd !== 'chat' || this.cfg.party.auto_join_on_comment;
    if (!h && wantsJoin) h = this.join(user, cmd === 'class' ? cls : null);
    if (!h) return;
    switch (cmd) {
      case 'class':
        if (h.cls !== cls) this.changeClass(h, cls);
        break;
      case 'attack':
        this.powerStrike(h);
        break;
      case 'skill':
        this.useSkill(h);
        break;
      case 'upgrade':
        this.tryUpgrade(h);
        break;
      case 'status':
        this.emit({ t: 'toast', id: h.id, text: `Nv.${h.level} 💰${h.gold} 🛡️+${h.gear} ☠️${h.kills}` });
        break;
      default:
        break;
    }
  }

  handleLike(user, count) {
    this.session.likes += count;
    const target = this.frontEnemy();
    const scale = waveScale(this.globalWave, this.cycle, this.cfg);
    const h = this.heroes.get(user.id);
    if (target) {
      const dmg = this.cfg.crowd.like_damage * count * Math.max(1, scale.hp / this.cfg.enemies.base_hp / 4);
      this.hitEnemy(target, dmg, h ?? null, 'like');
    }
    if (this.time >= this.rageUntil) {
      this.rage = Math.min(100, this.rage + this.cfg.crowd.rage_per_like * count);
      if (this.rage >= 100) {
        this.rage = 0;
        this.rageUntil = this.time + this.cfg.crowd.rage_duration_ms;
        this.announce(`🔥 FÚRIA DA TORCIDA! Dano x${this.cfg.crowd.rage_damage_mult}!`, '#ff7043', true);
      }
    }
  }

  handleGift(user, ev) {
    const count = Math.max(1, ev.count ?? 1);
    const total = Math.max(1, (ev.diamonds ?? 1) * count);
    this.session.diamonds += total;
    const g = this.cfg.gifts;
    const h = this.join(user);
    if (h) {
      h.gold += total * g.gold_per_diamond;
      this.gainXp(h, total * g.xp_per_diamond);
      this.reviveHero(h, 1);
    }
    const tier = giftTier(total, this.cfg);
    if (!tier) return;
    this.emit({ t: 'gift', name: user.name, avatar: user.avatar, gift: ev.giftName ?? 'Presente', count, diamonds: total, effect: tier.effect, label: tier.label });
    this.pushFeed(`🎁 ${user.name}: ${ev.giftName ?? 'Presente'} x${count} → ${tier.label}`, '#ff7eb6');
    switch (tier.effect) {
      case 'heal':
        if (h) this.healHero(h, h.maxHp);
        for (const ally of this.aliveHeroes()) this.healHero(ally, ally.maxHp * 0.2);
        break;
      case 'revive':
        for (const ally of this.heroes.values()) this.reviveHero(ally, 1);
        for (const ally of this.aliveHeroes()) this.healHero(ally, ally.maxHp);
        break;
      case 'meteor': {
        const dmg = total * g.meteor_damage_per_diamond * (1 + this.globalWave * 0.15);
        for (const en of this.aliveEnemies()) this.hitEnemy(en, dmg, h, 'meteor');
        break;
      }
      case 'dragon':
        this.dragon = { owner: user.name, ownerId: user.id, until: this.time + g.dragon_duration_ms, nextAttack: this.time };
        break;
      case 'legendary': {
        for (const en of this.aliveEnemies()) {
          const dmg = en.boss ? en.maxHp * 0.35 : en.hp;
          this.hitEnemy(en, dmg / this.damageMult(), h, 'meteor');
        }
        for (const ally of this.heroes.values()) this.reviveHero(ally, 1);
        if (h && h.gear < this.cfg.progression.max_gear_tier) {
          h.gear += 1;
          this.recalc(h, true);
          this.emit({ t: 'upgrade', id: h.id, gear: h.gear });
        }
        break;
      }
      default:
        break;
    }
    if (h) this.persist(h);
  }

  // ───────────────────────────── loop ─────────────────────────────

  /** Avança a simulação em `dt` milissegundos. */
  tick(dt) {
    this.time += dt;

    if (this.wipeUntil) {
      if (this.time >= this.wipeUntil) {
        this.wipeUntil = 0;
        for (const h of this.heroes.values()) {
          h.dead = false;
          h.hp = h.maxHp;
        }
        this.startWave();
      }
      return;
    }

    // revive automático + expulsão por inatividade
    const idleMs = this.cfg.party.idle_kick_minutes * 60000;
    for (const h of [...this.heroes.values()]) {
      if (h.dead && this.time >= h.deadUntil) this.reviveHero(h, 0.5);
      if (this.time - h.lastSeen > idleMs) this.removeHero(h.id);
    }

    // heróis atacam
    for (const h of this.heroes.values()) {
      if (h.dead || this.time < h.nextAttack) continue;
      h.nextAttack = this.time + h.attackMs;
      this.heroAttack(h);
    }

    // dragão aliado
    if (this.dragon) {
      if (this.time >= this.dragon.until) {
        this.dragon = null;
      } else if (this.time >= this.dragon.nextAttack) {
        this.dragon.nextAttack = this.time + this.cfg.gifts.dragon_attack_ms;
        const t = this.frontEnemy();
        const owner = this.heroes.get(this.dragon.ownerId) ?? null;
        const scale = waveScale(this.globalWave, this.cycle, this.cfg);
        if (t) this.hitEnemy(t, scale.atk * this.cfg.gifts.dragon_atk_mult / 6, owner, 'dragon');
      }
    }

    // inimigos atacam
    for (const en of this.enemies) {
      if (en.hp <= 0 || this.time < en.nextAttack) continue;
      en.nextAttack = this.time + this.cfg.enemies.attack_ms * (en.boss ? 1.2 : 1);
      this.enemyAttack(en);
    }

    if (this.heroes.size > 0 && this.aliveHeroes().length === 0) {
      this.wipe();
      return;
    }

    // próxima onda
    if (!this.aliveEnemies().length) {
      if (!this.waveDelayUntil) this.waveDelayUntil = this.time + 1500;
      else if (this.time >= this.waveDelayUntil) {
        this.waveDelayUntil = 0;
        this.startWave();
      }
    }
  }

  /** Persiste todos os heróis ativos. */
  saveAll() {
    for (const h of this.heroes.values()) this.persist(h);
  }

  /** Estado compacto para o overlay. */
  snapshot() {
    const cls = this.cfg.classes;
    const lb = [...this.session.damage.entries()]
      .sort((a, b) => b[1] - a[1])
      .slice(0, 5)
      .map(([id, dmg]) => {
        const h = this.heroes.get(id);
        return { id, name: h?.name ?? '?', dmg, level: h?.level ?? 0 };
      });
    return {
      time: this.time,
      zone: this.zone.name,
      bg: this.zone.bg,
      zoneIndex: this.zoneIndex,
      cycle: this.cycle,
      wave: this.wave,
      wavesPerZone: this.cfg.enemies.waves_per_zone,
      rage: this.rage,
      rageLeft: Math.max(0, this.rageUntil - this.time),
      shareLeft: Math.max(0, this.shareBuffUntil - this.time),
      dragonLeft: this.dragon ? Math.max(0, this.dragon.until - this.time) : 0,
      dragonOwner: this.dragon?.owner ?? null,
      wiped: this.wipeUntil > 0,
      reserve: this.reserve.length,
      session: { likes: this.session.likes, diamonds: this.session.diamonds, bossKills: this.session.bossKills },
      leaderboard: lb,
      feed: this.feed.map((f) => ({ text: f.text, color: f.color })),
      heroes: [...this.heroes.values()].map((h) => ({
        id: h.id, name: h.name, avatar: h.avatar, cls: h.cls, icon: cls[h.cls].icon, color: cls[h.cls].color,
        level: h.level, hp: h.hp, maxHp: h.maxHp, dead: h.dead, gear: h.gear,
        taunt: this.time < h.tauntUntil,
        skillReady: this.time >= h.skillReadyAt,
      })),
      enemies: this.enemies.map((e) => ({ id: e.id, name: e.name, emoji: e.emoji, hp: e.hp, maxHp: e.maxHp, boss: e.boss })),
    };
  }
}
