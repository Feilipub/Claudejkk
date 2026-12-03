# BTC Signal 5.1 — Laboratório de scalping: três perfis

Dados reais Binance BTCUSDT M1, 2025-01-01 a 2026-12-02 (1009440 candles). Custo por operação: US$ 6.4 por 1 BTC (spread da corretora).
Tudo aqui é simulação sobre preços históricos: nenhuma ordem real foi enviada. Entrada e saída no fechamento do candle M1; nenhum dado futuro entra no sinal.
Livro de ofertas, open interest e liquidações não têm histórico público de 1 minuto, então não participam deste teste. XAUUSD não foi testado: não há histórico da corretora.
Os parâmetros dos perfis foram definidos antes de rodar o teste e não foram ajustados para melhorar o resultado. Treino, validação e teste aparecem lado a lado.

## 1. Os três perfis

| Perfil | Gatilhos | Nota mínima | Consenso | Saída (recuo) | Máx. candles | Intravela ao vivo |
|---|---|---|---|---|---|---|
| Conservador | consenso dos indicadores | A+ | 45% | 2.50 ATR | 30 | não |
| Agressivo | consenso dos indicadores, rompimento antecipado, retração em microtendência | B | 34% | 1.48 ATR | 17 | não |
| Ultra agressivo | consenso dos indicadores, rompimento antecipado, impulso de momentum, retração em microtendência, reversão rápida | C | 28% | 0.97 ATR | 11 | sim, após 9 s |

A confirmação intravela do perfil ultra agressivo não pode ser medida aqui: o histórico público é de candles de 1 minuto, sem os negócios dentro do candle. Os números abaixo valem para entrada e saída no fechamento do candle. Ao vivo, com a intravela ligada, o perfil ultra entra e sai antes do fechamento — esse comportamento não foi validado.

## 2. Resultado por perfil

| Perfil · período | Trades | Por dia | Acerto | Profit factor | Expectativa | Lucro líquido | Drawdown máx. | Candles médios |
|---|---|---|---|---|---|---|---|---|---|
| Conservador · Treino 2025 | 610 | 1.7 | 33.0% | 0.79 | -21.66 | -13210 | 17111 | 15.1 |
| Conservador · Validação 2026-S1 | 318 | 1.8 | 33.6% | 0.82 | -15.35 | -4881 | 6690 | 14.7 |
| Conservador · Teste 2026-S2 | 200 | 1.3 | 32.5% | 0.86 | -9.93 | -1986 | 4315 | 15.4 |
| Agressivo · Treino 2025 | 50952 | 139.6 | 33.7% | 0.87 | -7.38 | -375872 | 377365 | 7.1 |
| Agressivo · Validação 2026-S1 | 25366 | 140.1 | 31.2% | 0.81 | -8.68 | -220087 | 220340 | 7.1 |
| Agressivo · Teste 2026-S2 | 22031 | 142.1 | 32.0% | 0.84 | -5.80 | -127852 | 128832 | 6.9 |
| Ultra agressivo · Treino 2025 | 107307 | 294.0 | 31.9% | 0.88 | -4.76 | -510465 | 511296 | 4.4 |
| Ultra agressivo · Validação 2026-S1 | 55033 | 304.0 | 28.7% | 0.79 | -7.32 | -402940 | 403304 | 4.3 |
| Ultra agressivo · Teste 2026-S2 | 46011 | 296.8 | 29.6% | 0.82 | -5.09 | -234226 | 234497 | 4.3 |

### Por tipo de gatilho (validação e teste)

