/* =====================================================================
 * sprites.js — todos os sprites do jogo com UM traço só:
 *  - pixel nativo (sem suavização), escala inteira na tela;
 *  - o mesmo contorno escuro de 1 px (#181020) em humanos e criaturas;
 *  - luz vindo de cima (claro em cima, escuro embaixo).
 * Herói, NPCs e as 3 iniciais são desenhados quadro a quadro aqui:
 * 4 direções x 4 quadros de caminhada + poses de parado (respirar,
 * trocar o peso de pé, piscar, olhar para os lados).
 * As 60 criaturas do bestiário vêm do atlas convertido (tools/sprites)
 * e ganham pernas animadas por fatias (ver desenharSelvagem).
 * ===================================================================== */

var CONTORNO = '#181020';

/** Cria um canvas offscreen. */
function novaTela(w, h) {
  var c = document.createElement('canvas');
  c.width = w; c.height = h;
  return c;
}

/** Pincel de pixels sobre um canvas. */
function Pincel(c) {
  var g = c.getContext('2d');
  return {
    g: g,
    r: function (x, y, w, h, cor) { if (w > 0 && h > 0) { g.fillStyle = cor; g.fillRect(x, y, w, h); } },
    p: function (x, y, cor) { g.fillStyle = cor; g.fillRect(x, y, 1, 1); },
    /** Elipse cheia, linha a linha, com luz de cima (claro/base/escuro). */
    e: function (cx, cy, rx, ry, base, claro, escuro) {
      for (var y = -ry; y <= ry; y++) {
        var k = 1 - (y * y) / ((ry + 0.5) * (ry + 0.5));
        if (k <= 0) continue;
        var meia = Math.round(rx * Math.sqrt(k));
        var cor = base;
        if (claro && y < -ry * 0.35) cor = claro;
        if (escuro && y > ry * 0.45) cor = escuro;
        g.fillStyle = cor;
        g.fillRect(cx - meia, cy + y, meia * 2 + 1, 1);
      }
    }
  };
}

/** Aplica o contorno padrão em volta de tudo que for opaco (in-place). */
function contornar(c) {
  var g = c.getContext('2d'), w = c.width, h = c.height;
  var d = g.getImageData(0, 0, w, h), a = d.data, marca = [];
  for (var y = 0; y < h; y++) for (var x = 0; x < w; x++) {
    var i = (y * w + x) * 4;
    if (a[i + 3] > 0) continue;
    if ((x > 0 && a[i - 1] > 0) || (x < w - 1 && a[i + 7] > 0) ||
        (y > 0 && a[i - w * 4 + 3] > 0) || (y < h - 1 && a[i + w * 4 + 3] > 0)) marca.push(i);
  }
  marca.forEach(function (i) { a[i] = 24; a[i + 1] = 16; a[i + 2] = 32; a[i + 3] = 255; });
  g.putImageData(d, 0, 0);
  return c;
}

/** Espelha um canvas na horizontal (direita = esquerda espelhada). */
function espelhar(c) {
  var o = novaTela(c.width, c.height), g = o.getContext('2d');
  g.translate(c.width, 0); g.scale(-1, 1); g.drawImage(c, 0, 0);
  return o;
}

var CACHE_SPR = {};
function cacheSpr(chave, fn) {
  if (!CACHE_SPR[chave]) CACHE_SPR[chave] = fn();
  return CACHE_SPR[chave];
}

/* ------------------------------------------------------------------ *
 * HUMANOS — quadro 20x28, pés em (10, 26)
 * ------------------------------------------------------------------ */

