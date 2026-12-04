# Laboratório das salas de operação

Dados reais Binance BTCUSDT M1, 2024-12-31 a 2026-12-02 (1010880 candles). Custo por operação: US$ 6.4 por 1 BTC. Escolha das durações: 2024-12-31 a 2026-02-25. Teste, nunca usado na escolha: 2026-02-25 a 2026-12-02.
Cada candle fechado é uma leitura. No aplicativo as salas também leem o candle em formação, o que não está medido aqui.

## 1. Duração por combinação de salas

Entrada no candle em que as salas tomam um lado; saída depois de 1, 2 ou 5 candles. Expectativa em US$ por operação a 1 BTC, depois do custo. A duração escolhida é a de maior expectativa no período de escolha (mínimo de 200 casos).

| Combinação | Casos (escolha) | 1 min | 2 min | 5 min | Escolhida | Teste: casos | Teste: acerto líquido | Teste: expectativa |
|---|---|---|---|---|---|---|---|---|
| Impulso a favor, Reversão a favor, Tendência contra | 1025 | -1.84 | 1.37 | 1.23 | 2 min | 883 | 42.8% | -2.96 |
| Impulso a favor, Reversão neutra, Tendência neutra | 20901 | -4.40 | -4.02 | -3.87 | 5 min | 14754 | 44.7% | -5.77 |
| Impulso neutra, Reversão a favor, Tendência neutra | 1903 | -4.55 | -4.82 | -2.45 | 5 min | 1420 | 44.9% | -4.83 |
| Impulso a favor, Reversão a favor, Tendência neutra | 214 | -1.15 | -7.35 | -5.16 | 1 min | 237 | 38.8% | -7.03 |
| Impulso a favor, Reversão contra, Tendência a favor | 23808 | -5.23 | -5.44 | -5.83 | 1 min | 15957 | 36.5% | -5.19 |
| Impulso neutra, Reversão neutra, Tendência a favor | 26633 | -5.93 | -6.09 | -5.97 | 1 min | 17854 | 37.4% | -5.39 |
| Impulso a favor, Reversão neutra, Tendência a favor | 24745 | -4.06 | -3.84 | -3.56 | 5 min | 17358 | 44.0% | -5.40 |
| Impulso contra, Reversão a favor, Tendência a favor | 7645 | -5.52 | -5.45 | -4.54 | 5 min | 4975 | 45.7% | -5.27 |
| Impulso neutra, Reversão a favor, Tendência a favor | 1618 | -1.66 | -1.34 | -4.62 | 2 min | 1093 | 43.2% | -4.48 |
| Impulso a favor, Reversão a favor, Tendência a favor | 297 | -3.68 | -4.56 | 4.95 | 5 min | 289 | 44.6% | -3.90 |

## 2. A máquina de alertas no período de teste

Mesma regra do aplicativo: um alerta de entrada por mudança de lado; FECHE A OPERAÇÃO no stop, no alvo ou no fim do tempo.

| Grupo | Operações | Por dia | Acerto líquido | Profit factor | Expectativa | Expectativa antes do custo |
|---|---|---|---|---|---|---|
| Todos os alertas | 66762 | 237.8 | 37.9% | 0.78 | -4.10 | 2.30 |
| SCALP RÁPIDO (1 MIN) | 32475 | 115.7 | 36.2% | 0.67 | -4.69 | 1.71 |
| FAÇA 2 MINUTOS DE SCALP | 1746 | 6.2 | 41.8% | 0.86 | -2.35 | 4.05 |
| SCALP LONGO — 5 MINUTOS | 32541 | 115.9 | 39.4% | 0.85 | -3.61 | 2.79 |
| Fechou pelo tempo | 35039 | 124.8 | 44.3% | 1.24 | 2.30 | 8.70 |
| Fechou pela virada das salas | 0 | – | – | – | – | – |
| Fechou no alvo | 9946 | 35.4 | 98.3% | 1250.56 | 56.36 | 62.76 |
| Fechou no stop | 21777 | 77.6 | 0.0% | 0.00 | -42.02 | -35.62 |

### Saída por preço: alvo e stop em múltiplos do ATR

Stop conferido antes do alvo dentro do mesmo candle. A variante usada no aplicativo é a de maior expectativa no período de escolha: alvo 2.0 ATR, stop 1.0 ATR (0 = sem saída por preço).

