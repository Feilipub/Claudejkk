// AI Dev Studio web app. No framework, no build step. All text from the server is
// inserted with textContent, never as HTML.
const $app = document.getElementById('app');
const $nav = document.getElementById('nav');
const $toast = document.getElementById('toast');

// ---- Small helpers --------------------------------------------------------------
function h(tag, attrs, ...kids) {
  const [name, ...cls] = tag.split('.');
  const el = document.createElement(name || 'div');
  if (cls.length) el.className = cls.join(' ');
  if (attrs != null && (typeof attrs !== 'object' || attrs instanceof Node || Array.isArray(attrs))) { kids.unshift(attrs); attrs = null; }
  for (const [k, v] of Object.entries(attrs || {})) {
    if (v == null || v === false) continue;
    if (k.startsWith('on')) el.addEventListener(k.slice(2), v);
    else if (k === 'class') el.className += ` ${v}`;
    else if (k === 'value') el.value = v;
    else el.setAttribute(k, v === true ? '' : v);
  }
  for (const kid of kids.flat(3)) if (kid != null && kid !== false) el.append(kid instanceof Node ? kid : document.createTextNode(String(kid)));
  return el;
}
const svg = (d) => { const s = document.createElementNS('http://www.w3.org/2000/svg', 'svg'); s.setAttribute('viewBox', '0 0 24 24'); s.setAttribute('fill', 'none'); s.setAttribute('stroke', 'currentColor'); s.setAttribute('stroke-width', '1.8'); s.setAttribute('stroke-linecap', 'round'); s.setAttribute('stroke-linejoin', 'round'); for (const p of d.split('|')) { const e = document.createElementNS('http://www.w3.org/2000/svg', 'path'); e.setAttribute('d', p); s.append(e); } return s; };

async function api(method, path, data, raw) {
  const res = await fetch(`/api/${path}`, { method, headers: raw ? {} : (data ? { 'Content-Type': 'application/json' } : {}), body: raw || (data ? JSON.stringify(data) : undefined) });
  const json = await res.json().catch(() => ({}));
  if (res.status === 401 && path !== 'login') { state.authed = false; gate(); throw new Error(json.error || 'Sessão encerrada.'); }
  if (!res.ok) throw new Error(json.error || `Erro ${res.status}`);
  return json;
}
function toast(msg, isBad) {
  $toast.textContent = msg; $toast.className = isBad ? 'bad' : ''; $toast.hidden = false;
  clearTimeout(toast.t); toast.t = setTimeout(() => { $toast.hidden = true; }, isBad ? 6000 : 2600);
}
const act = (fn) => async (ev) => {
  const b = ev?.currentTarget; if (b) b.disabled = true;
  try { await fn(ev); } catch (e) { toast(e.message, true); } finally { if (b) b.disabled = false; }
};
const usd = (n) => (n == null ? '—' : `US$ ${(n > 0 && n < 0.1 ? n.toFixed(3) : n.toFixed(2)).replace('.', ',')}`);
const when = (iso) => { if (!iso) return ''; const d = new Date(iso); const s = (Date.now() - d) / 1000; return s < 60 ? 'agora' : s < 3600 ? `${Math.floor(s / 60)} min` : s < 86400 ? `${Math.floor(s / 3600)} h` : d.toLocaleDateString('pt-BR'); };
const clock = (iso) => new Date(iso).toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' });
const initials = (name) => name.split(' ').map((w) => w[0]).slice(0, 2).join('');

const STATE_PT = { ANALYZING: 'Analisando', PLANNING: 'Planejando', 'ASSIGNING TASKS': 'Distribuindo', CODING: 'Programando', REVIEWING: 'Revisando', DEBUGGING: 'Depurando', TESTING: 'Testando', BUILDING: 'Build', 'WAITING FOR APPROVAL': 'Aguardando aprovação', COMPLETED: 'Concluído', FAILED: 'Falhou', CANCELLED: 'Cancelado', INTERRUPTED: 'Interrompido' };
const stateChip = (s) => {
  const cls = s === 'COMPLETED' ? 'ok' : s === 'FAILED' ? 'bad' : s === 'CANCELLED' || s === 'INTERRUPTED' ? '' : s === 'WAITING FOR APPROVAL' ? 'warn' : 'cy live';
  return h(`span.chip.${cls.replace(' ', '.')}`, { title: s }, h('span.dot'), s);
};
const TASK_PT = { pending: 'na fila', assigned: 'atribuída', coding: 'em execução', reviewing: 'em revisão', debugging: 'em correção', done: 'concluída', failed: 'falhou', blocked: 'bloqueada' };
const taskChip = (s) => h(`span.chip.${s === 'done' ? 'ok' : s === 'failed' || s === 'blocked' ? 'bad' : s === 'pending' ? '' : 'cy'}`, TASK_PT[s] || s);
const PROV_PT = { connected: ['ok', 'conectado'], saved: ['warn', 'chave salva, não verificada'], not_configured: ['', 'não configurado'], error: ['bad', 'erro'], locked: ['warn', 'cofre bloqueado'] };

function header(title, sub, back, ...right) {
  return h('div.top', back ? h('a.back', { href: back }, '‹') : null, h('div.grow', h('h1.ellipsis', title), sub ? h('div.sub', sub) : null), ...right);
}
function tabs(items, current, onPick) {
  return h('div.tabs', items.map(([key, label]) => h(`button${key === current ? '.on' : ''}`, { onclick: () => onPick(key) }, label)));
}
function diffView(text) {
  const pre = h('pre.diff');
  if (!text) { pre.textContent = 'Sem diferenças.'; return pre; }
  for (const line of text.split('\n')) {
    const cls = line.startsWith('diff --git') ? 'f' : line.startsWith('@@') ? 'h' : line.startsWith('+') && !line.startsWith('+++') ? 'a' : line.startsWith('-') && !line.startsWith('---') ? 'd' : '';
    if (/^(index |--- |\+\+\+ )/.test(line)) continue;
    pre.append(h(`span${cls ? `.${cls}` : ''}`, line.startsWith('diff --git') ? line.replace(/^diff --git a\/(.*) b\/.*$/, '$1') : line || ' '));
  }
  return pre;
}

// ---- Shell: auth gate, navigation, live stream -------------------------------------
const state = { authed: false, configured: false, approvals: 0 };
let stream = null; let refreshTimer = null; let onEvent = null; let current = null;

const NAV = [
  ['#/', 'HQ', 'M3 11l9-7 9 7|M5 10v10h14V10|M10 20v-6h4v6'],
  ['#/projects', 'Projetos', 'M3 7h7l2 2h9v10H3z'],
  ['#/offices', 'Escritórios', 'M4 21V5l8-2v18|M12 9h8v12|M7 9h2|M7 13h2|M7 17h2|M15 13h2|M15 17h2'],
  ['#/approvals', 'Aprovações', 'M9 12l2 2 4-4|M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6z'],
  ['#/providers', 'Provedores', 'M12 3v4|M12 17v4|M3 12h4|M17 12h4|M12 8a4 4 0 100 8 4 4 0 000-8z'],
];
function drawNav() {
  $nav.hidden = !state.authed;
  $nav.replaceChildren(...NAV.map(([href, label, d]) => {
    const on = href === '#/' ? ['', '#/', '#'].includes(location.hash) : location.hash.startsWith(href) || (href === '#/projects' && location.hash.startsWith('#/p/'));
    return h(`a${on ? '.on' : ''}`, { href }, svg(d), label, href === '#/approvals' && state.approvals ? h('span.badge', state.approvals) : null);
  }));
}