/** Visuais de cada personagem (paletas). */
var VISUAIS = {
  heroi:   {pele:'#e8a878', peleE:'#b87850', cab:'#3a2418', chapeu:'#3cae3c', chapeuC:'#78d860', chapeuE:'#1e6a28',
            jaq:'#3a6ad8', jaqC:'#6a96f0', jaqE:'#1e3c90', cam:'#f4f4f0', calca:'#2c4a80', calcaE:'#1c2e58',
            bota:'#8a4a22', botaE:'#552a10', mochila:'#4c9a3a', mochilaE:'#2a5c22'},
  heroina: {pele:'#c88858', peleE:'#9a6038', cab:'#2a1810', longo:true, chapeu:'#e8c030', chapeuC:'#fff070', chapeuE:'#a07810',
            jaq:'#e04868', jaqC:'#f888a0', jaqE:'#982038', cam:'#f4f4f0', calca:'#2c4a80', calcaE:'#1c2e58',
            bota:'#f0f0f0', botaE:'#9098a8', mochila:'#e8c030', mochilaE:'#a07810'},
  prof:    {pele:'#f0b888', peleE:'#c08858', cab:'#48a040', cabC:'#78d068', espetado:true, oculos:true, jaleco:true,
            jaq:'#f8f8f8', jaqC:'#ffffff', jaqE:'#b8c0d0', cam:'#58a848', calca:'#585868', calcaE:'#383848', calcaLonga:true,
            bota:'#7a4020', botaE:'#4a2410'},
  menino2: {pele:'#a86838', peleE:'#7a4420', cab:'#181010', chapeu:'#e05030', chapeuC:'#ff8860', chapeuE:'#902010',
            jaq:'#f0c040', jaqC:'#fff080', jaqE:'#a87810', cam:'#f4f4f0', calca:'#486030', calcaE:'#2c3c1c',
            bota:'#5a3018', botaE:'#381808'},
  menina:  {pele:'#f0c098', peleE:'#c08860', cab:'#c05828', longo:true,
            jaq:'#40b8b0', jaqC:'#80e8e0', jaqE:'#1c7870', cam:'#f4f4f0', calca:'#e86890', calcaE:'#a03858',
            bota:'#f0f0f0', botaE:'#9098a8'},
  guardia: {pele:'#8a5430', peleE:'#603418', cab:'#101010', longo:true, faixa:'#e8c030',
            jaq:'#2c8a50', jaqC:'#58c078', jaqE:'#145a30', cam:'#e8c030', calca:'#6a4020', calcaE:'#442810', calcaLonga:true,
            bota:'#5a3018', botaE:'#381808'},
  guardiao:{pele:'#d89868', peleE:'#a86840', cab:'#504038', chapeu:'#b07838', chapeuC:'#d8a058', chapeuE:'#704818', aba:true,
            jaq:'#a83830', jaqC:'#d86858', jaqE:'#681810', cam:'#f0e0c0', calca:'#504848', calcaE:'#302828', calcaLonga:true,
            bota:'#5a3018', botaE:'#381808'},
  cinzento:{pele:'#e0a878', peleE:'#b07848', cab:'#202020', capuz:'#686c78', capuzE:'#40444c', mascara:true,
            jaq:'#787c88', jaqC:'#a0a4b0', jaqE:'#484c58', cam:'#30343c', calca:'#383c44', calcaE:'#22252c', calcaLonga:true,
            bota:'#202020', botaE:'#101010'},
  morador: {pele:'#d89868', peleE:'#a86840', cab:'#888078', jaq:'#7a58a8', jaqC:'#a888d0', jaqE:'#4a3070',
            cam:'#f0e0c0', calca:'#4a4038', calcaE:'#2a2420', calcaLonga:true, bota:'#5a3018', botaE:'#381808'},
  lojista: {pele:'#f0c098', peleE:'#c08860', cab:'#d8d0c8', longo:true, jaq:'#e87830', jaqC:'#ffa860', jaqE:'#a04810',
            cam:'#f4f4f0', calca:'#486080', calcaE:'#2c3c58', calcaLonga:true, bota:'#5a3018', botaE:'#381808'}
};

/**
 * Desenha um humano em um quadro 20x28.
 * @param {object} v visual (VISUAIS.x)
 * @param {string} dir 'baixo'|'cima'|'esq'
 * @param {object} po pose {passo:-1|0|1, desce:0|1, braco:-1|0|1, olhar:-1|0|1, pisca:bool, peso:-1|0|1}
 */
