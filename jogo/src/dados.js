/* =====================================================================
 * dados.js — dados do jogo (tipos, golpes, regiões, iniciais, treinadores, lore)
 * Tudo que é número de balanceamento fica aqui (dados, não código).
 * ATENÇÃO: atributos das 60 criaturas são PROVISÓRIOS (derivados do tamanho
 * e dos tipos) até chegarem as fichas oficiais do bestiário do Felipe.
 * ===================================================================== */

/** Cores de cada tipo (selo, projétil e partículas). */
var TIPOS = {
  'Normal':   {cor:'#c8c0a8', esc:'#787058'},
  'Água':     {cor:'#4aa8f0', esc:'#1c5ca8'},
  'Fogo':     {cor:'#ff7a28', esc:'#b02c10'},
  'Vento':    {cor:'#a8e0e8', esc:'#4c8ca0'},
  'Terra':    {cor:'#c89048', esc:'#704818'},
  'Planta':   {cor:'#6cc848', esc:'#2c7024'},
  'Sombra':   {cor:'#7c5cb0', esc:'#2c1c4c'},
  'Luz':      {cor:'#fff07a', esc:'#c09820'},
  'Luta':     {cor:'#e05038', esc:'#802018'},
  'Psíquico': {cor:'#f070b8', esc:'#a02868'},
  'Veneno':   {cor:'#b860d8', esc:'#602880'},
  'Dragão':   {cor:'#5878f0', esc:'#24308c'},
  'Aço':      {cor:'#b8c8d8', esc:'#586878'},
  'Pedra':    {cor:'#b0a070', esc:'#5c5030'},
  'Inseto':   {cor:'#b0d030', esc:'#5c7010'},
  'Elétrico': {cor:'#ffe030', esc:'#b08800'},
  'Gelo':     {cor:'#a8f0ff', esc:'#3c98c0'}
};

/** Tabela de eficácia: atacante -> {forte:[...], fraco:[...]} (x2 / x0,5).
 *  Estrutura inspirada na tabela de tipos do pokemon-showdown (MIT),
 *  reescrita com os tipos das criaturas brasileiras. */
var EFICACIA = {
  'Água':     {forte:['Fogo','Terra','Pedra'], fraco:['Água','Planta','Dragão']},
  'Fogo':     {forte:['Planta','Inseto','Aço','Gelo'], fraco:['Fogo','Água','Pedra','Dragão']},
  'Planta':   {forte:['Água','Terra','Pedra'], fraco:['Fogo','Planta','Vento','Veneno','Inseto','Dragão','Aço']},
  'Vento':    {forte:['Planta','Luta','Inseto'], fraco:['Elétrico','Pedra','Aço']},
  'Terra':    {forte:['Fogo','Elétrico','Veneno','Pedra','Aço'], fraco:['Planta','Inseto','Vento']},
  'Elétrico': {forte:['Água','Vento'], fraco:['Elétrico','Planta','Dragão','Terra']},
  'Luz':      {forte:['Sombra','Dragão'], fraco:['Luz','Aço','Fogo']},
  'Sombra':   {forte:['Psíquico','Luz'], fraco:['Luta','Sombra']},
  'Luta':     {forte:['Pedra','Aço','Gelo','Sombra','Normal'], fraco:['Vento','Psíquico','Veneno','Inseto']},
  'Psíquico': {forte:['Luta','Veneno'], fraco:['Psíquico','Aço','Sombra']},
  'Veneno':   {forte:['Planta','Luz'], fraco:['Veneno','Terra','Pedra','Aço']},
  'Dragão':   {forte:['Dragão'], fraco:['Aço','Luz']},
  'Aço':      {forte:['Pedra','Gelo'], fraco:['Fogo','Água','Elétrico','Aço']},
  'Pedra':    {forte:['Fogo','Gelo','Vento','Inseto'], fraco:['Luta','Terra','Aço']},
  'Inseto':   {forte:['Planta','Psíquico','Sombra'], fraco:['Fogo','Luta','Vento','Veneno','Aço']},
  'Gelo':     {forte:['Planta','Terra','Vento','Dragão'], fraco:['Fogo','Água','Gelo','Aço']},
  'Normal':   {forte:[], fraco:['Pedra','Aço']}
};