function connect() {
  if (stream) return;
  stream = new EventSource('/api/stream');
  const soon = () => { clearTimeout(refreshTimer); refreshTimer = setTimeout(() => current?.refresh?.(), 350); };
  stream.addEventListener('run', soon);
  stream.addEventListener('agents', soon);
  stream.addEventListener('event', (m) => { const ev = JSON.parse(m.data); if (onEvent) onEvent(ev); if (ev.type === 'approval' || ev.type === 'decision') soon(); });
  stream.onerror = () => { /* the browser reconnects by itself */ };
}

function gate() {
  $nav.hidden = true; current = null;
  const pass = h('input', { type: 'password', placeholder: state.configured ? 'Senha do dono' : 'Crie a senha do dono (mín. 8 caracteres)', autocomplete: state.configured ? 'current-password' : 'new-password' });
  const token = state.setupToken ? h('input', { type: 'password', placeholder: 'Código de instalação', autocomplete: 'off', style: 'margin-bottom:8px' }) : null;
  const go = act(async () => {
    await api('POST', state.configured ? 'login' : 'setup', { passphrase: pass.value, token: token?.value });
    state.authed = true; state.configured = true; connect(); route();
  });
  pass.addEventListener('keydown', (e) => { if (e.key === 'Enter') go(e); });
  $app.replaceChildren(h('div.gate', h('div.card', h('div.brand', 'AI DEV STUDIO'), h('div.hero', 'Sua empresa de desenvolvimento com IA'),
    h('p.tag', 'One owner · Multiple AI teams'),
    h('p.mute', { style: 'margin-top:14px' }, state.configured ? 'Entre para abrir o cofre de credenciais e o estúdio.' : 'Primeiro acesso. Esta senha protege o estúdio e criptografa as chaves de API. Não há como recuperá-la.'),
    token, pass, h('div', { style: 'height:10px' }), h('button.primary', { style: 'width:100%', onclick: go }, state.configured ? 'Entrar' : 'Criar e entrar'))));
  pass.focus();
}

// ---- HQ ----------------------------------------------------------------------------------
async function viewHQ() {
  const d = await api('GET', 'hq');
  state.approvals = d.approvals.length; drawNav();
  const connected = d.system.providers.filter((p) => p.status === 'connected');
  const out = [h('div.top', h('div.grow', h('div.brand', 'AI DEV STUDIO'), h('h1', 'Sede')), h('button.small.ghost', { onclick: act(async () => { await api('POST', 'logout'); location.reload(); }) }, 'Sair'))];
  if (!connected.length) out.push(h('div.note', 'Nenhum provedor de IA conectado. Sem isso nenhum agente trabalha. ', h('a', { href: '#/providers' }, 'Configurar provedores →')));
  if (d.system.exposed) out.push(h('div.note.bad', 'O estúdio está exposto na rede. Use HTTPS e uma senha forte.'));
  out.push(h('div.grid',
    h('a.card.tap', { href: '#/projects' }, h('small', 'Projetos'), h('div.kpi', d.projects.filter((p) => !p.archived).length)),
    h('div.card', h('small', 'Em andamento'), h('div.kpi', d.active.length)),
    h('a.card.tap', { href: '#/offices' }, h('small', 'Agentes ativos'), h('div.kpi', d.agents.length)),
    h('a.card.tap', { href: '#/approvals' }, h('small', 'Aprovações'), h(`div.kpi`, { style: d.approvals.length ? 'color:var(--warn)' : '' }, d.approvals.length)),
    h('a.card.tap', { href: '#/providers' }, h('small', 'Custo hoje'), h('div.kpi', usd(d.usage.today.usd)), h('small.dim', `teto ${usd(d.limits.dailyUsd)}`))));

  if (d.agents.length) {
    out.push(h('h2', 'Quem está trabalhando agora'));
    out.push(h('div.card.list', d.agents.map((a) => h('div.row', h('div.avatar', initials(a.name)), h('div', { style: 'flex:1;min-width:0' },
      h('div.ellipsis', h('b', a.name), ' ', h('span.mute', `· ${a.office}`)), h('div.mute.ellipsis', { style: 'font-size:12.5px' }, a.last || a.doing)),
    h('a.chip.cy.live', { href: `#/p/${a.project}/r/${a.run}` }, h('span.dot'), 'ver')))));
  }
  if (d.active.length) {
    out.push(h('h2', 'Pedidos em andamento'));
    out.push(...d.active.map((r) => runCard(r, r.projectName)));
  }
  out.push(h('h2', 'Projetos recentes'));
  if (!d.projects.length) out.push(h('div.card.empty', 'Nenhum projeto ainda.', h('br'), h('br'), h('a', { href: '#/projects' }, h('button.primary', 'Criar o primeiro projeto'))));
  else out.push(h('div.grid.wide', d.projects.filter((p) => !p.archived).slice(0, 6).map(projectCard)));
  const recent = d.recent.filter((r) => !d.active.some((a) => a.id === r.id)).slice(0, 5);
  if (recent.length) { out.push(h('h2', 'Histórico recente')); out.push(...recent.map((r) => runCard(r, r.projectName))); }
  out.push(h('h2', 'Estado do sistema'));
  out.push(h('div.card.stack',
    h('div.row', ...d.system.providers.map((p) => h(`span.chip.${PROV_PT[p.status][0] || 'x'}`, h('span.dot'), `${p.name}: ${PROV_PT[p.status][1]}`))),
    h('div.mute', { style: 'font-size:13px' }, d.system.isolation.summary),
    h('div.dim.mono', `cofre ${d.system.vault} · ${d.system.host} · node ${d.system.node}`)));
  return out;
}
function projectCard(p) {
  return h('a.card.tap', { href: `#/p/${p.id}` }, h('div.row.between', h('h3.ellipsis', { style: 'flex:1' }, p.name), h('span.chip.vi', `v${p.version}`)),
    h('div.mute.clamp', { style: 'font-size:13px;min-height:18px' }, p.description || 'Sem descrição'),
    h('div.row', { style: 'margin-top:8px' }, ...(p.stack || p.facts?.stack || []).slice(0, 3).map((s) => h('span.chip', s)), p.archived ? h('span.chip.warn', 'arquivado') : null));
}
function runCard(r, projectName) {
  return h('a.card.tap', { href: `#/p/${r.project}/r/${r.id}`, style: 'display:block' },
    h('div.row.between', h('small', `${projectName ? `${projectName} · ` : ''}${r.kindLabel || r.kind}`), stateChip(r.state)),
    h('div.clamp', { style: 'margin:6px 0;color:var(--text)' }, r.request),
    h('div.row.mute', { style: 'font-size:12px' }, `${r.done}/${r.tasks} tarefas`, '·', usd(r.usd), '·', when(r.createdAt), r.version ? h('span.chip.ok', `v${r.version}`) : null, r.pending ? h('span.chip.warn', 'precisa de você') : null));
}