function desenharHumano(v, dir, po) {
  var c = novaTela(20, 28), P = Pincel(c);
  var U = po.desce || 0, X = po.peso || 0;
  var L = po.passo === -1 ? 2 : 0, R = po.passo === 1 ? 2 : 0;
  if (po.peso && !po.passo) { if (po.peso > 0) L = 1; else R = 1; }

  if (dir === 'baixo' || dir === 'cima') {
    var costas = dir === 'cima';
    // ---- pernas e botas (cada pé sobe sozinho) ----
    var perna = function (x0, lev, cor) {
      var fim = v.calcaLonga ? v.calca : v.pele;
      P.r(x0, 21 - lev, 3, 2, fim);
      P.r(x0 - (x0 < 10 ? 1 : 0), 23 - lev, 4, 3, v.bota);
      P.r(x0 - (x0 < 10 ? 1 : 0), 25 - lev, 4, 1, v.botaE);
      if (lev) P.r(x0, 21 - lev + 2, 3, lev, cor || v.calcaE);
    };
    perna(6, L);
    perna(11, R);
    // ---- quadril / short ----
    P.r(6 + X, 19 + U, 8, 2, v.calca);
    P.r(6 + X, 20 + U, 8, 1, v.calcaE);
    if (v.jaleco) { P.r(5 + X, 18 + U, 10, 4, v.jaq); P.r(5 + X, 21 + U, 10, 1, v.jaqE); }
    // ---- braços (balançam ao contrário das pernas) ----
    var bE = po.braco === 1 ? 1 : (po.braco === -1 ? -1 : 0);
    P.r(3 + X, 14 + U + bE, 2, 5, v.jaq); P.r(3 + X, 14 + U + bE, 1, 5, v.jaqE);
    P.r(3 + X, 19 + U + bE, 2, 1, v.pele);
    P.r(15 + X, 14 + U - bE, 2, 5, v.jaq); P.r(16 + X, 14 + U - bE, 1, 5, v.jaqE);
    P.r(15 + X, 19 + U - bE, 2, 1, v.pele);
    // ---- tronco ----
    P.r(5 + X, 13 + U, 10, 6, v.jaq);
    P.r(5 + X, 13 + U, 10, 1, v.jaqC);
    P.r(5 + X, 18 + U, 10, 1, v.jaqE);
    if (!costas) {
      P.r(9 + X, 13 + U, 2, 5, v.cam);
      if (v.jaleco) { P.r(9 + X, 13 + U, 2, 3, v.cam); P.r(6 + X, 16 + U, 2, 1, v.jaqE); }
    } else if (v.mochila) {
      P.r(6 + X, 13 + U, 8, 7, v.mochila);
      P.r(6 + X, 13 + U, 8, 1, v.mochilaE);
      P.r(7 + X, 15 + U, 6, 1, v.mochilaE);
      P.r(9 + X, 16 + U, 2, 1, '#e8d070');
    }
    if (!costas && v.mochila) { P.r(6 + X, 13 + U, 1, 4, v.mochilaE); P.r(13 + X, 13 + U, 1, 4, v.mochilaE); }
    // ---- cabeça ----
    var hx = 5 + X, hy = U;
    if (v.longo) { P.r(hx, 5 + hy, 10, 9, v.cab); }
    P.r(hx + 1, 6 + hy, 8, 7, costas ? v.cab : v.pele);
    P.r(hx, 7 + hy, 1, 4, costas ? v.cab : v.peleE);
    P.r(hx + 9, 7 + hy, 1, 4, costas ? v.cab : v.peleE);
    if (!costas) {
      P.r(hx + 1, 12 + hy, 8, 1, v.peleE);
      // olhos (olham para os lados quando parado há um tempo)
      var ox = (po.olhar || 0);
      if (po.pisca) { P.r(hx + 2 + ox, 10 + hy, 2, 1, '#301818'); P.r(hx + 6 + ox, 10 + hy, 2, 1, '#301818'); }
      else {
        P.r(hx + 2 + ox, 8 + hy, 2, 3, '#ffffff'); P.r(hx + 6 + ox, 8 + hy, 2, 3, '#ffffff');
        var pu = ox > 0 ? 1 : (ox < 0 ? 0 : (hx % 2 ? 1 : 0));
        P.r(hx + 2 + ox + (ox ? pu : 1), 8 + hy, 1, 3, '#202040'); P.r(hx + 6 + ox + (ox ? pu : 0), 8 + hy, 1, 3, '#202040');
      }
      if (v.oculos) { P.r(hx + 1, 8 + hy, 4, 1, '#506070'); P.r(hx + 5, 8 + hy, 4, 1, '#506070'); }
      if (v.mascara) { P.r(hx + 1, 11 + hy, 8, 2, '#30343c'); }
      else P.r(hx + 4, 12 + hy, 2, 1, '#a04838');
      P.p(hx + 1, 11 + hy, '#f08878'); P.p(hx + 8, 11 + hy, '#f08878');
    } else {
      P.r(hx + 1, 10 + hy, 8, 3, v.cab);
    }
    // cabelo / chapéu / capuz
    if (v.capuz) {
      P.r(hx, 2 + hy, 10, 5, v.capuz); P.r(hx - 1, 4 + hy, 1, 8, v.capuzE); P.r(hx + 10, 4 + hy, 1, 8, v.capuzE);
      P.r(hx, 2 + hy, 10, 1, v.capuzE);
      if (costas) P.r(hx, 7 + hy, 10, 6, v.capuz);
    } else if (v.chapeu) {
      P.r(hx + 1, 2 + hy, 8, 4, v.chapeu); P.r(hx + 2, 2 + hy, 5, 1, v.chapeuC);
      if (v.aba) P.r(hx - 2, 6 + hy, 14, 1, v.chapeuE);
      else if (!costas) P.r(hx, 6 + hy, 10, 1, v.chapeuE);
      else { P.r(hx + 3, 5 + hy, 4, 1, v.chapeuE); P.p(hx + 4, 6 + hy, '#e8e0c0'); }
      P.r(hx, 7 + hy, 1, 2, v.cab); P.r(hx + 9, 7 + hy, 1, 2, v.cab);
    } else {
      P.r(hx, 3 + hy, 10, 4, v.cab); P.r(hx + 1, 2 + hy, 8, 1, v.cab);
      if (v.cabC) { P.r(hx + 2, 3 + hy, 5, 1, v.cabC); }
      if (v.espetado) { P.p(hx, 2 + hy, v.cab); P.p(hx + 3, 1 + hy, v.cab); P.p(hx + 7, 1 + hy, v.cab); P.p(hx + 9, 2 + hy, v.cab); }
      if (!costas) P.r(hx + 1, 6 + hy, 3, 1, v.cab);
      if (v.faixa) P.r(hx, 5 + hy, 10, 1, v.faixa);
      if (v.longo && costas) P.r(hx + 3, 13 + hy, 4, 3, v.cab);
    }
  } else {
    // ================= LADO (olhando para a esquerda) =================
    // pernas: a de trás (mais escura) e a da frente, uma de cada vez
    var abre = po.passo ? 2 : 0;
    var desenhaPerna = function (dx, lev, perto) {
      var corP = v.calcaLonga ? (perto ? v.calca : v.calcaE) : (perto ? v.pele : v.peleE);
      P.r(8 + dx, 21 - lev, 3, 2 + (lev ? 0 : 0), corP);
      P.r(7 + dx, 23 - lev, 4, 2, perto ? v.bota : v.botaE);
      P.r(7 + dx, 25 - lev, 4, 1, v.botaE);
    };
    if (po.passo === -1) { desenhaPerna(abre, 0, false); desenhaPerna(-abre, 1, true); }
    else if (po.passo === 1) { desenhaPerna(-abre, 1, false); desenhaPerna(abre, 0, true); }
    else { desenhaPerna(1, po.peso > 0 ? 1 : 0, false); desenhaPerna(-1 + (po.peso < 0 ? 0 : 0), po.peso < 0 ? 1 : 0, true); }
    P.r(7, 19 + U, 6, 2, v.calca); P.r(7, 20 + U, 6, 1, v.calcaE);
    if (v.jaleco) { P.r(6, 18 + U, 8, 4, v.jaq); P.r(6, 21 + U, 8, 1, v.jaqE); }
    if (v.mochila) { P.r(13, 13 + U, 3, 6, v.mochila); P.r(13, 13 + U, 3, 1, v.mochilaE); P.r(15, 14 + U, 1, 5, v.mochilaE); }
    P.r(7, 13 + U, 6, 6, v.jaq); P.r(7, 13 + U, 6, 1, v.jaqC); P.r(7, 18 + U, 6, 1, v.jaqE);
    if (!v.capuz) P.r(7, 13 + U, 1, 4, v.cam);
    // braço balança para frente e para trás
    var bx = 9 + (po.braco || 0) * -2;
    P.r(bx, 14 + U, 2, 5, v.jaqE); P.r(bx, 19 + U, 2, 1, v.pele);
    // cabeça (perfil)
    var hy2 = U;
    if (v.longo) P.r(9, 5 + hy2, 6, 10, v.cab);
    P.r(5, 6 + hy2, 8, 7, v.pele);
    P.r(4, 9 + hy2, 1, 2, v.pele);                 // nariz
    P.r(5, 12 + hy2, 7, 1, v.peleE);
    P.r(10, 6 + hy2, 4, 6, v.cab);                 // cabelo atrás
    P.r(10, 9 + hy2, 1, 2, v.peleE);               // orelha
    if (po.pisca) P.r(6, 10 + hy2, 2, 1, '#301818');
    else { P.r(6, 8 + hy2, 2, 3, '#ffffff'); P.r(6, 8 + hy2, 1, 3, '#202040'); }
    if (v.oculos) P.r(5, 8 + hy2, 4, 1, '#506070');
    if (v.mascara) P.r(4, 11 + hy2, 7, 2, '#30343c');
    else P.p(6, 12 + hy2, '#a04838');
    if (v.capuz) {
      P.r(6, 2 + hy2, 9, 5, v.capuz); P.r(11, 6 + hy2, 4, 8, v.capuz); P.r(6, 2 + hy2, 9, 1, v.capuzE);
    } else if (v.chapeu) {
      P.r(6, 2 + hy2, 8, 4, v.chapeu); P.r(7, 2 + hy2, 5, 1, v.chapeuC);
      if (v.aba) P.r(3, 6 + hy2, 13, 1, v.chapeuE);
      else P.r(2, 6 + hy2, 6, 1, v.chapeuE);
    } else {
      P.r(6, 3 + hy2, 8, 4, v.cab); P.r(7, 2 + hy2, 6, 1, v.cab);
      if (v.cabC) P.r(7, 3 + hy2, 4, 1, v.cabC);
      if (v.espetado) { P.p(6, 2 + hy2, v.cab); P.p(9, 1 + hy2, v.cab); P.p(13, 2 + hy2, v.cab); }
      if (v.faixa) P.r(6, 5 + hy2, 8, 1, v.faixa);
      if (v.longo) P.r(13, 8 + hy2, 2, 7, v.cab);
    }
  }
  return contornar(c);
}

