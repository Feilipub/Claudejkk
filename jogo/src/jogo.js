/* =====================================================================
 * jogo.js — laço principal, entrada, mundo, batalha em tempo real, menus.
 * Ritmo de caminhada igual ao Emerald (pret/pokeemerald): 1 tile a cada
 * 16 quadros a 60 qps andando, 8 correndo; o quadro da animação troca a
 * cada meio tile (pé esquerdo, passagem, pé direito, passagem).
 * ===================================================================== */
(function () {
'use strict';

var $ = function (id) { return document.getElementById(id); };
var cv = $('tela'), g = cv.getContext('2d');
var VEL_ANDAR = 60, VEL_CORRER = 120; // px nativos por segundo

/* ------------------------------ estado ------------------------------ */
var MUNDO = gerarMundo();
var mapaCustom = null;
var E = null; // estado salvo
var modo = 'titulo';
var agora = 0, tAnt = 0;
var cam = {x:0, y:0};
var tremor = 0;
var particulas = [], flutuantes = [], projeteis = [];
var regiaoAtual = '';
var somLigado = true;

/** Herói: posição em tile + deslocamento enquanto anda. */
var heroi = {tx:0, ty:0, x:0, y:0, dir:'baixo', andando:false, de:null, prog:0, corre:false, parado:0, quadro:0, virar:0};
/** Parceiro: segue o herói pelo rastro; na batalha anda livre. */
var parc = {x:0, y:0, dir:'baixo', andando:false, quadro:0, parado:0, dist:0, livre:false, flash:0, inv:0, recEsq:0, recGolpe:0, recEsp:0, avanco:null, afunda:0, pulo:0};
var rastro = [];
var npcs = [], treinadores = [];
var bat = null; // batalha em andamento

/* ------------------------------ criaturas ------------------------------ */
function especie(esp) {
  if (typeof esp === 'number') return BESTIARIO[esp - 1];
  for (var i = 0; i < INICIAIS.length; i++) if (INICIAIS[i].id === esp) return INICIAIS[i];
  return null;
}
function nomeEsp(c) { var e = especie(c.esp); if (e.evo && c.niv >= e.evoNiv) return e.evo; return e.nome; }

/** Cria uma criatura com atributos provisórios (tamanho + leve variação por espécie). */
function criarCriatura(esp, niv) {
  var e = especie(esp), b = BASE_TAMANHO[e.tam || 'M'];
  var h = hash2(typeof esp === 'number' ? esp : esp.length * 7, 3);
  var vari = function (s) { return 0.88 + ((h >>> s) % 25) / 100; };
  var c = {esp:esp, niv:niv, xp:0, bpv:Math.round(b.pv * vari(1)), batq:Math.round(b.atq * vari(5)), bdef:Math.round(b.def * vari(9))};
  recalcular(c); c.pv = c.pvMax;
  return c;
}
function recalcular(c) {
  c.pvMax = Math.floor(c.bpv * c.niv / 12) + c.niv + 12;
  c.atq = Math.floor(c.batq * c.niv / 10) + 5;
  c.def = Math.floor(c.bdef * c.niv / 10) + 5;
}
function xpProx(niv) { return 20 + niv * niv * 4; }
function golpesDe(c) {
  var t = especie(c.esp).tipos;
  return [Object.assign({tipo:t[0]}, GOLPES[t[0]][0]), Object.assign({tipo:t[1] || t[0]}, GOLPES[t[1] || t[0]][1])];
}

/** Dano: estrutura da fórmula clássica (como no pokemon-showdown, MIT), reescrita. */
function calcularDano(atac, alvo, golpe) {
  var tiposAt = especie(atac.esp).tipos, tiposAl = especie(alvo.esp).tipos;
  var stab = tiposAt.indexOf(golpe.tipo) >= 0 ? 1.2 : 1;
  var ef = eficacia(golpe.tipo, tiposAl);
  var base = ((2 * atac.niv / 5 + 2) * golpe.poder * atac.atq / alvo.def) / 50 + 2;
  var d = Math.max(1, Math.floor(base * stab * ef * (0.85 + Math.random() * 0.15)));
  return {dano:d, ef:ef};
}

/* ------------------------------ tela ------------------------------ */
var ESC = 3;
function ajustarTela() {
  var w = $('telaWrap').clientWidth, h = $('telaWrap').clientHeight;
  ESC = Math.max(2, Math.floor(Math.min(w / 200, h / 150)));
  cv.width = Math.ceil(w / ESC); cv.height = Math.ceil(h / ESC);
  cv.style.width = (cv.width * ESC) + 'px'; cv.style.height = (cv.height * ESC) + 'px';
  g.imageSmoothingEnabled = false;
}
window.addEventListener('resize', ajustarTela);

/* ------------------------------ som (chiptune simples) ------------------------------ */
var ac = null;
function bip(freq, dur, tipo, vol, desliza) {
  if (!somLigado) return;
  try {
    ac = ac || new (window.AudioContext || window.webkitAudioContext)();
    var o = ac.createOscillator(), gn = ac.createGain();
    o.type = tipo || 'square'; o.frequency.value = freq;
    if (desliza) o.frequency.exponentialRampToValueAtTime(desliza, ac.currentTime + dur);
    gn.gain.value = vol || 0.05; gn.gain.exponentialRampToValueAtTime(0.0001, ac.currentTime + dur);
    o.connect(gn); gn.connect(ac.destination); o.start(); o.stop(ac.currentTime + dur);
  } catch (e) { /* sem áudio */ }
}
var SOM = {
  menu: function () { bip(880, 0.06); },
  golpe: function () { bip(300, 0.12, 'sawtooth', 0.05, 120); },
  acerto: function () { bip(140, 0.15, 'square', 0.07, 60); },
  esquiva: function () { bip(500, 0.12, 'triangle', 0.08, 1200); },
  rede: function () { bip(700, 0.1, 'square', 0.04, 300); },
  captura: function () { [523, 659, 784, 1046].forEach(function (f, i) { setTimeout(function () { bip(f, 0.12, 'square', 0.05); }, i * 110); }); },
  nivel: function () { [392, 523, 659, 784].forEach(function (f, i) { setTimeout(function () { bip(f, 0.1, 'triangle', 0.08); }, i * 90); }); },
  alerta: function () { bip(1200, 0.08, 'square', 0.04); setTimeout(function () { bip(1200, 0.08, 'square', 0.04); }, 100); }
};

/* ------------------------------ entrada ------------------------------ */
var tecla = {cima:false, baixo:false, esq:false, dir:false, b:false};
var ordemDir = [];
function apertaDir(d, on) {
  tecla[d] = on;
  ordemDir = ordemDir.filter(function (x) { return x !== d; });
  if (on) ordemDir.push(d);
}
function dirAtual() { return ordemDir.length ? ordemDir[ordemDir.length - 1] : null; }
var MAPA_TECLAS = {ArrowUp:'cima', KeyW:'cima', ArrowDown:'baixo', KeyS:'baixo', ArrowLeft:'esq', KeyA:'esq', ArrowRight:'dir', KeyD:'dir'};
document.addEventListener('keydown', function (ev) {
  if (ev.target && ev.target.tagName === 'INPUT') return;
  var d = MAPA_TECLAS[ev.code];
  if (d) { apertaDir(d, true); ev.preventDefault(); return; }
  if (ev.repeat) return;
  if (ev.code === 'KeyZ' || ev.code === 'Enter' || ev.code === 'Space') { botaoA(); ev.preventDefault(); }
  else if (ev.code === 'KeyX' || ev.code === 'ShiftLeft' || ev.code === 'ShiftRight') { tecla.b = true; botaoB(); }
  else if (ev.code === 'KeyC' || ev.code === 'KeyE') acaoEspecial();
  else if (ev.code === 'Escape' || ev.code === 'KeyM') botaoStart();
});
document.addEventListener('keyup', function (ev) {
  var d = MAPA_TECLAS[ev.code];
  if (d) apertaDir(d, false);
  if (ev.code === 'KeyX' || ev.code === 'ShiftLeft' || ev.code === 'ShiftRight') tecla.b = false;
});
document.querySelectorAll('.dpad button').forEach(function (b) {
  var d = b.getAttribute('data-dir');
  var on = function (e) { e.preventDefault(); apertaDir(d, true); b.classList.add('on'); };
  var off = function (e) { e.preventDefault(); apertaDir(d, false); b.classList.remove('on'); };
  b.addEventListener('pointerdown', on); b.addEventListener('pointerup', off);
  b.addEventListener('pointerleave', off); b.addEventListener('pointercancel', off);
});
function botaoToque(id, fnDown, fnUp) {
  var b = $(id);
  b.addEventListener('pointerdown', function (e) { e.preventDefault(); b.classList.add('on'); fnDown(); });
  var up = function (e) { e.preventDefault(); b.classList.remove('on'); if (fnUp) fnUp(); };
  b.addEventListener('pointerup', up); b.addEventListener('pointerleave', up); b.addEventListener('pointercancel', up);
}
botaoToque('btA', function () { botaoA(); });
botaoToque('btB', function () { tecla.b = true; botaoB(); }, function () { tecla.b = false; });
botaoToque('btStart', function () { botaoStart(); });
botaoToque('btSelect', function () { somLigado = !somLigado; aviso(somLigado ? 'Som ligado' : 'Som desligado'); });
$('hbEsp').addEventListener('click', function () { acaoEspecial(); });
$('hbRede').addEventListener('click', function () { acaoRede(); });
$('hbPoc').addEventListener('click', function () { acaoPocao(); });
$('hbFug').addEventListener('click', function () { acaoFugir(); });

/* ------------------------------ mundo ------------------------------ */
function tileEm(x, y) { if (x < 0 || y < 0 || x >= MUNDO.w || y >= MUNDO.h) return 'T'; return MUNDO.tiles[y].charAt(x); }
function biomaEm(x, y) { x = Math.max(0, Math.min(MUNDO.w - 1, x)); y = Math.max(0, Math.min(MUNDO.h - 1, y)); return MUNDO.biomas[y][x]; }
function ocupado(x, y) {
  if (SOLIDO[tileEm(x, y)]) return true;
  for (var i = 0; i < npcs.length; i++) if (npcs[i].x === x && npcs[i].y === y) return true;
  for (i = 0; i < treinadores.length; i++) if (treinadores[i].x === x && treinadores[i].y === y) return true;
  return false;
}
var DELTA = {cima:[0, -1], baixo:[0, 1], esq:[-1, 0], dir:[1, 0]};

function montarEntidades() {
  npcs = MUNDO.npcs.map(function (n) { return Object.assign({t0:Math.random() * 3000}, n); });
  treinadores = MUNDO.treinadores.map(function (p) {
    var d = null;
    for (var i = 0; i < TREINADORES_PADRAO.length; i++) if (TREINADORES_PADRAO[i].id === p.id) d = TREINADORES_PADRAO[i];
    if (!d) return null;
    return Object.assign({}, d, {x:p.x, y:p.y, dir:p.dir || 'baixo', t0:Math.random() * 3000});
  }).filter(Boolean);
}

function posicionarHeroi(x, y, dir) {
  heroi.tx = x; heroi.ty = y; heroi.x = x * TILE + 8; heroi.y = y * TILE + 15; heroi.dir = dir || 'baixo';
  heroi.andando = false; heroi.prog = 0;
  var d = DELTA[heroi.dir];
  var px = x - d[0], py = y - d[1];
  if (ocupado(px, py)) { px = x; py = y + 1; if (ocupado(px, py)) { px = x; py = y; } }
  parc.x = px * TILE + 8; parc.y = py * TILE + 15; parc.dir = heroi.dir; parc.livre = false;
  rastro = [{x:px, y:py}];
}

/* ------------------------------ movimento do herói ------------------------------ */
function atualizarHeroi(dt) {
  if (modo !== 'mundo' || (bat && bat.fase !== 'fim')) {
    heroi.parado += dt * 1000;
    return;
  }
  var d = dirAtual();
  if (!heroi.andando) {
    if (d) {
      if (d !== heroi.dir && heroi.virar <= 0) { heroi.dir = d; heroi.virar = 90; heroi.parado = 0; return; }
      heroi.virar -= dt * 1000;
      if (heroi.virar > 0) return;
      heroi.dir = d;
      var nx = heroi.tx + DELTA[d][0], ny = heroi.ty + DELTA[d][1];
      if (ocupado(nx, ny)) { heroi.parado += dt * 1000; heroi.quadro = 0; return; }
      heroi.de = {x:heroi.tx, y:heroi.ty};
      rastro.unshift({x:heroi.tx, y:heroi.ty}); rastro.length = Math.min(rastro.length, 4);
      heroi.tx = nx; heroi.ty = ny; heroi.andando = true; heroi.prog = 0; heroi.parado = 0;
      heroi.corre = tecla.b;
    } else { heroi.parado += dt * 1000; heroi.virar = 0; }
  }
  if (heroi.andando) {
    var vel = heroi.corre ? VEL_CORRER : VEL_ANDAR;
    var antes = heroi.prog;
    heroi.prog = Math.min(TILE, heroi.prog + vel * dt);
    heroi.x = heroi.de.x * TILE + 8 + (heroi.tx - heroi.de.x) * heroi.prog;
    heroi.y = heroi.de.y * TILE + 15 + (heroi.ty - heroi.de.y) * heroi.prog;
    // quadro: pé esquerdo / passagem / pé direito / passagem (troca a cada meio tile)
    if (antes < 8 && heroi.prog >= 8) heroi.quadro = (heroi.quadro + 1) & 3;
    if (antes === 0) { heroi.quadro = (heroi.quadro + 1) & 3; poeira(heroi.x, heroi.y); }
    if (heroi.prog >= TILE) {
      heroi.andando = false;
      chegouTile();
      if (!dirAtual()) heroi.quadro = (heroi.quadro + 1) & 3;
    }
  }
}

function poeira(x, y) {
  var t = tileEm(Math.floor(x / TILE), Math.floor(y / TILE));
  if (t === 'g') { for (var i = 0; i < 3; i++) particulas.push({x:x + (Math.random() * 8 - 4), y:y - 6, vx:Math.random() * 30 - 15, vy:-30 - Math.random() * 20, vida:0.5, cor:Math.random() < 0.5 ? '#3c9838' : '#78d060', tam:2, g:80}); return; }
  if (t === 'w' || t === 'h' || t === 'm' || t === 'P') { particulas.push({x:x, y:y - 1, vx:0, vy:0, vida:0.35, cor:'#c8f0ff', tam:1, anel:true}); return; }
  particulas.push({x:x - 3, y:y - 1, vx:-12, vy:-6, vida:0.3, cor:'rgba(240,230,200,.8)', tam:2});
  particulas.push({x:x + 3, y:y - 1, vx:12, vy:-6, vida:0.3, cor:'rgba(240,230,200,.8)', tam:2});
}

function chegouTile() {
  var t = tileEm(heroi.tx, heroi.ty), bi = biomaEm(heroi.tx, heroi.ty);
  if (bi !== regiaoAtual) { regiaoAtual = bi; mostrarRegiao(bi); }
  if ((t === 'g' || t === 'h') && agora - (E.ultimaBatalha || 0) > 1500 && Math.random() < REGRAS.chanceEncontro) {
    iniciarSelvagem(t);
  }
}

function atualizarParceiroSeguindo(dt) {
  if (parc.livre) return;
  var alvo = rastro[0];
  if (!alvo) return;
  var ax = alvo.x * TILE + 8, ay = alvo.y * TILE + 15;
  var dx = ax - parc.x, dy = ay - parc.y, dist = Math.abs(dx) + Math.abs(dy);
  if (dist > 0.5) {
    var vel = (heroi.corre ? VEL_CORRER : VEL_ANDAR) * (dist > 20 ? 1.6 : 1);
    var passo = Math.min(dist, vel * dt);
    if (Math.abs(dx) > Math.abs(dy)) { parc.x += Math.sign(dx) * Math.min(Math.abs(dx), passo); parc.dir = dx < 0 ? 'esq' : 'dir'; }
    else { parc.y += Math.sign(dy) * Math.min(Math.abs(dy), passo); parc.dir = dy < 0 ? 'cima' : 'baixo'; }
    var antes = parc.dist; parc.dist += passo;
    if (Math.floor(antes / 8) !== Math.floor(parc.dist / 8)) { parc.quadro = (parc.quadro + 1) & 3; if (parc.quadro % 2 === 0) poeira(parc.x, parc.y); }
    parc.andando = true; parc.parado = 0;
  } else {
    parc.andando = false; parc.parado += dt * 1000;
    if (!heroi.andando && parc.parado > 400) { var hd = {cima:'cima', baixo:'baixo', esq:'esq', dir:'dir'}; parc.dir = parc.parado > 6000 ? parc.dir : parc.dir; }
  }
}

/* ------------------------------ interação (A) ------------------------------ */
function botaoA() {
  if (modo === 'dialogo') { avancarDialogo(); return; }
  if (modo === 'painel' || modo === 'titulo') return;
  if (bat && bat.fase === 'luta') { acaoGolpe(); return; }
  if (modo !== 'mundo' || heroi.andando) return;
  var fx = heroi.tx + DELTA[heroi.dir][0], fy = heroi.ty + DELTA[heroi.dir][1];
  for (var i = 0; i < treinadores.length; i++) {
    var tr = treinadores[i];
    if (tr.x === fx && tr.y === fy) { tr.dir = oposto(heroi.dir); falarTreinador(tr); return; }
  }
  for (i = 0; i < npcs.length; i++) {
    var n = npcs[i];
    if (n.x === fx && n.y === fy) { n.dir = oposto(heroi.dir); dialogo(n.falas, n.nome); return; }
  }
  var t = tileEm(fx, fy);
  if (t === 'l') { var pl = MUNDO.placas.filter(function (p) { return p.x === fx && p.y === fy; })[0]; dialogo([pl ? pl.texto : 'A placa está apagada pelo tempo.'], 'Placa'); return; }
  if (t === 'D') { entrarPorta(fx, fy); return; }
  if (t === 'w') { dialogo(['A água está limpa e fresca. Dá para ver peixinhos lá no fundo.']); return; }
}
function oposto(d) { return {cima:'baixo', baixo:'cima', esq:'dir', dir:'esq'}[d]; }

function entrarPorta(x, y) {
  var p = MUNDO.portas.filter(function (q) { return q.x === x && q.y === y; })[0] || {tipo:'casa'};
  if (p.tipo === 'cura' || p.tipo === 'casa') {
    curarEquipe();
    dialogo(p.tipo === 'cura' ? ['Enfermeira Raio de Sol: Bem-vindo ao Posto de Cura!', 'Pronto! Suas criaturas estão novinhas em folha. Volte sempre!'] : ['Mãe: Que bom te ver! Descansa um pouco...', 'Sua equipe descansou e está com o PV cheio.'], p.tipo === 'cura' ? 'Posto de Cura' : 'Casa');
  } else if (p.tipo === 'loja') abrirLoja();
  else if (p.tipo === 'lab') {
    var n = E.sementes.length;
    dialogo(['Prof. Ipê: Você já tem ' + n + ' de 6 Sementes de Ipê' + (n ? '!' : '.'),
      'Sua Brasilex registra ' + E.vistos.length + ' criaturas vistas e ' + E.capturados.length + ' capturadas de 60.',
      n >= 6 ? 'Com as seis Sementes, o Ipê Ancestral vai voltar a florir! Obrigado, de coração.' : 'Os Guardiões ficam no centro de cada bioma. Siga as trilhas!'], 'Laboratório');
  }
}

function curarEquipe() { E.equipe.forEach(function (c) { c.pv = c.pvMax; }); salvar(true); }

/* ------------------------------ diálogo ------------------------------ */
var dlg = null;
function dialogo(falas, nome, fim) {
  dlg = {falas:falas.slice(), i:0, nome:nome || '', fim:fim, mostrado:0, modoAnt:modo === 'dialogo' ? 'mundo' : modo};
  modo = 'dialogo';
  $('dialogo').style.display = 'block';
  $('dlgNome').textContent = dlg.nome;
  $('dlgTexto').textContent = '';
}
function avancarDialogo() {
  if (!dlg) return;
  var txt = dlg.falas[dlg.i];
  if (dlg.mostrado < txt.length) { dlg.mostrado = txt.length; return; }
  SOM.menu();
  dlg.i++; dlg.mostrado = 0;
  if (dlg.i >= dlg.falas.length) {
    var f = dlg.fim; modo = dlg.modoAnt; dlg = null;
    $('dialogo').style.display = 'none';
    if (f) f();
  }
}
function atualizarDialogo(dt) {
  if (!dlg) return;
  var txt = dlg.falas[dlg.i];
  dlg.mostrado = Math.min(txt.length, dlg.mostrado + dt * 55);
  $('dlgTexto').textContent = txt.slice(0, Math.floor(dlg.mostrado));
}

var avisoT = null;
function aviso(txt, ms) {
  $('aviso').textContent = txt; $('aviso').classList.add('on');
  clearTimeout(avisoT); avisoT = setTimeout(function () { $('aviso').classList.remove('on'); }, ms || 1800);
}
var regT = null;
function mostrarRegiao(bi) {
  var r = REGIOES[bi]; if (!r) return;
  $('placaRegiao').innerHTML = r.nome + '<small>' + r.sub + '</small>';
  $('placaRegiao').classList.add('on');
  clearTimeout(regT); regT = setTimeout(function () { $('placaRegiao').classList.remove('on'); }, 2400);
}

/* ------------------------------ BATALHA EM TEMPO REAL ------------------------------ */
function poolRegiao(bi, tile) {
  var reg = bi === 'vila' ? 'cerrado' : bi;
  var todos = BESTIARIO.filter(function (e) { return e.regiao === reg; });
  var p = todos.filter(function (e) { return tile === 'h' ? (e.corpo === 'peixe' || (e.tipos[0] === 'Água' && e.corpo !== 'ave')) : e.corpo !== 'peixe'; });
  if (!p.length) p = todos;
  if (bi === 'vila') p = p.filter(function (e) { return e.tam !== 'G'; });
  return p;
}
function sortearEspecie(pool) {
  var pesos = pool.map(function (e) { return e.tam === 'G' ? 1 : (e.tam === 'M' ? 3 : 4); });
  var s = pesos.reduce(function (a, b) { return a + b; }, 0), r = Math.random() * s;
  for (var i = 0; i < pool.length; i++) { r -= pesos[i]; if (r <= 0) return pool[i]; }
  return pool[0];
}

/** Acha um ponto livre perto do herói para a criatura surgir. */
function pontoLivre(cx, cy, raioMin, raioMax) {
  for (var tent = 0; tent < 40; tent++) {
    var a = Math.random() * Math.PI * 2, r = raioMin + Math.random() * (raioMax - raioMin);
    var x = Math.round(cx + Math.cos(a) * r), y = Math.round(cy + Math.sin(a) * r);
    if (!SOLIDO[tileEm(x, y)] && !(x === heroi.tx && y === heroi.ty)) return {x:x * TILE + 8, y:y * TILE + 15};
  }
  return {x:cx * TILE + 8, y:(cy + 2) * TILE + 15};
}

function ativoIdx() { for (var i = 0; i < E.equipe.length; i++) if (E.equipe[i].pv > 0) return i; return -1; }

function iniciarSelvagem(tile) {
  var bi = biomaEm(heroi.tx, heroi.ty), reg = REGIOES[bi];
  var e = sortearEspecie(poolRegiao(bi, tile));
  var niv = reg.niv[0] + Math.floor(Math.random() * (reg.niv[1] - reg.niv[0] + 1));
  var cri = criarCriatura(e.n, niv);
  var p = pontoLivre(heroi.tx, heroi.ty, 2, 3);
  comecarBatalha({inimigo:cri, x:p.x, y:p.y, treinador:null, fila:[]});
  aviso('Um ' + e.nome + ' selvagem apareceu!', 2200);
}

function comecarBatalha(o) {
  var idx = ativoIdx();
  if (idx < 0) return;
  E.ativo = idx;
  heroi.andando = false; heroi.quadro = 0;
  var ox = heroi.x, oy = heroi.y;
  bat = {
    fase:'entrada', t:0, treinador:o.treinador, fila:o.fila, centro:{x:(ox + o.x) / 2, y:(oy + o.y) / 2},
    ini:novoLutador(o.inimigo, o.x, o.y), rede:null, msg:'', alerta:0.6
  };
  bat.ini.pulo = 1; // sai pulando da grama
  registrarVisto(o.inimigo.esp);
  parc.livre = true; parc.inv = 0; parc.recEsq = 0; parc.recGolpe = 0; parc.recEsp = 0; parc.afunda = 0; parc.avanco = null;
  SOM.alerta();
  atualizarHud();
}

function novoLutador(cri, x, y) {
  return {c:cri, x:x, y:y, dir:'baixo', andando:false, quadro:0, dist:0, flash:0, estado:'vagar', t:1 + Math.random(), alvoX:x, alvoY:y,
          aviso:0, avanco:null, afunda:0, pulo:0, kb:{x:0, y:0}, parado:0};
}
function registrarVisto(esp) { if (typeof esp === 'number' && E.vistos.indexOf(esp) < 0) E.vistos.push(esp); }

function atualizarHud() {
  var on = !!(bat && bat.fase !== 'fim');
  $('hudBatalha').style.display = on ? 'flex' : 'none';
  if (!on) return;
  var c = E.equipe[E.ativo];
  $('hbNome').textContent = nomeEsp(c) + ' Nv' + c.niv + '  ' + c.pv + '/' + c.pvMax;
  var pct = Math.max(0, c.pv / c.pvMax);
  $('hbPv').style.width = (pct * 100) + '%';
  $('hbPv').style.background = pct > 0.5 ? '#48b848' : (pct > 0.2 ? '#f0c030' : '#e04838');
  $('hbRede').textContent = 'REDE ' + E.redes; $('hbPoc').textContent = 'POÇÃO ' + E.pocoes;
  $('hbRede').disabled = !!bat.treinador || E.redes <= 0;
  $('hbFug').disabled = !!bat.treinador;
  $('hbEsp').textContent = parc.recEsp > 0 ? 'ESPECIAL ' + Math.ceil(parc.recEsp / 1000) + 's' : 'ESPECIAL';
}

function moverLivre(ent, dx, dy) {
  // anda respeitando tiles sólidos e o raio da arena
  var nx = ent.x + dx, ny = ent.y + dy;
  var ok = function (x, y) {
    if (SOLIDO[tileEm(Math.floor(x / TILE), Math.floor((y - 2) / TILE))]) return false;
    var ddx = x - bat.centro.x, ddy = y - bat.centro.y;
    return ddx * ddx + ddy * ddy < REGRAS.raioArena * REGRAS.raioArena;
  };
  if (ok(nx, ent.y)) ent.x = nx;
  if (ok(ent.x, ny)) ent.y = ny;
}

function animarPasso(ent, dist) {
  var antes = ent.dist; ent.dist += dist;
  if (Math.floor(antes / 7) !== Math.floor(ent.dist / 7)) { ent.quadro = (ent.quadro + 1) & 3; if (ent.quadro % 2 === 0) poeira(ent.x, ent.y); }
}
function dirDe(dx, dy) { return Math.abs(dx) > Math.abs(dy) ? (dx < 0 ? 'esq' : 'dir') : (dy < 0 ? 'cima' : 'baixo'); }

function atualizarBatalha(dt) {
  if (!bat) return;
  var ms = dt * 1000;
  bat.t += dt;
  var ini = bat.ini, eu = E.equipe[E.ativo];
  // camera foca no meio da luta
  bat.centroCam = {x:(parc.x + ini.x) / 2, y:(parc.y + ini.y) / 2};
  if (ini.pulo > 0) ini.pulo = Math.max(0, ini.pulo - dt * 2.2);
  if (bat.fase === 'entrada') {
    // parceiro entra na arena ao lado do herói
    var ax = heroi.x + (ini.x < heroi.x ? -14 : 14), ay = heroi.y + 4;
    var dx = ax - parc.x, dy = ay - parc.y, d = Math.hypot(dx, dy);
    if (d > 1) { var v = Math.min(d, 90 * dt); parc.x += dx / d * v; parc.y += dy / d * v; parc.dir = dirDe(dx, dy); animarPasso(parc, v); parc.andando = true; }
    if (bat.t > 0.9) { bat.fase = 'luta'; parc.andando = false; }
    return;
  }
  if (bat.fase === 'rede') { atualizarRede(dt); return; }
  if (bat.fase === 'troca') { bat.t2 -= dt; if (bat.t2 <= 0) bat.fase = 'luta'; return; }
  if (bat.fase !== 'luta') return;

  // ---- parceiro: controlado pelo direcional ----
  parc.recEsq = Math.max(0, parc.recEsq - ms); parc.inv = Math.max(0, parc.inv - ms);
  parc.recGolpe = Math.max(0, parc.recGolpe - ms); parc.recEsp = Math.max(0, parc.recEsp - ms);
  parc.flash = Math.max(0, parc.flash - ms);
  if (parc.avanco) {
    var a = parc.avanco; a.t += dt;
    var k = Math.min(1, a.t / a.dur);
    var ida = k < 0.5 ? k * 2 : (2 - k * 2);
    parc.x = a.ox + (a.tx - a.ox) * ida * (a.volta ? 1 : 0) + (a.volta ? 0 : (a.tx - a.ox) * k);
    parc.y = a.oy + (a.ty - a.oy) * ida * (a.volta ? 1 : 0) + (a.volta ? 0 : (a.ty - a.oy) * k);
    if (!a.acertou && a.golpe && Math.hypot(parc.x - ini.x, parc.y - ini.y) < 16) { a.acertou = true; acertar(eu, ini, a.golpe, parc); }
    if (a.t >= a.dur) { parc.avanco = null; }
  } else {
    var dd = dirAtual();
    if (dd) {
      var vel = 72 * dt; moverLivre(parc, DELTA[dd][0] * vel, DELTA[dd][1] * vel);
      parc.dir = dd; animarPasso(parc, vel); parc.andando = true; parc.parado = 0;
    } else { parc.andando = false; parc.parado += ms; }
  }
  if (parc.kb && (parc.kb.x || parc.kb.y)) { moverLivre(parc, parc.kb.x * dt, parc.kb.y * dt); parc.kb.x *= 0.85; parc.kb.y *= 0.85; if (Math.abs(parc.kb.x) + Math.abs(parc.kb.y) < 2) parc.kb = {x:0, y:0}; }

  // ---- criatura inimiga: IA com aviso "!" antes de atacar ----
  ini.flash = Math.max(0, ini.flash - ms);
  if (ini.kb.x || ini.kb.y) { moverLivre(ini, ini.kb.x * dt, ini.kb.y * dt); ini.kb.x *= 0.85; ini.kb.y *= 0.85; if (Math.abs(ini.kb.x) + Math.abs(ini.kb.y) < 2) ini.kb = {x:0, y:0}; }
  if (ini.c.pv <= 0) return;
  var ddx = parc.x - ini.x, ddy = parc.y - ini.y, dist = Math.hypot(ddx, ddy);
  ini.t -= dt;
  if (ini.estado === 'vagar') {
    var alvoD = dist > 46 ? 1 : (dist < 26 ? -1 : 0);
    var lat = Math.sin(bat.t * 1.7) * 0.8;
    var vx = (ddx / (dist || 1)) * alvoD - (ddy / (dist || 1)) * lat, vy = (ddy / (dist || 1)) * alvoD + (ddx / (dist || 1)) * lat;
    var vv = 40 * dt, mag = Math.hypot(vx, vy) || 1;
    if (mag > 0.2) { moverLivre(ini, vx / mag * vv, vy / mag * vv); animarPasso(ini, vv); ini.andando = true; }
    else ini.andando = false;
    ini.dir = dirDe(ddx, ddy);
    if (ini.t <= 0) { ini.estado = 'aviso'; ini.aviso = REGRAS.avisoInimigo; ini.golpe = golpesDe(ini.c)[Math.random() < 0.28 ? 1 : 0]; SOM.alerta(); }
  } else if (ini.estado === 'aviso') {
    ini.andando = false; ini.aviso -= ms;
    if (ini.aviso <= 0) {
      ini.estado = 'vagar'; ini.t = 1.3 + Math.random() * 1.3;
      if (ini.golpe.alc === 'perto') {
        ini.avanco = {t:0, dur:0.32, ox:ini.x, oy:ini.y, tx:parc.x, ty:parc.y, acertou:false};
      } else {
        lancarProjetil(ini, parc, ini.golpe, ini.c, eu);
      }
      SOM.golpe();
    }
  }
  if (ini.avanco) {
    var b2 = ini.avanco; b2.t += dt;
    var k2 = Math.min(1, b2.t / b2.dur), ida2 = k2 < 0.5 ? k2 * 2 : (2 - k2 * 2);
    ini.x = b2.ox + (b2.tx - b2.ox) * ida2 * 0.9; ini.y = b2.oy + (b2.ty - b2.oy) * ida2 * 0.9;
    if (!b2.acertou && Math.hypot(parc.x - ini.x, parc.y - ini.y) < 14) { b2.acertou = true; if (parc.inv <= 0) acertar(ini.c, parc, ini.golpe, ini); else desviou(); }
    if (b2.t >= b2.dur) ini.avanco = null;
  }
  if (bat.tHud === undefined || (bat.tHud -= dt) <= 0) { bat.tHud = 0.25; atualizarHud(); }
}

function desviou() { flutuante(parc.x, parc.y - 26, 'Esquivou!', '#88d8ff'); }

/** Aplica o dano de `golpe` vindo de `atac` (criatura) em `alvoEnt` (entidade). */
function acertar(atac, alvoEnt, golpe, atacEnt) {
  var alvoCri = alvoEnt === parc ? E.equipe[E.ativo] : alvoEnt.c;
  var r = calcularDano(atac, alvoCri, golpe);
  alvoCri.pv = Math.max(0, alvoCri.pv - r.dano);
  alvoEnt.flash = 180; tremor = r.ef > 1 ? 0.25 : 0.12;
  var ang = Math.atan2(alvoEnt.y - atacEnt.y, alvoEnt.x - atacEnt.x);
  alvoEnt.kb = {x:Math.cos(ang) * 120, y:Math.sin(ang) * 120};
  flutuante(alvoEnt.x, alvoEnt.y - 28, '-' + r.dano, r.ef > 1 ? '#ffe040' : '#ffffff');
  if (r.ef > 1) flutuante(alvoEnt.x, alvoEnt.y - 38, 'Super eficaz!', '#ffe040');
  else if (r.ef < 1) flutuante(alvoEnt.x, alvoEnt.y - 38, 'Pouco eficaz', '#c0c0c0');
  faiscas(alvoEnt.x, alvoEnt.y - 10, TIPOS[golpe.tipo] ? TIPOS[golpe.tipo].cor : '#fff', 8);
  SOM.acerto();
  if (alvoCri.pv <= 0) desmaiou(alvoEnt);
  atualizarHud();
}

function lancarProjetil(deEnt, paraEnt, golpe, atacCri, alvoCriAoLancar) {
  var ang = Math.atan2(paraEnt.y - deEnt.y, paraEnt.x - deEnt.x), vel = golpe.poder > 50 ? 150 : 130;
  projeteis.push({x:deEnt.x, y:deEnt.y - 10, vx:Math.cos(ang) * vel, vy:Math.sin(ang) * vel, vida:1.4, golpe:golpe, de:deEnt, atac:atacCri,
                  alvo:paraEnt, tam:golpe.poder > 50 ? 5 : 3, cor:TIPOS[golpe.tipo].cor, esc:TIPOS[golpe.tipo].esc});
}

function atualizarProjeteis(dt) {
  for (var i = projeteis.length - 1; i >= 0; i--) {
    var p = projeteis[i];
    p.x += p.vx * dt; p.y += p.vy * dt; p.vida -= dt;
    if (Math.random() < 0.6) particulas.push({x:p.x, y:p.y, vx:0, vy:0, vida:0.25, cor:p.cor, tam:2});
    var a = p.alvo, morto = false;
    if (bat && bat.fase === 'luta' && Math.hypot(a.x - p.x, (a.y - 10) - p.y) < 11) {
      if (a === parc && parc.inv > 0) { desviou(); morto = true; }
      else if ((a === parc ? E.equipe[E.ativo].pv : a.c.pv) > 0) { acertar(p.atac, a, p.golpe, p.de); morto = true; }
    }
    if (morto || p.vida <= 0 || SOLIDO[tileEm(Math.floor(p.x / TILE), Math.floor(p.y / TILE))] && tileEm(Math.floor(p.x / TILE), Math.floor(p.y / TILE)) !== 'w') {
      faiscas(p.x, p.y, p.cor, 4); projeteis.splice(i, 1);
    }
  }
}

/* ---- ações do jogador na batalha ---- */
function acaoGolpe(especial) {
  if (!bat || bat.fase !== 'luta' || parc.avanco) return;
  var eu = E.equipe[E.ativo];
  if (especial) { if (parc.recEsp > 0) { aviso('Especial recarregando...'); return; } parc.recEsp = REGRAS.especialRecarga; }
  else { if (parc.recGolpe > 0) return; parc.recGolpe = REGRAS.golpeRecarga; }
  var golpe = golpesDe(eu)[especial ? 1 : 0], ini = bat.ini;
  parc.dir = dirDe(ini.x - parc.x, ini.y - parc.y);
  if (golpe.alc === 'perto') {
    var d = Math.hypot(ini.x - parc.x, ini.y - parc.y), alc = Math.min(d, 40);
    var tx = parc.x + (ini.x - parc.x) / (d || 1) * alc, ty = parc.y + (ini.y - parc.y) / (d || 1) * alc;
    parc.avanco = {t:0, dur:0.28, ox:parc.x, oy:parc.y, tx:tx, ty:ty, volta:true, golpe:golpe, acertou:false};
  } else lancarProjetil(parc, ini, golpe, eu);
  flutuante(parc.x, parc.y - 30, golpe.nome, especial ? '#ffb0e0' : '#ffffff', 0.7);
  SOM.golpe();
  atualizarHud();
}
function acaoEspecial() { if (bat && bat.fase === 'luta') acaoGolpe(true); }

function botaoB() {
  if (modo === 'dialogo') { avancarDialogo(); return; }
  if (modo === 'painel') { fecharPainel(); return; }
  if (!bat || bat.fase !== 'luta') return;
  if (parc.recEsq > 0 || parc.avanco) return;
  var d = dirAtual(), vx, vy;
  if (d) { vx = DELTA[d][0]; vy = DELTA[d][1]; }
  else { var dx = parc.x - bat.ini.x, dy = parc.y - bat.ini.y, m = Math.hypot(dx, dy) || 1; vx = dx / m; vy = dy / m; }
  parc.recEsq = REGRAS.esquivaRecarga; parc.inv = REGRAS.esquivaInvencivel;
  parc.kb = {x:vx * REGRAS.esquivaDist * 6, y:vy * REGRAS.esquivaDist * 6};
  SOM.esquiva();
  for (var i = 0; i < 6; i++) particulas.push({x:parc.x, y:parc.y - 8, vx:Math.random() * 40 - 20, vy:Math.random() * 40 - 20, vida:0.3, cor:'#88d8ff', tam:2});
}

function acaoPocao() {
  if (!bat || bat.fase !== 'luta') return;
  if (E.pocoes <= 0) { aviso('Sem poções! Compre no Mercadinho.'); return; }
  var c = E.equipe[E.ativo];
  if (c.pv >= c.pvMax) { aviso('O PV já está cheio.'); return; }
  E.pocoes--; var cura = Math.min(c.pvMax - c.pv, REGRAS.curaPocao + Math.floor(c.pvMax * 0.25));
  c.pv += cura; flutuante(parc.x, parc.y - 28, '+' + cura, '#80ff90');
  for (var i = 0; i < 10; i++) particulas.push({x:parc.x + Math.random() * 16 - 8, y:parc.y - Math.random() * 16, vx:0, vy:-30, vida:0.6, cor:'#80ff90', tam:2});
  SOM.nivel(); atualizarHud();
}

function acaoFugir() {
  if (!bat || bat.fase !== 'luta') return;
  if (bat.treinador) { aviso('Não dá para fugir de um treinador!'); return; }
  aviso('Vocês fugiram em segurança!');
  encerrarBatalha();
}

function acaoRede() {
  if (!bat || bat.fase !== 'luta') return;
  if (bat.treinador) { aviso('Não se captura criatura de treinador!'); return; }
  if (E.redes <= 0) { aviso('Sem redes! Compre no Mercadinho.'); return; }
  E.redes--;
  var ini = bat.ini, e = especie(ini.c.esp);
  var taxa = {P:0.95, M:0.75, G:0.5}[e.tam];
  var chance = Math.min(0.95, (1 - 0.75 * ini.c.pv / ini.c.pvMax) * taxa * (ini.c.niv > 12 ? 0.8 : 1));
  bat.rede = {t:0, x:heroi.x, y:heroi.y - 12, ox:heroi.x, oy:heroi.y - 12, tx:ini.x, ty:ini.y - 8, sacode:0, sucesso:Math.random() < chance, fase:'voa'};
  bat.fase = 'rede';
  heroi.dir = dirDe(ini.x - heroi.x, ini.y - heroi.y);
  SOM.rede(); atualizarHud();
}

function atualizarRede(dt) {
  var r = bat.rede; r.t += dt;
  if (r.fase === 'voa') {
    var k = Math.min(1, r.t / 0.5);
    r.x = r.ox + (r.tx - r.ox) * k; r.y = r.oy + (r.ty - r.oy) * k - Math.sin(k * Math.PI) * 22;
    if (k >= 1) { r.fase = 'sacode'; r.t = 0; bat.ini.escondido = true; faiscas(r.x, r.y, '#ffffff', 10); }
  } else if (r.fase === 'sacode') {
    var n = Math.floor(r.t / 0.55);
    if (n !== r.sacode) { r.sacode = n; bip(400, 0.05, 'square', 0.04); }
    var lim = r.sucesso ? 3 : 1 + Math.floor(Math.random() * 2);
    if (r.t > 0.55 * (r.sucesso ? 3 : 2) + 0.2) {
      if (r.sucesso) {
        r.fase = 'ok'; SOM.captura(); faiscas(r.x, r.y, '#ffe040', 16);
        var c = bat.ini.c;
        if (E.capturados.indexOf(c.esp) < 0) E.capturados.push(c.esp);
        var msg = c.esp && especie(c.esp).nome + ' foi capturado!';
        if (E.equipe.length < 6) { E.equipe.push(c); msg += ' Entrou na equipe.'; }
        else { E.caixa.push(c); msg += ' Foi para a caixa do Prof. Ipê.'; }
        setTimeout(function () { encerrarBatalha(); dialogo([msg]); }, 700);
      } else {
        r.fase = 'falhou'; bat.ini.escondido = false; faiscas(r.x, r.y, '#ffffff', 10);
        aviso('Ah, não! Escapou da rede!'); bat.ini.estado = 'aviso'; bat.ini.aviso = 300; bat.ini.golpe = golpesDe(bat.ini.c)[0];
        bat.rede = null; bat.fase = 'luta';
      }
    }
  }
}

function desmaiou(ent) {
  ent.afundando = true;
  if (ent === parc) {
    var c = E.equipe[E.ativo];
    setTimeout(function () {
      var prox = ativoIdx();
      if (prox >= 0) {
        E.ativo = prox; parc.afunda = 0; parc.afundando = false; parc.x = heroi.x + 12; parc.y = heroi.y + 2;
        aviso(nomeEsp(c) + ' desmaiou! Vai, ' + nomeEsp(E.equipe[prox]) + '!');
        bat.fase = 'troca'; bat.t2 = 0.8; atualizarHud();
      } else derrota();
    }, 900);
  } else {
    var eu = E.equipe[E.ativo];
    var xp = Math.floor(40 * ent.c.niv / 5 * (bat.treinador ? 1.5 : 1));
    setTimeout(function () { ganharXP(eu, xp, function () {
      if (bat && bat.fila && bat.fila.length) proximaDoTreinador();
      else if (bat && bat.treinador) venceuTreinador();
      else encerrarBatalha();
    }); }, 900);
  }
}

function ganharXP(c, xp, depois) {
  c.xp += xp;
  flutuante(parc.x, parc.y - 34, '+' + xp + ' XP', '#a0e0ff');
  var falas = [];
  while (c.xp >= xpProx(c.niv)) {
    c.xp -= xpProx(c.niv); c.niv++;
    var pvAnt = c.pvMax; recalcular(c); c.pv += c.pvMax - pvAnt;
    falas.push(nomeEsp(c) + ' subiu para o nível ' + c.niv + '!');
    var e = especie(c.esp);
    if (e.evo && c.niv === e.evoNiv) falas.push('O quê?! ' + e.nome + ' está evoluindo... virou ' + e.evo + '!');
  }
  if (falas.length) { SOM.nivel(); dialogo(falas, '', depois); }
  else depois();
}

function proximaDoTreinador() {
  var tr = bat.treinador, prox = bat.fila.shift();
  var p = pontoLivre(Math.floor(bat.ini.x / TILE), Math.floor(bat.ini.y / TILE), 0, 1);
  bat.ini = novoLutador(prox, p.x, p.y); bat.ini.pulo = 1;
  registrarVisto(prox.esp);
  aviso(tr.nome + ' mandou ' + especie(prox.esp).nome + '!');
  bat.fase = 'troca'; bat.t2 = 0.8;
}

function venceuTreinador() {
  var tr = bat.treinador;
  E.derrotados.push(tr.id);
  var premio = tr.niv * 25 * (tr.guardiao ? 2 : 1);
  E.dinheiro += premio;
  var falas = [tr.nome + ': ' + (tr.guardiao ? 'Você tem o coração de um guardião. Leve isto.' : 'Puxa, você é bom mesmo!'), 'Você ganhou R$ ' + premio + '.'];
  if (tr.guardiao && E.sementes.indexOf(tr.semente) < 0) { E.sementes.push(tr.semente); falas.push('Você recebeu a ' + tr.semente + '! (' + E.sementes.length + '/6)'); }
  if (tr.guardiao) { E.redes += 2; falas.push('E também 2 Redes!'); }
  if (E.sementes.length >= 6) falas.push('Você reuniu as 6 Sementes de Ipê! Volte ao Laboratório do Prof. Ipê!');
  encerrarBatalha();
  dialogo(falas, tr.nome);
}

function derrota() {
  encerrarBatalha();
  E.dinheiro = Math.floor(E.dinheiro / 2);
  dialogo(['Sua equipe toda desmaiou...', 'Você correu de volta para a Vila Verdejante e perdeu metade do dinheiro.'], '', function () {
    curarEquipe(); posicionarHeroi(MUNDO.inicio.x, MUNDO.inicio.y, 'baixo');
  });
}

function encerrarBatalha() {
  if (!bat) return;
  bat = null; projeteis = []; parc.livre = false; parc.afunda = 0; parc.afundando = false; parc.avanco = null; parc.inv = 0;
  E.ultimaBatalha = agora;
  rastro = [{x:heroi.tx - DELTA[heroi.dir][0], y:heroi.ty - DELTA[heroi.dir][1]}];
  if (ocupado(rastro[0].x, rastro[0].y)) rastro = [{x:heroi.tx, y:heroi.ty}];
  atualizarHud(); salvar(true);
}

/* ---- treinadores ---- */
function falarTreinador(tr) {
  if (E.derrotados.indexOf(tr.id) >= 0) {
    dialogo([tr.guardiao ? 'Cuide bem da ' + tr.semente + '. O Ipê Ancestral conta com você.' : 'Foi uma ótima batalha! Vou treinar mais.'], tr.nome);
    return;
  }
  if (ativoIdx() < 0) { dialogo(['Sua equipe está desmaiada. Cure-se no Posto de Cura primeiro!'], tr.nome); return; }
  dialogo([tr.fala, 'Vamos batalhar!'], tr.nome, function () {
    var fila = tr.equipe.map(function (n) { return criarCriatura(n, tr.niv); });
    var prim = fila.shift();
    var p = pontoLivre(tr.x, tr.y, 1, 2);
    comecarBatalha({inimigo:prim, x:p.x, y:p.y, treinador:tr, fila:fila});
    aviso(tr.nome + ' mandou ' + especie(prim.esp).nome + '!');
  });
}

/* ------------------------------ partículas ------------------------------ */
function faiscas(x, y, cor, n) { for (var i = 0; i < n; i++) { var a = Math.random() * 6.28, v = 30 + Math.random() * 60; particulas.push({x:x, y:y, vx:Math.cos(a) * v, vy:Math.sin(a) * v, vida:0.35, cor:cor, tam:2}); } }
function flutuante(x, y, txt, cor, vida) { flutuantes.push({x:x, y:y, txt:txt, cor:cor, vida:vida || 0.9, v0:vida || 0.9}); }
function atualizarParticulas(dt) {
  for (var i = particulas.length - 1; i >= 0; i--) {
    var p = particulas[i]; p.x += p.vx * dt; p.y += p.vy * dt; if (p.g) p.vy += p.g * dt; p.vida -= dt;
    if (p.vida <= 0) particulas.splice(i, 1);
  }
  for (i = flutuantes.length - 1; i >= 0; i--) { var f = flutuantes[i]; f.y -= 16 * dt; f.vida -= dt; if (f.vida <= 0) flutuantes.splice(i, 1); }
}

/* ------------------------------ desenho ------------------------------ */
var tAgua = 0;
function desenhar() {
  var W = cv.width, H = cv.height;
  var foco = bat && bat.centroCam ? bat.centroCam : {x:heroi.x, y:heroi.y - 8};
  var alvoX = foco.x - W / 2, alvoY = foco.y - H / 2;
  cam.x += (alvoX - cam.x) * (bat ? 0.12 : 1); cam.y += (alvoY - cam.y) * (bat ? 0.12 : 1);
  cam.x = Math.max(0, Math.min(MUNDO.w * TILE - W, cam.x)); cam.y = Math.max(0, Math.min(MUNDO.h * TILE - H, cam.y));
  var cx = Math.round(cam.x + (tremor > 0 ? (Math.random() * 4 - 2) : 0)), cy = Math.round(cam.y + (tremor > 0 ? (Math.random() * 4 - 2) : 0));
  g.setTransform(1, 0, 0, 1, 0, 0);
  g.fillStyle = '#000'; g.fillRect(0, 0, W, H);
  var q = Math.floor(agora / 400) % 6;
  var x0 = Math.floor(cx / TILE), y0 = Math.floor(cy / TILE), x1 = Math.ceil((cx + W) / TILE), y1 = Math.ceil((cy + H) / TILE);
  for (var y = y0; y <= y1; y++) for (var x = x0; x <= x1; x++) {
    var t = tileEm(x, y), bi = biomaEm(x, y);
    g.drawImage(tileCanvas(t, bi, hash2(x, y) % 4, (t === 'g' ? (Math.floor(agora / 700 + x * 0.3) % 2) : q)), x * TILE - cx, y * TILE - cy);
    if (t === 'w' || t === 'h') bordaAgua(x, y, cx, cy);
  }
  // arena da batalha (círculo pontilhado no chão)
  if (bat) {
    g.strokeStyle = 'rgba(255,240,160,.55)'; g.setLineDash([3, 3]); g.beginPath();
    g.arc(Math.round(bat.centro.x - cx), Math.round(bat.centro.y - cy), REGRAS.raioArena, 0, 6.283); g.stroke(); g.setLineDash([]);
  }
  // entidades ordenadas por y
  var ents = [];
  ents.push({y:heroi.y, f:function () { desenharHeroi(cx, cy); }});
  ents.push({y:parc.y, f:function () { desenharParceiro(cx, cy); }});
  npcs.forEach(function (n) { ents.push({y:n.y * TILE + 15, f:function () { desenharNpc(n, cx, cy); }}); });
  treinadores.forEach(function (tr) { ents.push({y:tr.y * TILE + 15, f:function () { desenharNpc(tr, cx, cy, true); }}); });
  if (bat && !bat.ini.escondido) ents.push({y:bat.ini.y, f:function () { desenharInimigo(cx, cy); }});
  ents.sort(function (a, b) { return a.y - b.y; });
  ents.forEach(function (e) { e.f(); });
  // rede
  if (bat && bat.rede) desenharRede(bat.rede, cx, cy);
  // projéteis
  projeteis.forEach(function (p) {
    var px = Math.round(p.x - cx), py = Math.round(p.y - cy);
    g.fillStyle = p.esc; g.fillRect(px - p.tam, py - p.tam + 1, p.tam * 2, p.tam * 2 - 2); g.fillRect(px - p.tam + 1, py - p.tam, p.tam * 2 - 2, p.tam * 2);
    g.fillStyle = p.cor; g.fillRect(px - p.tam + 1, py - p.tam + 1, p.tam * 2 - 2, p.tam * 2 - 2);
    g.fillStyle = '#fff'; g.fillRect(px - 1, py - 1, 1, 1);
  });
  particulas.forEach(function (p) {
    g.globalAlpha = Math.min(1, p.vida * 3);
    if (p.anel) { g.strokeStyle = p.cor; g.beginPath(); g.ellipse(Math.round(p.x - cx), Math.round(p.y - cy), 6 - p.vida * 10, 2, 0, 0, 6.283); g.stroke(); }
    else { g.fillStyle = p.cor; g.fillRect(Math.round(p.x - cx), Math.round(p.y - cy), p.tam, p.tam); }
  });
  g.globalAlpha = 1;
  // barras de PV e nível sobre os sprites
  if (bat) {
    var eu = E.equipe[E.ativo];
    barraPV(parc.x - cx, parc.y - cy - 34, eu, true);
    if (!bat.ini.escondido && bat.ini.c.pv > 0) barraPV(bat.ini.x - cx, bat.ini.y - cy - alturaEsp(bat.ini.c) - 8, bat.ini.c, false);
  }
  g.font = 'bold 8px monospace'; g.textAlign = 'center';
  flutuantes.forEach(function (f) {
    g.globalAlpha = Math.min(1, f.vida / f.v0 * 2);
    var fx = Math.round(f.x - cx), fy = Math.round(f.y - cy);
    g.fillStyle = '#101828'; g.fillText(f.txt, fx + 1, fy + 1); g.fillStyle = f.cor; g.fillText(f.txt, fx, fy);
  });
  g.globalAlpha = 1;
}

function bordaAgua(x, y, cx, cy) {
  var px = x * TILE - cx, py = y * TILE - cy;
  g.fillStyle = '#c8ecff';
  var agua = function (t) { return t === 'w' || t === 'h' || t === 'P'; };
  if (!agua(tileEm(x, y - 1))) g.fillRect(px, py, 16, 1);
  if (!agua(tileEm(x, y + 1))) { g.fillStyle = '#285898'; g.fillRect(px, py + 15, 16, 1); g.fillStyle = '#c8ecff'; }
  if (!agua(tileEm(x - 1, y))) g.fillRect(px, py, 1, 16);
  if (!agua(tileEm(x + 1, y))) g.fillRect(px + 15, py, 1, 16);
}

function sombra(x, y, w) { g.fillStyle = 'rgba(16,24,40,.28)'; g.beginPath(); g.ellipse(Math.round(x), Math.round(y), w, 2.5, 0, 0, 6.283); g.fill(); }

/** Redesenha a metade de baixo da grama alta por cima dos pés (como no Emerald). */
function gramaPorCima(wx, wy, cx, cy) {
  var tx = Math.floor(wx / TILE), ty = Math.floor((wy - 2) / TILE), t = tileEm(tx, ty);
  if (t !== 'g' && t !== 'h') return;
  var c = tileCanvas(t, biomaEm(tx, ty), hash2(tx, ty) % 4, Math.floor(agora / 700 + tx * 0.3) % 2);
  g.drawImage(c, 0, 9, 16, 7, tx * TILE - cx, ty * TILE + 9 - cy, 16, 7);
}

function desenharHeroi(cx, cy) {
  var po = heroi.andando ? poseCaminhada(heroi.quadro) : poseParado(heroi.parado, 0);
  if (bat && bat.rede && bat.rede.fase === 'voa') po = {passo:0, desce:0, braco:1};
  var s = sprHumano(E && E.visual || 'heroi', heroi.dir, po);
  sombra(heroi.x - cx, heroi.y - cy, 7);
  g.drawImage(s, Math.round(heroi.x - (s.width >> 1) - cx), Math.round(heroi.y - s.height + 2 - cy));
  gramaPorCima(heroi.x, heroi.y, cx, cy);
  if (bat && bat.fase === 'entrada' && bat.t < 0.6) { g.fillStyle = '#e04838'; g.font = 'bold 12px monospace'; g.textAlign = 'center'; g.fillText('!', Math.round(heroi.x - cx), Math.round(heroi.y - 30 - cy)); }
}

function alturaEsp(c) { var e = especie(c.esp); return e.mundo ? e.mundo[3] : 24; }

/** Desenha qualquer criatura (inicial ou do bestiário) com os pés em (x,y). */
function desenharCriatura(c, x, y, ent, opts) {
  var e = especie(c.esp);
  var esc = (e.evo && c.niv >= e.evoNiv) ? 1.15 : 1;
  if (!e.mundo) {
    var pose = ent.andando ? null : poseParadoCriatura(ent.parado || 0, (typeof c.esp === 'string' ? c.esp.length : 0) * 333);
    var s = sprInicial(c.esp, ent.dir, ent.quadro, pose);
    var w = s.width * esc, h = s.height * esc;
    var corte = opts.afunda ? Math.floor(s.height * (1 - opts.afunda)) : s.height;
    g.save();
    if (opts.alpha !== undefined) g.globalAlpha = opts.alpha;
    g.drawImage(s, 0, 0, s.width, corte, Math.round(x - w / 2), Math.round(y - h + 1 + (s.height - corte) * esc), w, corte * esc);
    if (opts.branco) { g.globalCompositeOperation = 'source-atop'; }
    g.restore();
    if (opts.branco) { g.save(); g.globalAlpha = 0.6; g.globalCompositeOperation = 'lighter'; g.drawImage(s, 0, 0, s.width, corte, Math.round(x - w / 2), Math.round(y - h + 1 + (s.height - corte) * esc), w, corte * esc); g.restore(); }
  } else {
    desenharSelvagem(g, e, x, y + 1, {andando:ent.andando, quadro:ent.quadro, t:agora + (e.n * 97), olhaEsq:ent.dir === 'esq' || (ent.dir !== 'dir' && ent.ultEsq),
      escala:esc, alpha:opts.alpha, afunda:opts.afunda, branco:opts.branco});
  }
  if (ent.dir === 'esq') ent.ultEsq = true; else if (ent.dir === 'dir') ent.ultEsq = false;
}

function desenharParceiro(cx, cy) {
  if (!E || !E.equipe.length) return;
  var c = E.equipe[bat ? E.ativo : Math.max(0, ativoIdx())] || E.equipe[0];
  if (parc.afundando) parc.afunda = Math.min(1, (parc.afunda || 0) + 0.02);
  sombra(parc.x - cx, parc.y - cy, 8);
  var pisca = parc.inv > 0 && Math.floor(agora / 60) % 2 === 0;
  desenharCriatura(c, parc.x - cx, parc.y - cy, parc, {afunda:parc.afunda, branco:parc.flash > 0, alpha:pisca ? 0.55 : 1});
  if (!parc.afunda) gramaPorCima(parc.x, parc.y, cx, cy);
  if (parc.inv > 0) { g.strokeStyle = '#58c8ff'; g.lineWidth = 1; g.beginPath(); g.ellipse(Math.round(parc.x - cx), Math.round(parc.y - 10 - cy), 14, 14, 0, 0, 6.283); g.stroke(); }
  if (bat && parc.recEsq > 0) {
    g.strokeStyle = 'rgba(88,200,255,.6)'; g.beginPath(); g.arc(Math.round(parc.x - cx), Math.round(parc.y + 2 - cy), 4, -1.57, -1.57 + 6.283 * (1 - parc.recEsq / REGRAS.esquivaRecarga)); g.stroke();
  }
  // desenhado relativo à câmera dentro de desenharCriatura: compensa aqui
}

function desenharInimigo(cx, cy) {
  var ini = bat.ini;
  if (ini.afundando) ini.afunda = Math.min(1, (ini.afunda || 0) + 0.02);
  var pulo = ini.pulo > 0 ? Math.sin(ini.pulo * Math.PI) * 14 : 0;
  sombra(ini.x - cx, ini.y - cy, 9);
  var x = ini.x - cx, y = ini.y - cy - pulo;
  var tint = ini.estado === 'aviso' && Math.floor(agora / 80) % 2 === 0;
  desenharCriaturaTela(ini.c, x, y, ini, {afunda:ini.afunda, branco:ini.flash > 0 || tint});
  if (!ini.afunda && !pulo) gramaPorCima(ini.x, ini.y, cx, cy);
  if (ini.estado === 'aviso') {
    var hy = y - alturaEsp(ini.c) - 14;
    g.fillStyle = '#101828'; g.fillRect(Math.round(x - 3), Math.round(hy - 9), 7, 12);
    g.fillStyle = '#ff3030'; g.fillRect(Math.round(x - 2), Math.round(hy - 8), 5, 7); g.fillRect(Math.round(x - 2), Math.round(hy), 5, 2);
  }
}

// O parceiro e o inimigo usam coordenadas de mundo; esta versão recebe coordenadas de tela.
function desenharCriaturaTela(c, x, y, ent, opts) { desenharCriatura(c, x, y, ent, opts); }

function desenharRede(r, cx, cy) {
  var x = Math.round(r.x - cx), y = Math.round(r.y - cy);
  var bal = r.fase === 'sacode' ? Math.round(Math.sin(r.t * 18) * (r.t % 0.55 < 0.3 ? 2 : 0)) : 0;
  g.fillStyle = '#101828'; g.fillRect(x - 6 + bal, y - 5, 12, 11);
  g.fillStyle = '#f0e0a0'; g.fillRect(x - 5 + bal, y - 4, 10, 9);
  g.fillStyle = '#a07838';
  for (var i = -4; i <= 4; i += 3) { g.fillRect(x + i + bal, y - 4, 1, 9); g.fillRect(x - 5 + bal, y + i, 10, 1); }
  g.fillStyle = '#e04838'; g.fillRect(x - 1 + bal, y - 6, 3, 2);
}

function barraPV(x, y, c, meu) {
  x = Math.round(x - 14); y = Math.round(y);
  var pct = Math.max(0, c.pv / c.pvMax);
  g.fillStyle = '#101828'; g.fillRect(x - 1, y - 1, 30, 5);
  g.fillStyle = '#404860'; g.fillRect(x, y, 28, 3);
  g.fillStyle = pct > 0.5 ? '#58d858' : (pct > 0.2 ? '#f8c838' : '#f04838'); g.fillRect(x, y, Math.ceil(28 * pct), 3);
  g.font = 'bold 7px monospace'; g.textAlign = 'left';
  g.fillStyle = '#101828'; g.fillText('Nv' + c.niv, x + 1, y - 2); g.fillStyle = meu ? '#a8e0ff' : '#ffffff'; g.fillText('Nv' + c.niv, x, y - 3);
}

function desenharNpc(n, cx, cy, ehTreinador) {
  var t = agora + n.t0;
  var po = poseParado(t % 20000, 0);
  var x = n.x * TILE + 8, y = n.y * TILE + 15;
  sombra(x - cx, y - cy, 7);
  var sn = sprHumano(n.visual, n.dir, po);
  g.drawImage(sn, Math.round(x - (sn.width >> 1) - cx), Math.round(y - sn.height + 2 - cy));
  if (ehTreinador && E.derrotados.indexOf(n.id) < 0 && !bat) {
    var dist = Math.abs(n.x - heroi.tx) + Math.abs(n.y - heroi.ty);
    if (dist <= 3) { g.fillStyle = n.guardiao ? '#f8c838' : '#ffffff'; g.font = 'bold 9px monospace'; g.textAlign = 'center'; g.fillText(n.guardiao ? '★' : '!', Math.round(x - cx), Math.round(y - 30 - cy + Math.sin(agora / 150))); }
  }
}

/* ------------------------------ painéis / menus ------------------------------ */
function abrirPainel(html, depois) {
  modo = 'painel'; $('janela').innerHTML = html; $('painel').classList.add('on');
  if (depois) depois($('janela'));
}
function fecharPainel() {
  $('painel').classList.remove('on'); SOM.menu();
  if (E && E.iniciado) { modo = 'mundo'; return; }
  modo = 'titulo'; $('titulo').style.display = ''; // sem jogo iniciado: volta ao título em vez de travar
}

function botaoStart() {
  if (modo === 'painel') { fecharPainel(); return; }
  if (modo !== 'mundo' || bat) return;
  SOM.menu();
  abrirPainel('<h2>MENU</h2><div class="lista">' +
    '<button data-a="equipe">Equipe</button><button data-a="dex">Brasilex (' + E.capturados.length + '/60)</button>' +
    '<button data-a="mochila">Mochila</button><button data-a="sementes">Sementes de Ipê (' + E.sementes.length + '/6)</button>' +
    '<button data-a="salvar">Salvar</button><button data-a="ajuda">Como Jogar</button><button data-a="fechar">Fechar</button></div>',
    function (j) {
      j.querySelectorAll('button').forEach(function (b) { b.onclick = function () {
        var a = b.getAttribute('data-a'); SOM.menu();
        if (a === 'equipe') painelEquipe(); else if (a === 'dex') painelDex('amazonia');
        else if (a === 'mochila') abrirPainel('<h2>MOCHILA</h2><p>🥅 Redes: <b>' + E.redes + '</b><br>🧪 Poções: <b>' + E.pocoes + '</b><br>💰 Dinheiro: <b>R$ ' + E.dinheiro + '</b></p><p style="font-size:12px">Use redes e poções durante a batalha, pela faixa no rodapé.</p><button class="btn" id="vol">Voltar</button>', function (jj) { jj.querySelector('#vol').onclick = botaoStartReabrir; });
        else if (a === 'sementes') painelSementes();
        else if (a === 'salvar') { salvar(); fecharPainel(); aviso('Jogo salvo!'); }
        else if (a === 'ajuda') painelAjuda();
        else fecharPainel();
      }; });
    });
}
function botaoStartReabrir() { modo = 'mundo'; botaoStart(); }

function canvasParaImg(c, w) {
  var o = novaTela(c.width, c.height); o.getContext('2d').drawImage(c, 0, 0);
  o.style.width = (w || c.width * 2) + 'px';
  return o;
}

function painelEquipe() {
  abrirPainel('<h2>EQUIPE</h2><div id="lst"></div><p style="font-size:11px">Toque numa criatura para colocá-la na frente. Na caixa do Prof. Ipê: ' + E.caixa.length + '.</p><button class="btn" id="vol">Voltar</button>', function (j) {
    var l = j.querySelector('#lst');
    E.equipe.forEach(function (c, i) {
      var e = especie(c.esp), d = document.createElement('div');
      d.className = 'membro' + (i === 0 ? ' ativo' : '');
      var cvs = e.mundo ? retratoCanvas(e) : retratoInicial(c.esp);
      d.appendChild(canvasParaImg(cvs, 56));
      var info = document.createElement('div');
      info.innerHTML = '<b>' + nomeEsp(c) + '</b> Nv' + c.niv + '<br>' + e.tipos.map(selo).join('') +
        '<div class="bar"><i style="width:' + (100 * c.pv / c.pvMax) + '%"></i></div><small>PV ' + c.pv + '/' + c.pvMax + ' • ATQ ' + c.atq + ' • DEF ' + c.def + '</small>';
      d.appendChild(info);
      d.onclick = function () { var x = E.equipe.splice(i, 1)[0]; E.equipe.unshift(x); SOM.menu(); painelEquipe(); };
      l.appendChild(d);
    });
    j.querySelector('#vol').onclick = botaoStartReabrir;
  });
}
function selo(t) { return '<span class="tipo" style="background:' + TIPOS[t].cor + '">' + t + '</span>'; }

function painelDex(reg) {
  var abas = ['amazonia', 'caatinga', 'cerrado', 'pantanal', 'mata', 'pampa'];
  abrirPainel('<h2>BRASILEX • ' + E.vistos.length + ' vistas • ' + E.capturados.length + ' capturadas</h2><div class="abas">' +
    abas.map(function (a) { return '<button data-r="' + a + '" class="' + (a === reg ? 'sel' : '') + '">' + REGIOES[a].nome.split(' ')[0] + '</button>'; }).join('') +
    '</div><div class="dex" id="dx"></div><button class="btn" id="vol">Voltar</button>', function (j) {
    j.querySelectorAll('.abas button').forEach(function (b) { b.onclick = function () { SOM.menu(); painelDex(b.getAttribute('data-r')); }; });
    var dx = j.querySelector('#dx');
    BESTIARIO.filter(function (e) { return e.regiao === reg; }).forEach(function (e) {
      var visto = E.vistos.indexOf(e.n) >= 0, cap = E.capturados.indexOf(e.n) >= 0;
      var d = document.createElement('div'); d.className = 'c';
      d.appendChild(canvasParaImg(retratoCanvas(e, !cap), 60));
      var s = document.createElement('div');
      s.innerHTML = '<b>' + ('0' + e.n).slice(-2) + '</b> ' + (visto ? e.nome : '???') + (cap ? ' ✔' : '');
      d.appendChild(s);
      d.onclick = function () { if (visto) fichaDex(e, cap, reg); };
      dx.appendChild(d);
    });
    j.querySelector('#vol').onclick = botaoStartReabrir;
  });
}
function fichaDex(e, cap, reg) {
  abrirPainel('<h2>Nº ' + ('0' + e.n).slice(-2) + ' ' + e.nome + '</h2><div class="ficha" id="fc"></div>' +
    '<p style="font-size:12px">' + (cap ? 'Inspirado no ' + e.animal + '. Região: ' + REGIOES[e.regiao].nome + '.' : 'Ainda não capturado. Região: ' + REGIOES[e.regiao].nome + '.') +
    '<br><i>Ficha completa (atributos 1–100, evolução e descrição) aguardando os volumes do bestiário.</i></p><button class="btn" id="vol">Voltar</button>', function (j) {
    var f = j.querySelector('#fc');
    f.appendChild(canvasParaImg(retratoCanvas(e, !cap), 128));
    var i = document.createElement('div');
    i.innerHTML = e.tipos.map(selo).join('') + '<br><small>Tamanho: ' + {P:'pequeno', M:'médio', G:'grande'}[e.tam] + '</small>';
    f.appendChild(i);
    j.querySelector('#vol').onclick = function () { painelDex(reg); };
  });
}
function painelSementes() {
  var todas = TREINADORES_PADRAO.filter(function (t) { return t.guardiao; });
  abrirPainel('<h2>SEMENTES DE IPÊ</h2><div class="lista">' + todas.map(function (t) {
    var tem = E.sementes.indexOf(t.semente) >= 0;
    return '<div class="membro' + (tem ? ' ativo' : '') + '">' + (tem ? '🌱' : '⬛') + ' <div><b>' + t.semente + '</b><br><small>' + t.nome + ' • ' + REGIOES[t.regiao].nome + '</small></div></div>';
  }).join('') + '</div><button class="btn" id="vol">Voltar</button>', function (j) { j.querySelector('#vol').onclick = botaoStartReabrir; });
}
var TEXTO_AJUDA = '<h2>COMO JOGAR</h2><p style="font-size:13px;line-height:1.45">' +
  '<b>Andar:</b> direcional (ou setas/WASD). Segure <b>B</b> (ou Shift) para correr.<br>' +
  '<b>A</b> (ou Z/Enter): falar, ler placas, entrar em portas e desafiar treinadores.<br>' +
  '<b>Criaturas</b> aparecem na <b>grama alta</b> de cada bioma; as aquáticas, no <b>aguapé</b>.<br>' +
  '<b>Batalha em tempo real no mapa:</b> o direcional move seu parceiro dentro do círculo. <b>A</b> = golpe, <b>ESPECIAL</b> (ou C) = golpe forte com recarga, ' +
  '<b>B</b> = esquiva (0,45 s invencível, anel azul, recarga 1,8 s). Quando o inimigo piscar vermelho com <b>!</b>, esquive!<br>' +
  '<b>REDE</b>: captura (mais fácil com PV baixo). <b>POÇÃO</b>: cura. <b>FUGIR</b>: só de selvagens.<br>' +
  '<b>Objetivo:</b> vencer os 6 Guardiões, juntar as 6 Sementes de Ipê e completar a Brasilex com as 60 criaturas.<br>' +
  '<b>MENU</b> (ou Esc): equipe, Brasilex, mochila e salvar. O jogo também salva sozinho.</p>';
function painelAjuda() { abrirPainel(TEXTO_AJUDA + '<button class="btn" id="vol">Voltar</button>', function (j) { j.querySelector('#vol').onclick = E && E.iniciado ? botaoStartReabrir : fecharPainel; }); }

function abrirLoja() {
  abrirPainel('<h2>MERCADINHO DA DONA FLOR</h2><p>Dinheiro: <b>R$ ' + E.dinheiro + '</b></p><div class="lista">' +
    '<button data-i="rede">🥅 Rede de captura — R$ ' + REGRAS.precoRede + ' (tem ' + E.redes + ')</button>' +
    '<button data-i="pocao">🧪 Poção — R$ ' + REGRAS.precoPocao + ' (tem ' + E.pocoes + ')</button>' +
    '<button data-i="sair">Sair</button></div>', function (j) {
    j.querySelectorAll('button').forEach(function (b) { b.onclick = function () {
      var i = b.getAttribute('data-i');
      if (i === 'sair') { fecharPainel(); return; }
      var preco = i === 'rede' ? REGRAS.precoRede : REGRAS.precoPocao;
      if (E.dinheiro < preco) { aviso('Dinheiro insuficiente!'); return; }
      E.dinheiro -= preco; if (i === 'rede') E.redes++; else E.pocoes++;
      SOM.menu(); abrirLoja();
    }; });
  });
}

/* ------------------------------ salvar / carregar ------------------------------ */
var CHAVE_SAVE = 'criaturas_do_brasil_v1';
function salvar(silencioso) {
  if (!E || !E.iniciado) return;
  E.pos = {x:heroi.tx, y:heroi.ty, dir:heroi.dir};
  try {
    var dados = JSON.parse(JSON.stringify(E));
    if (mapaCustom) dados.mapaCustom = mapaCustom;
    localStorage.setItem(CHAVE_SAVE, JSON.stringify(dados));
  } catch (e) { if (!silencioso) aviso('Não foi possível salvar neste navegador.'); }
}
function temSave() { try { return !!localStorage.getItem(CHAVE_SAVE); } catch (e) { return false; } }
function carregar() {
  try {
    var d = JSON.parse(localStorage.getItem(CHAVE_SAVE));
    if (d.mapaCustom) { mapaCustom = d.mapaCustom; MUNDO = carregarMapaJSON(mapaCustom); delete d.mapaCustom; }
    E = d; montarEntidades();
    posicionarHeroi(E.pos.x, E.pos.y, E.pos.dir);
    return true;
  } catch (e) { return false; }
}
function estadoNovo(nome, inicial) {
  return {iniciado:true, nome:nome, visual:'heroi', equipe:[criarCriatura(inicial, 5)], caixa:[], ativo:0,
    vistos:[], capturados:[], redes:REGRAS.redesIniciais, pocoes:REGRAS.pocoesIniciais, dinheiro:REGRAS.dinheiroInicial,
    sementes:[], derrotados:[], ultimaBatalha:0, inicial:inicial};
}
setInterval(function () { if (modo === 'mundo' && !bat) salvar(true); }, 15000);

/* ------------------------------ título e introdução ------------------------------ */
function desenharTitulo() {
  var W = cv.width, H = cv.height;
  g.setTransform(1, 0, 0, 1, 0, 0);
  var desl = Math.floor(agora / 40) % (TILE * 8);
  for (var y = 0; y <= H / TILE + 1; y++) for (var x = -1; x <= W / TILE + 1; x++) {
    var wx = x + Math.floor(agora / 40 / TILE);
    var t = (y === Math.floor(H / TILE) - 2) ? 'p' : ((hash2(wx, y) % 7 === 0) ? 'g' : ((hash2(wx, y) % 13 === 0) ? 'f' : '.'));
    if (y < 2) t = 'T';
    g.drawImage(tileCanvas(t, 'vila', hash2(wx, y) % 4, Math.floor(agora / 700) % 2), x * TILE - (Math.floor(agora / 40) % TILE), y * TILE);
  }
  // desfile: herói e as três iniciais andando pela trilha (caminhada de verdade, pé por pé)
  var ty = (Math.floor(H / TILE) - 2) * TILE + 14, q = Math.floor(agora / 133) % 4;
  var bx = Math.round(W / 2 - 50);
  var sh = sprHumano('heroi', 'dir', poseCaminhada(q));
  g.drawImage(sh, bx + 66, ty - sh.height + 2);
  ['ventuco', 'pintabras', 'capimare'].forEach(function (id, i) { g.drawImage(sprInicial(id, 'dir', (q + i) % 4, null), bx + i * 24 - 8, ty - 25); });
}

function novoJogo() {
  $('titulo').style.display = 'none';
  abrirPainel('<h2>QUAL É O SEU NOME?</h2><input class="nome" id="nm" maxlength="12" placeholder="Seu nome"><div class="cartas" style="margin-top:10px;grid-template-columns:1fr 1fr" id="vis"></div><button class="btn prim" id="ok">Confirmar</button>', function (j) {
    var escolha = 'heroi';
    ['heroi', 'heroina'].forEach(function (v) {
      var d = document.createElement('div'); d.className = 'carta' + (v === escolha ? ' sel' : '');
      var c = canvasParaImg(sprHumano(v, 'baixo', {passo:0, desce:0, braco:0}), 60); c.style.width = '60px'; c.style.background = 'none';
      d.appendChild(c); d.appendChild(document.createTextNode(v === 'heroi' ? 'Menino' : 'Menina'));
      d.onclick = function () { escolha = v; j.querySelectorAll('#vis .carta').forEach(function (x) { x.classList.remove('sel'); }); d.classList.add('sel'); };
      j.querySelector('#vis').appendChild(d);
    });
    j.querySelector('#ok').onclick = function () {
      var nome = (j.querySelector('#nm').value || '').trim() || (escolha === 'heroi' ? 'Davi' : 'Maria');
      $('painel').classList.remove('on');
      modo = 'intro';
      dialogo(LORE.intro, '', function () { escolherInicial(nome, escolha); });
    };
  });
}

function escolherInicial(nome, visual) {
  dialogo(LORE.prof, 'Prof. Ipê', function () {
    abrirPainel('<h2>ESCOLHA SEU PARCEIRO</h2><div class="cartas" id="ct"></div><p id="dsc" style="font-size:12px;min-height:34px"></p><button class="btn prim" id="ok">Escolher</button>', function (j) {
      var sel = 0, cvs = [];
      INICIAIS.forEach(function (ini, i) {
        var d = document.createElement('div'); d.className = 'carta' + (i === 0 ? ' sel' : '');
        var c = novaTela(34, 30); cvs.push(c);
        d.appendChild(c); var t = document.createElement('div'); t.innerHTML = ini.nome + '<br>' + selo(ini.tipos[0]); d.appendChild(t);
        d.onclick = function () { sel = i; SOM.menu(); j.querySelectorAll('.carta').forEach(function (x) { x.classList.remove('sel'); }); d.classList.add('sel'); j.querySelector('#dsc').textContent = ini.desc; };
        j.querySelector('#ct').appendChild(d);
      });
      j.querySelector('#dsc').textContent = INICIAIS[0].desc;
      var anim = setInterval(function () {
        cvs.forEach(function (c, i) {
          var gg = c.getContext('2d'); gg.clearRect(0, 0, 34, 30);
          var s = i === sel ? sprInicial(INICIAIS[i].id, 'baixo', Math.floor(Date.now() / 133) % 4, null) : sprInicial(INICIAIS[i].id, 'baixo', 0, poseParadoCriatura(Date.now() % 20000, i * 500));
          gg.drawImage(s, 2, 3);
        });
      }, 60);
      j.querySelector('#ok').onclick = function () {
        clearInterval(anim);
        var ini = INICIAIS[sel];
        E = estadoNovo(nome, ini.id); E.visual = visual;
        montarEntidades();
        posicionarHeroi(MUNDO.inicio.x, MUNDO.inicio.y, 'baixo');
        $('painel').classList.remove('on'); modo = 'mundo';
        regiaoAtual = biomaEm(heroi.tx, heroi.ty); mostrarRegiao(regiaoAtual);
        salvar(true);
        dialogo(['Prof. Ipê: ' + ini.nome + ' gostou de você, ' + nome + '!', 'Tome ' + E.redes + ' Redes e ' + E.pocoes + ' Poções. A grama alta ao lado da vila é um bom começo.', 'Os Guardiões guardam as Sementes no centro de cada bioma. Boa viagem!'], 'Prof. Ipê');
      };
    });
  });
}

$('btNovo').onclick = function () { SOM.menu(); novoJogo(); };
$('btContinuar').onclick = function () {
  if (!temSave() || !carregar()) { aviso('Nenhum jogo salvo ainda.'); return; }
  $('titulo').style.display = 'none'; modo = 'mundo';
  regiaoAtual = biomaEm(heroi.tx, heroi.ty); mostrarRegiao(regiaoAtual);
};
$('btComo').onclick = function () { abrirPainel(TEXTO_AJUDA + '<button class="btn" id="vol">Voltar</button>', function (j) { j.querySelector('#vol').onclick = function () { $('painel').classList.remove('on'); modo = 'titulo'; }; }); };
$('btMapa').onclick = function () { $('arqMapa').click(); };
$('arqMapa').onchange = function (ev) {
  var f = ev.target.files[0]; if (!f) return;
  var rd = new FileReader();
  rd.onload = function () {
    try { var o = JSON.parse(rd.result); MUNDO = carregarMapaJSON(o); mapaCustom = o; aviso('Mapa carregado: ' + MUNDO.w + 'x' + MUNDO.h + ' tiles. Comece um Novo Jogo.', 3000); }
    catch (e) { aviso('Mapa inválido: ' + e.message, 4000); }
  };
  rd.readAsText(f);
};

/* ------------------------------ laço ------------------------------ */
function quadro(ts) {
  var dt = Math.min(0.05, (ts - (tAnt || ts)) / 1000); tAnt = ts; agora = ts;
  tremor = Math.max(0, tremor - dt);
  if (modo === 'titulo' || !E) desenharTitulo();
  else {
    atualizarHeroi(dt);
    if (!bat) atualizarParceiroSeguindo(dt);
    atualizarBatalha(dt);
    atualizarProjeteis(dt);
    atualizarParticulas(dt);
    atualizarDialogo(dt);
    desenhar();
    $('infoDinheiro').textContent = 'R$ ' + E.dinheiro;
    $('infoSementes').textContent = '🌱 ' + E.sementes.length + '/6';
  }
  if (!E) { if (modo === 'dialogo' || modo === 'intro') desenharTitulo(); atualizarDialogo(dt); }
  requestAnimationFrame(quadro);
}

/* ------------------------------ início ------------------------------ */
function carregarAtlas(pronto) {
  var src = window.ATLAS_SRC || {mundo:'assets/atlas_mundo.png', retrato:'assets/atlas_retrato.png', humanos:'assets/atlas_humanos.png'};
  var chaves = Object.keys(src), falta = chaves.length;
  chaves.forEach(function (k) {
    var im = new Image(); im.onload = function () { ATLAS[k] = im; if (--falta === 0) pronto(); };
    im.onerror = function () { if (--falta === 0) pronto(); };
    im.src = src[k];
  });
}
ajustarTela();
$('btContinuar').style.opacity = temSave() ? 1 : 0.5;
carregarAtlas(function () { requestAnimationFrame(quadro); });

// ganchos para testes automáticos (Playwright)
window.__jogo = {
  estado: function () { return E; }, heroi: heroi, parc: parc, batalha: function () { return bat; }, modo: function () { return modo; },
  forcarEncontro: function () { iniciarSelvagem('g'); }, teleporte: function (x, y) { posicionarHeroi(x, y, 'baixo'); },
  mundo: function () { return MUNDO; }
};
})();
