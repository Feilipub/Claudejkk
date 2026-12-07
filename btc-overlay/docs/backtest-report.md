# BTC Signal 3.0 — Relatório de backtest comparativo (36 × 86 indicadores)

## Resumo (leia primeiro)

- **86 indicadores, somente M1**: 36 originais + 50 novos em 10 grupos. 77 têm histórico real de 1 minuto e foram testados; 9 (livro de ofertas, open interest, liquidações, prêmio mark/index) só existem ao vivo e **não foram validados em backtest**.
- **Teste fora da amostra (jul–dez/2026), configuração validada dos 86**: 98 operações, 45,9% de acerto, profit factor 1,34, +US$ 16.595 por 1 BTC (com lote 0,07: cerca de +US$ 1.160), drawdown máximo US$ 15.706.
- **Essa configuração não é scalping**: 0,6 operação por dia, cada uma aberta por cerca de 38 horas. Ela foi escolhida porque foi a de maior profit factor na validação.
- **Não é robusto**: no treino (2025) a mesma configuração perdeu US$ 21.579; no walk-forward, 2 de 6 trimestres foram negativos; 98 operações é amostra pequena.
- **Em frequência de scalping os 86 continuam perdendo**: 25 operações/dia, 34,6% de acerto, −US$ 36.657 no teste.
- **36 × 86**: no teste os 86 tiveram profit factor maior (1,34 × 1,12) com menos operações; os 36 com a configuração dos 86 tiveram 1,40. A diferença está dentro do ruído: **não há prova de que 86 indicadores preveem melhor que 36**.
- Sozinho, nenhum indicador passa de ~52% de acerto na vela seguinte.
- Os alertas ATENÇÃO e SAIA dispararam 14.811 e 5.380 vezes no teste (posições longas ficam muito tempo em risco intermediário): são avisos frequentes, não sinais raros.
- Correção encontrada na auditoria: o StochRSI nunca votava nas versões 1.0/2.0 (um valor inválido do aquecimento contaminava a média); corrigido. Os outros 35 indicadores antigos votam exatamente como antes (verificado por comparação de votos).

Gerado por `engine/src/main/kotlin/btc/engine/Backtest.kt` com velas reais de 1 minuto do BTCUSDT (Binance spot), incluindo número de negócios e volume taker de cada minuto, e o fechamento do perpétuo BTCUSDT (Binance USDT-M) para o basis.
Somente M1. Custo por operação (ida e volta): US$ 6.40 por 1 BTC. Decisão no fechamento da vela, execução no fechamento dessa vela.
Sem dados futuros: todo indicador no índice i usa apenas velas 0..i; topos e fundos só são usados depois de confirmados.
Os dois lados da comparação passam pelo mesmo motor 3.0, mesmos dados, mesmo custo e mesma regra de escolha de parâmetros; a única diferença é o conjunto de indicadores.

| Período | De | Até | Velas | Uso |
|---|---|---|---|---|
| Treino | 2025-01-01 | 2025-12-31 | 525600 | calibrar regime, agrupar indicadores correlacionados, auditar indicadores |
| Validação | 2026-01-01 | 2026-06-30 | 260640 | escolher consenso, nota mínima, saída; decidir desativações; calibrar confiança |
| Teste | 2026-07-01 | 2026-12-02 | 223200 | medido uma única vez com o que foi escolhido antes |

## 1. Disponibilidade dos dados no backtest

Dos 86 indicadores, 77 têm histórico real de 1 minuto e entram no backtest. Os 9 abaixo dependem de livro de ofertas, open interest, liquidações ou prêmio mark/index, que não têm histórico público de 1 minuto: **ficam indisponíveis no backtest** (não são simulados) e só funcionam ao vivo no aplicativo, sem validação histórica.

- Desequilíbrio L1 (Livro de ofertas)
- Desequilíbrio 5 níveis (Livro de ofertas)
- Microprice (Livro de ofertas)
- OFI (Livro de ofertas)
- Spread Z-Score(10) (Livro de ofertas)
- OI ROC(1m) (Derivativos)
- Divergência OI/Preço(5) (Derivativos)
- Fluxo de Liquidações (Derivativos)
- Prêmio Mark/Index Z(10) (Derivativos)

## 2. Auditoria dos indicadores

Acerto de cada indicador sozinho quando vota (50% = acaso) e com que frequência ele vota. Um indicador é marcado como **prejudicial** quando acerta menos de 49% da vela seguinte no treino **e** na validação, votando em pelo menos 1% das velas.