/** Pose de caminhada (quadro 0..3): pé esq., passagem, pé dir., passagem. */
function poseCaminhada(q) {
  var po = [{passo:-1, desce:0, braco:1}, {passo:0, desce:1, braco:0},
          {passo:1, desce:0, braco:-1}, {passo:0, desce:1, braco:0}][q & 3];
  po.fase = q & 3; // quadro direto para sprites de atlas (humanos.js)
  return po;
}

/**
 * Pose de parado: respira (sobe/desce o tronco), troca o peso de um pé
 * para o outro, pisca e olha para os lados depois de um tempo parado.
 * @param {number} t ms parado
 */
function poseParado(t, semente) {
  var s = semente || 0;
  var po = {passo:0, desce: Math.floor((t + s) / 650) % 2, braco:0};
  var ciclo = (t + s) % 5200;
  po.peso = ciclo > 2600 ? 1 : -1;
  if (ciclo < 300 || (ciclo > 2600 && ciclo < 2900)) po.peso = 0; // transição suave
  po.pisca = ((t + s) % 3100) < 130;
  if (t > 3500) {
    var o = (t - 3500) % 4000;
    po.olhar = o < 900 ? -1 : (o < 1300 ? 0 : (o < 2200 ? 1 : 0));
  }
  return po;
}