| Perfil · gatilho · período | Trades | Por dia | Acerto | Profit factor | Expectativa | Lucro líquido | Drawdown máx. | Candles médios |
|---|---|---|---|---|---|---|---|---|---|
| Conservador · consenso dos indicadores · Validação 2026-S1 | 318 | 1.8 | 33.6% | 0.82 | -15.35 | -4881 | 6690 | 14.7 |
| Conservador · consenso dos indicadores · Teste 2026-S2 | 200 | 1.3 | 32.5% | 0.86 | -9.93 | -1986 | 4315 | 15.4 |
| Agressivo · consenso dos indicadores · Validação 2026-S1 | 24009 | 132.6 | 31.3% | 0.81 | -8.74 | -209897 | 210198 | 7.1 |
| Agressivo · consenso dos indicadores · Teste 2026-S2 | 20877 | 134.7 | 32.0% | 0.84 | -5.85 | -122200 | 122793 | 6.9 |
| Agressivo · rompimento antecipado · Validação 2026-S1 | 101 | 0.6 | 35.6% | 0.80 | -12.05 | -1217 | 2988 | 7.9 |
| Agressivo · rompimento antecipado · Teste 2026-S2 | 83 | 0.5 | 33.7% | 1.35 | 13.66 | 1134 | 1443 | 7.9 |
| Agressivo · retração em microtendência · Validação 2026-S1 | 1256 | 6.9 | 29.9% | 0.85 | -7.14 | -8973 | 9259 | 6.9 |
| Agressivo · retração em microtendência · Teste 2026-S2 | 1071 | 6.9 | 32.7% | 0.83 | -6.34 | -6786 | 7750 | 6.9 |
| Ultra agressivo · consenso dos indicadores · Validação 2026-S1 | 48590 | 268.5 | 29.2% | 0.79 | -7.13 | -346576 | 346960 | 4.3 |
| Ultra agressivo · consenso dos indicadores · Teste 2026-S2 | 40895 | 263.8 | 30.0% | 0.82 | -5.02 | -205262 | 205589 | 4.4 |
| Ultra agressivo · rompimento antecipado · Validação 2026-S1 | 295 | 1.6 | 29.5% | 0.75 | -12.57 | -3708 | 4634 | 4.5 |
| Ultra agressivo · rompimento antecipado · Teste 2026-S2 | 227 | 1.5 | 30.0% | 0.91 | -3.23 | -733 | 1473 | 4.9 |
| Ultra agressivo · impulso de momentum · Validação 2026-S1 | 628 | 3.5 | 28.5% | 0.77 | -7.47 | -4689 | 5931 | 4.1 |
| Ultra agressivo · impulso de momentum · Teste 2026-S2 | 705 | 4.5 | 25.4% | 0.64 | -10.43 | -7356 | 7550 | 4.0 |
| Ultra agressivo · retração em microtendência · Validação 2026-S1 | 5313 | 29.4 | 23.6% | 0.73 | -8.95 | -47547 | 47919 | 3.6 |
| Ultra agressivo · retração em microtendência · Teste 2026-S2 | 3938 | 25.4 | 26.2% | 0.80 | -5.35 | -21083 | 22672 | 3.7 |
| Ultra agressivo · reversão rápida · Validação 2026-S1 | 207 | 1.1 | 26.1% | 0.91 | -2.03 | -420 | 1582 | 3.5 |
| Ultra agressivo · reversão rápida · Teste 2026-S2 | 246 | 1.6 | 32.1% | 1.05 | 0.85 | 208 | 996 | 3.9 |

### Teste fora da amostra com custo maior (slippage e latência)

A latência é aproximada por custo extra: cada dólar a mais representa entrar e sair um pouco pior do que o fechamento do candle.

| Perfil · custo total | Trades | Por dia | Acerto | Profit factor | Expectativa | Lucro líquido | Drawdown máx. | Candles médios |
|---|---|---|---|---|---|---|---|---|---|
| Conservador · US$ 6.4 | 200 | 1.3 | 32.5% | 0.86 | -9.93 | -1986 | 4315 | 15.4 |
| Conservador · US$ 8.4 | 200 | 1.3 | 31.5% | 0.84 | -11.93 | -2386 | 4555 | 15.4 |
| Conservador · US$ 10.4 | 200 | 1.3 | 30.5% | 0.81 | -13.93 | -2786 | 4795 | 15.4 |
| Agressivo · US$ 6.4 | 22031 | 142.1 | 32.0% | 0.84 | -5.80 | -127852 | 128832 | 6.9 |
| Agressivo · US$ 8.4 | 22031 | 142.1 | 31.1% | 0.79 | -7.80 | -171914 | 172552 | 6.9 |
| Agressivo · US$ 10.4 | 22031 | 142.1 | 30.1% | 0.75 | -9.80 | -215976 | 216545 | 6.9 |
| Ultra agressivo · US$ 6.4 | 46011 | 296.8 | 29.6% | 0.82 | -5.09 | -234226 | 234497 | 4.3 |
| Ultra agressivo · US$ 8.4 | 46011 | 296.8 | 28.5% | 0.76 | -7.09 | -326248 | 326492 | 4.3 |
| Ultra agressivo · US$ 10.4 | 46011 | 296.8 | 27.4% | 0.70 | -9.09 | -418270 | 418488 | 4.3 |

