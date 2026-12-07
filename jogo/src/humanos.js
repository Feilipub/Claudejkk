/* =====================================================================
 * humanos.js — herói e NPCs a partir do atlas gerado por
 * tools/sprites/converter_humanos.py (folhas de IA passadas pelo mesmo
 * pipeline das 60 criaturas: mesmo contorno, mesma redução de cores).
 *
 * Atlas: uma linha por visual; 4 direções (baixo, esq, dir, cima) x 4
 * quadros (célula 28x32, pés no centro inferior) na ordem do Emerald:
 *   0 = parado/contato A, 1 = pé esquerdo no ar, 2 = contato B, 3 = pé direito no ar
 * Depois dos 16 quadros vem o retrato (rosto) 30x30 do visual.
 *
 * Define: sprHumano(visual, dir, pose) -> canvas 28x32 (substitui a versão
 * desenhada em código de sprites.js, que fica como sprHumanoAntigo),
 * retratoHumano(visual) -> canvas, retratoProf() -> canvas.
 * A animação de PARADO é feita por fatias do próprio quadro:
 *   pose.desce  -> cabeça+tronco descem 1 px (respirar)
 *   pose.peso   -> metade esquerda/direita das pernas sobe 1 px (trocar o peso)
 *   pose.olhar  -> cabeça desloca 1 px para o lado (olhar em volta)
 * ===================================================================== */

var HUM_CEL_W = 28, HUM_CEL_H = 32, HUM_RET = 30;
var HUM_DIRS = {baixo:0, esq:1, dir:2, cima:3};
/** Ordem dos visuais no atlas (igual à do conversor). */
var HUM_VISUAIS = ['heroi', 'menino2', 'menina', 'heroina', 'prof', 'guardiao', 'guardia', 'cinzento',
                   'morador', 'lojista', 'vovo', 'vaqueiro', 'pescador', 'crianca', 'biologa', 'enfermeira'];
/** Faixas (em linhas da célula) usadas pelas fatias da animação de parado. */
var HUM_FAIXAS = {cabeca:13, tronco:20};

/** Qual quadro do atlas usar para a pose pedida. */
function humQuadro(pose) {
  if (pose.fase !== undefined) return pose.fase & 3;      // caminhada: quadro direto
  if (pose.passo === -1) return 1;
  if (pose.passo === 1) return 3;
  return 0;                                               // parado
}

function sprHumano(visual, dir, pose) {
  var img = ATLAS.humanos;
  var linha = HUM_VISUAIS.indexOf(visual);
  if (!img || linha < 0) {
    if (typeof sprHumanoAntigo === 'function') return sprHumanoAntigo(visual, dir, pose);
    return novaTela(HUM_CEL_W, HUM_CEL_H);
  }
  var q = humQuadro(pose), desce = pose.desce ? 1 : 0, peso = pose.peso || 0, olhar = pose.olhar || 0;
  if (pose.fase !== undefined || pose.passo) { peso = 0; olhar = 0; } // andando: sem fatias de parado
  var chave = 'H|' + visual + '|' + dir + '|' + q + desce + peso + olhar;
  return cacheSpr(chave, function () {
    var c = novaTela(HUM_CEL_W, HUM_CEL_H), g = c.getContext('2d');
    var sx = (HUM_DIRS[dir] * 4 + q) * HUM_CEL_W, sy = linha * HUM_CEL_H;
    var W = HUM_CEL_W, H = HUM_CEL_H, cab = HUM_FAIXAS.cabeca, tro = HUM_FAIXAS.tronco;
    // pernas (de baixo), divididas em duas metades para a troca de peso
    var meio = W >> 1;
    g.drawImage(img, sx, sy + tro, meio, H - tro, 0, tro - (peso < 0 ? 1 : 0), meio, H - tro);
    g.drawImage(img, sx + meio, sy + tro, W - meio, H - tro, meio, tro - (peso > 0 ? 1 : 0), W - meio, H - tro);
    // tronco (respira: desce 1 px)
    g.drawImage(img, sx, sy + cab, W, tro - cab, 0, cab + desce, W, tro - cab);
    // cabeça (respira e olha para os lados)
    g.drawImage(img, sx, sy, W, cab, olhar, desce, W, cab);
    return c;
  });
}

/** Retrato (rosto) do visual, para a caixa de diálogo. */
function retratoHumano(visual) {
  var linha = HUM_VISUAIS.indexOf(visual);
  if (visual === 'prof') return retratoProf();
  return cacheSpr('HR|' + visual, function () {
    var c = novaTela(HUM_RET, HUM_RET);
    if (ATLAS.humanos && linha >= 0) c.getContext('2d').drawImage(ATLAS.humanos, 16 * HUM_CEL_W + 2, linha * HUM_CEL_H, HUM_RET, HUM_RET, 0, 0, HUM_RET, HUM_RET);
    return c;
  });
}

/** Retrato do Prof. Ipê (arte própria, embaixo do atlas). */
function retratoProf() {
  return cacheSpr('HR|prof', function () {
    var img = ATLAS.humanos, y0 = HUM_VISUAIS.length * HUM_CEL_H + 2;
    var c = novaTela(44, 64);
    if (img) c.getContext('2d').drawImage(img, 0, y0, 44, Math.min(64, img.height - y0), 0, 0, 44, Math.min(64, img.height - y0));
    return c;
  });
}