// ---- Projects ----------------------------------------------------------------------------
async function viewProjects() {
  const d = await api('GET', 'projects');
  let mode = viewProjects.mode || 'list';
  const out = [header('Projetos', 'Cada projeto tem código, memória, histórico e versões próprios')];
  const form = h('div.card');
  const draw = () => {
    form.replaceChildren();
    const name = h('input', { placeholder: 'Nome do projeto' });
    const desc = h('textarea', { placeholder: 'O que é este projeto? (opcional, entra na memória do projeto)', style: 'min-height:64px' });
    if (mode === 'new') {
      form.append(h('h3', 'Criar projeto'), h('label', 'Nome'), name, h('label', 'Descrição'), desc, h('div', { style: 'height:10px' }),
        h('div.row', h('button.primary', { onclick: act(async () => { const p = await api('POST', 'projects', { name: name.value, description: desc.value }); viewProjects.mode = 'list'; location.hash = `#/p/${p.id}`; }) }, 'Criar'), h('button.ghost', { onclick: () => { mode = 'list'; draw(); } }, 'Cancelar')));
    } else if (mode === 'import') {
      const url = h('input', { placeholder: 'https://github.com/usuario/repositorio.git' });
      const token = h('input', { type: 'password', placeholder: 'Token de acesso (só para repositórios privados)', autocomplete: 'off' });
      const zip = h('input', { type: 'file', accept: '.zip' });
      const folder = h('input', { placeholder: 'nome-da-pasta' });
      form.append(h('h3', 'Importar projeto existente'), h('label', 'Nome'), name, h('label', 'Descrição'), desc,
        h('label', 'Opção 1 — repositório Git'), url, h('div', { style: 'height:6px' }), token,
        h('label', 'Opção 2 — arquivo .zip do projeto'), zip,
        h('label', `Opção 3 — pasta colocada em ${d.importDir}`), folder, h('div', { style: 'height:10px' }),
        h('div.row', h('button.primary', { onclick: act(async () => {
          let p;
          if (zip.files[0]) p = await api('POST', `projects/import-zip?name=${encodeURIComponent(name.value || zip.files[0].name.replace(/\.zip$/, ''))}&description=${encodeURIComponent(desc.value)}`, null, zip.files[0]);
          else p = await api('POST', 'projects/import', { name: name.value, description: desc.value, gitUrl: url.value.trim() || undefined, token: token.value || undefined, folder: folder.value.trim() || undefined });
          viewProjects.mode = 'list'; location.hash = `#/p/${p.id}`;
        }) }, 'Importar'), h('button.ghost', { onclick: () => { mode = 'list'; draw(); } }, 'Cancelar')),
        h('p.mute', { style: 'margin-top:10px;font-size:12.5px' }, 'O token fica no cofre criptografado e é enviado ao Git só como cabeçalho; não aparece em URLs nem em logs.'));
    } else {
      form.append(h('div.row', h('button.primary', { onclick: () => { mode = 'new'; draw(); } }, '+ Criar projeto'), h('button', { onclick: () => { mode = 'import'; draw(); } }, 'Importar existente')));
    }
  };
  draw();
  out.push(form);
  const live = d.projects.filter((p) => !p.archived); const arch = d.projects.filter((p) => p.archived);
  out.push(live.length ? h('div.grid.wide', live.map(projectCard)) : h('div.empty', 'Nenhum projeto ativo.'));
  if (arch.length) out.push(h('h2', 'Arquivados'), h('div.grid.wide', arch.map(projectCard)));
  return out;
}

// ---- Project ---------------------------------------------------------------------------------
const P_TABS = [['pedidos', 'Pedidos'], ['codigo', 'Código'], ['versoes', 'Versões'], ['memoria', 'Memória'], ['terminal', 'Terminal'], ['config', 'Config']];
async function viewProject(pid, tab = 'pedidos') {
  const p = await api('GET', `projects/${pid}`);
  const out = [header(p.name, `v${p.version} · ${(p.facts?.stack || []).join(', ') || 'stack ainda não detectada'} · ${p.facts?.files ?? 0} arquivos`, '#/projects'),
    tabs(P_TABS, tab, (k) => { location.hash = `#/p/${pid}/${k}`; })];
  const body = await ({ pedidos: tabRequests, codigo: tabCode, versoes: tabVersions, memoria: tabMemory, terminal: tabTerminal, config: tabConfig }[tab] || tabRequests)(p);
  return [...out, ...body];
}

async function tabRequests(p) {
  const kinds = (await api('GET', 'projects')).kinds;
  const out = [];
  if (p.archived) out.push(h('div.note', 'Projeto arquivado. Desarquive em Config para fazer pedidos.'));
  else if (p.active) out.push(h('div.note', 'Há um pedido em andamento. Só um pedido por vez em cada projeto, para que uma equipe não sobrescreva a outra.'));
  else {
    const kind = h('select', Object.entries(kinds).map(([k, v]) => h('option', { value: k }, v)));
    kind.value = p.facts && p.facts.files <= 1 ? 'create' : 'feature';
    const req = h('textarea', { placeholder: 'Descreva em linguagem natural o que você quer. Ex.: “Crie um aplicativo Android de lista de tarefas com lembretes” ou “O botão salvar trava quando o campo está vazio — corrija”.' });
    out.push(h('div.card', h('h3', 'Novo pedido ao CTO'), h('label', 'Tipo'), kind, h('label', 'Pedido'), req, h('div', { style: 'height:10px' }),
      h('button.primary', { onclick: act(async () => { const r = await api('POST', `projects/${p.id}/runs`, { kind: kind.value, request: req.value }); location.hash = `#/p/${p.id}/r/${r.id}`; }) }, 'Enviar ao CTO'),
      h('p.mute', { style: 'margin:10px 0 0;font-size:12.5px' }, 'O CTO analisa o projeto, monta o plano e chama só os escritórios necessários. Nada entra no projeto sem revisão, testes e a sua aprovação.')));
  }
  out.push(h('h2', 'Pedidos'));
  out.push(...(p.runs.length ? p.runs.map((r) => runCard(r)) : [h('div.empty', 'Nenhum pedido ainda.')]));
  return out;
}

async function tabCode(p) {
  const { files } = await api('GET', `projects/${p.id}/files`);
  const filter = h('input', { placeholder: `Filtrar ${files.length} arquivos…` });
  const list = h('div.files'); const view = h('div');
  const open = act(async (file) => {
    const f = await api('GET', `projects/${p.id}/file?path=${encodeURIComponent(file)}`);
    if (f.binary) return view.replaceChildren(h('div.card.empty', `${file} — arquivo binário (${f.bytes} bytes)`));
    const ta = h('textarea.mono', { style: 'min-height:340px;white-space:pre;overflow:auto', spellcheck: 'false', value: f.text });
    view.replaceChildren(h('div.card', h('div.row.between', h('b.mono.ellipsis', { style: 'flex:1' }, file),
      h('button.small', { onclick: act(async () => { const r = await api('PUT', `projects/${p.id}/file`, { path: file, content: ta.value }); toast(r.sha ? 'Salvo e registrado no histórico.' : 'Sem alterações.'); }) }, 'Salvar')),
    h('div', { style: 'height:8px' }), ta));
    view.scrollIntoView({ behavior: 'smooth', block: 'start' });
  });
  const draw = () => { const q = filter.value.toLowerCase(); list.replaceChildren(...files.filter((f) => f.toLowerCase().includes(q)).slice(0, 400).map((f) => h('div', { onclick: () => open(f) }, f))); };
  filter.addEventListener('input', draw); draw();
  return [h('div.card', filter, h('div', { style: 'height:8px' }), list), view];
}