| Alvo (ATR) | Stop (ATR) | Escolha: expectativa | Teste: operações | Teste: acerto líquido | Teste: expectativa |
|---|---|---|---|---|---|
| 0.0 | 0.0 | -3.93 | 71064 | 36.2% | -5.16 |
| 0.75 | 0.75 | -6.29 | 73946 | 40.9% | -6.45 |
| 1.0 | 1.0 | -5.91 | 73296 | 40.4% | -6.29 |
| 1.5 | 1.0 | -4.07 | 72827 | 37.4% | -5.12 |
| 2.0 | 1.0 | -3.00 | 72522 | 35.9% | -4.43 |
| 1.0 | 1.5 | -7.18 | 72853 | 41.8% | -7.24 |
| 2.0 | 2.0 | -5.21 | 71802 | 37.4% | -5.98 |
| 3.0 | 1.5 | -3.40 | 71738 | 36.0% | -4.78 |

### Fechar na virada das salas e reentrar no mesmo lado

Com alvo 2.0 ATR e stop 1.0 ATR. Usada no aplicativo (maior expectativa na escolha): não fecha na virada, não reentra no mesmo lado. No laboratório a virada é vista de candle em candle; no aplicativo ela precisa durar 10 s, o que não está medido.

| Fecha na virada | Reentra no mesmo lado | Escolha: expectativa | Teste: operações por dia | Teste: acerto líquido | Teste: expectativa | Teste: resultado por dia |
|---|---|---|---|---|---|---|
| sim | não | -3.00 | 258.3 | 35.9% | -4.43 | -1144 |
| não | não | -2.57 | 237.8 | 37.9% | -4.10 | -976 |
| sim | sim | -4.49 | 826.1 | 35.8% | -5.15 | -4256 |
| não | sim | -4.42 | 801.7 | 36.4% | -5.07 | -4065 |

### Volatilidade na entrada (ATR de 14 candles, em US$)

Faixas pelos quartis do período de escolha: 26.9 / 43.9 / 70.3. A faixa mais alta foi a melhor na escolha: entradas com ATR a partir de 70.3 recebem o selo SINAL FORTE.

| Faixa de ATR | Escolha: expectativa | Teste: operações | Teste: acerto líquido | Teste: expectativa | Teste: antes do custo |
|---|---|---|---|---|---|
| baixa | -3.13 | 28032 | 34.0% | -4.41 | 1.99 |
| média-baixa | -2.55 | 19145 | 39.5% | -4.02 | 2.38 |
| média-alta | -2.56 | 12713 | 41.2% | -4.35 | 2.05 |
| alta | -2.06 | 6872 | 43.3% | -2.61 | 3.79 |

Volatilidade extrema: só as entradas acima do percentil indicado do período de escolha. Serve para responder se existe alguma faixa em que o movimento paga o custo.

| ATR mínimo (percentil da escolha) | Escolha: expectativa | Teste: operações | Teste: por dia | Teste: acerto líquido | Teste: expectativa | Teste: antes do custo |
|---|---|---|---|---|---|---|
| 110.0 (p90) | -2.78 | 1656 | 5.9 | 45.0% | -0.90 | 5.50 |
| 142.4 (p95) | -6.29 | 608 | 2.2 | 47.4% | 2.11 | 8.51 |
| 187.5 (p98) | -17.35 | 149 | 0.5 | 43.6% | -3.11 | 3.29 |
| 227.7 (p99) | -20.29 | 54 | 0.2 | 42.6% | -15.04 | -8.64 |

Leitura: nenhuma faixa de volatilidade paga o custo de forma consistente. Onde o teste saiu positivo a escolha foi negativa, com poucas operações: é ruído.

## 3. Cada trader no período de teste

Chamada = candle em que o trader toma um lado que não tinha no candle anterior. Resultado segurando 2 candles, depois do custo.