| # | Indicador | Grupo | Fonte | Novo | Vota em | Acerto 1 vela (treino) | Acerto 1 vela (validação) | Acerto 5 velas (treino) | Situação |
|---|---|---|---|---|---|---|---|---|---|
| 1 | SMMA(3) | Tendência | Preço | não | 96% | 50.2% | 48.7% | 49.6% | ok |
| 2 | EMA 3/8 | Tendência | Preço | não | 96% | 49.9% | 48.7% | 49.3% | ok |
| 3 | SMA(5) incl. | Tendência | Preço | não | 96% | 50.0% | 48.6% | 49.5% | ok |
| 4 | WMA 5/10 | Tendência | Preço | não | 96% | 49.7% | 48.8% | 49.3% | ok |
| 5 | HMA(9) | Tendência | Preço | não | 96% | 49.8% | 48.8% | 49.5% | ok |
| 6 | DEMA(5) | Tendência | Preço | não | 96% | 50.3% | 49.0% | 49.7% | ok |
| 7 | TEMA(5) | Tendência | Preço | não | 96% | 50.5% | 49.2% | 49.9% | ok |
| 8 | KAMA(5) | Tendência | Preço | não | 96% | 50.1% | 48.6% | 49.5% | ok |
| 9 | MACD | Momentum | Preço | não | 96% | 50.0% | 49.1% | 49.9% | ok |
| 10 | RSI(7) | Momentum | Preço | não | 96% | 50.0% | 48.7% | 49.4% | ok |
| 11 | Estocastico | Momentum | Preço | não | 96% | 50.6% | 49.7% | 50.4% | ok |
| 12 | StochRSI | Momentum | Preço | não | 92% | 50.1% | 49.4% | 50.2% | ok |
| 13 | CCI(7) | Momentum | Preço | não | 96% | 49.9% | 48.5% | 49.4% | ok |
| 14 | Williams %R | Momentum | Preço | não | 96% | 50.0% | 48.5% | 49.6% | ok |
| 15 | Momentum(4) | Momentum | Preço | não | 96% | 49.9% | 48.6% | 49.6% | ok |
| 16 | ROC(3) | Momentum | Preço | não | 96% | 49.9% | 48.8% | 49.6% | ok |
| 17 | Awesome Osc. | Momentum | Preço | não | 96% | 49.8% | 49.2% | 49.9% | ok |
| 18 | Parabolic SAR | Tendência | Preço | não | 96% | 49.6% | 49.0% | 49.1% | ok |
| 19 | Supertrend | Tendência | Preço | não | 96% | 49.8% | 48.9% | 49.3% | ok |
| 20 | Bollinger(10) | Estrutura de preço | Preço | não | 96% | 50.0% | 48.7% | 49.6% | ok |
| 21 | Keltner(10) | Estrutura de preço | Preço | não | 96% | 50.1% | 48.6% | 49.6% | ok |
| 22 | Donchian(10) | Estrutura de preço | Preço | não | 96% | 49.9% | 48.6% | 49.5% | ok |
| 23 | Ichimoku T/K | Tendência | Preço | não | 91% | 49.6% | 49.3% | 49.0% | ok |
| 24 | DMI +DI/-DI | Tendência | Preço | não | 96% | 49.5% | 48.7% | 49.2% | ok |
| 25 | Aroon(7) | Tendência | Preço | não | 95% | 49.5% | 48.9% | 49.1% | ok |
| 26 | TRIX(5) | Momentum | Preço | não | 96% | 49.7% | 49.1% | 49.1% | ok |
| 27 | Ultimate Osc. | Momentum | Preço | não | 96% | 50.2% | 48.8% | 49.8% | ok |
| 28 | MFI(7) | Momentum | Volume | não | 96% | 49.5% | 48.8% | 49.1% | ok |
| 29 | OBV | Volume | Volume | não | 96% | 50.0% | 48.8% | 49.5% | ok |
| 30 | VWAP(30) | Volume | Volume | não | 96% | 49.8% | 48.9% | 49.2% | ok |
| 31 | Heikin-Ashi | Candles | Preço | não | 96% | 49.8% | 48.6% | 49.4% | ok |
| 32 | Chaikin MF | Volume | Volume | não | 96% | 49.8% | 48.9% | 49.2% | ok |
| 33 | Vortex(7) | Tendência | Preço | não | 96% | 49.5% | 48.9% | 49.2% | ok |
| 34 | Regressao Linear | Tendência | Preço | não | 96% | 49.6% | 49.0% | 49.2% | ok |
| 35 | Elder Ray | Candles | Preço | não | 96% | 49.5% | 48.6% | 49.2% | ok |
| 36 | Vela atual | Candles | Preço | não | 94% | 50.6% | 49.6% | 50.0% | ok |
| 37 | CMO(5) | Momentum | Preço | sim | 74% | 49.8% | 48.4% | 49.3% | ok |
| 38 | Fisher(5) | Momentum | Preço | sim | 96% | 49.7% | 48.7% | 49.5% | ok |
| 39 | SMI(5,3,3) | Momentum | Preço | sim | 96% | 50.1% | 49.0% | 50.0% | ok |
| 40 | TSI(5,8) | Momentum | Preço | sim | 77% | 49.7% | 48.6% | 49.0% | ok |
| 41 | PPO(3,8,3) | Momentum | Preço | sim | 96% | 50.2% | 49.2% | 50.2% | ok |
| 42 | VHF(10) | Tendência | Preço | sim | 78% | 49.8% | 48.7% | 49.1% | ok |
| 43 | Choppiness(10) | Tendência | Preço | sim | 75% | 50.0% | 48.5% | 49.3% | ok |
| 44 | Qstick(5) | Tendência | Preço | sim | 96% | 50.0% | 48.6% | 49.5% | ok |
| 45 | Inclinação MM 3/5 | Tendência | Preço | sim | 80% | 50.4% | 48.6% | 49.7% | ok |
| 46 | Eficiência Fractal(5) | Tendência | Preço | sim | 43% | 49.6% | 48.1% | 49.0% | ok |
| 47 | ATR(5) | Volatilidade | Preço | sim | 43% | 49.6% | 48.3% | 49.4% | ok |
| 48 | NATR(5) | Volatilidade | Preço | sim | 33% | 49.8% | 48.1% | 49.5% | ok |
| 49 | Vol. Histórica(10) | Volatilidade | Preço | sim | 19% | 50.0% | 47.8% | 49.1% | ok |
| 50 | Parkinson(10) | Volatilidade | Preço | sim | 79% | 50.0% | 48.8% | 49.8% | ok |
| 51 | Garman-Klass(10) | Volatilidade | Preço | sim | 6% | 49.0% | 46.7% | 48.6% | **prejudicial** |
| 52 | Volume Relativo(5) | Volume | Volume | sim | 21% | 49.9% | 47.7% | 49.2% | ok |
| 53 | Volume ROC(3) | Volume | Volume | sim | 31% | 49.5% | 48.1% | 49.3% | ok |
| 54 | Volume Z-Score(10) | Volume | Volume | sim | 11% | 48.9% | 46.3% | 48.5% | **prejudicial** |
| 55 | Delta de Volume | Volume | Fluxo | sim | 83% | 50.8% | 49.5% | 50.0% | ok |
| 56 | Inclinação CVD(5) | Volume | Fluxo | sim | 85% | 49.6% | 48.9% | 49.2% | ok |
| 57 | Desequilíbrio L1 | Livro de ofertas | Livro | sim | — | — | — | — | indisponível no backtest |
| 58 | Desequilíbrio 5 níveis | Livro de ofertas | Livro | sim | — | — | — | — | indisponível no backtest |
| 59 | Microprice | Livro de ofertas | Livro | sim | — | — | — | — | indisponível no backtest |
| 60 | OFI | Livro de ofertas | Livro | sim | — | — | — | — | indisponível no backtest |
| 61 | Spread Z-Score(10) | Livro de ofertas | Livro | sim | — | — | — | — | indisponível no backtest |
| 62 | Intensidade de Negócios | Fluxo de negócios | Fluxo | sim | 16% | 50.2% | 48.5% | 49.3% | ok |
| 63 | Desvio Tam. Médio | Fluxo de negócios | Fluxo | sim | 11% | 49.4% | 47.2% | 48.8% | ok |
| 64 | Taker Buy Ratio | Fluxo de negócios | Fluxo | sim | 74% | 50.5% | 49.2% | 49.8% | ok |
| 65 | Pressão Taker Venda | Fluxo de negócios | Fluxo | sim | 75% | 49.8% | 48.8% | 49.4% | ok |
| 66 | Lambda de Kyle(10) | Fluxo de negócios | Fluxo | sim | 83% | 50.7% | 49.5% | 50.0% | ok |
| 67 | Corpo/Range | Candles | Preço | sim | 59% | 51.0% | 49.5% | 50.3% | ok |
| 68 | Desequilíbrio de Pavios | Candles | Preço | sim | 39% | 50.9% | 50.2% | 50.9% | ok |
| 69 | CLV(3) | Candles | Preço | sim | 60% | 50.3% | 48.9% | 49.9% | ok |
| 70 | Expansão de Range(5) | Candles | Preço | sim | 21% | 50.7% | 48.2% | 50.2% | ok |
| 71 | Pressão Consecutiva | Candles | Preço | sim | 41% | 50.2% | 48.7% | 49.8% | ok |
| 72 | Swing Failure | Estrutura de preço | Preço | sim | 18% | 51.4% | 51.9% | 51.3% | ok |
| 73 | Proximidade de Pivô | Estrutura de preço | Preço | sim | 10% | 48.9% | 50.8% | 49.8% | ok |
| 74 | Qualidade de Rompimento | Estrutura de preço | Volume | sim | 10% | 49.2% | 46.7% | 48.4% | ok |
| 75 | Candle de Deslocamento | Estrutura de preço | Preço | sim | 20% | 50.6% | 48.3% | 50.1% | ok |
| 76 | Rompimento Falho | Estrutura de preço | Preço | sim | 29% | 50.5% | 49.9% | 51.0% | ok |
| 77 | Z-Score vs EMA3 | Reversão à média | Preço | sim | 6% | 50.0% | 53.2% | 50.0% | ok |
| 78 | Desvio da Mediana(5) | Reversão à média | Preço | sim | 30% | 49.9% | 52.2% | 50.4% | ok |
| 79 | VWAP Z-Score | Reversão à média | Volume | sim | 8% | 50.6% | 52.4% | 50.2% | ok |
| 80 | Autocorrelação(5) | Reversão à média | Preço | sim | 49% | 49.5% | 49.9% | 49.9% | ok |
| 81 | Razão de Variância(10) | Reversão à média | Preço | sim | 53% | 49.9% | 50.3% | 50.3% | ok |
| 82 | OI ROC(1m) | Derivativos | Derivativos | sim | — | — | — | — | indisponível no backtest |
| 83 | Divergência OI/Preço(5) | Derivativos | Derivativos | sim | — | — | — | — | indisponível no backtest |
| 84 | Basis Perp-Spot Z(10) | Derivativos | Derivativos | sim | 37% | 55.6% | 55.0% | 52.6% | ok |
| 85 | Fluxo de Liquidações | Derivativos | Derivativos | sim | — | — | — | — | indisponível no backtest |
| 86 | Prêmio Mark/Index Z(10) | Derivativos | Derivativos | sim | — | — | — | — | indisponível no backtest |

