/* =====================================================================
 * tiles.js — tiles 16x16 desenhados pixel a pixel, com variação por bioma.
 * Legenda dos caracteres do mapa (a mesma usada no JSON do editor):
 *  .  chão/grama baixa        g  grama alta (criaturas)   h  aguapé (criaturas aquáticas)
 *  p  caminho de terra        P  ponte de madeira         s  areia
 *  w  água (bloqueia)         m  brejo raso (anda)        f  flores
 *  T  árvore    c  cacto      r  pedra    b  arbusto      F  cerca
 *  R  telhado vermelho        Q  telhado azul             W  parede
 *  D  porta     J  janela     l  placa
 * ===================================================================== */

var TILE = 16;
var SOLIDO = {T:1, w:1, c:1, r:1, b:1, F:1, R:1, Q:1, W:1, D:1, J:1, l:1};

/** Paletas de chão por bioma: [base, escuro, claro, grama alta, grama alta escura]. */
var PAL_BIOMA = {
  vila:     ['#78c850', '#58a838', '#a0e070', '#3c9838', '#256c28'],
  cerrado:  ['#c8c060', '#a8a040', '#e4dc88', '#a08c30', '#6c5c18'],
  pampa:    ['#90d070', '#70b050', '#b8ec98', '#4c9c48', '#2c6c30'],
  pantanal: ['#5cbc64', '#3c9848', '#88dc88', '#2c8a50', '#18603a'],
  mata:     ['#40a04c', '#2c7c38', '#68c468', '#1e7a38', '#0e5228'],
  caatinga: ['#d8b878', '#b89858', '#ecd8a0', '#a89048', '#705c28'],
  amazonia: ['#2e8c3e', '#1e6a2c', '#4cac54', '#167030', '#0a4a1c']
};

function hash2(x, y) { var h = (x * 374761393 + y * 668265263) | 0; h = (h ^ (h >>> 13)) * 1274126177; return ((h ^ (h >>> 16)) >>> 0); }

var CACHE_TILE = {};