| Trader | Sala | Estilo | Regra | Chamadas | Acerto líquido | Expectativa |
|---|---|---|---|---|---|---|
| I-01 | Impulso | Rompimento de máxima/mínima | 3 candles | 94735 | 40.5% | -6.32 |
| I-02 | Impulso | Rompimento de máxima/mínima | 5 candles | 74754 | 40.1% | -6.42 |
| I-03 | Impulso | Rompimento de máxima/mínima | 8 candles | 58932 | 39.9% | -6.32 |
| I-04 | Impulso | Rompimento de máxima/mínima | 12 candles | 47562 | 39.5% | -6.65 |
| I-05 | Impulso | Rompimento de máxima/mínima | 20 candles | 35478 | 39.4% | -6.66 |
| I-06 | Impulso | Momentum | 1 candles, acima de 0,5 ATR·√n | 152602 | 41.6% | -5.71 |
| I-07 | Impulso | Momentum | 2 candles, acima de 0,5 ATR·√n | 109485 | 40.7% | -6.32 |
| I-08 | Impulso | Momentum | 3 candles, acima de 0,5 ATR·√n | 89378 | 40.6% | -6.41 |
| I-09 | Impulso | Momentum | 5 candles, acima de 0,5 ATR·√n | 69650 | 40.2% | -6.27 |
| I-10 | Impulso | Momentum | 8 candles, acima de 0,5 ATR·√n | 56066 | 39.9% | -6.29 |
| I-11 | Impulso | Cruzamento de médias | EMA 2/5 | 112704 | 41.4% | -5.92 |
| I-12 | Impulso | Cruzamento de médias | EMA 3/8 | 89159 | 41.2% | -5.86 |
| I-13 | Impulso | Cruzamento de médias | EMA 5/13 | 67448 | 40.8% | -5.90 |
| I-14 | Impulso | Cruzamento de médias | EMA 8/21 | 51857 | 40.7% | -6.21 |
| I-15 | Impulso | Cruzamento de médias | EMA 13/34 | 39511 | 40.8% | -6.11 |
| I-16 | Impulso | Candle de força | corpo acima de 0.6 ATR, fechando na ponta | 125786 | 41.5% | -5.61 |
| I-17 | Impulso | Candle de força | corpo acima de 0.8 ATR, fechando na ponta | 100438 | 41.0% | -5.69 |
| I-18 | Impulso | Candle de força | corpo acima de 1.0 ATR, fechando na ponta | 77363 | 40.4% | -5.89 |
| I-19 | Impulso | Candle de força | corpo acima de 1.3 ATR, fechando na ponta | 50345 | 39.5% | -6.12 |
| I-20 | Impulso | Candle de força | corpo acima de 1.6 ATR, fechando na ponta | 32372 | 38.4% | -6.23 |
| I-21 | Impulso | Fluxo agressor | 1 candles, 58% de um lado e preço a favor | 160454 | 41.5% | -5.80 |
| I-22 | Impulso | Fluxo agressor | 2 candles, 58% de um lado e preço a favor | 107502 | 40.3% | -6.36 |
| I-23 | Impulso | Fluxo agressor | 3 candles, 58% de um lado e preço a favor | 83306 | 40.0% | -6.68 |
| I-24 | Impulso | Fluxo agressor | 5 candles, 58% de um lado e preço a favor | 60303 | 39.5% | -7.00 |
| I-25 | Impulso | Fluxo agressor | 8 candles, 58% de um lado e preço a favor | 43914 | 39.6% | -6.63 |
| I-26 | Impulso | Surto de volume | volume 1.5× a média de 20 | 59071 | 39.9% | -6.95 |
| I-27 | Impulso | Surto de volume | volume 2.0× a média de 20 | 38691 | 39.2% | -7.53 |
| I-28 | Impulso | Surto de volume | volume 2.5× a média de 20 | 27420 | 38.4% | -8.09 |
| I-29 | Impulso | Surto de volume | volume 3.0× a média de 20 | 20342 | 37.8% | -8.61 |
| I-30 | Impulso | Surto de volume | volume 4.0× a média de 20 | 12849 | 36.7% | -9.85 |
| I-31 | Impulso | Sequência de continuação | 2 fechamentos seguidos | 98313 | 41.3% | -6.24 |
| I-32 | Impulso | Sequência de continuação | 3 fechamentos seguidos | 48329 | 41.3% | -6.47 |
| I-33 | Impulso | Sequência de continuação | 4 fechamentos seguidos | 23497 | 40.2% | -6.77 |
| I-34 | Impulso | Sequência de continuação | 5 fechamentos seguidos | 11436 | 39.6% | -7.53 |
| I-35 | Impulso | Sequência de continuação | 6 fechamentos seguidos | 5468 | 40.0% | -7.74 |
| I-36 | Impulso | Inclinação curta | regressão de 5 candles acima de 0,08 ATR por candle | 82116 | 40.8% | -6.29 |
| I-37 | Impulso | Inclinação curta | regressão de 8 candles acima de 0,08 ATR por candle | 51546 | 40.1% | -6.28 |
| I-38 | Impulso | Inclinação curta | regressão de 12 candles acima de 0,08 ATR por candle | 34123 | 40.3% | -6.35 |
| I-39 | Impulso | Inclinação curta | regressão de 20 candles acima de 0,08 ATR por candle | 20349 | 40.0% | -6.53 |
| I-40 | Impulso | Inclinação curta | regressão de 30 candles acima de 0,08 ATR por candle | 13575 | 40.0% | -6.51 |
| I-41 | Impulso | Saída de compressão | faixa de 5 candles menor que 2 ATR, rompida | 35626 | 40.6% | -6.33 |
| I-42 | Impulso | Saída de compressão | faixa de 8 candles menor que 2 ATR, rompida | 8163 | 40.0% | -6.43 |
| I-43 | Impulso | Saída de compressão | faixa de 12 candles menor que 2 ATR, rompida | 504 | 37.5% | -3.78 |
| I-44 | Impulso | Saída de compressão | faixa de 16 candles menor que 2 ATR, rompida | 87 | 27.6% | -8.65 |
| I-45 | Impulso | Saída de compressão | faixa de 24 candles menor que 2 ATR, rompida | 25 | 24.0% | 0.54 |
| I-46 | Impulso | Perpétuo na frente | futuro perpétuo adiantado em 1 candles | 124785 | 43.1% | -3.27 |
| I-47 | Impulso | Perpétuo na frente | futuro perpétuo adiantado em 2 candles | 103716 | 43.2% | -3.14 |
| I-48 | Impulso | Perpétuo na frente | futuro perpétuo adiantado em 3 candles | 102568 | 43.4% | -3.04 |
| I-49 | Impulso | Perpétuo na frente | futuro perpétuo adiantado em 5 candles | 101193 | 43.3% | -3.11 |
| I-50 | Impulso | Perpétuo na frente | futuro perpétuo adiantado em 8 candles | 100827 | 43.3% | -3.09 |
| R-01 | Reversão | RSI no extremo | RSI(2) abaixo de 10 ou acima de 90 | 114839 | 41.6% | -6.56 |
| R-02 | Reversão | RSI no extremo | RSI(3) abaixo de 15 ou acima de 85 | 79144 | 42.2% | -6.29 |
| R-03 | Reversão | RSI no extremo | RSI(5) abaixo de 20 ou acima de 80 | 51209 | 42.5% | -6.56 |
| R-04 | Reversão | RSI no extremo | RSI(7) abaixo de 25 ou acima de 75 | 42885 | 42.9% | -6.66 |
| R-05 | Reversão | RSI no extremo | RSI(9) abaixo de 30 ou acima de 70 | 41432 | 43.1% | -6.67 |
| R-06 | Reversão | Desvio da média | 2 desvios da média de 10 | 27299 | 44.9% | -6.13 |
| R-07 | Reversão | Desvio da média | 2 desvios da média de 15 | 25783 | 45.0% | -6.36 |
| R-08 | Reversão | Desvio da média | 2 desvios da média de 20 | 23702 | 45.4% | -6.41 |
| R-09 | Reversão | Desvio da média | 2 desvios da média de 30 | 20312 | 45.4% | -6.66 |
| R-10 | Reversão | Desvio da média | 2 desvios da média de 45 | 16933 | 45.7% | -6.54 |
| R-11 | Reversão | Estocástico no extremo | 5 candles, abaixo de 10 ou acima de 90 | 81896 | 42.3% | -7.00 |
| R-12 | Reversão | Estocástico no extremo | 8 candles, abaixo de 10 ou acima de 90 | 66179 | 42.7% | -7.10 |
| R-13 | Reversão | Estocástico no extremo | 14 candles, abaixo de 10 ou acima de 90 | 51584 | 43.7% | -6.46 |
| R-14 | Reversão | Estocástico no extremo | 21 candles, abaixo de 10 ou acima de 90 | 42878 | 43.9% | -6.53 |
| R-15 | Reversão | Estocástico no extremo | 34 candles, abaixo de 10 ou acima de 90 | 34193 | 44.7% | -6.61 |
| R-16 | Reversão | Pavio de rejeição | pavio de 50% do candle no extremo de 5 | 27473 | 45.5% | -3.93 |
| R-17 | Reversão | Pavio de rejeição | pavio de 55% do candle no extremo de 5 | 23121 | 45.3% | -3.59 |
| R-18 | Reversão | Pavio de rejeição | pavio de 60% do candle no extremo de 5 | 18982 | 45.1% | -3.66 |
| R-19 | Reversão | Pavio de rejeição | pavio de 65% do candle no extremo de 5 | 15359 | 45.1% | -3.61 |
| R-20 | Reversão | Pavio de rejeição | pavio de 70% do candle no extremo de 5 | 12168 | 45.0% | -3.53 |
| R-21 | Reversão | Varredura de liquidez | fura o extremo de 5 candles e volta | 48423 | 44.8% | -4.90 |
| R-22 | Reversão | Varredura de liquidez | fura o extremo de 10 candles e volta | 34594 | 45.6% | -4.38 |
| R-23 | Reversão | Varredura de liquidez | fura o extremo de 15 candles e volta | 28177 | 46.0% | -4.11 |
| R-24 | Reversão | Varredura de liquidez | fura o extremo de 20 candles e volta | 24215 | 46.3% | -3.95 |
| R-25 | Reversão | Varredura de liquidez | fura o extremo de 30 candles e volta | 19474 | 46.3% | -3.95 |
| R-26 | Reversão | Sequência esgotada | 4 ou mais fechamentos seguidos | 23497 | 44.3% | -6.03 |
| R-27 | Reversão | Sequência esgotada | 5 ou mais fechamentos seguidos | 11436 | 45.5% | -5.27 |
| R-28 | Reversão | Sequência esgotada | 6 ou mais fechamentos seguidos | 5468 | 45.7% | -5.06 |
| R-29 | Reversão | Sequência esgotada | 7 ou mais fechamentos seguidos | 2620 | 46.1% | -5.94 |
| R-30 | Reversão | Sequência esgotada | 8 ou mais fechamentos seguidos | 1251 | 45.2% | -6.49 |
| R-31 | Reversão | Distância do VWAP | VWAP de 15 candles, a mais de 1,5 ATR | 43188 | 43.2% | -6.79 |
| R-32 | Reversão | Distância do VWAP | VWAP de 30 candles, a mais de 1,5 ATR | 36252 | 43.4% | -6.83 |
| R-33 | Reversão | Distância do VWAP | VWAP de 45 candles, a mais de 1,5 ATR | 31445 | 43.0% | -7.42 |
| R-34 | Reversão | Distância do VWAP | VWAP de 60 candles, a mais de 1,5 ATR | 28003 | 42.8% | -7.30 |
| R-35 | Reversão | Distância do VWAP | VWAP de 90 candles, a mais de 1,5 ATR | 23314 | 42.4% | -7.58 |
| R-36 | Reversão | Reentrada na banda | Bollinger 10: fechou fora e voltou | 14146 | 44.5% | -4.98 |
| R-37 | Reversão | Reentrada na banda | Bollinger 14: fechou fora e voltou | 14863 | 44.3% | -5.05 |
| R-38 | Reversão | Reentrada na banda | Bollinger 20: fechou fora e voltou | 14665 | 44.3% | -5.07 |
| R-39 | Reversão | Reentrada na banda | Bollinger 30: fechou fora e voltou | 13631 | 43.8% | -5.29 |
| R-40 | Reversão | Reentrada na banda | Bollinger 40: fechou fora e voltou | 12778 | 43.6% | -5.89 |
| R-41 | Reversão | Divergência de fluxo | novo extremo de 3 candles com agressão contrária | 42875 | 43.2% | -5.81 |
| R-42 | Reversão | Divergência de fluxo | novo extremo de 5 candles com agressão contrária | 31979 | 43.4% | -5.77 |
| R-43 | Reversão | Divergência de fluxo | novo extremo de 8 candles com agressão contrária | 23641 | 43.6% | -5.67 |
| R-44 | Reversão | Divergência de fluxo | novo extremo de 12 candles com agressão contrária | 18153 | 44.0% | -5.25 |
| R-45 | Reversão | Divergência de fluxo | novo extremo de 20 candles com agressão contrária | 12727 | 44.0% | -5.20 |
| R-46 | Reversão | Clímax de volume | volume 2.5× a média após esticão de 1 ATR | 14506 | 46.3% | -5.33 |
| R-47 | Reversão | Clímax de volume | volume 3.0× a média após esticão de 1 ATR | 11205 | 47.3% | -5.03 |
| R-48 | Reversão | Clímax de volume | volume 3.5× a média após esticão de 1 ATR | 8980 | 47.8% | -4.04 |
| R-49 | Reversão | Clímax de volume | volume 4.0× a média após esticão de 1 ATR | 7421 | 48.4% | -3.98 |
| R-50 | Reversão | Clímax de volume | volume 5.0× a média após esticão de 1 ATR | 5275 | 49.6% | -3.86 |
| T-01 | Tendência | Lado da média lenta | EMA 20 subindo/caindo com o preço do mesmo lado | 38607 | 40.8% | -6.01 |
| T-02 | Tendência | Lado da média lenta | EMA 30 subindo/caindo com o preço do mesmo lado | 31750 | 40.6% | -6.21 |
| T-03 | Tendência | Lado da média lenta | EMA 50 subindo/caindo com o preço do mesmo lado | 24529 | 40.7% | -6.41 |
| T-04 | Tendência | Lado da média lenta | EMA 80 subindo/caindo com o preço do mesmo lado | 19107 | 41.2% | -6.01 |
| T-05 | Tendência | Lado da média lenta | EMA 120 subindo/caindo com o preço do mesmo lado | 15923 | 41.3% | -5.94 |
| T-06 | Tendência | Pullback na média | toca a EMA 8 e fecha a favor | 60441 | 41.6% | -5.87 |
| T-07 | Tendência | Pullback na média | toca a EMA 13 e fecha a favor | 40170 | 41.8% | -5.44 |
| T-08 | Tendência | Pullback na média | toca a EMA 21 e fecha a favor | 28184 | 42.1% | -5.79 |
| T-09 | Tendência | Pullback na média | toca a EMA 34 e fecha a favor | 20608 | 42.3% | -5.75 |
| T-10 | Tendência | Pullback na média | toca a EMA 55 e fecha a favor | 15361 | 42.6% | -5.20 |
| T-11 | Tendência | Eficiência do movimento | 10 candles, eficiência acima de 0,35 | 41472 | 40.4% | -6.15 |
| T-12 | Tendência | Eficiência do movimento | 15 candles, eficiência acima de 0,35 | 27782 | 40.4% | -5.75 |
| T-13 | Tendência | Eficiência do movimento | 20 candles, eficiência acima de 0,35 | 19985 | 39.2% | -6.89 |
| T-14 | Tendência | Eficiência do movimento | 30 candles, eficiência acima de 0,35 | 11017 | 38.8% | -7.09 |
| T-15 | Tendência | Eficiência do movimento | 45 candles, eficiência acima de 0,35 | 4961 | 38.7% | -7.43 |
| T-16 | Tendência | Canal de Donchian | 20 candles, terço de cima ou de baixo | 47405 | 40.7% | -6.06 |
| T-17 | Tendência | Canal de Donchian | 30 candles, terço de cima ou de baixo | 38598 | 41.1% | -5.70 |
| T-18 | Tendência | Canal de Donchian | 45 candles, terço de cima ou de baixo | 31420 | 41.2% | -5.54 |
| T-19 | Tendência | Canal de Donchian | 60 candles, terço de cima ou de baixo | 27193 | 41.1% | -5.59 |
| T-20 | Tendência | Canal de Donchian | 90 candles, terço de cima ou de baixo | 22272 | 41.1% | -5.79 |
| T-21 | Tendência | Lado do VWAP | VWAP de 30 candles inclinado, preço do mesmo lado | 29820 | 41.1% | -5.61 |
| T-22 | Tendência | Lado do VWAP | VWAP de 45 candles inclinado, preço do mesmo lado | 24953 | 40.4% | -6.07 |
| T-23 | Tendência | Lado do VWAP | VWAP de 60 candles inclinado, preço do mesmo lado | 21961 | 40.5% | -6.17 |
| T-24 | Tendência | Lado do VWAP | VWAP de 90 candles inclinado, preço do mesmo lado | 18529 | 40.8% | -5.80 |
| T-25 | Tendência | Lado do VWAP | VWAP de 120 candles inclinado, preço do mesmo lado | 16533 | 40.8% | -5.89 |
| T-26 | Tendência | Fluxo acumulado | 10 candles, 53% de um lado e preço a favor | 45834 | 39.9% | -6.91 |
| T-27 | Tendência | Fluxo acumulado | 15 candles, 53% de um lado e preço a favor | 35796 | 40.1% | -6.66 |
| T-28 | Tendência | Fluxo acumulado | 20 candles, 53% de um lado e preço a favor | 29957 | 39.9% | -6.85 |
| T-29 | Tendência | Fluxo acumulado | 30 candles, 53% de um lado e preço a favor | 23202 | 39.4% | -6.78 |
| T-30 | Tendência | Fluxo acumulado | 45 candles, 53% de um lado e preço a favor | 17965 | 39.9% | -6.45 |
| T-31 | Tendência | Inclinação longa | regressão de 20 candles acima de 0,04 ATR por candle | 21273 | 40.5% | -6.52 |
| T-32 | Tendência | Inclinação longa | regressão de 30 candles acima de 0,04 ATR por candle | 14195 | 39.5% | -6.76 |
| T-33 | Tendência | Inclinação longa | regressão de 45 candles acima de 0,04 ATR por candle | 9547 | 39.8% | -6.91 |
| T-34 | Tendência | Inclinação longa | regressão de 60 candles acima de 0,04 ATR por candle | 7406 | 39.7% | -6.43 |
| T-35 | Tendência | Inclinação longa | regressão de 90 candles acima de 0,04 ATR por candle | 5616 | 38.6% | -7.14 |
| T-36 | Tendência | Diferença de médias crescendo | EMA 5/13 | 76118 | 40.6% | -6.00 |
| T-37 | Tendência | Diferença de médias crescendo | EMA 8/21 | 58352 | 40.3% | -6.28 |
| T-38 | Tendência | Diferença de médias crescendo | EMA 12/26 | 48563 | 40.3% | -6.33 |
| T-39 | Tendência | Diferença de médias crescendo | EMA 15/35 | 42210 | 40.0% | -6.53 |
| T-40 | Tendência | Diferença de médias crescendo | EMA 20/50 | 35550 | 40.3% | -6.23 |
| T-41 | Tendência | Continuação a favor | rompe o candle anterior a favor da EMA 13 | 81403 | 40.4% | -5.93 |
| T-42 | Tendência | Continuação a favor | rompe o candle anterior a favor da EMA 21 | 78686 | 40.4% | -6.02 |
| T-43 | Tendência | Continuação a favor | rompe o candle anterior a favor da EMA 34 | 76546 | 40.2% | -6.25 |
| T-44 | Tendência | Continuação a favor | rompe o candle anterior a favor da EMA 55 | 74913 | 40.3% | -6.08 |
| T-45 | Tendência | Continuação a favor | rompe o candle anterior a favor da EMA 89 | 73566 | 40.5% | -5.92 |
| T-46 | Tendência | Momentum longo | 10 candles, acima de 0,5 ATR·√n | 50513 | 40.0% | -6.35 |
| T-47 | Tendência | Momentum longo | 15 candles, acima de 0,5 ATR·√n | 42241 | 40.0% | -6.21 |
| T-48 | Tendência | Momentum longo | 20 candles, acima de 0,5 ATR·√n | 36930 | 39.9% | -5.95 |
| T-49 | Tendência | Momentum longo | 30 candles, acima de 0,5 ATR·√n | 30886 | 40.2% | -5.99 |
| T-50 | Tendência | Momentum longo | 45 candles, acima de 0,5 ATR·√n | 25625 | 39.9% | -6.00 |

