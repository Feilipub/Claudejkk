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
| Agressivo · Treino 2025 | 50519 | 138.4 | 33.8% | 0.87 | -7.25 | -366148 | 367545 | 7.2 |
| Agressivo · Validação 2026-S1 | 25167 | 139.0 | 31.3% | 0.81 | -8.68 | -218374 | 218665 | 7.1 |
| Agressivo · Teste 2026-S2 | 21853 | 141.0 | 32.0% | 0.84 | -5.75 | -125647 | 126587 | 6.9 |
| Ultra agressivo · Treino 2025 | 106022 | 290.5 | 32.1% | 0.88 | -4.79 | -507637 | 508469 | 4.4 |
| Ultra agressivo · Validação 2026-S1 | 54283 | 299.9 | 28.9% | 0.79 | -7.31 | -396639 | 396981 | 4.3 |
| Ultra agressivo · Teste 2026-S2 | 45457 | 293.3 | 29.8% | 0.82 | -5.03 | -228521 | 228793 | 4.4 |

### Por tipo de gatilho (validação e teste)

| Perfil · gatilho · período | Trades | Por dia | Acerto | Profit factor | Expectativa | Lucro líquido | Drawdown máx. | Candles médios |
|---|---|---|---|---|---|---|---|---|---|
| Conservador · consenso dos indicadores · Validação 2026-S1 | 318 | 1.8 | 33.6% | 0.82 | -15.35 | -4881 | 6690 | 14.7 |
| Conservador · consenso dos indicadores · Teste 2026-S2 | 200 | 1.3 | 32.5% | 0.86 | -9.93 | -1986 | 4315 | 15.4 |
| Agressivo · consenso dos indicadores · Validação 2026-S1 | 24292 | 134.2 | 31.4% | 0.81 | -8.64 | -209848 | 210149 | 7.1 |
| Agressivo · consenso dos indicadores · Teste 2026-S2 | 21123 | 136.3 | 32.0% | 0.83 | -5.97 | -126117 | 126710 | 6.9 |
| Agressivo · rompimento antecipado · Validação 2026-S1 | 89 | 0.5 | 33.7% | 0.77 | -14.72 | -1310 | 2797 | 7.6 |
| Agressivo · rompimento antecipado · Teste 2026-S2 | 71 | 0.5 | 31.0% | 1.41 | 16.30 | 1157 | 1308 | 8.0 |
| Agressivo · retração em microtendência · Validação 2026-S1 | 786 | 4.3 | 29.0% | 0.81 | -9.18 | -7216 | 7665 | 6.8 |
| Agressivo · retração em microtendência · Teste 2026-S2 | 659 | 4.3 | 33.7% | 0.97 | -1.04 | -687 | 3463 | 6.9 |
| Ultra agressivo · consenso dos indicadores · Validação 2026-S1 | 49033 | 270.9 | 29.3% | 0.79 | -7.21 | -353400 | 353761 | 4.4 |
| Ultra agressivo · consenso dos indicadores · Teste 2026-S2 | 41265 | 266.2 | 30.1% | 0.82 | -4.99 | -205852 | 206178 | 4.5 |
| Ultra agressivo · rompimento antecipado · Validação 2026-S1 | 285 | 1.6 | 29.5% | 0.81 | -9.56 | -2726 | 4435 | 4.6 |
| Ultra agressivo · rompimento antecipado · Teste 2026-S2 | 224 | 1.4 | 28.6% | 0.97 | -1.05 | -236 | 2142 | 4.9 |
| Ultra agressivo · impulso de momentum · Validação 2026-S1 | 635 | 3.5 | 28.7% | 0.78 | -6.97 | -4425 | 5668 | 4.1 |
| Ultra agressivo · impulso de momentum · Teste 2026-S2 | 710 | 4.6 | 25.2% | 0.62 | -11.18 | -7937 | 8130 | 4.0 |
| Ultra agressivo · retração em microtendência · Validação 2026-S1 | 4193 | 23.2 | 23.7% | 0.73 | -8.76 | -36719 | 36950 | 3.6 |
| Ultra agressivo · retração em microtendência · Teste 2026-S2 | 3098 | 20.0 | 26.2% | 0.82 | -4.82 | -14928 | 15568 | 3.7 |
| Ultra agressivo · reversão rápida · Validação 2026-S1 | 137 | 0.8 | 28.5% | 1.22 | 4.60 | 630 | 738 | 3.8 |
| Ultra agressivo · reversão rápida · Teste 2026-S2 | 160 | 1.0 | 32.5% | 1.15 | 2.69 | 431 | 911 | 3.9 |