### Resultado antes do custo (teste)

Mostra se o gatilho tem alguma vantagem bruta; o custo de US$ 6.4 foi somado de volta.

| Perfil | Trades | Por dia | Acerto | Profit factor | Expectativa | Lucro líquido | Drawdown máx. | Candles médios |
|---|---|---|---|---|---|---|---|---|---|
| Conservador | 200 | 1.3 | 34.5% | 0.95 | -3.53 | -706 | 3547 | 15.4 |
| Agressivo | 22031 | 142.1 | 35.2% | 1.02 | 0.60 | 13146 | 9374 | 6.9 |
| Ultra agressivo | 46011 | 296.8 | 33.6% | 1.06 | 1.31 | 60245 | 9466 | 4.3 |

## 3. Cada família de indicadores sozinha

Chamada = a média dos votos da família passa de 0,5 para um lado. Cada chamada é seguida com a mesma regra de saída (recuo de 2.5 ATR, máximo 30 candles).

| Família | Validação: chamadas | Acerto líquido | Expectativa | Teste: chamadas | Acerto líquido | Expectativa |
|---|---|---|---|---|---|---|
| Tendência | 178199 | 34.9% | -11.59 | 153840 | 34.1% | -8.21 |
| Momentum | 170120 | 35.2% | -10.67 | 148428 | 34.3% | -8.00 |
| Volatilidade | 62530 | 34.6% | -11.89 | 55692 | 33.9% | -7.06 |
| Volume | 107011 | 34.3% | -12.34 | 90749 | 33.9% | -9.09 |
| Livro de ofertas | 0 | 0.0% | 0.00 | 0 | 0.0% | 0.00 |
| Fluxo de negócios | 131735 | 35.3% | -10.13 | 116235 | 34.4% | -8.58 |
| Candles | 130011 | 35.3% | -9.79 | 117327 | 34.6% | -6.92 |
| Estrutura de preço | 62728 | 35.2% | -9.21 | 59460 | 34.1% | -6.99 |
| Reversão à média | 20750 | 37.0% | -4.65 | 17927 | 35.2% | -6.79 |
| Derivativos | 96581 | 37.7% | -4.18 | 83881 | 37.5% | -1.96 |

## 4. Qualidade do sinal e confiança calibrada, por perfil

Cada gatilho do perfil, por nota, seguido com a regra de saída do próprio perfil. A confiança mostrada no aplicativo é o acerto líquido da validação.

| Perfil · qualidade | Validação: chamadas | Acerto líquido | Expectativa | Teste: chamadas | Acerto líquido | Expectativa |
|---|---|---|---|---|---|---|
| Conservador · A+ | 352 | 34.4% | -16.39 | 228 | 32.9% | -10.47 |
| Agressivo · A+ | 480 | 30.0% | -17.88 | 328 | 35.4% | -1.67 |
| Agressivo · A | 12248 | 31.7% | -11.42 | 10821 | 33.0% | -6.38 |
| Agressivo · B | 78670 | 33.2% | -9.77 | 68468 | 33.4% | -7.04 |
| Ultra agressivo · A+ | 485 | 31.5% | -13.36 | 334 | 33.5% | 2.12 |
| Ultra agressivo · A | 12581 | 31.1% | -9.42 | 11074 | 31.8% | -6.69 |
| Ultra agressivo · B | 94026 | 32.5% | -8.56 | 81679 | 32.6% | -6.51 |
| Ultra agressivo · C | 104577 | 32.9% | -7.78 | 89779 | 32.6% | -5.94 |

## 5. Especialistas

Chamada = o especialista toma um lado no candle. Mesma regra de saída. O livro de ofertas não tem histórico, então o especialista de liquidez foi medido só pelas varreduras.

