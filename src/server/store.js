/**
 * Persistência simples dos jogadores em JSON (progresso MMO entre lives).
 * Gravação em lote via flush() para não bloquear o loop a cada evento.
 */
import fs from 'node:fs';
import path from 'node:path';

export class JsonStore {
  /** @param {string} file caminho do arquivo de save */
  constructor(file) {
    this.file = file;
    this.players = {};
    this.dirty = false;
    try {
      this.players = JSON.parse(fs.readFileSync(file, 'utf8')).players ?? {};
    } catch {
      this.players = {};
    }
  }

  /** @param {string} id */
  load(id) {
    return this.players[id];
  }

  /** @param {{id:string}} p */
  save(p) {
    this.players[p.id] = { ...this.players[p.id], ...p, updatedAt: Date.now() };
    this.dirty = true;
  }

  /** Top jogadores de todos os tempos por nível e dano. */
  top(n = 10) {
    return Object.values(this.players)
      .sort((a, b) => b.level - a.level || b.totalDamage - a.totalDamage)
      .slice(0, n)
      .map(({ id, name, level, cls, totalDamage, bossKills }) => ({ id, name, level, cls, totalDamage, bossKills }));
  }

  /** Grava em disco se houve mudança (escrita atômica). */
  flush() {
    if (!this.dirty) return;
    fs.mkdirSync(path.dirname(this.file), { recursive: true });
    const tmp = `${this.file}.tmp`;
    fs.writeFileSync(tmp, JSON.stringify({ version: 1, players: this.players }));
    fs.renameSync(tmp, this.file);
    this.dirty = false;
  }
}
