# BTC Signal 4.0 — robô, 15 especialistas e leitura de tela

Documento técnico da versão 4.0: o que foi construído, o que foi medido com dados reais, o que
foi testado e o que **não** pôde ser verificado. Data: 2026-12-03.

## 1. Auditoria do que existia (3.0) e o que foi preservado

| Peça do 3.0 | Situação no 4.0 |
|---|---|
| 86 indicadores M1 em 10 grupos | Intactos. São a matéria-prima dos especialistas. |
| Consenso ponderado, concordância, nota de entrada | Intacto. Continua no painel e pode ser exigido como confirmação do conselho (`CouncilConfig.requireEngineSignal`). |
| Exit Intelligence Engine (ATENÇÃO / SAIA) | Intacto. O especialista 14 é esse motor, sem alteração de regra. |
| Painel flutuante, tela dos 86 indicadores, estatísticas | Intactos; o painel ganhou a seção do robô. |

Correção feita no caminho (3.0.1): o painel mostrava **SAIA DA OPERAÇÃO** para sempre quando não
havia posição. Causa: a conta "velas desde a última saída" estourava quando nunca tinha havido
saída. Era só exibição; nenhuma operação nem número de backtest mudou. Há teste de regressão.

## 2. Viabilidade — o que foi avaliado

**MetaTrader.** O MetaTrader 5 de celular não executa Expert Advisors nem expõe API. As opções são:

1. *Expert Advisor + ponte local* — exige MetaTrader 5 de computador (ou VPS) ligado na mesma
   conta. É o único caminho que permite stop na corretora, fechamento garantido e confirmação
   exata de ordem. **Não foi construído nesta versão.**
2. *Tela do celular* (acessibilidade + captura + OCR) — foi o que se construiu. Consegue ler
   ativo, timeframe, bid/ask, lote e tocar em BUY/SELL do painel de um clique. **Não consegue**
   fechar posição nem colocar stop com segurança (são telas e gestos diferentes em cada versão).
   Por isso, pela tela, o máximo permitido é o modo **Copiloto**; o modo Autônomo só existe em
   paper trading.

**Dados.** BTCUSDT: Binance (velas, negócios, livro, open interest, liquidações), como no 3.0.
XAUUSD: não há fonte pública gratuita de ouro à vista com tick; o preço vem da tela da corretora
do próprio usuário, lido com a permissão dele. Sem volume, livro e derivativos, os especialistas
3, 8, 10 e 11 ficam **indisponíveis** para o ouro (nunca simulados).

## 3. Arquitetura

Módulo `engine` (Kotlin puro, testado na JVM, usado igual no app e no backtest):

| Arquivo | Papel |
|---|---|
| `Instrument.kt` | Perfis independentes de BTCUSDT e XAUUSD (contrato, lote, spread máximo, horários, fontes). Somente M1. |
| `Council.kt` | Os 14 especialistas + o Master Strategist (conselho), relatório estruturado, veto do Risk Manager. |
| `Protection.kt` | Capital Protection Engine: limites obrigatórios, emergência, estado seguro, sem martingale. |
| `Execution.kt` | Modos Observador / Copiloto / Autônomo, 10 validações, anti-duplicidade, confirmação, `PaperBroker`. |
| `Performance.kt` | Estatística por especialista, por ativo, hora e volatilidade, treino × validação. |
| `Screen.kt` | Leitor de tela (texto → estado da plataforma) e velas a partir de cotações da corretora. |
| `Robot.kt` | Máquina de estados do robô por ativo. |
| `CouncilBacktest.kt` | Backtest do conselho com dados reais. |

App: `RobotRunner` (liga tudo no serviço do painel), `CaptureService` (MediaProjection),
`Ocr` (ML Kit no aparelho), `RobotAccessibilityService` (restrito ao MetaTrader 4/5),
`ScreenBroker` (toque no painel de um clique), `WarRoomActivity`, `RobotSetupActivity`.

### Os 15 especialistas

Cada um lê uma fatia diferente dos dados e devolve voto, força da evidência (0–100, **não** é
probabilidade), justificativa, dados usados e horário. Um teste garante que dois especialistas
não compartilham a maior parte das entradas.