/** Sprite de humano (com cache). dir: baixo/cima/esq/dir. */
function sprHumanoAntigo(nomeVisual, dir, po) {
  var chave = 'h|' + nomeVisual + '|' + dir + '|' + po.passo + po.desce + po.braco + (po.olhar || 0) + (po.pisca ? 1 : 0) + (po.peso || 0);
  return cacheSpr(chave, function () {
    var d = dir === 'dir' ? 'esq' : dir;
    var c = desenharHumano(VISUAIS[nomeVisual], d, po);
    return dir === 'dir' ? espelhar(c) : c;
  });
}

/* ------------------------------------------------------------------ *
 * INICIAIS — quadro 30x26, pés em (15, 25)
 * Quadrúpedes andam com pares diagonais (pata da frente de um lado +
 * pata de trás do outro), cada pata sobe e desce visível.
 * ------------------------------------------------------------------ */

var PAL_INI = {
  capimare: {base:'#4c8ee0', claro:'#88c4f8', esc:'#2c58a8', foc:'#2a4c88', nariz:'#182848', pata:'#24407c', crista:'#a8f0ff', olho:'#101828'},
  pintabras:{base:'#f0a030', claro:'#ffd070', esc:'#b86418', foc:'#fff0c8', nariz:'#803020', pata:'#a85818', mancha:'#4a2410', chama:'#ff5020', chamaC:'#ffe060', olho:'#103018'},
  ventuco:  {base:'#24243a', claro:'#484868', esc:'#12121e', peito:'#fff4c0', peitoE:'#e8c860', bico:'#ff8c18', bicoC:'#ffd040', bicoE:'#c04810', anel:'#48b8f8', pe:'#ff9030', olho:'#101018'}
};

