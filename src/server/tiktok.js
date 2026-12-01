/**
 * Adaptador da live do TikTok (biblioteca tiktok-live-connector v2).
 * Converte as mensagens do TikTok em eventos normalizados do jogo:
 *   {type:'chat'|'like'|'gift'|'follow'|'share'|'join', user:{id,name,avatar}, ...}
 */
import { EventEmitter } from 'node:events';
import { TikTokLiveConnection, WebcastEvent, ControlEvent } from 'tiktok-live-connector';

/** Extrai {id,name,avatar} do objeto User do TikTok. */
export function mapUser(u) {
  if (!u) return null;
  const id = u.displayId || u.uniqueId || u.id || u.userId;
  if (!id) return null;
  const avatar = u.avatarThumb?.urlList?.[0] ?? u.profilePictureUrl ?? '';
  return { id: String(id), name: u.nickname || u.displayId || String(id), avatar };
}

/**
 * Decide se um evento de presente deve contar agora.
 * Presentes de "combo" (gift.type === 1) disparam vários eventos; só contamos no final (repeatEnd).
 */
export function mapGift(msg) {
  const user = mapUser(msg.user);
  if (!user) return null;
  const streakable = msg.gift?.type === 1 || msg.giftDetails?.giftType === 1;
  if (streakable && !msg.repeatEnd) return null;
  return {
    type: 'gift',
    user,
    count: Math.max(1, msg.repeatCount || 1),
    diamonds: msg.gift?.diamondCount ?? msg.giftDetails?.diamondCount ?? msg.diamondCount ?? 1,
    giftName: msg.gift?.name ?? msg.giftDetails?.giftName ?? msg.giftName ?? 'Presente',
  };
}

export class TikTokSource extends EventEmitter {
  /**
   * @param {string} username  @ do criador (sem @ também funciona)
   * @param {{signApiKey?:string}} [opts]
   */
  constructor(username, opts = {}) {
    super();
    this.username = username.replace(/^@/, '');
    this.opts = opts;
    this.conn = null;
    this.status = 'desconectado';
    this.retryTimer = null;
    this.stopped = false;
  }

  async connect() {
    this.stopped = false;
    const options = { enableExtendedGiftInfo: false };
    if (this.opts.signApiKey) options.signApiKey = this.opts.signApiKey;
    this.conn = new TikTokLiveConnection(this.username, options);
    const c = this.conn;
    const send = (ev) => ev && this.emit('event', ev);

    c.on(WebcastEvent.CHAT, (m) => {
      const user = mapUser(m.user);
      if (user) send({ type: 'chat', user, text: m.content ?? m.comment ?? '' });
    });
    c.on(WebcastEvent.LIKE, (m) => {
      const user = mapUser(m.user);
      if (user) send({ type: 'like', user, count: m.count ?? m.likeCount ?? 1 });
    });
    c.on(WebcastEvent.GIFT, (m) => send(mapGift(m)));
    c.on(WebcastEvent.FOLLOW, (m) => {
      const user = mapUser(m.user);
      if (user) send({ type: 'follow', user });
    });
    c.on(WebcastEvent.SHARE, (m) => {
      const user = mapUser(m.user);
      if (user) send({ type: 'share', user });
    });
    c.on(WebcastEvent.MEMBER, (m) => {
      const user = mapUser(m.user);
      if (user) this.emit('member', user);
    });
    c.on(WebcastEvent.STREAM_END, () => {
      this.setStatus('live encerrada');
    });
    c.on(ControlEvent.DISCONNECTED, () => {
      if (this.stopped) return;
      this.setStatus('reconectando...');
      this.scheduleRetry();
    });
    c.on(ControlEvent.ERROR, (err) => this.emit('log', `Erro TikTok: ${err?.message ?? err}`));

    this.setStatus(`conectando em @${this.username}...`);
    try {
      const state = await c.connect();
      this.setStatus(`conectado em @${this.username} (sala ${state?.roomId ?? '?'})`);
    } catch (err) {
      this.setStatus(`falha: ${err?.message ?? err}`);
      this.scheduleRetry();
    }
  }

  scheduleRetry() {
    if (this.stopped || this.retryTimer) return;
    this.retryTimer = setTimeout(() => {
      this.retryTimer = null;
      try { this.conn?.disconnect(); } catch { /* ignore */ }
      this.connect();
    }, 15000);
  }

  setStatus(s) {
    this.status = s;
    this.emit('status', s);
  }

  disconnect() {
    this.stopped = true;
    clearTimeout(this.retryTimer);
    this.retryTimer = null;
    try { this.conn?.disconnect(); } catch { /* ignore */ }
    this.setStatus('desconectado');
  }
}