### Teste fora da amostra com custo maior (slippage e latência)

A latência é aproximada por custo extra: cada dólar a mais representa entrar e sair um pouco pior do que o fechamento do candle.

| Perfil · custo total | Trades | Por dia | Acerto | Profit factor | Expectativa | Lucro líquido | Drawdown máx. | Candles médios |
|---|---|---|---|---|---|---|---|---|---|
| Conservador · US$ 6.4 | 200 | 1.3 | 32.5% | 0.86 | -9.93 | -1986 | 4315 | 15.4 |
| Conservador · US$ 8.4 | 200 | 1.3 | 31.5% | 0.84 | -11.93 | -2386 | 4555 | 15.4 |
| Conservador · US$ 10.4 | 200 | 1.3 | 30.5% | 0.81 | -13.93 | -2786 | 4795 | 15.4 |
| Agressivo · US$ 6.4 | 21853 | 141.0 | 32.0% | 0.84 | -5.75 | -125647 | 126587 | 6.9 |
| Agressivo · US$ 8.4 | 21853 | 141.0 | 31.1% | 0.79 | -7.75 | -169353 | 169983 | 6.9 |
| Agressivo · US$ 10.4 | 21853 | 141.0 | 30.1% | 0.75 | -9.75 | -213059 | 213627 | 6.9 |
| Ultra agressivo · US$ 6.4 | 45457 | 293.3 | 29.8% | 0.82 | -5.03 | -228521 | 228793 | 4.4 |
| Ultra agressivo · US$ 8.4 | 45457 | 293.3 | 28.7% | 0.76 | -7.03 | -319435 | 319680 | 4.4 |
| Ultra agressivo · US$ 10.4 | 45457 | 293.3 | 27.6% | 0.70 | -9.03 | -410349 | 410568 | 4.4 |

### Resultado antes do custo (teste)

Mostra se o gatilho tem alguma vantagem bruta; o custo de US$ 6.4 foi somado de volta.