/** Desenha um quadrúpede inicial (capimare / pintabras) — dir 'esq'|'baixo'|'cima'. */
function desenharQuadrupede(id, dir, q, parado) {
  var c = novaTela(30, 26), P = Pincel(c), k = PAL_INI[id];
  var onca = id === 'pintabras';
  var U = parado ? parado.desce : (q === 1 || q === 3 ? 1 : 0);
  var A = (!parado && q === 0) ? 2 : 0, B = (!parado && q === 2) ? 2 : 0; // pares diagonais levantados
  var alt = onca ? 6 : 5; // altura das patas
  var chama = function (x, y) {
    var t = (Date.now() / 120 | 0) % 2;
    P.r(x, y - 1, 3, 3, k.chama); P.r(x + 1, y - 2 - t, 1, 2, k.chama); P.p(x + 1, y, k.chamaC); P.p(x + 1 - t, y - 1, k.chamaC);
  };
  if (dir === 'esq') {
    var pata = function (x, lev, perto, dx) {
      P.r(x + dx, 25 - alt - lev, 2, alt, perto ? k.base : k.esc);
      P.r(x + dx - 1, 24 - lev, 3, 1, k.pata);
    };
    // patas de trás do lado de lá (mais escuras) primeiro
    pata(10, B, false, B ? -1 : (A ? 1 : 0));   // frente-longe (par B)
    pata(21, A, false, A ? -1 : (B ? 1 : 0));   // trás-longe (par A)
    // cauda
    if (onca) { P.r(24, 9 + U, 2, 6, k.base); P.r(25, 6 + U, 2, 4, k.base); P.p(26, 9 + U, k.mancha); chama(25, 5 + U); }
    else { P.r(24, 12 + U, 2, 2, k.esc); }
    // corpo
    P.e(16, 14 + U, onca ? 9 : 9, onca ? 5 : 6, k.base, k.claro, k.esc);
    if (onca) { P.r(12, 17 + U, 9, 1, k.foc); [[13, 11], [17, 10], [20, 12], [15, 14], [19, 15], [22, 14]].forEach(function (m) { P.r(m[0], m[1] + U, 2, 1, k.mancha); P.p(m[0], m[1] + 1 + U, k.mancha); }); }
    else { P.r(12, 8 + U, 6, 1, k.crista); P.r(13, 7 + U, 3, 1, k.crista); }
    pata(8, A, true, A ? -1 : (B ? 1 : 0));     // frente-perto (par A)
    pata(19, B, true, B ? -1 : (A ? 1 : 0));    // trás-perto (par B)
    // cabeça
    var hy = U + (parado && parado.olhar ? -1 : 0);
    if (onca) {
      P.e(7, 10 + hy, 5, 4, k.base, k.claro, k.esc);
      P.r(2, 11 + hy, 4, 3, k.foc); P.p(2, 11 + hy, k.nariz);
      P.r(7, 5 + hy, 2, 2, k.base); P.p(7, 5 + hy, k.esc); P.r(10, 6 + hy, 2, 2, k.esc);
      P.r(9, 9 + hy, 1, 1, k.mancha); P.r(10, 12 + hy, 1, 1, k.mancha);
    } else {
      P.r(2, 7 + hy, 9, 7, k.base); P.r(3, 6 + hy, 7, 1, k.claro); P.r(2, 7 + hy, 9, 1, k.claro);
      P.r(1, 9 + hy, 3, 5, k.foc); P.p(1, 10 + hy, k.nariz); P.r(2, 13 + hy, 8, 1, k.esc);
      P.r(8, 4 + hy, 2, 2, k.esc); P.p(8, 4 + hy, k.claro);
    }
    if (parado && parado.pisca) P.r(5, 9 + hy, 2, 1, k.olho);
    else { P.r(5, 8 + hy, 2, 2, k.olho); P.p(5, 8 + hy, '#ffffff'); }
  } else if (dir === 'baixo') {
    var pf = function (x, lev, cor) { P.r(x, 25 - alt - lev, 3, alt, cor); P.r(x, 24 - lev, 3, 1, k.pata); };
    pf(7, 0, k.esc); pf(20, 0, k.esc);                // patas de trás aparecendo
    if (onca) chama(23, 6 + U);
    P.e(15, 15 + U, 9, 6, k.base, k.claro, k.esc);    // corpo atrás
    pf(10, A, k.base); pf(17, B, k.base);             // patas da frente, uma de cada vez
    var hy3 = U;
    if (onca) {
      P.e(15, 10 + hy3, 6, 5, k.base, k.claro, k.esc);
      P.r(9, 4 + hy3, 3, 3, k.base); P.r(18, 4 + hy3, 3, 3, k.base); P.p(10, 5 + hy3, k.esc); P.p(19, 5 + hy3, k.esc);
      P.r(12, 12 + hy3, 6, 3, k.foc); P.r(14, 12 + hy3, 2, 1, k.nariz);
      P.p(10, 8 + hy3, k.mancha); P.p(20, 8 + hy3, k.mancha); P.p(15, 6 + hy3, k.mancha);
    } else {
      P.r(9, 4 + hy3, 12, 10, k.base); P.r(10, 3 + hy3, 10, 1, k.claro); P.r(9, 4 + hy3, 12, 1, k.claro);
      P.r(11, 10 + hy3, 8, 5, k.foc); P.r(12, 11 + hy3, 1, 1, k.nariz); P.r(17, 11 + hy3, 1, 1, k.nariz);
      P.r(8, 2 + hy3, 2, 2, k.esc); P.r(20, 2 + hy3, 2, 2, k.esc);
      P.r(13, 2 + hy3, 4, 1, k.crista);
    }
    var ox = parado && parado.olhar ? parado.olhar : 0;
    if (parado && parado.pisca) { P.r(11 + ox, 8 + hy3, 2, 1, k.olho); P.r(17 + ox, 8 + hy3, 2, 1, k.olho); }
    else { P.r(11 + ox, 7 + hy3, 2, 2, k.olho); P.r(17 + ox, 7 + hy3, 2, 2, k.olho); P.p(11 + ox, 7 + hy3, '#fff'); P.p(17 + ox, 7 + hy3, '#fff'); }
  } else { // cima (de costas)
    var pc = function (x, lev, cor) { P.r(x, 25 - alt - lev, 3, alt, cor); P.r(x, 24 - lev, 3, 1, k.pata); };
    pc(9, 0, k.esc); pc(18, 0, k.esc);
    P.r(10, 2 + U, 10, 7, k.base); P.r(9, 1 + U, 2, 2, k.esc); P.r(19, 1 + U, 2, 2, k.esc); P.r(11, 2 + U, 8, 1, k.claro);
    P.e(15, 14 + U, 9, 7, k.base, k.claro, k.esc);
    if (onca) { [[11, 10], [17, 9], [14, 14], [19, 15], [10, 16]].forEach(function (m) { P.r(m[0], m[1] + U, 2, 1, k.mancha); }); P.r(14, 15 + U, 2, 7, k.base); chama(14, 21 + U); }
    else { P.r(12, 9 + U, 6, 1, k.crista); P.r(13, 8 + U, 4, 1, k.crista); }
    pc(8, B, k.base); pc(19, A, k.base);
  }
  return contornar(c);
}