| # | Especialista | Validação: chamadas | Acerto líquido | Expectativa | Teste: chamadas | Acerto líquido | Expectativa |
|---|---|---|---|---|---|---|
| 1 | Tendência | 162548 | 34.4% | -12.31 | 140037 | 34.0% | -8.28 |
| 2 | Momentum | 144101 | 35.8% | -8.94 | 125032 | 34.9% | -6.90 |
| 3 | Volume | 81569 | 34.2% | -13.11 | 71127 | 33.7% | -9.66 |
| 4 | Price action | 108033 | 35.1% | -11.29 | 95391 | 34.6% | -7.13 |
| 5 | Rompimentos | 65795 | 34.4% | -11.59 | 62193 | 33.2% | -8.70 |
| 6 | Reversões | 14939 | 38.3% | -5.68 | 13066 | 36.3% | -6.95 |
| 7 | Volatilidade | 90378 | 35.1% | -11.18 | 79638 | 34.5% | -7.48 |
| 8 | Liquidez | 117990 | 37.1% | -5.89 | 99982 | 36.0% | -6.05 |
| 9 | Fluxo comprador e vendedor | 175267 | 35.4% | -10.09 | 152792 | 34.6% | -8.48 |
| 10 | Estrutura de mercado | 127097 | 34.5% | -12.92 | 107365 | 34.4% | -7.82 |
| 11 | Indicadores | 157095 | 35.0% | -10.81 | 137281 | 34.4% | -7.56 |
| 12 | Padrões de candles | 133087 | 35.3% | -9.75 | 119737 | 34.6% | -7.14 |
| 13 | BTC | 96581 | 37.7% | -4.18 | 83881 | 37.5% | -1.96 |
| 14 | XAUUSD | 0 | 0.0% | 0.00 | 0 | 0.0% | 0.00 |
| 16 | Scalper EMA 2/5 | 232721 | 35.3% | -10.48 | 201094 | 34.3% | -8.07 |
| 17 | Scalper RSI(2) | 190686 | 35.6% | -9.43 | 167099 | 34.8% | -7.50 |
| 18 | Scalper Estocástico(3) | 194028 | 35.9% | -8.78 | 172164 | 35.1% | -6.48 |
| 19 | Scalper Aceleração | 151120 | 35.5% | -9.75 | 130165 | 34.8% | -7.25 |
| 20 | Scalper Micro-rompimento | 99308 | 35.2% | -10.59 | 90955 | 34.8% | -7.15 |
| 21 | Scalper VWAP(5) | 227461 | 35.6% | -9.55 | 196728 | 34.6% | -7.76 |
| 22 | Scalper de Pavio | 46853 | 36.7% | -6.58 | 39643 | 35.7% | -5.65 |
| 23 | Scalper de Fluxo(2) | 222838 | 35.5% | -9.68 | 191666 | 34.6% | -8.27 |
| 24 | Scalper de Expansão | 46534 | 34.9% | -10.19 | 41899 | 33.5% | -8.55 |
| 25 | Scalper de Sequência | 108666 | 36.1% | -8.47 | 93251 | 35.4% | -7.14 |

## 6. Duração das operações em candles, por perfil

Duração = candles até a regra de saída do perfil encerrar o movimento. Histórico de treino + validação, por condição de mercado no candle do sinal.

### Conservador (recuo 2.50 ATR, máximo 30 candles)

| Condição | Sinais | Mais provável (25–75%) | Intervalo esperado (10–90%) | Terminaram no prejuízo |
|---|---|---|---|---|
| tendência fraca, volatilidade baixa, volume abaixo da média | 54 | 6–19 | 4–30 | 64.8% |
| tendência fraca, volatilidade baixa, volume acima da média | 119 | 7–22 | 4–30 | 70.6% |
| tendência fraca, volatilidade alta, volume abaixo da média | 55 | 8–24 | 5–30 | 65.5% |
| tendência fraca, volatilidade alta, volume acima da média | 124 | 7–23 | 4–30 | 67.7% |
| tendência moderada, volatilidade baixa, volume abaixo da média | 73 | 8–22 | 5–30 | 78.1% |
| tendência moderada, volatilidade baixa, volume acima da média | 160 | 6–21 | 4–30 | 68.1% |
| tendência moderada, volatilidade alta, volume abaixo da média | 83 | 8–26 | 5–30 | 55.4% |
| tendência moderada, volatilidade alta, volume acima da média | 172 | 8–26 | 4–30 | 60.5% |
| tendência forte, volatilidade baixa, volume abaixo da média | 23 | 4–12 | 2–19 | 69.6% |
| tendência forte, volatilidade baixa, volume acima da média | 52 | 6–22 | 4–30 | 59.6% |
| tendência forte, volatilidade alta, volume abaixo da média | 50 | 7–20 | 5–28 | 78.0% |
| tendência forte, volatilidade alta, volume acima da média | 67 | 7–19 | 5–30 | 68.7% |

