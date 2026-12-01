/**
 * Simulador de espectadores — gera comentários, likes e presentes falsos para
 * testar o overlay sem estar ao vivo.
 */
const NAMES = ['Lucas', 'Ana', 'Pedro', 'Julia', 'Mateus', 'Bia', 'Gabriel', 'Larissa', 'Rafa', 'Duda',
  'Thiago', 'Camila', 'Leo', 'Manu', 'Enzo', 'Sofia', 'Davi', 'Lara', 'Caio', 'Yasmin', 'Bruno', 'Clara',
  'Igor', 'Helena', 'Vini', 'Alice', 'Joao', 'Livia', 'Nico', 'Mel', 'Gui', 'Isa'];
const CHATS = ['a', 'a', 'a', 'atacar', '1', 's', 'skill', 'mago', 'guerreiro', 'arqueiro', 'clerigo',
  'upgrade', 'kkkkk', 'bora!!', 'vamo time', 'status', 'entrar'];
const GIFTS = [['Rosa', 1], ['Rosa', 1], ['Rosa', 1], ['TikTok', 1], ['Dedo do meio', 5], ['Perfume', 20],
  ['Donut', 30], ['Chapéu', 99], ['Galáxia', 1000], ['Leão', 500]];

export class Simulator {
  /**
   * @param {(ev:Object)=>void} sink recebe eventos normalizados
   * @param {{rng?:()=>number, viewers?:number}} [opts]
   */
  constructor(sink, { rng = Math.random, viewers = 18 } = {}) {
    this.sink = sink;
    this.rng = rng;
    this.viewers = NAMES.slice(0, viewers).map((n, i) => ({ id: `sim_${i}`, name: n, avatar: '' }));
    this.timer = null;
  }

  get running() {
    return !!this.timer;
  }

  pick(a) {
    return a[Math.floor(this.rng() * a.length)];
  }

  step() {
    const u = this.pick(this.viewers);
    const r = this.rng();
    if (r < 0.62) this.sink({ type: 'chat', user: u, text: this.pick(CHATS) });
    else if (r < 0.92) this.sink({ type: 'like', user: u, count: 1 + Math.floor(this.rng() * 15) });
    else if (r < 0.985) {
      const [giftName, diamonds] = this.pick(GIFTS);
      this.sink({ type: 'gift', user: u, giftName, diamonds, count: 1 + Math.floor(this.rng() * 3) });
    } else if (r < 0.993) this.sink({ type: 'follow', user: u });
    else this.sink({ type: 'share', user: u });
  }

  start(intervalMs = 350) {
    if (this.timer) return;
    this.timer = setInterval(() => this.step(), intervalMs);
  }

  stop() {
    clearInterval(this.timer);
    this.timer = null;
  }
}