/** Desenha o Ventuco (tucano) — anda com os dois pés, um de cada vez. */
function desenharTucano(dir, q, parado) {
  var c = novaTela(30, 26), P = Pincel(c), k = PAL_INI.ventuco;
  var U = parado ? parado.desce : (q === 1 || q === 3 ? 1 : 0);
  var L = (!parado && q === 0) ? 2 : 0, R = (!parado && q === 2) ? 2 : 0;
  var asa = parado && parado.asa ? 1 : 0;
  var pe = function (x, lev) { P.r(x + 1, 21 - lev, 1, 3, k.pe); P.r(x, 24 - lev, 3, 1, k.pe); };
  if (dir === 'esq') {
    pe(15, R); pe(12, L);
    P.r(19, 15 + U, 5, 3, k.esc); P.r(22, 16 + U, 3, 2, k.esc);         // cauda
    P.e(16, 14 + U, 6, 7, k.base, k.claro, k.esc);
    P.r(11, 12 + U, 4, 6, k.peito); P.r(11, 17 + U, 4, 1, k.peitoE);
    P.r(15, 11 + U - asa, 6, 6, k.esc); P.r(16, 11 + U - asa, 4, 1, k.claro);   // asa
    // bicão
    P.r(1, 8 + U, 10, 4, k.bico); P.r(1, 8 + U, 10, 1, k.bicoC); P.r(3, 11 + U, 8, 1, k.bicoE); P.r(1, 9 + U, 2, 2, k.esc);
    P.r(10, 7 + U, 3, 5, k.anel);
    if (parado && parado.pisca) P.r(11, 9 + U, 1, 1, k.olho); else P.r(11, 8 + U, 1, 2, k.olho);
  } else if (dir === 'baixo') {
    pe(11, L); pe(16, R);
    P.e(15, 14 + U, 7, 7, k.base, k.claro, k.esc);
    P.r(7 - asa, 11 + U, 2, 7, k.esc); P.r(21 + asa, 11 + U, 2, 7, k.esc);
    P.r(12, 11 + U, 6, 7, k.peito); P.r(12, 17 + U, 6, 1, k.peitoE);
    P.r(12, 6 + U, 6, 7, k.bico); P.r(12, 6 + U, 6, 1, k.bicoC); P.r(13, 12 + U, 4, 1, k.bicoE); P.r(14, 12 + U, 2, 2, k.esc);
    var ox = parado && parado.olhar ? parado.olhar : 0;
    P.r(9 + ox, 6 + U, 3, 3, k.anel); P.r(18 + ox, 6 + U, 3, 3, k.anel);
    if (!(parado && parado.pisca)) { P.p(10 + ox, 7 + U, k.olho); P.p(19 + ox, 7 + U, k.olho); }
  } else {
    pe(11, R); pe(16, L);
    P.e(15, 13 + U, 7, 8, k.base, k.claro, k.esc);
    P.r(13, 19 + U, 4, 4, k.esc);
    P.r(8 - asa, 10 + U, 3, 8, k.esc); P.r(19 + asa, 10 + U, 3, 8, k.esc);
    P.r(11, 3 + U, 2, 3, k.bico); P.r(17, 3 + U, 2, 3, k.bico);
  }
  return contornar(c);
}

/** Sprite de inicial (com cache). dir: baixo/cima/esq/dir. parado: pose ou null. */
function sprInicial(id, dir, q, parado) {
  var chama = id === 'pintabras' ? ((Date.now() / 120 | 0) % 2) : 0;
  var chave = 'i|' + id + '|' + dir + '|' + q + '|' + (parado ? [parado.desce, parado.olhar || 0, parado.pisca ? 1 : 0, parado.asa ? 1 : 0].join('') : '-') + chama;
  return cacheSpr(chave, function () {
    var d = dir === 'dir' ? 'esq' : dir;
    var c = id === 'ventuco' ? desenharTucano(d, q, parado) : desenharQuadrupede(id, d, q, parado);
    return dir === 'dir' ? espelhar(c) : c;
  });
}

/** Pose de parado das criaturas (respira, pisca, olha, mexe a asa). */
function poseParadoCriatura(t, s) {
  return {desce: Math.floor((t + s) / 800) % 2, pisca: ((t + s) % 3700) < 140,
          olhar: t > 3000 ? ([0, -1, 0, 1][Math.floor((t - 3000) / 1100) % 4]) : 0,
          asa: ((t + s) % 2600) < 500 && Math.floor((t + s) / 180) % 2 === 0};
}

/* ------------------------------------------------------------------ *
 * CRIATURAS DO BESTIÁRIO — desenhadas a partir do atlas, por fatias
 * ------------------------------------------------------------------ */

var ATLAS = {mundo: null, retrato: null};

/**
 * Desenha uma criatura selvagem/capturada do bestiário no contexto `g`,
 * com os pés em (x, y). Anima conforme o plano do corpo:
 *  quad/bip/ave: a faixa das patas é dividida em esquerda/direita e cada
 *                lado sobe na sua vez (pés um por um), tronco balança;
 *  salto: pula com achatamento ao cair;  serp: rasteja em onda;
 *  peixe: ondula na vertical;  voa: paira batendo asas.
 * @param {object} e espécie (BESTIARIO)
 * @param {object} o {andando, quadro(0..3), t (ms), olhaEsq(bool), escala, alpha, afunda(0..1), branco(bool)}
 */