| Perfil | Trades | Por dia | Acerto | Profit factor | Expectativa | Lucro líquido | Drawdown máx. | Candles médios |
|---|---|---|---|---|---|---|---|---|---|
| Conservador | 200 | 1.3 | 34.5% | 0.95 | -3.53 | -706 | 3547 | 15.4 |
| Agressivo | 21853 | 141.0 | 35.2% | 1.02 | 0.65 | 14212 | 9472 | 6.9 |
| Ultra agressivo | 45457 | 293.3 | 33.8% | 1.06 | 1.37 | 62404 | 9672 | 4.4 |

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
| Agressivo · A+ | 479 | 30.1% | -17.86 | 325 | 34.8% | -2.19 |
| Agressivo · A | 12234 | 31.7% | -11.47 | 10815 | 33.0% | -6.37 |
| Agressivo · B | 77946 | 33.2% | -9.71 | 67853 | 33.4% | -7.03 |
| Ultra agressivo · A+ | 485 | 31.5% | -13.36 | 334 | 33.5% | 2.12 |
| Ultra agressivo · A | 12581 | 31.1% | -9.43 | 11074 | 31.8% | -6.69 |
| Ultra agressivo · B | 93837 | 32.5% | -8.57 | 81553 | 32.5% | -6.53 |
| Ultra agressivo · C | 104784 | 32.9% | -7.71 | 89888 | 32.6% | -5.99 |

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
| 26 | Micro Momentum Hunter | 79219 | 35.1% | -10.14 | 70306 | 34.2% | -7.77 |
| 27 | Rapid Entry Specialist | 41309 | 35.4% | -9.48 | 38888 | 34.8% | -6.39 |
| 28 | Candle Psychology Analyst | 166925 | 35.3% | -9.64 | 154012 | 34.5% | -7.11 |
| 29 | Wick Rejection Hunter | 12875 | 37.7% | -5.14 | 9577 | 37.0% | -5.45 |
| 30 | Micro Breakout Specialist | 27615 | 34.3% | -12.88 | 23997 | 33.2% | -9.27 |
| 31 | Pullback Scalper | 27897 | 34.4% | -13.22 | 23043 | 34.0% | -8.12 |
| 32 | Momentum Exhaustion Detector | 8043 | 38.2% | -2.82 | 7689 | 35.6% | -7.78 |
| 33 | Volume Explosion Analyst | 14666 | 33.7% | -13.17 | 12915 | 33.0% | -10.32 |
| 34 | Buyers vs Sellers Specialist | 224613 | 35.2% | -10.35 | 192667 | 34.4% | -8.78 |
| 35 | Volatility Burst Hunter | 21114 | 34.7% | -10.53 | 20993 | 33.7% | -6.51 |
| 36 | False Breakout Hunter | 16156 | 37.7% | -2.37 | 14180 | 36.7% | -4.02 |
| 37 | Short-Term Trend Continuation | 94720 | 35.1% | -10.48 | 84893 | 34.1% | -8.59 |
| 38 | Mean Reversion Scalper | 19656 | 38.1% | -2.76 | 15585 | 37.0% | -5.77 |
| 39 | Liquidity Sweep Detector | 20784 | 38.7% | -2.78 | 16189 | 38.1% | -4.18 |
| 40 | Precision Exit Specialist | 122923 | 36.7% | -7.46 | 99659 | 36.0% | -6.23 |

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
| tendência fraca, volatilidade baixa, volume abaixo da média | 24263 | 4–11 | 2–17 | 65.0% |
| tendência fraca, volatilidade baixa, volume acima da média | 23747 | 3–11 | 2–16 | 65.2% |
| tendência fraca, volatilidade alta, volume abaixo da média | 18373 | 4–13 | 2–17 | 64.1% |
| tendência fraca, volatilidade alta, volume acima da média | 17397 | 4–12 | 2–17 | 65.5% |
| tendência moderada, volatilidade baixa, volume abaixo da média | 32035 | 3–11 | 2–17 | 66.3% |
| tendência moderada, volatilidade baixa, volume acima da média | 29584 | 3–10 | 2–16 | 67.2% |
| tendência moderada, volatilidade alta, volume abaixo da média | 29074 | 4–13 | 2–17 | 65.4% |
| tendência moderada, volatilidade alta, volume acima da média | 28951 | 3–11 | 2–17 | 66.5% |
| tendência forte, volatilidade baixa, volume abaixo da média | 15653 | 3–10 | 2–16 | 67.3% |
| tendência forte, volatilidade baixa, volume acima da média | 14798 | 3–9 | 2–14 | 68.8% |
| tendência forte, volatilidade alta, volume abaixo da média | 22571 | 4–12 | 2–17 | 66.8% |
| tendência forte, volatilidade alta, volume acima da média | 24898 | 3–10 | 2–16 | 68.1% |

Conferência no teste (78993 sinais): 57.1% das durações reais caíram na faixa "mais provável" e 90.0% no "intervalo esperado".

### Ultra agressivo (recuo 0.97 ATR, máximo 11 candles)

| Condição | Sinais | Mais provável (25–75%) | Intervalo esperado (10–90%) | Terminaram no prejuízo |
|---|---|---|---|---|
| tendência fraca, volatilidade baixa, volume abaixo da média | 96788 | 2–7 | 1–11 | 65.0% |
| tendência fraca, volatilidade baixa, volume acima da média | 51083 | 2–7 | 1–11 | 65.8% |
| tendência fraca, volatilidade alta, volume abaixo da média | 48813 | 3–8 | 2–11 | 64.6% |
| tendência fraca, volatilidade alta, volume acima da média | 26416 | 2–8 | 1–11 | 65.8% |
| tendência moderada, volatilidade baixa, volume abaixo da média | 96004 | 2–7 | 1–11 | 66.5% |
| tendência moderada, volatilidade baixa, volume acima da média | 50993 | 2–7 | 1–10 | 67.4% |
| tendência moderada, volatilidade alta, volume abaixo da média | 71229 | 3–8 | 2–11 | 65.4% |
| tendência moderada, volatilidade alta, volume acima da média | 39860 | 2–7 | 1–11 | 66.5% |
| tendência forte, volatilidade baixa, volume abaixo da média | 43420 | 2–7 | 1–11 | 67.5% |
| tendência forte, volatilidade baixa, volume acima da média | 23411 | 2–6 | 1–10 | 69.0% |
| tendência forte, volatilidade alta, volume abaixo da média | 60981 | 3–8 | 1–11 | 66.7% |
| tendência forte, volatilidade alta, volume acima da média | 34662 | 2–7 | 1–11 | 68.0% |