Nomes únicos: 86 de 86. Novos: 50. Originais: 36.

### Indicadores correlacionados (duplicidade de voto)

Indicadores do mesmo grupo com correlação de voto ≥ 0,80 no treino formam um conjunto que conta como **um voto só** (a média deles):

- SMMA(3) · DEMA(5) · TEMA(5) · Inclinação MM 3/5
- EMA 3/8 · WMA 5/10
- SMA(5) incl. · Choppiness(10) · Qstick(5)
- RSI(7) · TRIX(5) · TSI(5,8)
- CCI(7) · Williams %R · CMO(5)
- Bollinger(10) · Keltner(10) · Donchian(10)
- Aroon(7) · Vortex(7) · Regressao Linear

## 3. Calibração do regime (treino)

ADX lateral < 20.2 (percentil 35) · ADX tendência forte ≥ 31.2 (percentil 75) · inclinação forte da EMA50 ≥ 1.31 ATR/10 velas (percentil 75).

## 4. Validação: escolha dos parâmetros

Regra de escolha (igual para os dois lados): maior profit factor na validação entre as configurações com pelo menos 100 operações. Grade: consenso ponderado 30/35/40/45/50/55/60/65/70/75%, concordância 65/80%, nota mínima A+/A/B/C, saída ligada/desligada (160 combinações por lado).