/** Multiplicador de um golpe do tipo `atk` contra uma criatura de tipos `defs`. */
function eficacia(atk, defs) {
  var e = EFICACIA[atk] || EFICACIA.Normal, m = 1;
  defs.forEach(function (d) {
    if (e.forte.indexOf(d) >= 0) m *= 2;
    if (e.fraco.indexOf(d) >= 0) m *= 0.5;
  });
  return m;
}

/** Golpes por tipo: [golpe básico (A), golpe especial (botão ESPECIAL)].
 *  alcance: 'perto' = avanço corpo a corpo; 'longe' = projétil. PROVISÓRIO. */
var GOLPES = {
  'Normal':   [{nome:'Investida', poder:30, alc:'perto'}, {nome:'Pancada Forte', poder:60, alc:'perto'}],
  'Água':     [{nome:'Jato d’Água', poder:32, alc:'longe'}, {nome:'Onda Forte', poder:62, alc:'longe'}],
  'Fogo':     [{nome:'Brasa', poder:32, alc:'longe'}, {nome:'Labareda', poder:64, alc:'longe'}],
  'Vento':    [{nome:'Rajada', poder:30, alc:'longe'}, {nome:'Furacão', poder:60, alc:'longe'}],
  'Terra':    [{nome:'Torrão', poder:32, alc:'longe'}, {nome:'Tremor', poder:62, alc:'perto'}],
  'Planta':   [{nome:'Folha Navalha', poder:30, alc:'longe'}, {nome:'Chicote de Cipó', poder:62, alc:'perto'}],
  'Sombra':   [{nome:'Garra Sombria', poder:34, alc:'perto'}, {nome:'Breu', poder:62, alc:'longe'}],
  'Luz':      [{nome:'Raio de Luz', poder:30, alc:'longe'}, {nome:'Clarão Solar', poder:62, alc:'longe'}],
  'Luta':     [{nome:'Golpe Rápido', poder:34, alc:'perto'}, {nome:'Soco Bravo', poder:64, alc:'perto'}],
  'Psíquico': [{nome:'Pulso Mental', poder:30, alc:'longe'}, {nome:'Onda Psíquica', poder:62, alc:'longe'}],
  'Veneno':   [{nome:'Ferrão Tóxico', poder:32, alc:'perto'}, {nome:'Nuvem Venenosa', poder:60, alc:'longe'}],
  'Dragão':   [{nome:'Mordida Dracônica', poder:36, alc:'perto'}, {nome:'Fúria Dracônica', poder:66, alc:'longe'}],
  'Aço':      [{nome:'Garra de Aço', poder:34, alc:'perto'}, {nome:'Couraça Giratória', poder:62, alc:'perto'}],
  'Pedra':    [{nome:'Pedrada', poder:32, alc:'longe'}, {nome:'Avalanche', poder:64, alc:'longe'}],
  'Inseto':   [{nome:'Picada', poder:30, alc:'perto'}, {nome:'Enxame', poder:60, alc:'longe'}],
  'Elétrico': [{nome:'Faísca', poder:32, alc:'longe'}, {nome:'Trovão', poder:64, alc:'longe'}],
  'Gelo':     [{nome:'Cristal de Gelo', poder:32, alc:'longe'}, {nome:'Nevasca', poder:62, alc:'longe'}]
};

/** Atributos-base provisórios por tamanho (até chegarem as fichas 1–100). */
var BASE_TAMANHO = {
  P: {pv:40, atq:13, def:10, vel:62},
  M: {pv:50, atq:15, def:13, vel:52},
  G: {pv:62, atq:17, def:16, vel:42}
};

/** Regras de batalha em tempo real (ms e px nativos). */
var REGRAS = {
  esquivaInvencivel: 450,   // ms de invencibilidade (README)
  esquivaRecarga: 1800,     // ms de recarga (README)
  esquivaDist: 34,          // px nativos do pulo de esquiva
  golpeRecarga: 650,
  especialRecarga: 4200,
  avisoInimigo: 620,        // ms do "!" vermelho antes do ataque inimigo
  raioArena: 92,            // px nativos
  chanceEncontro: 0.13,     // por tile novo de grama alta
  redesIniciais: 5, pocoesIniciais: 3, dinheiroInicial: 150,
  precoRede: 40, precoPocao: 60,
  curaPocao: 30
};