Conferência no teste (228 sinais): 52.2% das durações reais caíram na faixa "mais provável" e 91.2% no "intervalo esperado".

### Agressivo (recuo 1.48 ATR, máximo 17 candles)

| Condição | Sinais | Mais provável (25–75%) | Intervalo esperado (10–90%) | Terminaram no prejuízo |
|---|---|---|---|---|
| tendência fraca, volatilidade baixa, volume abaixo da média | 24634 | 4–11 | 2–17 | 64.9% |
| tendência fraca, volatilidade baixa, volume acima da média | 23894 | 3–11 | 2–16 | 65.2% |
| tendência fraca, volatilidade alta, volume abaixo da média | 18715 | 4–13 | 2–17 | 64.1% |
| tendência fraca, volatilidade alta, volume acima da média | 17604 | 4–12 | 2–17 | 65.5% |
| tendência moderada, volatilidade baixa, volume abaixo da média | 32231 | 3–11 | 2–17 | 66.3% |
| tendência moderada, volatilidade baixa, volume acima da média | 29692 | 3–10 | 2–16 | 67.2% |
| tendência moderada, volatilidade alta, volume abaixo da média | 29316 | 4–12 | 2–17 | 65.4% |
| tendência moderada, volatilidade alta, volume acima da média | 29169 | 3–11 | 2–17 | 66.5% |
| tendência forte, volatilidade baixa, volume abaixo da média | 15721 | 3–10 | 2–16 | 67.3% |
| tendência forte, volatilidade baixa, volume acima da média | 14836 | 3–9 | 2–14 | 68.8% |
| tendência forte, volatilidade alta, volume abaixo da média | 22714 | 4–12 | 2–17 | 66.8% |
| tendência forte, volatilidade alta, volume acima da média | 24996 | 3–10 | 2–16 | 68.1% |

Conferência no teste (79617 sinais): 56.8% das durações reais caíram na faixa "mais provável" e 90.0% no "intervalo esperado".

### Ultra agressivo (recuo 0.97 ATR, máximo 11 candles)

| Condição | Sinais | Mais provável (25–75%) | Intervalo esperado (10–90%) | Terminaram no prejuízo |
|---|---|---|---|---|
| tendência fraca, volatilidade baixa, volume abaixo da média | 97146 | 2–7 | 1–11 | 65.1% |
| tendência fraca, volatilidade baixa, volume acima da média | 51069 | 2–7 | 1–11 | 65.8% |
| tendência fraca, volatilidade alta, volume abaixo da média | 49135 | 3–8 | 2–11 | 64.6% |
| tendência fraca, volatilidade alta, volume acima da média | 26452 | 2–8 | 1–11 | 65.7% |
| tendência moderada, volatilidade baixa, volume abaixo da média | 95782 | 2–7 | 1–11 | 66.5% |
| tendência moderada, volatilidade baixa, volume acima da média | 50967 | 2–7 | 1–10 | 67.4% |
| tendência moderada, volatilidade alta, volume abaixo da média | 71243 | 3–8 | 2–11 | 65.4% |
| tendência moderada, volatilidade alta, volume acima da média | 39787 | 2–7 | 1–11 | 66.5% |
| tendência forte, volatilidade baixa, volume abaixo da média | 43324 | 2–7 | 1–11 | 67.5% |
| tendência forte, volatilidade baixa, volume acima da média | 23405 | 2–6 | 1–10 | 68.9% |
| tendência forte, volatilidade alta, volume abaixo da média | 60915 | 3–8 | 1–11 | 66.7% |
| tendência forte, volatilidade alta, volume acima da média | 34643 | 2–7 | 1–11 | 68.0% |

Conferência no teste (182866 sinais): 60.1% das durações reais caíram na faixa "mais provável" e 97.0% no "intervalo esperado".

## 7. Velocidade

Neste computador de teste: recalcular os indicadores sobre a janela de 500 candles leva 3.5 ms e a decisão completa do motor, por perfil: Conservador 13 µs, Agressivo 8 µs, Ultra agressivo 9 µs. No celular os tempos são maiores; o painel mostra a latência medida em cada análise.