Conferência no teste (182849 sinais): 60.1% das durações reais caíram na faixa "mais provável" e 97.0% no "intervalo esperado".

## 7. Velocidade

Neste computador de teste: recalcular os indicadores sobre a janela de 500 candles leva 5.9 ms e a decisão completa do motor, por perfil: Conservador 18 µs, Agressivo 16 µs, Ultra agressivo 25 µs. No celular os tempos são maiores; o painel mostra a latência medida em cada análise.

## 8. Oráculo: consenso ponderado e projeção de preço

Consenso = média por famílias de especialistas (cada família vale uma voz, peso de cada especialista limitado a 0,6–1,4 pelo acerto medido). Direção quando passa de ±0.25; forte acima de ±0.5.

| Sinal | Validação: chamadas | Acerto líquido | Expectativa | Teste: chamadas | Acerto líquido | Expectativa |
|---|---|---|---|---|---|---|
| Consenso do Oráculo (qualquer) | 125707 | 35.1% | -10.41 | 113562 | 34.4% | -7.54 |
| Consenso do Oráculo (forte) | 22736 | 34.3% | -11.24 | 20276 | 34.2% | -6.97 |

Projeção: para cada candle em que o consenso toma um lado, mede-se até onde o preço foi a favor nos 10 candles seguintes (máximas e mínimas), antes de andar 1.0 ATR contra. O alvo é a mediana desses movimentos na mesma condição de mercado; a zona é a metade central. Tabela feita só com o treino.

| Condição (treino) | Casos | Alvo (ATR) | Zona (ATR) | Chegou ao alvo antes de invalidar | Candles até o alvo |
|---|---|---|---|---|---|
| tendência fraca, volatilidade baixa, volume abaixo da média, consenso moderado | 33238 | 1.10 | 0.01 a 2.92 | 50.0% | 1 a 4 |
| tendência fraca, volatilidade baixa, volume abaixo da média, consenso forte | 1709 | 1.24 | 0.08 a 3.13 | 50.0% | 1 a 3 |
| tendência fraca, volatilidade baixa, volume acima da média, consenso moderado | 17655 | 0.99 | 0.00 a 2.86 | 50.0% | 1 a 3 |
| tendência fraca, volatilidade baixa, volume acima da média, consenso forte | 7699 | 1.10 | 0.00 a 3.09 | 50.0% | 1 a 3 |
| tendência fraca, volatilidade alta, volume abaixo da média, consenso moderado | 17510 | 1.00 | 0.14 a 2.40 | 50.0% | 1 a 4 |
| tendência fraca, volatilidade alta, volume abaixo da média, consenso forte | 1069 | 1.11 | 0.19 a 2.74 | 50.0% | 1 a 4 |
| tendência fraca, volatilidade alta, volume acima da média, consenso moderado | 9174 | 0.94 | 0.05 a 2.40 | 50.0% | 1 a 3 |
| tendência fraca, volatilidade alta, volume acima da média, consenso forte | 4969 | 0.95 | 0.00 a 2.60 | 50.0% | 1 a 3 |
| tendência moderada, volatilidade baixa, volume abaixo da média, consenso moderado | 33157 | 1.02 | 0.00 a 2.85 | 50.0% | 1 a 3 |
| tendência moderada, volatilidade baixa, volume abaixo da média, consenso forte | 2421 | 1.17 | 0.01 a 3.07 | 50.0% | 1 a 3 |
| tendência moderada, volatilidade baixa, volume acima da média, consenso moderado | 17121 | 0.95 | 0.00 a 2.78 | 50.0% | 1 a 3 |
| tendência moderada, volatilidade baixa, volume acima da média, consenso forte | 9465 | 1.02 | 0.00 a 2.99 | 50.0% | 1 a 3 |
| tendência moderada, volatilidade alta, volume abaixo da média, consenso moderado | 24346 | 0.94 | 0.11 a 2.33 | 50.0% | 1 a 4 |
| tendência moderada, volatilidade alta, volume abaixo da média, consenso forte | 1614 | 1.08 | 0.09 a 2.59 | 50.1% | 1 a 3 |
| tendência moderada, volatilidade alta, volume acima da média, consenso moderado | 13168 | 0.94 | 0.00 a 2.44 | 50.0% | 1 a 3 |
| tendência moderada, volatilidade alta, volume acima da média, consenso forte | 8104 | 0.88 | 0.00 a 2.59 | 50.0% | 1 a 2 |
| tendência forte, volatilidade baixa, volume abaixo da média, consenso moderado | 15061 | 1.02 | 0.00 a 3.08 | 50.0% | 1 a 3 |
| tendência forte, volatilidade baixa, volume abaixo da média, consenso forte | 1123 | 1.36 | 0.00 a 3.69 | 50.0% | 1 a 3 |
| tendência forte, volatilidade baixa, volume acima da média, consenso moderado | 7977 | 0.94 | 0.00 a 2.97 | 50.0% | 1 a 3 |
| tendência forte, volatilidade baixa, volume acima da média, consenso forte | 4773 | 0.88 | 0.00 a 3.14 | 50.0% | 1 a 2 |
| tendência forte, volatilidade alta, volume abaixo da média, consenso moderado | 19290 | 0.93 | 0.09 a 2.30 | 50.0% | 1 a 3 |
| tendência forte, volatilidade alta, volume abaixo da média, consenso forte | 1155 | 1.13 | 0.13 a 2.67 | 50.0% | 1 a 3 |
| tendência forte, volatilidade alta, volume acima da média, consenso moderado | 10934 | 0.88 | 0.00 a 2.40 | 50.0% | 1 a 3 |
| tendência forte, volatilidade alta, volume acima da média, consenso forte | 6725 | 0.73 | 0.00 a 2.60 | 50.0% | 1 a 2 |

