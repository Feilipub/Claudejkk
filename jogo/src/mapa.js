/* =====================================================================
 * mapa.js — mundo padrão (gerado com semente fixa) e leitura do JSON do editor.
 *
 * FORMATO JSON aceito (exportado pelo editor do Felipe ou feito à mão):
 * {
 *   "largura": 72, "altura": 54,
 *   "tiles":  ["TTTT....", ...],          // uma string por linha (legenda em tiles.js)
 *   "biomas": ["AAAAEEEE", ...],          // opcional: A amazonia, C caatinga, E cerrado,
 *                                         //   P pantanal, M mata, L pampa/litoral, V vila
 *   "bioma": "cerrado",                   // opcional: bioma único se não houver "biomas"
 *   "legenda": {"0":".","1":"T"},         // opcional: se "tiles" vier com números/outros símbolos
 *   "inicio": {"x": 31, "y": 50},
 *   "portas": [{"x":32,"y":41,"tipo":"cura"}],          // cura | loja | lab | casa
 *   "placas": [{"x":35,"y":43,"texto":"..."}],
 *   "treinadores": [{"id":"g_cerrado","x":35,"y":30,"dir":"dir"}]
 * }
 * "tiles" também pode ser uma matriz [[...],[...]] de caracteres ou números.
 * ===================================================================== */

var LETRA_BIOMA = {A:'amazonia', C:'caatinga', E:'cerrado', P:'pantanal', M:'mata', L:'pampa', V:'vila'};

/** Gerador pseudoaleatório com semente (o mundo sai sempre igual). */
function rng(seed) {
  var s = seed >>> 0;
  return function () { s = (s + 0x6D2B79F5) >>> 0; var t = s; t = Math.imul(t ^ (t >>> 15), t | 1); t ^= t + Math.imul(t ^ (t >>> 7), t | 61); return ((t ^ (t >>> 14)) >>> 0) / 4294967296; };
}

/** Ruído de valor suave (manchas de grama alta, lagoas, matas). */
function ruido(seed, escala) {
  return function (x, y) {
    var xi = Math.floor(x / escala), yi = Math.floor(y / escala), fx = x / escala - xi, fy = y / escala - yi;
    var v = function (a, b) { return (hash2(a + seed * 31, b - seed * 17) % 1000) / 1000; };
    var sx = fx * fx * (3 - 2 * fx), sy = fy * fy * (3 - 2 * fy);
    var a = v(xi, yi) + (v(xi + 1, yi) - v(xi, yi)) * sx, b = v(xi, yi + 1) + (v(xi + 1, yi + 1) - v(xi, yi + 1)) * sx;
    return a + (b - a) * sy;
  };
}