## 4. Equipe inteira (150 traders) por maioria simples, período de teste

Lado = vantagem de 4 votos ou mais. Sinal = candle em que o lado muda. A equipe teve lado em 93.2% das leituras.

| Segurar | Sinais | Acerto líquido | Expectativa | Antes do custo |
|---|---|---|---|---|
| 1 min | 59384 | 38.5% | -4.99 | 1.41 |
| 2 min | 59384 | 41.6% | -5.39 | 1.01 |
| 5 min | 59384 | 44.3% | -5.58 | 0.82 |

Mesmos sinais com o plano da tela (alvo de 2.0 ATR, stop de 1.0 ATR, saída na virada da equipe ou em 5 min; candle fechado, stop e alvo sem derrapagem):

| Sinais | Acerto líquido | Expectativa | Antes do custo | No alvo | No stop | Na virada |
|---|---|---|---|---|---|---|
| 59384 | 33.9% | -4.43 | 1.97 | 22.7% | 32.8% | 29.9% |

## 5. Swing trade: a mesma equipe em candles de 1 hora, período de teste

Candles de 1 hora montados dos mesmos dados. Nenhuma escolha de parâmetro foi feita para o swing. A equipe teve lado em 93.1% das leituras.

| Segurar | Sinais | Acerto líquido | Expectativa | Antes do custo |
|---|---|---|---|---|
| 4 h | 930 | 48.0% | -9.91 | -3.51 |
| 12 h | 930 | 47.4% | -20.32 | -13.92 |
| 24 h | 930 | 50.5% | 9.08 | 15.48 |