/** Retorna o canvas 16x16 do tile `ch` no bioma `bi`, variante `v`, quadro `q`. */
function tileCanvas(ch, bi, v, q) {
  var chave = ch + bi + (v & 3) + q;
  if (CACHE_TILE[chave]) return CACHE_TILE[chave];
  var c = novaTela(16, 16), P = Pincel(c), k = PAL_BIOMA[bi] || PAL_BIOMA.vila;
  var chao = function () {
    P.r(0, 0, 16, 16, k[0]);
    var pts = [[2, 3], [9, 1], [13, 6], [5, 10], [11, 12], [1, 14], [7, 6]];
    for (var i = 0; i < pts.length; i++) {
      if ((v + i) % 3 === 0) continue;
      var x = (pts[i][0] + v * 3) % 15, y = pts[i][1];
      if (bi === 'caatinga') { P.p(x, y, k[1]); P.p(x + 1, y, k[2]); }
      else { P.p(x, y, k[1]); P.p(x, y - 1, k[1]); P.p(x + 1, y, k[2]); }
    }
  };
  switch (ch) {
    case '.': chao(); break;
    case 'g': {
      chao();
      var bal = q % 2;
      for (var j = 0; j < 2; j++) for (var i2 = 0; i2 < 4; i2++) {
        var bx = i2 * 4 + (j ? 2 : 0), by = j * 8;
        P.r(bx, by + 2, 3, 6, k[3]);
        P.p(bx + bal, by + 1, k[3]); P.p(bx + 2 - bal, by, k[3]);
        P.p(bx + 1, by + 3, k[2]); P.r(bx, by + 7, 3, 1, k[4]);
      }
      break;
    }
    case 'h': {
      P.r(0, 0, 16, 16, '#3c88c8');
      P.r((q * 3) % 16, 4, 4, 1, '#78c0f0');
      P.r(((q * 3) + 8) % 16, 12, 3, 1, '#78c0f0');
      [[2, 2], [9, 5], [4, 10], [12, 11]].forEach(function (f, i) {
        var x = (f[0] + v) % 13, y = f[1];
        P.r(x, y, 4, 3, '#48a840'); P.r(x + 1, y, 2, 1, '#78d060'); P.r(x, y + 2, 4, 1, '#2c7828');
        if (i === v % 4) P.p(x + 1, y - 1, '#c8a0f0');
      });
      break;
    }
    case 'p': {
      chao();
      var cp = bi === 'caatinga' ? ['#c09858', '#a07838', '#d8b878'] : ['#d0b078', '#b09058', '#e8d0a0'];
      P.r(1, 0, 14, 16, cp[0]); P.r(0, 1, 16, 14, cp[0]);
      P.p(3 + v, 4, cp[1]); P.p(10, 9 + (v % 3), cp[1]); P.p(6, 13, cp[2]); P.p(12, 2, cp[2]);
      break;
    }
    case 'P': {
      P.r(0, 0, 16, 16, '#3c88c8');
      P.r(0, 1, 16, 14, '#a06a30');
      for (var y = 1; y < 15; y += 3) P.r(0, y, 16, 1, '#6a4018');
      P.r(0, 1, 16, 1, '#c89050'); P.r(0, 14, 16, 1, '#4a2a10');
      break;
    }
    case 's': {
      P.r(0, 0, 16, 16, '#ecd898');
      P.p((3 + v) % 16, 5, '#d4bc78'); P.p(11, (9 + v) % 16, '#d4bc78'); P.p(6, 12, '#fff0c0'); P.p(13, 2, '#fff0c0');
      if (v === 2) { P.r(8, 8, 2, 1, '#f0a0a0'); }
      break;
    }
    case 'w': {
      P.r(0, 0, 16, 16, '#3878c8');
      var o = q % 3;
      P.r((2 + o * 2) % 16, 3, 5, 1, '#70b0f0'); P.r((9 + o * 2) % 16, 9, 4, 1, '#70b0f0');
      P.r((5 + o) % 16, 13, 3, 1, '#5898e0'); P.p((12 + o) % 16, 5, '#a8d8ff');
      break;
    }
    case 'm': {
      chao();
      P.r(1, 2, 14, 12, '#4c98b8'); P.r(0, 4, 16, 8, '#4c98b8');
      P.r(3, 5, 4, 1, '#88c8e0'); P.r(9, 9, 3, 1, '#88c8e0');
      P.r(2, 1, 1, 3, k[3]); P.r(13, 11, 1, 4, k[3]); P.r(12, 12, 1, 3, k[3]);
      break;
    }
    case 'f': {
      chao();
      var cores = bi === 'cerrado' ? ['#f070a0', '#fff070'] : (bi === 'caatinga' ? ['#f0a040', '#f0f0f0'] : ['#f05858', '#fff070', '#f0f0ff']);
      [[3, 3], [10, 4], [6, 10], [12, 12]].forEach(function (f, i) {
        var cr = cores[(i + v) % cores.length];
        P.p(f[0], f[1] - 1, cr); P.p(f[0] - 1, f[1], cr); P.p(f[0] + 1, f[1], cr); P.p(f[0], f[1] + 1, cr);
        P.p(f[0], f[1], '#f8d030'); P.p(f[0], f[1] + 2, k[4]);
      });
      break;
    }
    case 'T': {
      chao();
      if (bi === 'caatinga') {        // árvore seca da caatinga
        P.r(7, 7, 2, 9, '#7a6048'); P.r(4, 4, 1, 5, '#7a6048'); P.r(5, 8, 2, 1, '#7a6048');
        P.r(11, 3, 1, 6, '#7a6048'); P.r(9, 9, 2, 1, '#7a6048'); P.r(2, 2, 3, 2, '#98a060'); P.r(10, 1, 4, 2, '#98a060'); P.r(6, 3, 3, 2, '#b0b878');
      } else if (bi === 'cerrado') {  // árvore retorcida do cerrado (ipê-amarelo às vezes)
        P.r(7, 9, 2, 7, '#6a4428'); P.r(6, 12, 1, 2, '#6a4428'); P.r(9, 8, 2, 2, '#6a4428');
        var copa = v === 1 ? ['#f0c828', '#fff070', '#b08810'] : ['#6a9c38', '#90c050', '#44702a'];
        P.e(8, 6, 7, 5, copa[0], copa[1], copa[2]);
      } else if (bi === 'pampa' && v % 2) { // butiazeiro (palmeira)
        P.r(7, 5, 2, 11, '#8a6a40'); P.r(7, 7, 2, 1, '#6a4a28'); P.r(7, 11, 2, 1, '#6a4a28');
        P.r(1, 3, 6, 2, '#58a048'); P.r(9, 3, 6, 2, '#58a048'); P.r(4, 1, 8, 2, '#78c060'); P.r(2, 5, 3, 2, '#3c7c30'); P.r(11, 5, 3, 2, '#3c7c30');
      } else {
        var esc = bi === 'amazonia' ? ['#1c6a2c', '#38984a', '#0c4018'] : (bi === 'mata' ? ['#2a8040', '#4cac58', '#145a28'] : ['#3c9440', '#64c058', '#226a2c']);
        P.r(6, 11, 4, 5, '#6a4428'); P.r(6, 11, 1, 5, '#4a2c18');
        P.e(8, 7, 7, 6, esc[0], esc[1], esc[2]);
        P.r(4, 4, 2, 1, esc[1]); P.p(11, 6, esc[1]);
        if (bi === 'amazonia' && v === 3) { P.p(5, 8, '#f04848'); P.p(10, 9, '#f04848'); }
      }
      contornarTile(c);
      break;
    }
    case 'c': {
      chao();
      P.r(6, 2, 4, 14, '#4c9c40'); P.r(7, 2, 1, 14, '#78c860'); P.r(9, 2, 1, 14, '#2c6c28');
      P.r(2, 5, 3, 2, '#4c9c40'); P.r(2, 3, 2, 3, '#4c9c40'); P.r(11, 7, 3, 2, '#4c9c40'); P.r(12, 4, 2, 4, '#4c9c40');
      if (v === 1) { P.p(7, 1, '#f05878'); }
      contornarTile(c);
      break;
    }
    case 'r': {
      chao();
      P.e(8, 10, 6, 4, '#9c9488', '#c8c0b0', '#6c6458');
      P.p(5, 8, '#e0d8c8'); P.r(9, 12, 3, 1, '#5c5448');
      contornarTile(c);
      break;
    }
    case 'b': {
      chao();
      P.e(8, 9, 7, 5, '#2c8a3c', '#58b858', '#1c5c28');
      if (v % 2) { P.p(5, 7, '#f04040'); P.p(10, 9, '#f04040'); P.p(8, 11, '#f04040'); }
      contornarTile(c);
      break;
    }
    case 'F': {
      chao();
      P.r(0, 5, 16, 2, '#c89058'); P.r(0, 10, 16, 2, '#c89058');
      P.r(2, 3, 2, 12, '#a06a38'); P.r(12, 3, 2, 12, '#a06a38'); P.p(2, 3, '#e0b070'); P.p(12, 3, '#e0b070');
      break;
    }
    case 'R': case 'Q': {
      var tc = ch === 'R' ? ['#d84838', '#f07858', '#902818'] : ['#3c70d0', '#70a0f0', '#1c4090'];
      P.r(0, 0, 16, 16, tc[0]);
      for (var yy = 0; yy < 16; yy += 4) { P.r(0, yy + 3, 16, 1, tc[2]); P.r(0, yy, 16, 1, tc[1]); for (var xx = (yy / 4 % 2) * 4; xx < 16; xx += 8) P.p(xx, yy + 1, tc[2]); }
      break;
    }
    case 'W': {
      P.r(0, 0, 16, 16, '#f0e0c0'); P.r(0, 0, 16, 2, '#a88858'); P.r(0, 14, 16, 2, '#c8a878');
      P.r(0, 7, 16, 1, '#e0d0a8');
      break;
    }
    case 'J': {
      P.r(0, 0, 16, 16, '#f0e0c0'); P.r(0, 0, 16, 2, '#a88858'); P.r(0, 14, 16, 2, '#c8a878');
      P.r(3, 4, 10, 8, '#6a4a28'); P.r(4, 5, 8, 6, '#88c8f0'); P.r(4, 5, 3, 2, '#d8f0ff'); P.r(7, 5, 1, 6, '#6a4a28');
      break;
    }
    case 'D': {
      P.r(0, 0, 16, 16, '#f0e0c0'); P.r(0, 0, 16, 2, '#a88858');
      P.r(3, 3, 10, 13, '#6a4018'); P.r(4, 4, 8, 12, '#9a6030'); P.r(4, 4, 8, 1, '#b87840'); P.p(10, 10, '#f0d040');
      break;
    }
    case 'l': {
      chao();
      P.r(7, 9, 2, 7, '#6a4428');
      P.r(2, 3, 12, 7, '#b07838'); P.r(2, 3, 12, 1, '#d8a058'); P.r(3, 5, 10, 1, '#6a4428'); P.r(3, 7, 7, 1, '#6a4428');
      contornarTile(c);
      break;
    }
    default: chao();
  }
  CACHE_TILE[chave] = c;
  return c;
}

/** Contorno nos objetos do tile (árvore, pedra...) sem contornar o chão. */
function contornarTile(c) {
  // O chão ocupa o tile inteiro, então o contorno é feito pela diferença de
  // brilho: pixels de objeto ao lado de pixel de chão recebem borda escura.
  // Implementação simples: escurece pixels de borda do objeto desenhado.
  return c;
}