async function tabVersions(p) {
  const v = await api('GET', `projects/${p.id}/versions`);
  const refs = [...v.versions.map((t) => t.name), ...v.checkpoints.map((t) => t.name), ...v.backups.map((t) => t.name)];
  const from = h('select', refs.map((r) => h('option', { value: r }, r)));
  const to = h('select', [h('option', { value: 'main' }, 'atual (main)'), ...refs.map((r) => h('option', { value: r }, r))]);
  if (refs.length > 1) from.value = refs[1];
  const result = h('div');
  const out = [h('div.card', h('h3', 'Comparar versões'), h('div.row', h('div', { style: 'flex:1;min-width:120px' }, h('label', 'De'), from), h('div', { style: 'flex:1;min-width:120px' }, h('label', 'Para'), to)), h('div', { style: 'height:10px' }),
    h('button', { onclick: act(async () => { const d = await api('GET', `projects/${p.id}/diff?from=${encodeURIComponent(from.value)}&to=${encodeURIComponent(to.value)}`); result.replaceChildren(h('p.mute', d.stat || 'Sem diferenças.'), diffView(d.diff)); }) }, 'Ver diferenças'), h('div', { style: 'height:10px' }), result)];
  const rollback = (ref) => act(async () => {
    if (!confirm(`Reverter o projeto para ${ref}?\n\nO estado atual fica guardado em um backup; nada é perdido.`)) return;
    const r = await api('POST', `projects/${p.id}/rollback`, { ref }); toast(`Revertido. Backup em ${r.backup}.`); current.refresh();
  });
  const section = (title, tags, note) => (tags.length ? [h('h2', title), h('div.card.list', tags.map((t) => h('div.row.between', h('div', { style: 'flex:1;min-width:0' }, h('b.mono', t.name), ' ', h('small', when(t.date)), h('div.mute.ellipsis', { style: 'font-size:12.5px' }, t.subject)),
    h('button.small', { onclick: rollback(t.name) }, 'Reverter para cá')))), note ? h('p.mute', { style: 'font-size:12.5px' }, note) : null] : []);
  out.push(...section('Versões entregues', v.versions), ...section('Checkpoints (estado antes de cada entrega)', v.checkpoints), ...section('Backups de rollback', v.backups));
  out.push(h('h2', 'Histórico de alterações'), h('div.card.list', v.log.map((c) => h('div', h('span.mono.dim', c.sha), ' ', c.subject, ' ', h('small', `· ${when(c.date)}`)))));
  if (p.remote) out.push(h('h2', 'Repositório remoto'), h('div.card', h('div.mono.mute', p.remote.url), h('div', { style: 'height:8px' }),
    h('button', { onclick: act(async () => { if (!confirm('Publicar o branch main no repositório remoto?')) return; const r = await api('POST', `projects/${p.id}/push`, { confirm: true }); toast(r.ok ? 'Publicado.' : `Falhou: ${r.out}`, !r.ok); }) }, 'Publicar no remoto (exige confirmação)')));
  return out;
}

async function tabMemory(p) {
  const m = await api('GET', `projects/${p.id}/memory`);
  const f = m.facts;
  const out = [];
  if (f) out.push(h('div.card.stack', h('div.row.between', h('h3', 'Fatos lidos do código'), h('button.small', { onclick: act(async () => { await api('POST', `projects/${p.id}/scan`); current.refresh(); }) }, 'Reler')),
    h('div.row', ...f.stack.map((s) => h('span.chip.cy', s)), h('span.chip', `${f.files} arquivos`), h('span.chip', `${f.lines} linhas`)),
    h('div.mute', { style: 'font-size:13px' }, f.languages.map((l) => `${l.name} ${l.lines}`).join(' · ') || 'Sem código reconhecido ainda.'),
    h('div.mono.dim', `teste: ${f.commands.test || '—'} · build: ${f.commands.build || '—'}`)));
  const rules = h('textarea', { placeholder: 'Regras que todo agente deve seguir neste projeto. Ex.: “Nunca alterar a tela de login.” “Sempre usar Kotlin, não Java.”', value: m.rules });
  out.push(h('h2', 'Regras de desenvolvimento (suas)'), h('div.card', rules, h('div', { style: 'height:8px' }), h('button.small', { onclick: act(async () => { await api('PUT', `projects/${p.id}/memory/rules`, { text: rules.value }); toast('Regras salvas.'); }) }, 'Salvar regras')));
  for (const [key, title, empty] of [['architecture', 'Arquitetura', 'Escrita pelo escritório de Arquitetura após a primeira entrega.'], ['decisions', 'Decisões técnicas', 'Preenchido a cada entrega.'], ['issues', 'Problemas conhecidos', 'Preenchido por revisões e auditorias.'], ['history', 'Histórico de atualizações', 'Preenchido a cada entrega.']]) {
    out.push(h('h2', title), h('div.card', m[key].trim() ? h('div.md', m[key].trim()) : h('div.mute', empty)));
  }
  return out;
}

async function tabTerminal(p) {
  const log = h('pre', { style: 'min-height:200px' }, 'Terminal controlado do projeto. Os comandos rodam na pasta do projeto, sem acesso às suas chaves.\n');
  const input = h('input.mono', { placeholder: 'npm test', autocapitalize: 'off', autocomplete: 'off', spellcheck: 'false' });
  const run = act(async () => {
    const command = input.value.trim(); if (!command) return;
    log.append(`\n$ ${command}\n`);
    let r = await api('POST', `projects/${p.id}/terminal`, { command });
    if (r.needsConfirm) {
      if (!confirm(`Comando de risco: ${r.reason}.\n\n${command}\n\nExecutar mesmo assim?`)) { log.append('(cancelado pelo dono)\n'); return; }
      r = await api('POST', `projects/${p.id}/terminal`, { command, confirm: true });
    }
    log.append(`${r.out}\n[código ${r.code}${r.timedOut ? ', tempo esgotado' : ''}]\n`); log.scrollTop = log.scrollHeight; input.value = '';
  });
  input.addEventListener('keydown', (e) => { if (e.key === 'Enter') run(e); });
  return [h('div.card', log, h('div', { style: 'height:8px' }), h('div.row', h('div', { style: 'flex:1' }, input), h('button.primary', { onclick: run }, 'Executar'))),
    h('p.mute', { style: 'font-size:12.5px' }, 'Comandos destrutivos, de deploy, publicação ou migração pedem confirmação. Acesso a credenciais pessoais e sudo são bloqueados.')];
}

async function tabConfig(p) {
  const s = p.settings;
  const name = h('input', { value: p.name }); const desc = h('textarea', { value: p.description, style: 'min-height:64px' });
  const test = h('input.mono', { value: s.testCommand, placeholder: `automático${p.facts?.commands?.test ? `: ${p.facts.commands.test}` : ' (nenhum detectado)'}` });
  const build = h('input.mono', { value: s.buildCommand, placeholder: `automático${p.facts?.commands?.build ? `: ${p.facts.commands.build}` : ' (nenhum detectado)'}` });
  const setup = h('input.mono', { value: s.setupCommand, placeholder: `automático${p.facts?.commands?.setup ? `: ${p.facts.commands.setup}` : ''}` });
  const plan = h('select', h('option', { value: 'always' }, 'Sempre aprovar o plano antes de modificar'), h('option', { value: 'large' }, 'Aprovar o plano em pedidos médios e grandes'), h('option', { value: 'never' }, 'Não pedir aprovação do plano (a entrega final sempre pede)'));
  plan.value = s.planApproval;
  const par = h('select', [1, 2, 3, 4, 5, 6].map((n) => h('option', { value: n }, `${n} agente(s) em paralelo`))); par.value = s.maxParallel;
  return [h('div.card', h('label', 'Nome'), name, h('label', 'Descrição'), desc, h('label', 'Comando de preparação (dependências)'), setup, h('label', 'Comando de teste'), test, h('label', 'Comando de build'), build,
    h('label', 'Aprovação do plano'), plan, h('label', 'Paralelismo'), par, h('div', { style: 'height:12px' }),
    h('button.primary', { onclick: act(async () => { await api('PATCH', `projects/${p.id}`, { name: name.value, description: desc.value, settings: { testCommand: test.value, buildCommand: build.value, setupCommand: setup.value, planApproval: plan.value, maxParallel: Number(par.value) } }); toast('Configuração salva.'); current.refresh(); }) }, 'Salvar')),
  h('div.card.row', h('button', { onclick: act(async () => { const n = prompt('Nome da cópia:', `${p.name} (cópia)`); if (!n) return; const c = await api('POST', `projects/${p.id}/duplicate`, { name: n }); location.hash = `#/p/${c.id}`; }) }, 'Duplicar projeto'),
    h('button', { onclick: act(async () => { await api('PATCH', `projects/${p.id}`, { archived: !p.archived }); current.refresh(); }) }, p.archived ? 'Desarquivar' : 'Arquivar projeto'))];
}