/** Regiões (bioma do mapa -> dados). Números das criaturas = bestiário. */
var REGIOES = {
  vila:     {nome:'Vila Verdejante', sub:'Lar do Prof. Ipê', niv:[2,4], cor:'#78c850'},
  cerrado:  {nome:'Cerrado', sub:'Savana dourada • Centro', niv:[3,6], cor:'#d8c060'},
  pampa:    {nome:'Pampa e Litoral', sub:'Campos e mar • Sul', niv:[4,7], cor:'#88d0e0'},
  pantanal: {nome:'Pantanal', sub:'Planície alagada • Oeste', niv:[6,9], cor:'#58b890'},
  mata:     {nome:'Mata Atlântica', sub:'Floresta costeira • Leste', niv:[7,10], cor:'#3c9850'},
  caatinga: {nome:'Caatinga e Sertão', sub:'Sertão seco • Nordeste', niv:[9,12], cor:'#d89850'},
  amazonia: {nome:'Amazônia', sub:'Floresta densa • Norte', niv:[10,14], cor:'#2c7838'}
};

/** As três iniciais (desenhadas quadro a quadro em sprites.js). */
var INICIAIS = [
  {id:'capimare', nome:'Capimaré', animal:'capivara', tipos:['Água'], tam:'M', evo:'Marévara', evoNiv:16,
   desc:'Calma e corajosa. Nada nos rios do Pantanal com a cabeça de fora, sempre atenta.'},
  {id:'pintabras', nome:'Pintabrás', animal:'onça-pintada', tipos:['Fogo'], tam:'M', evo:'Brasaguara', evoNiv:16,
   desc:'Pintada e veloz. A ponta da cauda acende quando ela fica animada.'},
  {id:'ventuco', nome:'Ventuco', animal:'tucano', tipos:['Vento'], tam:'M', evo:'Furacano', evoNiv:16,
   desc:'Bico colorido que corta o vento. Adora frutas e voos rasantes.'}
];

/** Treinadores. guardiao:true = Guardião do bioma (dá a Semente de Ipê). */
var TREINADORES_PADRAO = [
  {id:'t_cerrado1', regiao:'cerrado', nome:'Ravi, o Andarilho', visual:'menino2', equipe:[21,27], niv:5,
   fala:'O Cerrado parece seco, mas é a caixa-d’água do Brasil! Mostra o que sabe!'},
  {id:'g_cerrado', regiao:'cerrado', nome:'Guardiã Jussara', visual:'guardia', guardiao:true, semente:'Semente do Cerrado', equipe:[23,30,22], niv:7,
   fala:'Sou Jussara, guardiã do Cerrado. Quem quer a Semente precisa respeitar o fogo e a seca.'},
  {id:'t_pampa1', regiao:'pampa', nome:'Bia do Litoral', visual:'menina', equipe:[54,58], niv:6,
   fala:'O mar traz criaturas lindas. Vem ver as minhas!'},
  {id:'g_pampa', regiao:'pampa', nome:'Guardião Tchê Lauro', visual:'guardiao', guardiao:true, semente:'Semente do Pampa', equipe:[51,53,60], niv:8,
   fala:'Bah! O vento do Pampa não perdoa. Te prepara, guri!'},
  {id:'t_pantanal1', regiao:'pantanal', nome:'Zé do Barco', visual:'menino2', equipe:[32,38], niv:8,
   fala:'Nas águas do Pantanal só vence quem tem paciência.'},
  {id:'g_pantanal', regiao:'pantanal', nome:'Guardiã Dona Aurora', visual:'guardia', guardiao:true, semente:'Semente do Pantanal', equipe:[33,36,34], niv:10,
   fala:'A cheia e a seca ensinam tudo. Vamos ver se você aprendeu.'},
  {id:'b_mata', regiao:'mata', nome:'Capanga Cinzento', visual:'cinzento', equipe:[42,46], niv:9,
   fala:'O Bando Cinzento vai levar essas criaturas pra vender. Sai da frente!'},
  {id:'g_mata', regiao:'mata', nome:'Guardião Iberê', visual:'guardiao', guardiao:true, semente:'Semente da Mata', equipe:[41,43,49], niv:11,
   fala:'Sobrou pouco da Mata Atlântica. Cada folha aqui é sagrada.'},
  {id:'t_caatinga1', regiao:'caatinga', nome:'Lia do Sertão', visual:'menina', equipe:[12,16], niv:10,
   fala:'No sertão a gente aprende a ser forte. Bora!'},
  {id:'g_caatinga', regiao:'caatinga', nome:'Guardião Seu Bento', visual:'guardiao', guardiao:true, semente:'Semente da Caatinga', equipe:[14,18,15], niv:13,
   fala:'Quando chove na Caatinga, tudo floresce em um dia. Quero ver sua força!'},
  {id:'b_amazonia', regiao:'amazonia', nome:'Chefe Cinzento Graúna', visual:'cinzento', equipe:[9,5,13], niv:13,
   fala:'Esta floresta vai virar cinza e as criaturas, lucro. Ninguém me para!'},
  {id:'g_amazonia', regiao:'amazonia', nome:'Guardiã Iara', visual:'guardia', guardiao:true, semente:'Semente da Amazônia', equipe:[3,10,1], niv:15,
   fala:'O rio lembra de todos que passam por ele. Mostre quem você é.'}
];

