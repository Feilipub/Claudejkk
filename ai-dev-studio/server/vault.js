// Owner authentication and the encrypted credential vault.
//
// One owner passphrase does two jobs: it logs the owner in, and it derives the
// key that encrypts every stored credential (AES-256-GCM, key from scrypt).
// The derived key lives only in memory. After a restart the vault is locked
// until the owner logs in again, and nothing on disk can decrypt it alone.
import crypto from 'node:crypto';
import path from 'node:path';
import { HOME, readJson, writeJson, registerSecret } from './util.js';

const FILE = path.join(HOME, 'vault.json');
const SCRYPT = { N: 1 << 15, r: 8, p: 1, maxmem: 128 * 1024 * 1024 };

let key = null; // Buffer(32) while unlocked

function load() { return readJson(FILE, null); }

function derive(passphrase, salt) {
  const buf = crypto.scryptSync(passphrase.normalize('NFKC'), salt, 64, SCRYPT);
  return { key: buf.subarray(0, 32), verifier: crypto.createHash('sha256').update(buf.subarray(32)).digest('hex') };
}

export const vault = {
  exists: () => !!load(),
  unlocked: () => !!key,

  /** First run: create the owner. Refuses when an owner already exists. */
  setup(passphrase) {
    if (load()) throw new Error('O dono já foi configurado.');
    if (typeof passphrase !== 'string' || passphrase.length < 8) throw new Error('A senha precisa de pelo menos 8 caracteres.');
    const salt = crypto.randomBytes(16);
    const d = derive(passphrase, salt);
    writeJson(FILE, { v: 1, salt: salt.toString('hex'), verifier: d.verifier, items: {} });
    key = d.key;
  },

  /** Returns true and unlocks the vault when the passphrase is right. */
  unlock(passphrase) {
    const f = load();
    if (!f || typeof passphrase !== 'string') return false;
    const d = derive(passphrase, Buffer.from(f.salt, 'hex'));
    const ok = crypto.timingSafeEqual(Buffer.from(d.verifier, 'hex'), Buffer.from(f.verifier, 'hex'));
    if (!ok) return false;
    key = d.key;
    // Register every stored secret for redaction as soon as the vault opens.
    for (const name of Object.keys(f.items)) { try { this.get(name); } catch { /* damaged entry */ } }
    return true;
  },

  lock() { key = null; },

  has(name) { const f = load(); return !!(f && f.items[name]); },

  set(name, value) {
    if (!key) throw new Error('Cofre bloqueado. Entre com a senha do dono.');
    const f = load();
    const iv = crypto.randomBytes(12);
    const c = crypto.createCipheriv('aes-256-gcm', key, iv);
    c.setAAD(Buffer.from(name));
    const ct = Buffer.concat([c.update(String(value), 'utf8'), c.final()]);
    f.items[name] = { iv: iv.toString('hex'), tag: c.getAuthTag().toString('hex'), ct: ct.toString('hex'), at: new Date().toISOString() };
    writeJson(FILE, f);
    registerSecret(String(value));
  },

  get(name) {
    if (!key) throw new Error('Cofre bloqueado. Entre com a senha do dono.');
    const it = load()?.items[name];
    if (!it) return null;
    const d = crypto.createDecipheriv('aes-256-gcm', key, Buffer.from(it.iv, 'hex'));
    d.setAAD(Buffer.from(name));
    d.setAuthTag(Buffer.from(it.tag, 'hex'));
    const value = Buffer.concat([d.update(Buffer.from(it.ct, 'hex')), d.final()]).toString('utf8');
    registerSecret(value);
    return value;
  },

  delete(name) {
    const f = load();
    if (f && f.items[name]) { delete f.items[name]; writeJson(FILE, f); }
  },

  /** What the UI may show about a stored secret: never the value. */
  describe(name) {
    const it = load()?.items[name];
    if (!it) return null;
    let hint = null;
    if (key) { try { const v = this.get(name); hint = v.length > 8 ? `…${v.slice(-4)}` : '…'; } catch { /* unreadable */ } }
    return { savedAt: it.at, hint };
  },
};