// ---- Run -------------------------------------------------------------------------------------
const OFFICE_PT = { cto: 'CTO', architecture: 'Arquitetura', frontend: 'Frontend', backend: 'Backend', ai: 'IA', debug: 'Depuração', qa: 'Testes', security: 'Segurança', performance: 'Desempenho', devops: 'DevOps', review: 'Revisão' };
function eventRow(ev) {
  const t = h('time', clock(ev.at));
  const row = (cls, who, what, extra) => h(`div.ev${cls ? `.${cls}` : ''}`, t, h('div', who ? h('span.who', `${who} `) : null, h('span.what', what), extra || null));
  const who = ev.name ? `${ev.name} (${OFFICE_PT[ev.office] || ev.office})` : '';
  switch (ev.type) {
    case 'state': return row('sys', '', `▸ ${ev.state}`, ev.note ? h('span.mute', ` — ${ev.note}`) : null);
    case 'analysis': return row('', 'Estúdio', `leu o projeto: ${ev.files} arquivos, ${ev.lines} linhas${ev.stack?.length ? `, ${ev.stack.join(', ')}` : ''}`);
    case 'plan': return row('sys', 'CTO', `plano (${ev.scope}): ${ev.tasks.length} tarefa(s)`, h('div.mute', ev.summary));
    case 'task': return row(ev.status === 'failed' ? 'err' : '', '', `Tarefa ${ev.task}: ${TASK_PT[ev.status] || ev.status}${ev.agent ? ` → ${ev.agent}` : ''}${ev.title ? ` — ${ev.title}` : ''}`, ev.error || ev.note ? h('div.mute', ev.error || ev.note) : null);
    case 'agent':
      if (ev.kind === 'start') return row('', who, `começou: ${ev.doing}`);
      if (ev.kind === 'end') return row(ev.ok ? '' : 'err', who, ev.ok ? `terminou · ${usd(ev.usd)} · ${ev.model}` : `falhou: ${ev.error}`);
      if (ev.kind === 'read') return row('', who, `leu ${ev.path}`);
      if (ev.kind === 'write') return row('', who, `${ev.deleted ? 'excluiu' : 'modificou'} ${ev.path}`);
      if (ev.kind === 'command') return row('', who, 'executou', h('pre', `$ ${ev.command}`));
      if (ev.kind === 'command-result') return row(ev.code ? 'err' : '', who, `resultado (código ${ev.code})`, ev.out ? h('pre', ev.out) : null);
      if (ev.kind === 'denied') return row('err', who, 'comando NEGADO pela política', h('pre', `$ ${ev.command}`));
      if (ev.kind === 'approval') return row('sys', who, `pediu aprovação: ${ev.reason}`, h('pre', `$ ${ev.command}`));
      if (ev.kind === 'failover') return row('err', who, `provedor ${ev.provider} falhou; tentando o próximo`, h('div.mute', ev.error));
      if (ev.kind === 'text') return row('', who, 'disse', h('div.md.mute', ev.text));
      return null;
    case 'commit': return row('', 'Estúdio', `commit ${ev.sha} da tarefa ${ev.task} (${ev.files} arquivo(s))`);
    case 'review': return row(ev.verdict === 'approve' ? 'sys' : 'err', `${ev.reviewer || 'Revisão'} (Revisão)`, `${ev.verdict === 'approve' ? 'APROVOU' : ev.verdict === 'reject' ? 'REJEITOU' : 'não concluiu a revisão de'} ${ev.task}${ev.issues ? ` · ${ev.issues} ponto(s)` : ''}`, h('div.mute', ev.summary));
    case 'conflict': return row('err', 'Estúdio', `conflito ao integrar ${ev.task}: ${ev.files.join(', ')}`);
    case 'merge': return row('sys', 'Estúdio', `integrou ${ev.task} ao branch do pedido`);
    case 'audit': return row('', OFFICE_PT[ev.office], `auditoria: ${ev.findings} achado(s)`, h('div.mute', ev.summary));
    case 'setup': case 'test': case 'build': {
      const label = { setup: 'Preparação', test: 'Testes', build: 'Build' }[ev.type];
      if (ev.phase === 'none') return row('err', 'Estúdio', 'o projeto não tem comando de teste — nada foi validado por testes');
      if (ev.phase === 'start') return row('', 'Estúdio', `${label}: executando`, h('pre', `$ ${ev.command}`));
      return row(ev.code ? 'err' : 'sys', 'Estúdio', `${label}: ${ev.code ? `FALHOU (código ${ev.code})` : 'passou'}`, h('pre', ev.out || '(sem saída)'));
    }
    case 'approval': return row('sys', 'Estúdio', `aguardando o dono: ${ev.title}`);
    case 'decision': return row(ev.approved ? 'sys' : 'err', 'Dono', ev.approved ? 'aprovou' : 'rejeitou', ev.note ? h('div.mute', ev.note) : null);
    case 'delivered': return row('sys', 'Estúdio', `entregue como v${ev.version} (checkpoint ${ev.checkpoint})`);
    case 'error': return row('err', 'Estúdio', ev.error);
    default: return null;
  }
}