/** Textos de lore usados na introdução, placas e NPCs. */
var LORE = {
  intro: [
    'Há muito tempo, no coração do Brasil, crescia o Ipê Ancestral, uma árvore tão grande que suas raízes tocavam todos os biomas.',
    'Dele nasceram as Criaturas: bichos com a força da água, do fogo, do vento e da terra, cada uma ligada à sua região.',
    'Mas o Bando Cinzento incendiou o Ipê Ancestral para caçar criaturas raras. As seis sementes que restaram foram guardadas pelos Guardiões dos biomas.',
    'O Prof. Ipê, da Vila Verdejante, precisa de alguém corajoso para reunir as seis Sementes, registrar as criaturas na Brasilex e replantar a grande árvore.',
    'Essa pessoa é você.'
  ],
  prof: [
    'Olá! Eu sou o Prof. Ipê. Estudo as criaturas brasileiras aqui na Vila Verdejante.',
    'Cada criatura vive no seu bioma: Amazônia, Caatinga, Cerrado, Pantanal, Mata Atlântica, Pampa e Litoral. Elas aparecem na grama alta, e as aquáticas, no aguapé.',
    'Seu parceiro vai andar ao seu lado e lutar em tempo real, no próprio mapa. Use A para golpear, ESPECIAL para o golpe forte e B para esquivar!',
    'Escolha seu parceiro inicial:'
  ],
  placas: {
    vila: 'VILA VERDEJANTE — onde as sementes voltam à terra.',
    lab: 'LABORATÓRIO DO PROF. IPÊ',
    cura: 'POSTO DE CURA — suas criaturas descansam de graça.',
    loja: 'MERCADINHO DA DONA FLOR — redes e poções.',
    cerrado: 'Ao norte: CERRADO. Cuidado com as queimadas!',
    pampa: 'A oeste: PAMPA E LITORAL.',
    pantanal: 'PANTANAL — terra das águas.',
    mata: 'MATA ATLÂNTICA — restam só 12% dela. Proteja!',
    caatinga: 'CAATINGA — só existe no Brasil.',
    amazonia: 'AMAZÔNIA — a maior floresta tropical do mundo.'
  },
  moradores: [
    'Dizem que o Bando Cinzento usa roupas cinza da cor da fumaça das queimadas.',
    'Minha avó contava que o Ipê Ancestral floria amarelo, roxo e branco ao mesmo tempo.',
    'Criatura cansada? Entra no Posto de Cura, é de graça!',
    'Na grama alta do Cerrado aparecem criaturas fáceis para começar.',
    'Se uma criatura brilhar vermelho com um "!", é o ataque vindo. Aperta B para esquivar!'
  ]
};