### 36 indicadores — 12 melhores na validação

| Config | Operações | /dia | Acerto | Expectativa (US$) | Profit factor | Drawdown máx (US$) | Líquido (US$) | Sinais falsos | Entradas tardias | Saídas | Saídas antecipadas | Duração média (min) |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| consenso ponderado 65% · concordância 65% · nota ≥ A+ · saída desligada | 460 | 2.5 | 40.9% | -1.76 | 1.00 | 15831 | -810 | 0 | 0 | 0 | 0 | 565.3 |
| consenso ponderado 75% · concordância 80% · nota ≥ A+ · saída desligada | 394 | 2.2 | 41.6% | -7.07 | 0.98 | 17585 | -2784 | 0 | 0 | 0 | 0 | 659.9 |
| consenso ponderado 30% · concordância 80% · nota ≥ A+ · saída desligada | 396 | 2.2 | 41.2% | -8.62 | 0.98 | 17549 | -3413 | 0 | 0 | 0 | 0 | 656.6 |
| consenso ponderado 35% · concordância 80% · nota ≥ A+ · saída desligada | 396 | 2.2 | 41.2% | -8.62 | 0.98 | 17549 | -3413 | 0 | 0 | 0 | 0 | 656.6 |
| consenso ponderado 40% · concordância 80% · nota ≥ A+ · saída desligada | 396 | 2.2 | 41.2% | -8.62 | 0.98 | 17549 | -3413 | 0 | 0 | 0 | 0 | 656.6 |
| consenso ponderado 45% · concordância 80% · nota ≥ A+ · saída desligada | 396 | 2.2 | 41.2% | -8.62 | 0.98 | 17549 | -3413 | 0 | 0 | 0 | 0 | 656.6 |
| consenso ponderado 50% · concordância 80% · nota ≥ A+ · saída desligada | 396 | 2.2 | 41.2% | -8.62 | 0.98 | 17549 | -3413 | 0 | 0 | 0 | 0 | 656.6 |
| consenso ponderado 55% · concordância 80% · nota ≥ A+ · saída desligada | 396 | 2.2 | 41.2% | -8.62 | 0.98 | 17549 | -3413 | 0 | 0 | 0 | 0 | 656.6 |
| consenso ponderado 60% · concordância 80% · nota ≥ A+ · saída desligada | 396 | 2.2 | 41.2% | -8.62 | 0.98 | 17549 | -3413 | 0 | 0 | 0 | 0 | 656.6 |
| consenso ponderado 65% · concordância 80% · nota ≥ A+ · saída desligada | 396 | 2.2 | 41.2% | -8.62 | 0.98 | 17549 | -3413 | 0 | 0 | 0 | 0 | 656.6 |
| consenso ponderado 70% · concordância 80% · nota ≥ A+ · saída desligada | 396 | 2.2 | 41.2% | -8.62 | 0.98 | 17549 | -3413 | 0 | 0 | 0 | 0 | 656.6 |
| consenso ponderado 70% · concordância 65% · nota ≥ A+ · saída desligada | 454 | 2.5 | 41.2% | -9.62 | 0.98 | 15626 | -4367 | 0 | 0 | 0 | 0 | 572.7 |

### 86 indicadores — 12 melhores na validação

| Config | Operações | /dia | Acerto | Expectativa (US$) | Profit factor | Drawdown máx (US$) | Líquido (US$) | Sinais falsos | Entradas tardias | Saídas | Saídas antecipadas | Duração média (min) |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| consenso ponderado 45% · concordância 80% · nota ≥ A+ · saída desligada | 154 | 0.9 | 46.1% | 85.23 | 1.14 | 19540 | 13125 | 0 | 0 | 0 | 0 | 1688.6 |
| consenso ponderado 30% · concordância 80% · nota ≥ A+ · saída desligada | 176 | 1.0 | 43.8% | 46.41 | 1.08 | 22471 | 8167 | 0 | 0 | 0 | 0 | 1477.6 |
| consenso ponderado 50% · concordância 65% · nota ≥ A+ · saída desligada | 125 | 0.7 | 44.0% | 48.57 | 1.07 | 19240 | 6071 | 0 | 0 | 0 | 0 | 2021.3 |
| consenso ponderado 50% · concordância 80% · nota ≥ A+ · saída desligada | 121 | 0.7 | 43.8% | 44.88 | 1.06 | 19837 | 5431 | 0 | 0 | 0 | 0 | 2088.1 |
| consenso ponderado 35% · concordância 80% · nota ≥ A+ · saída desligada | 172 | 1.0 | 43.6% | 37.93 | 1.06 | 22467 | 6524 | 0 | 0 | 0 | 0 | 1511.9 |
| consenso ponderado 30% · concordância 65% · nota ≥ A+ · saída desligada | 217 | 1.2 | 42.4% | 32.54 | 1.06 | 17908 | 7060 | 0 | 0 | 0 | 0 | 1199.9 |
| consenso ponderado 40% · concordância 65% · nota ≥ A+ · saída desligada | 203 | 1.1 | 43.8% | 25.17 | 1.05 | 23333 | 5109 | 0 | 0 | 0 | 0 | 1282.7 |
| consenso ponderado 35% · concordância 65% · nota ≥ A+ · saída desligada | 213 | 1.2 | 42.3% | 25.43 | 1.04 | 19556 | 5417 | 0 | 0 | 0 | 0 | 1222.5 |
| consenso ponderado 45% · concordância 65% · nota ≥ A+ · saída desligada | 168 | 0.9 | 44.6% | 26.70 | 1.04 | 19404 | 4486 | 0 | 0 | 0 | 0 | 1547.9 |
| consenso ponderado 40% · concordância 80% · nota ≥ A+ · saída desligada | 168 | 0.9 | 44.6% | 21.72 | 1.04 | 20507 | 3649 | 0 | 0 | 0 | 0 | 1547.9 |
| consenso ponderado 70% · concordância 65% · nota ≥ A · saída desligada | 829 | 4.6 | 37.2% | -2.84 | 0.99 | 18648 | -2354 | 0 | 738 | 0 | 0 | 314.8 |
| consenso ponderado 70% · concordância 80% · nota ≥ A · saída desligada | 829 | 4.6 | 37.2% | -2.84 | 0.99 | 18648 | -2354 | 0 | 738 | 0 | 0 | 314.8 |

