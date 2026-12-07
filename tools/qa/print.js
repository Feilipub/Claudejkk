// Abre um HTML e tira um print. Uso: node tools/qa/print.js <arquivo.html> <saida.png> [largura] [altura] [espera_ms]
const {chromium} = require('playwright');
(async () => {
  const [html, saida, w, h, espera] = process.argv.slice(2);
  const b = await chromium.launch();
  const p = await b.newPage({viewport: {width: +w || 400, height: +h || 300}, deviceScaleFactor: 1});
  p.on('pageerror', e => console.log('ERRO', e.message));
  p.on('console', m => { if (m.type() === 'error') console.log('CONSOLE', m.text()); });
  await p.goto('file://' + require('path').resolve(html));
  await p.waitForTimeout(+espera || 400);
  await p.screenshot({path: saida});
  await b.close();
})();