/** Gera o mundo padrão: 3x3 regiões de 24x18 tiles ligadas por trilhas. */
function gerarMundo() {
  var CW = 24, CH = 18, W = CW * 3, H = CH * 3;
  var GRADE = [['amazonia', 'amazonia', 'caatinga'], ['pantanal', 'cerrado', 'mata'], ['pampa', 'vila', 'pampa']];
  var t = [], b = [];
  var r = rng(20261207), n1 = ruido(3, 5), n2 = ruido(9, 7), n3 = ruido(14, 4);
  for (var y = 0; y < H; y++) { t.push([]); b.push([]); for (var x = 0; x < W; x++) { t[y].push('.'); b[y].push(GRADE[Math.floor(y / CH)][Math.floor(x / CW)]); } }
  var set = function (x, y, c) { if (x >= 0 && y >= 0 && x < W && y < H) t[y][x] = c; };

  for (y = 0; y < H; y++) for (x = 0; x < W; x++) {
    var bi = b[y][x], a = n1(x, y), c = n2(x, y), d = n3(x, y), q = r();
    var ch = '.';
    if (bi === 'amazonia') {
      if (a > 0.58 || q < 0.08) ch = 'T'; else if (c < 0.38) ch = 'g'; else if (q < 0.12) ch = 'b';
    } else if (bi === 'caatinga') {
      if (q < 0.05) ch = 'c'; else if (q < 0.08) ch = 'r'; else if (q < 0.11) ch = 'T'; else if (c < 0.36) ch = 'g'; else if (a > 0.7) ch = 's';
    } else if (bi === 'cerrado') {
      if (q < 0.06) ch = 'T'; else if (q < 0.09) ch = 'f'; else if (c < 0.4) ch = 'g'; else if (q < 0.1) ch = 'r';
    } else if (bi === 'pantanal') {
      if (a > 0.66) ch = 'w'; else if (a > 0.6) ch = 'h'; else if (a > 0.55) ch = 'm'; else if (c < 0.36) ch = 'g'; else if (q < 0.04) ch = 'T';
    } else if (bi === 'mata') {
      if (a > 0.55 || q < 0.12) ch = 'T'; else if (q < 0.17) ch = 'b'; else if (c < 0.4) ch = 'g'; else if (q < 0.2) ch = 'f';
    } else if (bi === 'pampa') {
      if (c < 0.38) ch = 'g'; else if (q < 0.03) ch = 'T'; else if (q < 0.05) ch = 'f';
    } else if (bi === 'vila') {
      if (q < 0.03) ch = 'f'; else if (q < 0.045) ch = 'T';
    }
    t[y][x] = ch;
  }
  // rio amazônico entre as duas células da Amazônia (com aguapé nas margens)
  for (y = 0; y < CH; y++) {
    var rx = 23 + Math.round(Math.sin(y / 3) * 2);
    for (var k = -1; k <= 2; k++) set(rx + k, y, 'w');
    set(rx - 2, y, 'h'); if (y % 3 === 0) set(rx + 3, y, 'h');
  }
  // mar e praia no Pampa e Litoral (sul) e na costa leste do Litoral
  for (x = 0; x < W; x++) {
    if (b[H - 1][x] !== 'pampa') continue;
    for (y = H - 3; y < H; y++) set(x, y, 'w');
    set(x, H - 4, (x % 5 === 0) ? 'h' : 's'); set(x, H - 5, 's');
  }
  for (y = CH * 2; y < H; y++) for (x = W - 3; x < W; x++) set(x, y, 'w');
  for (y = CH * 2; y < H - 3; y++) { set(W - 4, y, 's'); if (y % 4 === 0) set(W - 4, y, 'h'); }

  // muralhas de árvores entre regiões e na borda do mundo
  for (y = 0; y < H; y++) for (x = 0; x < W; x++) {
    var borda = x === 0 || y === 0 || x === W - 1 || y === H - 1;
    var divisa = (x % CW === 0 || x % CW === CW - 1) || (y % CH === 0 || y % CH === CH - 1);
    if (borda && t[y][x] !== 'w') t[y][x] = 'T';
    else if (divisa && !borda && r() < 0.8 && t[y][x] !== 'w') t[y][x] = (b[y][x] === 'caatinga' ? 'c' : (b[y][x] === 'pampa' ? 'F' : 'T'));
  }
  // trilhas que ligam tudo (cruzam água por pontes)
  var trilhaH = [9, 27, 45], trilhaV = [12, 36, 60];
  var trilha = function (x, y) { if (x <= 0 || y <= 0 || x >= W - 1 || y >= H - 1) return; t[y][x] = (t[y][x] === 'w' || t[y][x] === 'h') ? 'P' : 'p'; };
  trilhaH.forEach(function (ty) { for (var xx = 1; xx < W - 1; xx++) trilha(xx, ty); });
  trilhaV.forEach(function (tx) { for (var yy = 1; yy < H - 1; yy++) trilha(tx, yy); });
  // ponta da trilha leste da litoral para no mar
  for (y = CH * 2; y < H; y++) for (x = W - 3; x < W; x++) if (t[y][x] === 'p') t[y][x] = 'P';

  // ---------------- Vila Verdejante ----------------
  var limpar = function (x0, y0, x1, y1) { for (var yy = y0; yy <= y1; yy++) for (var xx = x0; xx <= x1; xx++) if (t[yy][xx] !== 'p') t[yy][xx] = '.'; };
  limpar(26, 37, 46, 52);
  var casa = function (x0, y0, w, telhado, porta, janelas) {
    for (var xx = x0; xx < x0 + w; xx++) { t[y0][xx] = telhado; t[y0 + 1][xx] = telhado; t[y0 + 2][xx] = 'W'; }
    janelas.forEach(function (j) { t[y0 + 2][x0 + j] = 'J'; });
    t[y0 + 2][x0 + porta] = 'D';
    return {x: x0 + porta, y: y0 + 2};
  };
  var portas = [];
  var pLab = casa(29, 39, 6, 'Q', 3, [1, 5]); portas.push({x:pLab.x, y:pLab.y, tipo:'lab'});
  var pCura = casa(38, 39, 5, 'R', 2, [0, 4]); portas.push({x:pCura.x, y:pCura.y, tipo:'cura'});
  var pLoja = casa(38, 47, 5, 'R', 2, [0, 4]); portas.push({x:pLoja.x, y:pLoja.y, tipo:'loja'});
  var pCasa = casa(29, 47, 5, 'R', 2, [0, 4]); portas.push({x:pCasa.x, y:pCasa.y, tipo:'casa'});
  for (y = 42; y <= 45; y++) { t[y][pLab.x] = 'p'; t[y][pCura.x] = 'p'; }
  for (x = 31; x <= 40; x++) t[50][x] = 'p';
  t[50][36] = 'p';
  for (x = 27; x <= 45; x++) { if (t[52][x] === '.') t[52][x] = 'F'; }
  [[28, 43], [44, 43], [28, 41], [45, 49]].forEach(function (f) { t[f[1]][f[0]] = 'f'; });
  // grama alta de treino ao lado da vila
  for (y = 37; y <= 40; y++) for (x = 43; x <= 46; x++) if (t[y][x] === '.') t[y][x] = 'g';

  var placas = [
    {x:35, y:44, texto:LORE.placas.vila}, {x:33, y:43, texto:LORE.placas.lab}, {x:41, y:43, texto:LORE.placas.cura},
    {x:42, y:51, texto:LORE.placas.loja}, {x:37, y:35, texto:LORE.placas.cerrado}, {x:23, y:44, texto:LORE.placas.pampa},
    {x:13, y:28, texto:LORE.placas.pantanal}, {x:59, y:26, texto:LORE.placas.mata}, {x:61, y:10, texto:LORE.placas.caatinga},
    {x:13, y:10, texto:LORE.placas.amazonia}
  ];
  placas.forEach(function (p) { t[p.y][p.x] = 'l'; });

  // posições dos treinadores (ao lado das trilhas, sem bloquear o caminho)
  var celulas = {cerrado:[36, 27], pampa:[12, 45], pantanal:[12, 27], mata:[60, 27], caatinga:[60, 9], amazonia:[12, 9]};
  var extra = {t_pampa1:[60, 45], b_amazonia:[36, 9]};
  var treinadores = [];
  TREINADORES_PADRAO.forEach(function (tr) {
    var cc = extra[tr.id] || celulas[tr.regiao], pos, dir;
    if (tr.guardiao) { pos = [cc[0] - 1, cc[1] + 3]; dir = 'dir'; }
    else if (tr.id.charAt(0) === 'b') { pos = [cc[0] + 3, cc[1] + 1]; dir = 'cima'; }
    else { pos = [cc[0] + 1, cc[1] - 4]; dir = 'esq'; }
    for (var yy = pos[1] - 1; yy <= pos[1] + 1; yy++) for (var xx = pos[0] - 1; xx <= pos[0] + 1; xx++) if (t[yy][xx] !== 'p' && t[yy][xx] !== 'P') t[yy][xx] = '.';
    treinadores.push({id:tr.id, x:pos[0], y:pos[1], dir:dir});
  });

  var npcs = [
    {visual:'prof', x:33, y:44, dir:'baixo', falas:LORE.prof.slice(0, 3), nome:'Prof. Ipê'},
    {visual:'lojista', x:43, y:50, dir:'esq', falas:['Bem-vindo! O Mercadinho fica aqui do lado: entre pela porta.'], nome:'Dona Flor'},
    {visual:'morador', x:28, y:45, dir:'dir', falas:[LORE.moradores[0], LORE.moradores[1]], nome:'Seu Tião'},
    {visual:'menina', x:44, y:45, dir:'esq', falas:[LORE.moradores[3], LORE.moradores[4]], nome:'Cecília'},
    {visual:'morador', x:13, y:30, dir:'baixo', falas:['O Pantanal enche e seca todo ano. As criaturas aquáticas ficam no aguapé!'], nome:'Pescador'},
    {visual:'menino2', x:58, y:12, dir:'baixo', falas:['Mandacaru quando fulora na seca é sinal que a chuva chega no sertão!'], nome:'Toinho'}
  ];
  npcs.forEach(function (n) { if (t[n.y][n.x] !== 'p') t[n.y][n.x] = '.'; });

  return {
    w: W, h: H,
    tiles: t.map(function (l) { return l.join(''); }),
    biomas: b,
    inicio: {x:36, y:46},
    portas: portas, placas: placas, treinadores: treinadores, npcs: npcs
  };
}