| # | Especialista | Dados que usa | Família de evidência |
|---|---|---|---|
| 01 | Master Trend Scalper | EMA 3/8, médias curtas, EMA50, sequência de velas | preço |
| 02 | Momentum Specialist | RSI(7), MACD, estocástico, CMO, TSI, divergências | preço |
| 03 | Order Flow Specialist | taker buy/sell, delta, CVD, intensidade de negócios | fluxo |
| 04 | Liquidity Hunter | varreduras, rejeições, pivôs, qualidade do rompimento | estrutura |
| 05 | Price Action Expert | engolfo, pin bar, deslocamento, topos e fundos | preço |
| 06 | Reversal Hunter | exaustão, desvio da média, divergências (só vota contra o movimento com evidência forte) | preço |
| 07 | Volatility Expert | ATR, Parkinson, Garman-Klass, compressão, condição perigosa | preço |
| 08 | Volume Intelligence | volume relativo, OBV, MFI, divergência preço × volume | volume |
| 09 | Breakout Specialist | faixa de 10 velas, reteste, falsa quebra | estrutura |
| 10 | Market Maker Behavior Analyst | desequilíbrio do livro, microprice, OFI, spread, absorção — só evidência observável, nenhuma "intenção" | livro |
| 11 | BTC Specialist | open interest, liquidações, basis, prêmio mark/index (só BTC) | derivativos |
| 12 | Gold Specialist | bid/ask da corretora, horário, spread × volatilidade (só XAUUSD) | preço |
| 13 | Risk Manager | limites de capital, spread, dados atrasados, custo × stop — **veto** | risco |
| 14 | Exit Specialist | o Exit Intelligence Engine: ATENÇÃO / SAIA — nunca inverte | risco |
| 15 | Master Strategist | os 14 relatórios — decisão final, não passa por cima do veto | — |

### Consenso (não é contagem de votos)

Peso por especialidade × força da evidência; exige um número mínimo de especialistas **e** pelo
menos duas famílias independentes de evidência do mesmo lado; indisponíveis saem da conta e são
mostrados como indisponíveis; cada especialista tem prazo (200 ms) e quem não responde vira
indisponível. O histórico só ajusta o peso em ±20%, e só depois de 300 chamadas avaliadas fora
da amostra. Reunião completa medida: ~0,06 ms.

### Execução e proteção

Dez validações antes de qualquer ordem: plataforma, conta, ativo, M1, direção, volume, spread
(e slippage), stop técnico, limite de risco, ordem duplicada. A ordem é marcada como enviada
**antes** do envio; depois o robô lê a posição de volta. Sem confirmação: não repete, entra em
estado seguro e espera o usuário. Limites de risco não têm valor padrão: sem preencher todos,
nada é executado nem em paper. Lote = risco por operação ÷ distância do stop, e nunca maior que
o anterior depois de uma perda.

Trilha recomendada: 30 operações fechadas em paper → 20 em conta demo → conta real. Por decisão do
dono do aplicativo (2026-12-03) ela deixou de ser uma trava: a conta demo e a conta real exigem
só a ativação digitada pelo usuário, e a tela mostra o aviso de quantas operações de teste
faltaram. O aplicativo **não consegue verificar** pela tela se a conta é demo ou real; é o
usuário que declara. Pela tela o modo continua limitado ao Copiloto.

### Privacidade

Acessibilidade restrita por configuração aos pacotes do MetaTrader 4/5; campo de senha derruba
o quadro inteiro; captura só é analisada com o MetaTrader na frente; quadros processados em
memória e reciclados; nada é gravado; OCR local (modelo embutido); zonas de privacidade e o
próprio painel são apagados antes do reconhecimento; selo vermelho permanente e botão de parar.

## 4. Resultado medido — backtest do conselho

Relatório completo: `docs/council-backtest-report.md` (gerado pelo código, dados reais Binance
1m de 2025-01 a 2026-12, custo de US$ 6,40 por operação por 1 BTC).