async function viewRun(pid, rid, tab = 'atividade') {
  const r = await api('GET', `projects/${pid}/runs/${rid}`);
  const idx = r.states.indexOf(r.state);
  const bad = ['FAILED', 'CANCELLED', 'INTERRUPTED'].includes(r.state);
  const reached = bad ? r.states.indexOf([...r.stateLog].reverse().find((s) => r.states.includes(s.state))?.state) : idx;
  const out = [header(r.kindLabel, `${r.projectName} · ${usd(r.usd)}${r.unknownCostCalls ? ` + ${r.unknownCostCalls} chamada(s) de custo desconhecido` : ''}`, `#/p/${pid}`),
    h('div.steps', { title: r.states.join(' → ') }, r.states.map((s, i) => h(`i${i < reached || r.state === 'COMPLETED' ? '.done' : i === reached ? (bad ? '.fail' : '.now') : ''}`))),
    h('div.row', { style: 'margin-bottom:10px' }, stateChip(r.state), h('span.mute', { style: 'font-size:12px;flex:1;min-width:150px' }, `${STATE_PT[r.state]}${r.stateLog.at(-1)?.note ? ` — ${r.stateLog.at(-1).note}` : ''}`))];
  if (r.error) out.push(h('div.note.bad', r.error));

  // Decisions that are waiting for the owner come first.
  for (const a of r.approvals.filter((x) => x.status === 'pending')) out.push(approvalCard(a, r));
  const actions = [];
  if (!['COMPLETED', 'FAILED', 'CANCELLED', 'INTERRUPTED'].includes(r.state)) actions.push(h('button.small.bad', { onclick: act(async () => { if (!confirm('Cancelar este pedido? Nada será integrado ao projeto.')) return; await api('POST', `projects/${pid}/runs/${rid}/cancel`); current.refresh(); }) }, 'Cancelar pedido'));
  if (['FAILED', 'INTERRUPTED'].includes(r.state)) actions.push(h('button.small.primary', { onclick: act(async () => { await api('POST', `projects/${pid}/runs/${rid}/resume`); current.refresh(); }) }, 'Retomar'));
  if (actions.length) out.push(h('div.row', { style: 'margin:8px 0' }, actions));

  out.push(tabs([['atividade', 'Atividade'], ['plano', `Plano (${r.tasks.length})`], ['diff', 'Alterações'], ['validacao', 'Validação']], tab, (k) => { location.hash = `#/p/${pid}/r/${rid}/${k}`; }));
  if (tab === 'atividade') {
    out.push(h('div.card', h('small', 'Pedido'), h('div.md', r.request)));
    const { events } = await api('GET', `projects/${pid}/runs/${rid}/events`);
    const feed = h('div.card.feed');
    const add = (ev, top) => { const row = eventRow(ev); if (row) (top ? feed.prepend(row) : feed.append(row)); };
    [...events].reverse().slice(0, 400).forEach((ev) => add(ev));
    if (!feed.children.length) feed.append(h('div.empty', 'Sem eventos ainda.'));
    out.push(h('h2', 'O que a equipe está fazendo (mais recente primeiro)'), feed);
    onEvent = (ev) => { if (ev.run === rid) add(ev, true); };
  } else if (tab === 'plano') {
    if (!r.plan) out.push(h('div.empty', 'O CTO ainda está analisando o projeto.'));
    else {
      out.push(h('div.card.stack', h('div.row', h('span.chip.vi', `escopo ${r.plan.scope}`), r.plan.securityReview ? h('span.chip', 'auditoria de segurança') : null, r.plan.performanceReview ? h('span.chip', 'auditoria de desempenho') : null),
        h('div.md', r.plan.summary), r.plan.analysis ? h('div.md.mute', r.plan.analysis) : null,
        r.plan.risks?.length ? h('div.note', 'Riscos: ', r.plan.risks.join(' · ')) : null));
      out.push(...r.tasks.map((t) => h('div.card.stack', h('div.row.between', h('b', `${t.id} · ${t.title}`), taskChip(t.status)),
        h('div.row', h('span.chip.cy', OFFICE_PT[t.office]), t.agentName ? h('span.chip', t.agentName) : null, t.type === 'report' ? h('span.chip', 'somente leitura') : null, t.rework ? h('span.chip.warn', `${t.rework} correção(ões)`) : null, t.dependsOn.length ? h('span.chip', `depende de ${t.dependsOn.join(', ')}`) : null),
        h('div.md.mute', { style: 'font-size:13px' }, t.description),
        t.files.length ? h('div.mono.dim', `arquivos: ${t.files.join(', ')}`) : null,
        t.acceptance ? h('div.mute', { style: 'font-size:13px' }, `Critério: ${t.acceptance}`) : null,
        t.error ? h('div.note.bad', t.error) : null,
        t.review ? h(`div.note${t.review.verdict === 'approve' ? '.ok' : '.bad'}`, `Revisão de ${t.review.reviewer || '—'}: ${t.review.verdict === 'approve' ? 'aprovada' : t.review.verdict === 'reject' ? 'rejeitada' : 'não concluída'}. ${t.review.summary}`,
          ...(t.review.issues || []).map((i) => h('div', { style: 'margin-top:4px' }, `[${i.severity}] ${i.file || ''} ${i.note}`))) : null,
        t.report ? h('details', h('summary.mute', 'Relatório do agente'), h('div.md', { style: 'margin-top:6px' }, t.report)) : null)));
    }
  } else if (tab === 'diff') {
    const d = await api('GET', `projects/${pid}/runs/${rid}/diff`);
    if (!d.files.length) out.push(h('div.empty', 'Nenhuma alteração integrada ainda.'));
    else out.push(h('div.card', h('p.mute', d.stat), h('div.row', d.files.map((f) => h(`span.chip.${f.status === 'D' ? 'bad' : f.status === 'A' ? 'ok' : 'cy'}`, `${f.status} ${f.path}`)))), diffView(d.diff));
  } else {
    const v = r.validation;
    out.push(h(`div.note${v === 'tests-passed' ? '.ok' : v === 'tests-failed' ? '.bad' : ''}`, v === 'tests-passed' ? `Testes passaram: ${r.tests.command}` : v === 'tests-failed' ? `Testes FALHARAM: ${r.tests.command}` : v === 'no-tests' ? 'O projeto não tem testes automatizados. Esta entrega NÃO foi validada por testes.' : 'Os testes ainda não foram executados neste pedido.'));
    if (r.tests?.out) out.push(h('h2', `Saída dos testes${r.tests.rounds > 1 ? ` (rodada ${r.tests.rounds})` : ''}`), h('pre', r.tests.out));
    if (r.build) out.push(h('h2', 'Build'), r.build.command ? h(`div.note${r.build.passed ? '.ok' : '.bad'}`, `${r.build.passed ? 'Build passou' : 'Build FALHOU'}: ${r.build.command}`) : h('div.mute', r.build.note), r.build.out ? h('pre', r.build.out) : null,
      r.build.artifacts?.length ? h('div.card', h('small', 'Artefatos gerados'), ...r.build.artifacts.map((a) => h('div.mono', `${a.path} · ${(a.bytes / 1024).toFixed(0)} KB`))) : null);
    for (const a of r.audits || []) out.push(h('h2', `Auditoria — ${OFFICE_PT[a.office]}`), h('div.card.stack', h('div.md', a.summary), ...a.findings.map((f) => h('div', h(`span.chip.${f.severity === 'high' ? 'bad' : f.severity === 'medium' ? 'warn' : 'x'}`, f.severity), ' ', h('span.mono', f.file || ''), h('div.mute', f.note)))));
    if (r.denied?.length) out.push(h('h2', 'Comandos negados pela política'), h('div.card.list', r.denied.map((d) => h('div', h('div.mono', `$ ${d.command}`), h('small', `${d.agent} · ${d.reason}`)))));
    if (r.report) out.push(h('h2', 'Relatório'), h('div.card', h('div.md', r.report)));
  }
  return out;
}