**Escolhida para 36:** consenso ponderado 65% · concordância 65% · nota ≥ A+ · saída desligada.

**Escolhida para 86 (antes da revisão dos indicadores):** consenso ponderado 45% · concordância 80% · nota ≥ A+ · saída desligada.

## 5. Indicadores prejudiciais e contribuição dos grupos

Cada grupo foi retirado (peso zero) da configuração escolhida para 86, medindo treino e validação. O teste não é usado aqui.

| Variante | Operações (treino) | PF (treino) | Líquido treino (US$) | Operações (validação) | PF (validação) | Líquido validação (US$) |
|---|---|---|---|---|---|---|
| 86 completos | 308 | 0.88 | -32160 | 154 | 1.14 | 13125 |
| sem Tendência | 210 | 1.22 | 42181 | 112 | 1.15 | 11982 |
| sem Momentum | 176 | 1.27 | 47640 | 88 | 1.04 | 3155 |
| sem Volatilidade | 318 | 0.88 | -33354 | 158 | 1.11 | 10400 |
| sem Volume | 278 | 0.90 | -26164 | 146 | 1.16 | 13931 |
| sem Fluxo de negócios | 302 | 0.88 | -31876 | 154 | 1.06 | 6127 |
| sem Candles | 300 | 0.92 | -21579 | 154 | 1.23 | 20491 |
| sem Estrutura de preço | 330 | 0.90 | -29438 | 164 | 1.06 | 5538 |
| sem Reversão à média | 328 | 0.89 | -31850 | 164 | 1.12 | 11843 |
| sem Derivativos | 332 | 0.87 | -37076 | 166 | 1.04 | 4580 |
| sem os prejudiciais (Garman-Klass(10), Volume Z-Score(10)) | 312 | 0.83 | -48645 | 155 | 1.23 | 20395 |

Regra de decisão: um indicador prejudicial é desativado, e um grupo perde o peso, somente se a retirada melhorar o profit factor no treino **e** na validação (grupos: em mais de 2%).

- Indicadores marcados como prejudiciais: Garman-Klass(10), Volume Z-Score(10).
- Indicadores desativados: nenhum.
- Grupos com peso zerado: Candles.

**Configuração final de 86 (produção):** consenso ponderado 45% · concordância 80% · nota ≥ A+ · saída desligada.

Confiança calibrada (acerto real na validação das operações da configuração de produção, por nota de entrada; menos de 30 operações = não calibrado):

| Nota | Operações | Acerto | Expectativa (US$) |
|---|---|---|---|
| A+ | 154 | 48.1% | 129.81 |
| A | 0 | — | — |
| B | 0 | — | — |
| C | 0 | — | — |

A mesma configuração nos três períodos (o treino não participou da escolha dos parâmetros, só da calibração de regime e dos conjuntos):

| Período | Operações | /dia | Acerto | Expectativa (US$) | Profit factor | Drawdown máx (US$) | Líquido (US$) | Sinais falsos | Entradas tardias | Saídas | Saídas antecipadas | Duração média (min) |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 36 · treino | 949 | 2.6 | 41.7% | -79.94 | 0.85 | 88277 | -75867 | 0 | 0 | 0 | 0 | 554.0 |
| 36 · validação | 460 | 2.5 | 40.9% | -1.76 | 1.00 | 15831 | -810 | 0 | 0 | 0 | 0 | 565.3 |
| 36 · teste | 342 | 2.2 | 44.4% | 34.68 | 1.12 | 12019 | 11862 | 0 | 0 | 0 | 0 | 652.2 |
| 86 · treino | 300 | 0.8 | 45.7% | -71.93 | 0.92 | 55462 | -21579 | 0 | 0 | 0 | 0 | 1750.4 |
| 86 · validação | 154 | 0.9 | 48.1% | 129.81 | 1.22 | 19540 | 19991 | 0 | 0 | 0 | 0 | 1688.6 |
| 86 · teste | 98 | 0.6 | 45.9% | 169.34 | 1.34 | 15706 | 16595 | 0 | 0 | 0 | 0 | 2275.7 |

## 6. Teste fora da amostra: 36 × 86