/** Converte o JSON do editor no formato interno do mundo. Lança erro legível se inválido. */
function carregarMapaJSON(o) {
  if (!o || !o.tiles) throw new Error('O JSON precisa ter o campo "tiles".');
  var leg = o.legenda || {};
  var linhas = o.tiles.map(function (l) {
    var arr = typeof l === 'string' ? l.split('') : l;
    return arr.map(function (c) { c = String(c); return leg[c] !== undefined ? leg[c] : c; }).join('');
  });
  var H = linhas.length, W = Math.max.apply(null, linhas.map(function (l) { return l.length; }));
  linhas = linhas.map(function (l) { while (l.length < W) l += 'T'; return l; });
  var biomas = [];
  for (var y = 0; y < H; y++) {
    biomas.push([]);
    for (var x = 0; x < W; x++) {
      var bi = o.bioma || 'cerrado';
      if (o.biomas && o.biomas[y]) bi = LETRA_BIOMA[o.biomas[y].charAt(x)] || bi;
      biomas[y].push(bi);
    }
  }
  var portas = o.portas || [];
  if (!o.portas) for (y = 0; y < H; y++) for (x = 0; x < W; x++) if (linhas[y].charAt(x) === 'D') portas.push({x:x, y:y, tipo:'cura'});
  return {
    w: W, h: H, tiles: linhas, biomas: biomas,
    inicio: o.inicio || {x: Math.floor(W / 2), y: Math.floor(H / 2)},
    portas: portas, placas: o.placas || [], treinadores: o.treinadores || [], npcs: o.npcs || []
  };
}