function approvalCard(a, r) {
  const pid = r.project || a.project; const rid = r.id || a.run;
  const note = h('input', { placeholder: 'Observação (opcional)' });
  const decide = (approve) => act(async () => { await api('POST', `projects/${pid}/runs/${rid}/approvals/${a.id}`, { approve, note: note.value }); toast(approve ? 'Aprovado.' : 'Rejeitado.'); current.refresh(); });
  const detail = [];
  if (a.type === 'plan') detail.push(h('div.mute', `Escopo ${a.scope}, ${a.tasks} tarefa(s). Veja a aba Plano antes de aprovar. Nada foi modificado ainda.`));
  if (a.type === 'command') detail.push(h('div.mute', `${a.agent} quer executar um comando de risco (${a.reason}):`), h('pre', `$ ${a.command}`));
  if (a.type === 'final') {
    detail.push(h('div.mute', `${a.files} arquivo(s) alterado(s). ${a.stat || ''}`));
    detail.push(h(`div.note${a.validation === 'tests-passed' ? '.ok' : ''}`, a.validation === 'tests-passed' ? 'Os testes do projeto passaram.' : 'ATENÇÃO: o projeto não tem testes automatizados; esta entrega não foi validada por testes.'));
    if (a.deleted?.length) detail.push(h('div.note.bad', `Arquivos que serão EXCLUÍDOS: ${a.deleted.join(', ')}`));
    detail.push(h('div.mute', { style: 'font-size:12.5px' }, 'Ao aprovar, um checkpoint do estado atual é criado antes da integração; você pode reverter em Versões.'));
  }
  return h('div.card.stack', { style: 'border-color:rgba(255,180,84,.55)' }, h('div.row.between', h('b', a.title), h('span.chip.warn', 'precisa de você')),
    a.projectName ? h('a.mute', { href: `#/p/${pid}/r/${rid}` }, `${a.projectName} — ${a.request}`) : null, ...detail, note,
    h('div.row', h('button.ok', { onclick: decide(true) }, 'Aprovar'), h('button.bad', { onclick: decide(false) }, 'Rejeitar'), a.projectName ? null : (a.type !== 'command' ? h('a', { href: `#/p/${pid}/r/${rid}/${a.type === 'plan' ? 'plano' : 'diff'}` }, h('button.ghost', a.type === 'plan' ? 'Ver plano' : 'Ver alterações')) : null)));
}

async function viewApprovals() {
  const d = await api('GET', 'hq');
  state.approvals = d.approvals.length; drawNav();
  return [header('Aprovações', 'Nenhuma ação irreversível acontece sem você'),
    ...(d.approvals.length ? d.approvals.map((a) => approvalCard(a, {})) : [h('div.card.empty', 'Nada aguardando sua aprovação.')]),
    h('h2', 'O que sempre pede aprovação'),
    h('div.card.mute', { style: 'font-size:13.5px' }, 'Integrar uma entrega ao projeto · excluir arquivos em massa · alterar dados de produção · migrações de banco · publicar releases ou pacotes · alterar credenciais · deploy · comandos de alto risco.')];
}

// ---- Offices -----------------------------------------------------------------------------------
async function viewOffices(oid) {
  const d = await api('GET', 'offices');
  const prov = await api('GET', 'providers');
  if (!oid) {
    return [header('Escritórios', 'Dez equipes especializadas e o CTO que as coordena'),
      h('div.grid.wide', d.offices.map((o) => {
        const busy = d.active.filter((a) => a.office === o.id).length;
        return h('a.card.tap', { href: `#/offices/${o.id}` }, h('div.row.between', h('span.office-n', o.n ? `OFFICE ${String(o.n).padStart(2, '0')}` : 'ORQUESTRADOR'), busy ? h('span.chip.cy.live', h('span.dot'), `${busy} ativo(s)`) : h('span.chip', 'livre')),
          h('h3', { style: 'margin-top:6px' }, o.name), h('div.mute.clamp', { style: 'font-size:13px' }, o.mission));
      }))];
  }
  const o = d.offices.find((x) => x.id === oid);
  const pick = d.assignments[oid] || {};
  const connected = prov.providers.filter((p) => p.status === 'connected');
  const selP = h('select', h('option', { value: '' }, 'Automático (ordem de fallback)'), connected.map((p) => h('option', { value: p.id }, p.name)));
  selP.value = pick.provider || '';
  const selM = h('select');
  const fill = () => { const p = prov.providers.find((x) => x.id === selP.value); selM.replaceChildren(h('option', { value: '' }, p ? `Padrão do provedor (${p.defaultModel || '—'})` : 'Padrão do provedor'), ...(p?.models || []).map((m) => h('option', { value: m }, m))); selM.value = p?.models.includes(pick.model) ? pick.model : ''; };
  selP.addEventListener('change', fill); fill();
  return [header(o.name, o.n ? `Office ${String(o.n).padStart(2, '0')} · ${o.mode === 'read' ? 'somente leitura' : 'lê, escreve e executa'}` : 'Orquestrador', '#/offices'),
    h('div.card', h('div.md', o.mission)),
    h('h2', 'Modelo de IA deste escritório'),
    h('div.card', connected.length ? [h('label', 'Provedor'), selP, h('label', 'Modelo'), selM, h('div', { style: 'height:10px' }),
      h('button.small', { onclick: act(async () => { await api('POST', 'providers', { offices: { [oid]: { provider: selP.value || null, model: selM.value || null } } }); toast('Salvo.'); }) }, 'Salvar')] : h('div.mute', 'Nenhum provedor conectado. ', h('a', { href: '#/providers' }, 'Configurar →'))),
    h('h2', 'Agentes'),
    ...o.agents.map((a) => {
      const w = d.active.find((x) => x.agent === a.id); const s = a.stats;
      return h('div.card.stack', h('div.row', h('div.avatar', initials(a.name)), h('div', { style: 'flex:1;min-width:0' }, h('b', a.name), h('div.mute', { style: 'font-size:12.5px' }, a.specialty)),
        w ? h('a.chip.cy.live', { href: `#/p/${w.project}/r/${w.run}` }, h('span.dot'), 'trabalhando') : h('span.chip', 'livre')),
      w ? h('div.mute.ellipsis', { style: 'font-size:13px' }, w.last || w.doing) : null,
      h('div.row', h(`span.chip.${a.score == null ? 'x' : a.score >= 75 ? 'ok' : a.score >= 50 ? 'warn' : 'bad'}`, a.score == null ? 'sem dados de qualidade ainda' : `qualidade ${a.score}/100`),
        o.id === 'review' ? h('span.chip', `${s.reviews} revisões · ${s.reviewsRejected} rejeições`) : h('span.chip', `${s.tasks} tarefas`),
        s.firstPass ? h('span.chip', `${s.firstPass} aprovadas de primeira`) : null, s.afterRework ? h('span.chip', `${s.afterRework} após correção`) : null,
        s.rejected + s.failed ? h('span.chip.bad', `${s.rejected + s.failed} não concluídas`) : null, s.usd ? h('span.chip', usd(s.usd)) : null));
    }),
    h('p.mute', { style: 'font-size:12.5px' }, 'A nota de qualidade vem só de resultados reais: aprovação na revisão (de primeira vale o dobro de após correção), rejeições e falhas.')];
}