## 6. Hora do dia, custo, dias e stop realista (máquina de alertas)

"Bruto" é o resultado médio por operação antes de qualquer custo, em US$ por 1 BTC: é também o custo máximo que a operação paga (ponto de equilíbrio). No total: seleção 3.83, teste 2.30. Com o custo suposto de 6.40 perde; só passaria a ganhar com custo total abaixo do bruto.

| Hora UTC | Op. seleção | Bruto seleção | Op. teste | Bruto teste | Líquido teste a 2,00 | a 3,00 | a 4,00 | a 6.40 |
|---|---|---|---|---|---|---|---|---|
| 00 | 3988 | 5.41 | 2835 | 2.27 | 0.27 | -0.73 | -1.73 | -4.13 |
| 01 | 4032 | 3.84 | 2760 | 2.77 | 0.77 | -0.23 | -1.23 | -3.63 |
| 02 | 4010 | 3.94 | 2719 | 3.06 | 1.06 | 0.06 | -0.94 | -3.34 |
| 03 | 3971 | 4.79 | 2735 | 3.22 | 1.22 | 0.22 | -0.78 | -3.18 |
| 04 | 4140 | 3.44 | 2849 | 2.15 | 0.15 | -0.85 | -1.85 | -4.25 |
| 05 | 4114 | 3.29 | 2742 | 2.11 | 0.11 | -0.89 | -1.89 | -4.29 |
| 06 | 4067 | 2.67 | 2817 | 1.55 | -0.45 | -1.45 | -2.45 | -4.85 |
| 07 | 4033 | 2.30 | 2814 | 2.09 | 0.09 | -0.91 | -1.91 | -4.31 |
| 08 | 4148 | 4.04 | 2744 | 1.46 | -0.54 | -1.54 | -2.54 | -4.94 |
| 09 | 4030 | 4.32 | 2745 | 2.47 | 0.47 | -0.53 | -1.53 | -3.93 |
| 10 | 4259 | 3.22 | 2852 | 2.11 | 0.11 | -0.89 | -1.89 | -4.29 |
| 11 | 4132 | 3.61 | 2810 | 1.56 | -0.44 | -1.44 | -2.44 | -4.84 |
| 12 | 4246 | 1.27 | 2814 | 1.43 | -0.57 | -1.57 | -2.57 | -4.97 |
| 13 | 4134 | 2.63 | 2704 | 2.66 | 0.66 | -0.34 | -1.34 | -3.74 |
| 14 | 3898 | 2.87 | 2604 | 4.29 | 2.29 | 1.29 | 0.29 | -2.11 |
| 15 | 3913 | 3.99 | 2562 | 4.01 | 2.01 | 1.01 | 0.01 | -2.39 |
| 16 | 4039 | 4.08 | 2791 | 3.07 | 1.07 | 0.07 | -0.93 | -3.33 |
| 17 | 3947 | 3.53 | 2719 | 2.28 | 0.28 | -0.72 | -1.72 | -4.12 |
| 18 | 4139 | 4.68 | 2848 | 1.67 | -0.33 | -1.33 | -2.33 | -4.73 |
| 19 | 4054 | 5.19 | 2917 | 0.85 | -1.15 | -2.15 | -3.15 | -5.55 |
| 20 | 4023 | 3.91 | 2880 | 1.08 | -0.92 | -1.92 | -2.92 | -5.32 |
| 21 | 3998 | 6.30 | 2884 | 3.00 | 1.00 | -0.00 | -1.00 | -3.40 |
| 22 | 4084 | 4.54 | 2846 | 2.60 | 0.60 | -0.40 | -1.40 | -3.80 |
| 23 | 4089 | 4.15 | 2771 | 1.81 | -0.19 | -1.19 | -2.19 | -4.59 |