| Config | Operações | /dia | Acerto | Expectativa (US$) | Profit factor | Drawdown máx (US$) | Líquido (US$) | Sinais falsos | Entradas tardias | Saídas | Saídas antecipadas | Duração média (min) |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| **36 indicadores** — consenso ponderado 65% · concordância 65% · nota ≥ A+ · saída desligada | 342 | 2.2 | 44.4% | 34.68 | 1.12 | 12019 | 11862 | 0 | 0 | 0 | 0 | 652.2 |
| **86 indicadores** — consenso ponderado 45% · concordância 80% · nota ≥ A+ · saída desligada | 98 | 0.6 | 45.9% | 169.34 | 1.34 | 15706 | 16595 | 0 | 0 | 0 | 0 | 2275.7 |
| 36 indicadores com a mesma configuração dos 86 | 282 | 1.8 | 46.8% | 112.20 | 1.40 | 11679 | 31639 | 0 | 0 | 0 | 0 | 791.0 |
| 86 indicadores com a mesma configuração dos 36 | 8 | 0.1 | 50.0% | -1807.76 | 0.54 | 15019 | -14462 | 0 | 0 | 0 | 0 | 23224.1 |

Expectativa bruta (antes do custo) por operação no teste: 36 = US$ 41.08; 86 = US$ 175.74; custo = US$ 6.40.

Alertas no teste (86): ATENÇÃO 14811 · SAIA DA OPERAÇÃO 5380 · POSSÍVEL REVERSÃO 4342.

### Teste em todos os níveis de consenso (86, demais parâmetros da configuração final)

| Config | Operações | /dia | Acerto | Expectativa (US$) | Profit factor | Drawdown máx (US$) | Líquido (US$) | Sinais falsos | Entradas tardias | Saídas | Saídas antecipadas | Duração média (min) |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| consenso ponderado 30% | 116 | 0.7 | 45.7% | 96.16 | 1.21 | 12839 | 11154 | 0 | 0 | 0 | 0 | 1922.6 |
| consenso ponderado 35% | 116 | 0.7 | 45.7% | 96.16 | 1.21 | 12839 | 11154 | 0 | 0 | 0 | 0 | 1922.6 |
| consenso ponderado 40% | 112 | 0.7 | 45.5% | 119.15 | 1.26 | 11121 | 13345 | 0 | 0 | 0 | 0 | 1991.3 |
| consenso ponderado 45% | 98 | 0.6 | 45.9% | 169.34 | 1.34 | 15706 | 16595 | 0 | 0 | 0 | 0 | 2275.7 |
| consenso ponderado 50% | 66 | 0.4 | 39.4% | -99.14 | 0.87 | 27089 | -6543 | 0 | 0 | 0 | 0 | 3379.1 |
| consenso ponderado 55% | 37 | 0.2 | 51.4% | 91.28 | 1.10 | 16582 | 3377 | 0 | 0 | 0 | 0 | 6026.2 |
| consenso ponderado 60% | 16 | 0.1 | 31.3% | -858.34 | 0.61 | 24562 | -13733 | 0 | 0 | 0 | 0 | 13083.9 |
| consenso ponderado 65% | 8 | 0.1 | 50.0% | -1807.76 | 0.54 | 15019 | -14462 | 0 | 0 | 0 | 0 | 23224.1 |
| consenso ponderado 70% | 3 | 0.0 | 33.3% | 326.61 | 1.06 | 17605 | 980 | 0 | 0 | 0 | 0 | 61931.0 |
| consenso ponderado 75% | 0 | 0.0 | 0.0% | 0.00 | NaN | 0 | 0 | 0 | 0 | 0 | 0 | 0.0 |

### Frequência de scalping (pelo menos 5 operações por dia na validação)

A regra de escolha acima acabou preferindo configurações que operam pouco. Para comparação, a melhor configuração da validação entre as que operam pelo menos 5 vezes por dia, e o resultado dela no teste:

| Config | Operações | /dia | Acerto | Expectativa (US$) | Profit factor | Drawdown máx (US$) | Líquido (US$) | Sinais falsos | Entradas tardias | Saídas | Saídas antecipadas | Duração média (min) |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 36 · validação · consenso ponderado 75% · concordância 80% · nota ≥ C · saída desligada | 21348 | 117.9 | 31.0% | -7.54 | 0.86 | 163070 | -160936 | 3198 | 10334 | 0 | 0 | 12.2 |
| 36 · teste · mesma configuração | 18566 | 119.8 | 29.9% | -7.52 | 0.82 | 141045 | -139657 | 2685 | 9925 | 0 | 0 | 12.0 |
| 86 · validação · consenso ponderado 65% · concordância 80% · nota ≥ B · saída desligada | 4595 | 25.4 | 35.7% | -9.86 | 0.91 | 46758 | -45321 | 60 | 3823 | 0 | 0 | 56.7 |
| 86 · teste · mesma configuração | 3931 | 25.4 | 34.6% | -9.33 | 0.89 | 41151 | -36657 | 55 | 3420 | 0 | 0 | 56.8 |

### Por condição de mercado na entrada — 36 indicadores (teste)

| Regime | Operações | /dia | Acerto | Expectativa (US$) | Profit factor | Drawdown máx (US$) | Líquido (US$) | Sinais falsos | Entradas tardias | Saídas | Saídas antecipadas | Duração média (min) |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Forte alta | 28 | 0.2 | 53.6% | 201.65 | 1.78 | 2669 | 5646 | 0 | 0 | 0 | 0 | 731.9 |
| Alta moderada | 93 | 0.6 | 37.6% | 6.58 | 1.02 | 11311 | 612 | 0 | 0 | 0 | 0 | 645.5 |
| Lateral | 111 | 0.7 | 46.8% | 79.15 | 1.26 | 8817 | 8786 | 0 | 0 | 0 | 0 | 671.8 |
| Baixa moderada | 95 | 0.6 | 46.3% | 15.02 | 1.06 | 4529 | 1427 | 0 | 0 | 0 | 0 | 641.9 |
| Forte baixa | 15 | 0.1 | 40.0% | -307.22 | 0.42 | 5448 | -4608 | 0 | 0 | 0 | 0 | 465.1 |