- **Como scalper o conselho perde.** Com stop curto (1,5 ATR), todas as configurações testadas
  perderam dinheiro em treino e validação (fator de lucro entre 0,74 e 0,94).
- **Nenhum especialista acerta mais de 50% depois do custo** numa janela de 5 velas. O melhor
  (BTC Specialist) acerta 53,5% bruto e 47,5% líquido fora da amostra.
- A configuração escolhida só com treino e validação (limiar 60%, stop 8 ATR, alvo 3R) fez,
  fora da amostra (jul–dez 2026): **280 operações, 1,8 por dia, 29,6% de acerto, fator de lucro
  1,14, +US$ 14.005 por 1 BTC, rebaixamento máximo de US$ 13.537, ~13 horas por operação.**
  Em treino o fator de lucro foi 1,06. É uma vantagem pequena, não é scalping e pode não se repetir.
- Exigir a confirmação dos 86 indicadores deu fator de lucro melhor (1,60), mas com só 33–46
  operações por período: amostra pequena demais para ser escolhida pela regra.
- Livro de ofertas, open interest e liquidações não têm histórico público de 1 minuto: o
  especialista 10 nunca foi testado, e o 11 só com o basis.
- **XAUUSD nunca foi testado**: não há histórico da corretora neste ambiente.

## 5. Testes automatizados (119, todos passando; 1 deles só fala com a Binance real quando pedido)

| Área pedida | Onde | O que verifica |
|---|---|---|
| Reconhecimento visual, ativo, timeframe, botões | `ScreenReaderTest` (16) | leitura do layout do MT5; preço em pedaços; botões seguem o rótulo (layout deslocado); M5 bloqueia; dois ativos = ambíguo; app desconhecido; preço absurdo; tela sensível; zonas de privacidade; feedback e posição |
| 15 agentes e consenso | `CouncilTest` (16) | 15 relatórios distintos; evidências diferentes; indisponível ≠ voto; veto; saída sem inversão; mínimo de famílias; prazo; paralelo = sequencial; pesos; sem olhar o futuro |
| Stops, limites, emergência | `ProtectionTest` (6) | cada limite; lote pelo risco; sem martingale; emergência e estado seguro |
| Execução simulada, duplicidade, falhas | `ExecutionTest` (14) | três modos; aprovação que expira; trilha paper→demo→real; 10 validações; ordem nunca enviada duas vezes; sem confirmação = sem repetição; recusa; falha de comunicação |
| Robô ponta a ponta, conexão, posição | `RobotTest` (12) | aquecimento; observador não opera; copiloto espera; paper autônomo com risco dentro do limite; stop entre velas; sequência de perdas pausa; perda de conexão; emergência; ouro só com cotações |
| Regressão do 3.0 | 54 testes anteriores + 1 novo | inalterados |

Os dados dos testes unitários são séries sintéticas determinísticas; os resultados de mercado
vêm só do backtest com dados reais.

## 6. O que NÃO foi verificado

- **O aplicativo 4.0 nunca rodou em um celular neste desenvolvimento.** Foi compilado pelo CI e
  o código Android foi verificado por tipos; captura de tela, OCR, acessibilidade e o toque no
  MetaTrader não foram exercitados em aparelho.
- O leitor de tela foi testado contra o layout do MetaTrader 5 reconstruído a partir de uma
  captura de tela real, não contra a árvore de acessibilidade real do aplicativo. Não se sabe se
  o MetaTrader expõe os preços do painel de um clique à acessibilidade (por isso existe o OCR).
- Não se sabe como o MetaTrader mostra o resultado de uma ordem de um clique na tela do gráfico.
  Se o robô não reconhecer a confirmação, ele entra em estado seguro e não repete o toque — o
  que é seguro, mas pode acontecer em toda ordem até ser calibrado em conta demo.
- Stop e alvo do robô são acompanhados pelo aplicativo, não ficam na corretora. Se o aplicativo
  for encerrado pelo Android, eles deixam de existir. Em conta demo/real, coloque o stop também
  no MetaTrader.
- O reconhecimento de texto erra. Toda dúvida para o robô; isso não torna a leitura perfeita.
