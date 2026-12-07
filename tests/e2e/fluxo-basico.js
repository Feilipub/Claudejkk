// Teste de fluxo no celular (iPhone 13): novo jogo, andar, parar, batalha, esquiva, especial, rede, fuga, menu, Brasilex.
// Uso: node tests/e2e/fluxo-basico.js [pasta_de_prints]   (padrão: production/qa/evidence/e2e)
// Sai com código 1 se houver erro de página ou se alguma verificação falhar.
const {chromium, devices} = require('playwright');
const fs = require('fs'), path = require('path');
const RAIZ = path.resolve(__dirname, '..', '..');
const OUT = path.resolve(process.argv[2] || path.join(RAIZ, 'production/qa/evidence/e2e')) + '/';
fs.mkdirSync(OUT, {recursive: true});
const falhas = [];
function verificar(cond, msg) { if (!cond) { falhas.push(msg); console.log('FALHOU:', msg); } else console.log('ok:', msg); }
(async () => {
  const b = await chromium.launch();
  const ctx = await b.newContext({...devices['iPhone 13']});
  const p = await ctx.newPage();
  const erros = [];
  p.on('pageerror', e => erros.push(e.message));
  p.on('console', m => { if (m.type() === 'error') erros.push(m.text()); });
  await p.goto('file://' + path.join(RAIZ, 'jogo/criaturas-do-brasil.html'));
  await p.waitForTimeout(800);
  await p.screenshot({path: OUT + '01-titulo.png'});
  await p.click('#btNovo'); await p.waitForTimeout(300);
  await p.fill('#nm', 'Felipe'); await p.click('#ok');
  for (let i = 0; i < 60; i++) { await p.keyboard.press('KeyZ'); await p.waitForTimeout(60); if (await p.$('#ct')) break; }
  await p.waitForTimeout(300); await p.screenshot({path: OUT + '02-inicial.png'});
  verificar(!!(await p.$('#ct')), 'tela de escolha do inicial apareceu');
  await p.click('.carta >> nth=1'); await p.click('#ok'); await p.waitForTimeout(200);
  for (let i = 0; i < 12; i++) { await p.keyboard.press('KeyZ'); await p.waitForTimeout(80); }
  await p.waitForTimeout(400);
  verificar((await p.evaluate(() => window.__jogo.modo())) === 'mundo', 'entrou no mundo');
  const pos0 = await p.evaluate(() => ({x: window.__jogo.heroi.tx, y: window.__jogo.heroi.ty}));
  await p.keyboard.down('ArrowRight'); await p.waitForTimeout(140); await p.screenshot({path: OUT + '03-andando.png'});
  await p.waitForTimeout(600); await p.keyboard.up('ArrowRight'); await p.waitForTimeout(300);
  const pos1 = await p.evaluate(() => ({x: window.__jogo.heroi.tx, y: window.__jogo.heroi.ty}));
  verificar(pos1.x > pos0.x, 'herói andou para a direita (' + pos0.x + ' -> ' + pos1.x + ')');
  await p.waitForTimeout(4200); await p.screenshot({path: OUT + '04-parado.png'});
  await p.evaluate(() => window.__jogo.forcarEncontro()); await p.waitForTimeout(1500);
  verificar(!!(await p.evaluate(() => window.__jogo.batalha())), 'batalha começou');
  await p.screenshot({path: OUT + '05-batalha.png'});
  for (let i = 0; i < 2; i++) { await p.keyboard.press('KeyZ'); await p.waitForTimeout(400); }
  const bt0 = await p.evaluate(() => { const b = window.__jogo.batalha(); return b ? {fase: b.fase, pv: b.ini.c.pv, max: b.ini.c.pvMax} : null; });
  verificar(!bt0 || bt0.pv < bt0.max, 'golpe A tirou PV do inimigo ' + JSON.stringify(bt0));
  await p.keyboard.press('KeyX'); await p.waitForTimeout(120); await p.screenshot({path: OUT + '06-esquiva.png'});
  await p.keyboard.press('KeyC'); await p.waitForTimeout(200); await p.screenshot({path: OUT + '07-especial.png'});
  const bt = await p.evaluate(() => { const b = window.__jogo.batalha(); return b ? {fase: b.fase, pv: b.ini.c.pv, max: b.ini.c.pvMax} : null; });
  console.log('estado da batalha após especial:', JSON.stringify(bt));
  if (bt && bt.fase === 'luta') {
    await p.click('#hbRede'); await p.waitForTimeout(600); await p.screenshot({path: OUT + '08-rede.png'}); await p.waitForTimeout(2600);
  }
  const apos = await p.evaluate(() => { const e = window.__jogo.estado(); return {eq: e.equipe.length, cap: e.capturados, modo: window.__jogo.modo(), bat: !!window.__jogo.batalha()}; });
  console.log('após a rede:', JSON.stringify(apos));
  for (let i = 0; i < 4; i++) { await p.keyboard.press('KeyZ'); await p.waitForTimeout(100); }
  if (apos.bat) { await p.click('#hbFug'); await p.waitForTimeout(400); }
  await p.evaluate(() => window.__jogo.forcarEncontro()); await p.waitForTimeout(1200); await p.click('#hbFug'); await p.waitForTimeout(400);
  verificar(await p.evaluate(() => !window.__jogo.batalha()), 'fugiu da batalha');
  await p.keyboard.press('Escape'); await p.waitForTimeout(300); await p.screenshot({path: OUT + '09-menu.png'});
  await p.click('button[data-a=dex]'); await p.waitForTimeout(300); await p.screenshot({path: OUT + '10-brasilex.png'});
  verificar(erros.length === 0, 'sem erros de página: ' + JSON.stringify(erros));
  await b.close();
  console.log(falhas.length ? 'RESULTADO: ' + falhas.length + ' falha(s)' : 'RESULTADO: tudo passou');
  process.exit(falhas.length ? 1 : 0);
})();