### Por condição de mercado na entrada — 86 indicadores (teste)

| Regime | Operações | /dia | Acerto | Expectativa (US$) | Profit factor | Drawdown máx (US$) | Líquido (US$) | Sinais falsos | Entradas tardias | Saídas | Saídas antecipadas | Duração média (min) |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Forte alta | 7 | 0.0 | 28.6% | -86.72 | 0.88 | 3852 | -607 | 0 | 0 | 0 | 0 | 1290.0 |
| Alta moderada | 23 | 0.1 | 39.1% | 60.69 | 1.11 | 8890 | 1396 | 0 | 0 | 0 | 0 | 3068.5 |
| Lateral | 36 | 0.2 | 52.8% | 419.11 | 1.87 | 7050 | 15088 | 0 | 0 | 0 | 0 | 2014.8 |
| Baixa moderada | 26 | 0.2 | 46.2% | -14.11 | 0.96 | 7113 | -367 | 0 | 0 | 0 | 0 | 1691.8 |
| Forte baixa | 6 | 0.0 | 50.0% | 180.82 | 1.28 | 3423 | 1085 | 0 | 0 | 0 | 0 | 4483.5 |

### Por nota na entrada — 86 indicadores (teste)

| Nota | Operações | /dia | Acerto | Expectativa (US$) | Profit factor | Drawdown máx (US$) | Líquido (US$) | Sinais falsos | Entradas tardias | Saídas | Saídas antecipadas | Duração média (min) |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| A+ | 98 | 0.6 | 45.9% | 169.34 | 1.34 | 15706 | 16595 | 0 | 0 | 0 | 0 | 2275.7 |

### Por horário de entrada, UTC — 86 indicadores (teste)

| Hora UTC | Operações | /dia | Acerto | Expectativa (US$) | Profit factor | Drawdown máx (US$) | Líquido (US$) | Sinais falsos | Entradas tardias | Saídas | Saídas antecipadas | Duração média (min) |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 00 h | 3 | 0.0 | 66.7% | 375.11 | 5.57 | 246 | 1125 | 0 | 0 | 0 | 0 | 4648.0 |
| 01 h | 3 | 0.0 | 66.7% | 890.02 | 13.86 | 208 | 2670 | 0 | 0 | 0 | 0 | 1957.0 |
| 02 h | 7 | 0.0 | 85.7% | 1012.81 | 12.07 | 640 | 7090 | 0 | 0 | 0 | 0 | 2499.3 |
| 03 h | 5 | 0.0 | 40.0% | 24.48 | 1.04 | 2659 | 122 | 0 | 0 | 0 | 0 | 3651.4 |
| 04 h | 2 | 0.0 | 50.0% | -775.91 | 0.06 | 1656 | -1552 | 0 | 0 | 0 | 0 | 1571.0 |
| 05 h | 1 | 0.0 | 100.0% | 1920.53 | NaN | 0 | 1921 | 0 | 0 | 0 | 0 | 3866.0 |
| 06 h | 5 | 0.0 | 40.0% | -229.15 | 0.69 | 3534 | -1146 | 0 | 0 | 0 | 0 | 3589.8 |
| 07 h | 5 | 0.0 | 60.0% | 1533.27 | 9.77 | 517 | 7666 | 0 | 0 | 0 | 0 | 1211.0 |
| 08 h | 4 | 0.0 | 25.0% | -725.52 | 0.16 | 2902 | -2902 | 0 | 0 | 0 | 0 | 1653.3 |
| 09 h | 5 | 0.0 | 60.0% | 1096.18 | 3.94 | 1864 | 5481 | 0 | 0 | 0 | 0 | 1751.2 |
| 10 h | 7 | 0.0 | 71.4% | 232.47 | 1.43 | 3592 | 1627 | 0 | 0 | 0 | 0 | 2586.0 |
| 11 h | 2 | 0.0 | 50.0% | 2475.86 | 21.08 | 247 | 4952 | 0 | 0 | 0 | 0 | 1166.0 |
| 12 h | 6 | 0.0 | 50.0% | 424.15 | 2.88 | 1113 | 2545 | 0 | 0 | 0 | 0 | 863.0 |
| 13 h | 1 | 0.0 | 100.0% | 159.51 | NaN | 0 | 160 | 0 | 0 | 0 | 0 | 3536.0 |
| 14 h | 5 | 0.0 | 20.0% | -452.93 | 0.44 | 4040 | -2265 | 0 | 0 | 0 | 0 | 3777.4 |
| 15 h | 12 | 0.1 | 41.7% | 81.96 | 1.14 | 6293 | 983 | 0 | 0 | 0 | 0 | 2068.2 |
| 16 h | 7 | 0.0 | 14.3% | -607.37 | 0.26 | 5751 | -4252 | 0 | 0 | 0 | 0 | 3088.1 |
| 17 h | 2 | 0.0 | 100.0% | 859.43 | NaN | 0 | 1719 | 0 | 0 | 0 | 0 | 1831.5 |
| 18 h | 2 | 0.0 | 0.0% | -364.65 | 0.00 | 729 | -729 | 0 | 0 | 0 | 0 | 162.5 |
| 20 h | 2 | 0.0 | 0.0% | -316.89 | 0.00 | 634 | -634 | 0 | 0 | 0 | 0 | 955.0 |
| 21 h | 3 | 0.0 | 33.3% | -837.33 | 0.21 | 3032 | -2512 | 0 | 0 | 0 | 0 | 2744.0 |
| 22 h | 3 | 0.0 | 0.0% | -1046.45 | 0.00 | 3139 | -3139 | 0 | 0 | 0 | 0 | 1218.7 |
| 23 h | 6 | 0.0 | 33.3% | -389.27 | 0.39 | 3817 | -2336 | 0 | 0 | 0 | 0 | 1469.8 |