function desenharSelvagem(g, e, x, y, o) {
  var r = e.mundo, img = ATLAS.mundo;
  if (!img) return;
  var w = r[2], h = r[3], esc = o.escala || 1;
  var flip = (e.olha === 'R' && o.olhaEsq) || (e.olha === 'L' && !o.olhaEsq) || (e.olha === 'F' && o.olhaEsq);
  g.save();
  g.translate(Math.round(x), Math.round(y));
  if (flip) g.scale(-1, 1);
  if (esc !== 1) g.scale(esc, esc);
  if (o.alpha !== undefined) g.globalAlpha = o.alpha;
  var t = o.t || 0, q = o.quadro || 0, anda = o.andando;
  var x0 = -Math.floor(w / 2), y0 = -h;
  var corte = o.afunda ? Math.floor(h * (1 - o.afunda)) : h; // desmaio: afunda no chão
  var fat = function (sy, sh, dx, dy) {
    sh = Math.min(sh, corte - sy);
    if (sh <= 0) return;
    g.drawImage(img, r[0], r[1] + sy, w, sh, x0 + dx, y0 + sy + dy + (h - corte), w, sh);
  };
  var fatCol = function (sx, sw, dy) {
    g.drawImage(img, r[0] + sx, r[1], sw, corte, x0 + sx, y0 + dy + (h - corte), sw, corte);
  };
  var c = e.corpo;
  if (c === 'quad' || c === 'bip' || c === 'ave') {
    var pernaY = Math.round(h * (c === 'bip' ? 0.78 : 0.74));
    var resp = anda ? ((q === 1 || q === 3) ? 1 : 0) : (Math.floor(t / 800) % 2);
    var lado = anda ? (q === 0 ? -1 : (q === 2 ? 1 : 0)) : 0;
    // tronco (respira / balança)
    fat(0, pernaY, 0, resp);
    // patas: metade esquerda e direita sobem alternadas
    var meio = Math.floor(w / 2), sobe = c === 'bip' || c === 'ave' ? 2 : 2;
    var hp = h - pernaY;
    var desenhaPatas = function (sx, sw, lev) {
      var sh = Math.min(hp, corte - pernaY);
      if (sh <= 0) return;
      g.drawImage(img, r[0] + sx, r[1] + pernaY, sw, sh, x0 + sx, y0 + pernaY - lev + (h - corte), sw, sh);
    };
    desenhaPatas(0, meio, lado === -1 ? sobe : 0);
    desenhaPatas(meio, w - meio, lado === 1 ? sobe : 0);
  } else if (c === 'salto') {
    var fase = anda ? (q / 4) : 0;
    var pulo = anda ? Math.round(Math.sin(fase * Math.PI) * 4) : 0;
    var ach = (!anda && Math.floor(t / 900) % 2) ? 1 : 0;
    fat(0, h - ach, 0, -pulo + ach);
  } else if (c === 'serp' || c === 'peixe') {
    var vel = anda ? 160 : 420;
    for (var sx = 0; sx < w; sx += 2) {
      var dy = Math.round(Math.sin(t / vel + sx * 0.45) * (c === 'serp' ? 1 : 1.5));
      fatCol(sx, Math.min(2, w - sx), dy);
    }
  } else { // voa
    var paira = Math.round(Math.sin(t / 220) * 2) - 3;
    var bate = Math.floor(t / 140) % 2;
    g.drawImage(img, r[0], r[1], w, corte, x0 + (bate ? 1 : 0), y0 + paira + (h - corte), w - (bate ? 2 : 0), corte);
  }
  if (o.branco) {
    g.globalCompositeOperation = 'source-atop';
    g.fillStyle = 'rgba(255,255,255,0.85)';
    g.fillRect(x0 - 2, y0 - 6, w + 4, h + 8);
  }
  g.restore();
}

/** Retrato do bestiário em um canvas (para menus). sombra=true desenha silhueta. */
function retratoCanvas(e, sombra) {
  return cacheSpr('ret|' + e.n + '|' + (sombra ? 1 : 0), function () {
    var r = e.retrato, c = novaTela(r[2], r[3]), g = c.getContext('2d');
    if (ATLAS.retrato) g.drawImage(ATLAS.retrato, r[0], r[1], r[2], r[3], 0, 0, r[2], r[3]);
    if (sombra) { g.globalCompositeOperation = 'source-atop'; g.fillStyle = '#283048'; g.fillRect(0, 0, r[2], r[3]); }
    return c;
  });
}

/** Retrato de uma inicial (quadro de lado, parado) em canvas. */
function retratoInicial(id) {
  return sprInicial(id, 'dir', 0, {desce:0, olhar:0, pisca:false});
}