| Período | Projeções | Alvo alcançado | Invalidada antes | Chance prevista (média) | Movimento dentro da zona | Erro médio (ATR) | Erro médio (US$) | Distância média ao alvo (US$) | Candles até o alvo (média) |
|---|---|---|---|---|---|---|---|---|---|
| Validação | 125717 | 48.5% | 49.9% | 50.0% | 54.7% | 1.65 | 65.9 | 45.3 | 2.5 |
| Teste | 113568 | 50.0% | 48.3% | 50.0% | 51.9% | 1.87 | 52.7 | 33.9 | 2.5 |

Leitura: "alvo alcançado" perto da chance prevista significa que a probabilidade mostrada é honesta fora da amostra. O alvo é um movimento curto (fração de ATR): alcançá-lo não significa lucro depois do custo de US$ 6.4.

### Independência dos 15 especialistas novos

Para cada um: o especialista com quem mais concorda no período de teste (parcela das chamadas dele em que o outro aponta o mesmo lado). Perto de 100% = repete a mesma análise.

| # | Especialista | Chamadas no teste | Mais parecido com | Concordância |
|---|---|---|---|---|
| 26 | Micro Momentum Hunter | 70313 | Scalper VWAP(5) | 99% |
| 27 | Rapid Entry Specialist | 38893 | Scalper Estocástico(3) | 96% |
| 28 | Candle Psychology Analyst | 154029 | Scalper VWAP(5) | 88% |
| 29 | Wick Rejection Hunter | 9578 | Scalper de Pavio | 89% |
| 30 | Micro Breakout Specialist | 23999 | Scalper Micro-rompimento | 100% |
| 31 | Pullback Scalper | 23046 | Scalper Estocástico(3) | 91% |
| 32 | Momentum Exhaustion Detector | 7689 | Precision Exit Specialist | 34% |
| 33 | Volume Explosion Analyst | 12916 | Scalper Estocástico(3) | 83% |
| 34 | Buyers vs Sellers Specialist | 192694 | Scalper de Fluxo(2) | 70% |
| 35 | Volatility Burst Hunter | 20994 | Scalper VWAP(5) | 91% |
| 36 | False Breakout Hunter | 14183 | Precision Exit Specialist | 92% |
| 37 | Short-Term Trend Continuation | 84899 | Scalper EMA 2/5 | 99% |
| 38 | Mean Reversion Scalper | 15589 | Precision Exit Specialist | 83% |
| 39 | Liquidity Sweep Detector | 16190 | Liquidez | 90% |
| 40 | Precision Exit Specialist | 99678 | Scalper Estocástico(3) | 77% |