## 7. Walk-forward

Para cada trimestre, a configuração é escolhida pela mesma regra nos 6 meses anteriores (mínimo de 50 operações) e aplicada no trimestre seguinte, nunca visto na escolha.

| Trimestre | Lado | Configuração escolhida nos 6 meses anteriores | Operações | Acerto | Profit factor | Líquido (US$) | Drawdown máx (US$) |
|---|---|---|---|---|---|---|---|
| 2025-07 | 36 | consenso ponderado 70% · concordância 65% · nota ≥ A+ · saída desligada | 154 | 40.9% | 0.81 | -14945 | 25278 |
| 2025-07 | 86 | consenso ponderado 50% · concordância 65% · nota ≥ A+ · saída desligada | 36 | 52.8% | 1.90 | 23282 | 8637 |
| 2025-10 | 36 | consenso ponderado 70% · concordância 65% · nota ≥ A+ · saída desligada | 277 | 43.7% | 0.81 | -27797 | 28237 |
| 2025-10 | 86 | consenso ponderado 55% · concordância 65% · nota ≥ A+ · saída desligada | 43 | 60.5% | 1.08 | 4110 | 28659 |
| 2026-01 | 36 | consenso ponderado 45% · concordância 80% · nota ≥ C · saída ligada | 10965 | 30.6% | 0.86 | -85988 | 87315 |
| 2026-01 | 86 | consenso ponderado 50% · concordância 80% · nota ≥ A+ · saída desligada | 53 | 52.8% | 1.19 | 7128 | 12656 |
| 2026-04 | 36 | consenso ponderado 65% · concordância 65% · nota ≥ A+ · saída desligada | 206 | 39.8% | 0.82 | -13616 | 14847 |
| 2026-04 | 86 | consenso ponderado 50% · concordância 80% · nota ≥ A+ · saída desligada | 56 | 35.7% | 0.64 | -15757 | 27178 |
| 2026-07 | 36 | consenso ponderado 65% · concordância 65% · nota ≥ A+ · saída desligada | 182 | 44.0% | 1.09 | 4760 | 12019 |
| 2026-07 | 86 | consenso ponderado 45% · concordância 80% · nota ≥ A+ · saída desligada | 46 | 50.0% | 2.03 | 21747 | 5992 |
| 2026-10 | 36 | consenso ponderado 30% · concordância 80% · nota ≥ A+ · saída desligada | 137 | 46.0% | 1.44 | 16500 | 7848 |
| 2026-10 | 86 | consenso ponderado 45% · concordância 80% · nota ≥ A+ · saída desligada | 52 | 42.3% | 0.82 | -5152 | 15706 |

Soma do walk-forward (2025-07 até 2026-12-02):

| Config | Operações | /dia | Acerto | Expectativa (US$) | Profit factor | Drawdown máx (US$) | Líquido (US$) | Sinais falsos | Entradas tardias | Saídas | Saídas antecipadas | Duração média (min) |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 36 indicadores | 11921 | 22.9 | 31.6% | -10.16 | 0.88 | 159037 | -121087 | 1934 | 5009 | 495 | 276 | 62.4 |
| 86 indicadores | 286 | 0.6 | 48.3% | 123.63 | 1.17 | 32462 | 35359 | 0 | 0 | 0 | 0 | 2584.7 |

## 8. Valores de produção

```
threshold=0.45 agreeMin=0.8 minGrade=A_PLUS exitEnabled=false
adxLow=20.19 adxStrong=31.15 slopeStrong=1.306
disabled=[] zeroWeightGroups=[CANDLES]
gradeWinRate=A_PLUS=0.481, A=n/a, B=n/a, C=n/a
```

Tempo de execução: 363s.

## 9. Auditoria técnica

| Item | Resultado |
|---|---|
| Indicadores | 86 nomes únicos, 50 novos (5 por grupo), 36 originais |
| Duplicidade | 7 conjuntos correlacionados (21 indicadores) contam como 7 votos |
| Dados futuros | teste automático recalcula cada voto com a série cortada: idêntico |
| Fontes ao vivo verificadas neste servidor | Binance spot: velas com negócios e volume taker, livro de 5 níveis (1 por segundo); futuros: stream `fstream.binance.com/market` (mark/index, liquidações, vela do perpétuo) |
| Fonte não verificada daqui | open interest por REST (`fapi.binance.com`): bloqueado por região neste servidor (HTTP 451); o formato segue a documentação e é coberto por teste com servidor local |
| Aquecimento ao vivo | indicadores com z-score de 10 minutos (spread, prêmio, basis) ficam "indisponível" nos primeiros 10 minutos |
| CPU | atualização completa (86 indicadores, 400 velas, consenso, entrada, saída): 1,8–2,6 ms neste servidor (2.0: 0,6 ms); 1 a 2 atualizações por segundo |
| Memória | cerca de 0,5 MB temporário por atualização; 500 minutos de agregados do livro em memória |
| Rede | velas + livro a 1 mensagem/segundo cada, mais 1 mensagem/segundo de futuros e 1 consulta de open interest a cada 10 s |
| Testes | 54 testes automáticos passam (motor, fórmulas, agregador, parsers com mensagens reais, feed com servidor local, fases do candle) |
| Não testado | o aplicativo em um celular real |