Horas com bruto acima de US$ 3,00 nos DOIS períodos: 02h, 03h, 15h, 16h. O corte de 3,00 é fraco (a média da seleção já passa dele) e, com 24 cortes, horas boas por acaso são esperadas. Bruto no teste dessas horas: 3.06 a 4.01. Nenhuma hora paga 6.40. Não é filtro de horário.

### Dia a dia no teste (custo de 6.40)

| Dias | Dias com perda | Pior dia | Dia mediano | Melhor dia | Maior sequência de perdas seguidas |
|---|---|---|---|---|---|
| 281 | 89.0% | -3670.27 | -1071.11 | 1976.96 | 67 operações |

Valores em US$ por 1 BTC seguindo todos os alertas do dia; no lote 0,01 divida por 100. A sequência de perdas é em boa parte efeito do custo: em mercado parado o alvo fica menor que 6.40 e toda operação perde, com qualquer leitura.

### Stop fora do nível exato

O laboratório fecha o stop exatamente no nível. Dois cenários com os mesmos 66762 alertas (21777 fecharam no stop):

| Saída no stop | Bruto médio | Líquido a 6.40 |
|---|---|---|
| Exata no nível (o que o laboratório faz) | 2.30 | -4.10 |
| No fechamento do candle que tocou o stop, sempre (melhor ou pior) | -0.60 | -7.00 |
| No fechamento só quando é pior (16039 operações) | -2.23 | -8.63 |

Nenhum dos dois é um limite: a saída real pode ser pior que o fechamento (o extremo do candle) e o aplicativo avisa no toque do preço, não no fechamento. A terceira linha é um cenário pessimista de um lado só. Servem para mostrar quanto do bruto depende de sair exatamente no stop.