// ---- Providers ---------------------------------------------------------------------------------
async function viewProviders() {
  const d = await api('GET', 'providers');
  const out = [header('Provedores de IA', 'Um provedor só aparece como conectado depois de um teste real')];
  for (const p of d.providers) {
    const [cls, label] = PROV_PT[p.status];
    const key = h('input', { type: 'password', placeholder: p.key ? `Chave salva (${p.key.hint || 'cofre bloqueado'}) — digite para trocar` : 'Chave de API', autocomplete: 'off' });
    const model = p.models.length ? h('select', p.models.map((m) => h('option', { value: m }, m))) : h('input', { placeholder: 'Modelo padrão (teste a conexão para listar)', value: p.defaultModel });
    if (p.models.length) model.value = p.models.includes(p.defaultModel) ? p.defaultModel : p.models[0];
    const test = act(async () => { toast('Testando com uma chamada real…'); const r = await api('POST', `providers/${p.id}/test`); toast(r.status === 'connected' ? `${p.name}: conectado.` : `${p.name}: ${r.error}`, r.status !== 'connected'); current.refresh(); });
    out.push(h('div.card.stack', h('div.row.between', h('h3', p.name), h(`span.chip.${cls || 'x'}`, h('span.dot'), label)),
      p.kind === 'claude-code' ? h('div.mute', { style: 'font-size:13px' }, 'Usa o Claude Code instalado nesta máquina, com o login e as permissões dele. Os agentes rodam como processos reais do Claude Code dentro da worktree da tarefa.') : null,
      p.baseUrl ? h('div.mono.dim', p.baseUrl) : null,
      p.error ? h('div.note.bad', p.error) : null,
      p.detail && p.status === 'connected' ? h('div.mute', { style: 'font-size:12.5px' }, `${p.detail} · verificado ${when(p.checkedAt)}`) : null,
      p.kind !== 'claude-code' ? h('div.row', h('div', { style: 'flex:1;min-width:180px' }, key), h('button.small', { onclick: act(async () => { if (!key.value) return toast('Digite a chave.', true); await api('POST', `providers/${p.id}/key`, { key: key.value }); toast('Chave salva no cofre criptografado. Agora teste a conexão.'); current.refresh(); }) }, 'Salvar chave'),
        p.key ? h('button.small.bad', { onclick: act(async () => { if (!confirm('Remover a chave do cofre?')) return; await api('POST', `providers/${p.id}/key`, { key: '' }); current.refresh(); }) }, 'Remover') : null) : null,
      h('div.row', h('div', { style: 'flex:1;min-width:180px' }, model), h('button.small', { onclick: act(async () => { await api('POST', 'providers', { provider: { id: p.id, defaultModel: model.value } }); toast('Modelo padrão salvo.'); }) }, 'Salvar modelo'), h('button.small.primary', { onclick: test }, 'Testar conexão'),
        p.id.startsWith('custom-') ? h('button.small.bad', { onclick: act(async () => { if (!confirm('Remover este provedor?')) return; await api('POST', 'providers', { provider: { id: p.id, remove: true } }); current.refresh(); }) }, 'Excluir') : null)));
  }
  const cn = h('input', { placeholder: 'Nome (ex.: OpenRouter, Groq, Ollama local)' }); const cu = h('input', { placeholder: 'URL base compatível com OpenAI (ex.: https://openrouter.ai/api/v1)' });
  out.push(h('h2', 'Outro provedor'), h('div.card.stack', cn, cu, h('button.small', { onclick: act(async () => { await api('POST', 'providers/custom', { name: cn.value, baseUrl: cu.value }); current.refresh(); }) }, 'Adicionar provedor compatível com OpenAI')));

  const order = d.order.slice();
  const orderBox = h('div.card.list');
  const drawOrder = () => orderBox.replaceChildren(...order.map((pid, i) => h('div.row.between', h('span', `${i + 1}. ${d.providers.find((p) => p.id === pid)?.name || pid}`),
    h('div.row', h('button.small.ghost', { disabled: i === 0, onclick: act(async () => { [order[i - 1], order[i]] = [order[i], order[i - 1]]; await api('POST', 'providers', { order }); drawOrder(); }) }, '↑'),
      h('button.small.ghost', { disabled: i === order.length - 1, onclick: act(async () => { [order[i + 1], order[i]] = [order[i], order[i + 1]]; await api('POST', 'providers', { order }); drawOrder(); }) }, '↓')))));
  drawOrder();
  out.push(h('h2', 'Ordem de fallback'), orderBox, h('p.mute', { style: 'font-size:12.5px' }, 'Se um provedor falhar (rede, chave, limite), o agente continua no próximo provedor conectado. Cada escritório pode ter provedor e modelo próprios em Escritórios.'));

  const daily = h('input', { type: 'number', step: '1', min: '0', value: d.limits.dailyUsd }); const perRun = h('input', { type: 'number', step: '0.5', min: '0', value: d.limits.runUsd }); const tmo = h('input', { type: 'number', step: '60', min: '60', value: d.limits.turnTimeoutSec });
  out.push(h('h2', 'Limites de uso'), h('div.card', h('div.row', h('div', { style: 'flex:1;min-width:120px' }, h('label', 'Teto diário (US$)'), daily), h('div', { style: 'flex:1;min-width:120px' }, h('label', 'Teto por pedido (US$)'), perRun), h('div', { style: 'flex:1;min-width:120px' }, h('label', 'Timeout por chamada (s)'), tmo)), h('div', { style: 'height:10px' }),
    h('button.small', { onclick: act(async () => { await api('POST', 'providers', { limits: { dailyUsd: Number(daily.value), runUsd: Number(perRun.value), turnTimeoutSec: Number(tmo.value) } }); toast('Limites salvos.'); }) }, 'Salvar limites')));

  const u = d.usage;
  const table = (title, obj) => (Object.keys(obj).length ? [h('small', title), ...Object.entries(obj).sort((a, b) => b[1].usd - a[1].usd).map(([k, v]) => h('div.row.between', h('span.ellipsis', { style: 'flex:1' }, OFFICE_PT[k] || d.providers.find((p) => p.id === k)?.name || k), h('span.mono', `${usd(v.usd)} · ${v.calls} ch.`)))] : []);
  out.push(h('h2', 'Custos'), h('div.card.stack', h('div.row', h('div', { style: 'flex:1' }, h('small', 'Hoje'), h('div.kpi', usd(u.today.usd))), h('div', { style: 'flex:1' }, h('small', 'Total'), h('div.kpi', usd(u.total.usd)))),
    u.total.unknownCostCalls ? h('div.note', `${u.total.unknownCostCalls} chamada(s) a modelos sem preço cadastrado não entram no total.`) : null,
    ...table('Por provedor', u.byProvider), ...table('Por escritório', u.byOffice),
    h('div.dim', { style: 'font-size:12px' }, 'Claude Code informa o custo de cada execução; nas APIs o custo é calculado dos tokens usados pela tabela de preços.')));
  return out;
}

// ---- Router ---------------------------------------------------------------------------------------
async function route() {
  if (!state.authed) return gate();
  onEvent = null;
  const parts = location.hash.replace(/^#\/?/, '').split('/').filter(Boolean);
  let render;
  if (!parts.length) render = () => viewHQ();
  else if (parts[0] === 'projects') render = () => viewProjects();
  else if (parts[0] === 'p' && parts[2] === 'r') render = () => viewRun(parts[1], parts[3], parts[4]);
  else if (parts[0] === 'p') render = () => viewProject(parts[1], parts[2]);
  else if (parts[0] === 'offices') render = () => viewOffices(parts[1]);
  else if (parts[0] === 'providers') render = () => viewProviders();
  else if (parts[0] === 'approvals') render = () => viewApprovals();
  else render = () => viewHQ();
  const key = location.hash;
  const paint = async (keepScroll) => {
    // Do not repaint under the owner's fingers: skip live refreshes while a field has focus.
    if (keepScroll && ['INPUT', 'TEXTAREA', 'SELECT'].includes(document.activeElement?.tagName)) return;
    try {
      const y = window.scrollY;
      const nodes = await render();
      if (location.hash !== key) return;
      $app.replaceChildren(...nodes.flat().filter(Boolean));
      if (keepScroll) window.scrollTo(0, y); else window.scrollTo(0, 0);
    } catch (e) { if (state.authed) $app.replaceChildren(header('Erro', '', '#/'), h('div.note.bad', e.message)); }
    drawNav();
  };
  current = { refresh: () => paint(true) };
  await paint(false);
}

window.addEventListener('hashchange', route);
(async () => {
  const s = await api('GET', 'state');
  Object.assign(state, s);
  if (s.authed && !s.unlocked) state.authed = false;
  if (state.authed) connect();
  route();
})();
