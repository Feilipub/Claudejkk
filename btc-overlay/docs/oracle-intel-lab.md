# ORÁCULO 4.0 — laboratório de reversões, alvos, tempo, cenários e scores

Escrito inteiro por `Backtest intel`: nenhum número foi digitado à mão. Dados reais Binance BTCUSDT M1, 2025-01-01 a 2026-12-02, candles fechados, sem dados futuros e sem redesenho. Custo de US$ 6.4 por operação (ida e volta, por 1 BTC).
Calendário: tabela de excursão em 2025; **validação** 2026-01-01 a 2026-06-30; **teste** 2026-07-01 a 2026-12-02. As tabelas de alvo, tempo e cenário usam tudo ANTES do teste e são conferidas no teste. XAUUSD não foi medido: para o ouro o aplicativo mostra a leitura sem números medidos.

## 1. Referência: o Oráculo atual (nível Agressivo, candle fechado)

| Período | Operações | Por dia | Acerto líquido | Líquido por operação (± EP) | Bruto por operação | Profit factor | Drawdown máx. | Alvo / stop / virada / tempo |
|---|---|---|---|---|---|---|---|---|
| Validação | 55395 | 306.0 | 45.1% | -7.76 ± 0.29 | -1.36 | 0.73 | 429867 | 45% / 38% / 17% / 0% |
| Teste | 40386 | 260.6 | 46.2% | -6.47 ± 0.29 | -0.07 | 0.73 | 261504 | 46% / 37% / 17% / 0% |

O Oráculo atual empata antes do custo e perde o custo em cada operação. É essa a versão de referência que a 4.0 tinha de preservar ou superar.

## 2. Reversal Intelligence

Uma "perna" é um movimento de pelo menos 2 ATR nos últimos 12 candles cujo extremo tem no máximo 5 candles e do qual menos de 61,8% foi devolvido. Onze grupos de evidência (cada grupo conta uma vez): momentum, desaceleração, divergência, estrutura, rompimento falho, rejeição, volume, aceleração contrária, exaustão, salto de volatilidade, nível perdido.
Estágios (limiares fixos, não ajustados aos dados): OBSERVAÇÃO = 2 grupos; EM DESENVOLVIMENTO = 3; CONFIRMADA = 4 ou mais, com estrutura quebrada ou nível perdido.
Verdade medida: depois do candle, o preço andou 1 ATR CONTRA a perna antes de andar 1 ATR a favor, em até 10 candles ("reverteu"), o contrário ("continuou") ou nenhum dos dois.

### Validação — 198521 candles com perna; base: reverteu 49.5%, continuou 47.8%

| Estágio | Casos | Reverteu (± EP) | Continuou | Diferença para a base | Reversões que este estágio ou acima avisou | Avisos seguidos de continuação |
|---|---|---|---|---|---|---|
| SEM SINAL DE REVERSÃO | 89137 | 49.8% ± 0.2% | 47.4% | +0.3 pp | — | — |
| REVERSÃO EM OBSERVAÇÃO | 49217 | 49.6% ± 0.2% | 47.7% | +0.1 pp | 54.8% | 48.1% |
| REVERSÃO EM DESENVOLVIMENTO | 52444 | 49.2% ± 0.2% | 48.2% | -0.3 pp | 30.0% | 48.5% |
| REVERSÃO CONFIRMADA | 7723 | 47.8% ± 0.6% | 50.0% | -1.7 pp | 3.8% | 50.0% |

### Teste — 171418 candles com perna; base: reverteu 49.3%, continuou 47.8%

| Estágio | Casos | Reverteu (± EP) | Continuou | Diferença para a base | Reversões que este estágio ou acima avisou | Avisos seguidos de continuação |
|---|---|---|---|---|---|---|
| SEM SINAL DE REVERSÃO | 78533 | 48.9% ± 0.2% | 48.2% | -0.4 pp | — | — |
| REVERSÃO EM OBSERVAÇÃO | 41309 | 49.5% ± 0.2% | 47.6% | +0.2 pp | 54.6% | 47.5% |
| REVERSÃO EM DESENVOLVIMENTO | 44566 | 49.6% ± 0.2% | 47.6% | +0.3 pp | 30.4% | 47.4% |
| REVERSÃO CONFIRMADA | 7010 | 50.8% ± 0.6% | 46.4% | +1.5 pp | 4.2% | 46.4% |

Leitura: **os estágios NÃO preveem a reversão.** O estágio CONFIRMADA ficou -1.7 pp da base na validação e +1.5 pp no teste: sem diferença consistente nos dois períodos. Depois de qualquer estágio o preço reverteu em cerca de metade dos casos. Os estágios descrevem o que o gráfico mostra agora (momentum caindo, estrutura quebrada); não dizem o que vem depois, e o aplicativo mostra a parcela medida ao lado de cada aviso. "Reversões perdidas" = 100% menos a coluna de avisadas. Tempo de leitura: cerca de 5.4 µs por candle nesta máquina (não é a latência do celular).

### Cada evidência sozinha, e o tamanho da perna

| Recorte | Casos (validação) | Reverteu (validação) | Δ base | Casos (teste) | Reverteu (teste) | Δ base |
|---|---|---|---|---|---|---|
| momentum | 59743 | 48.9% ± 0.2% | -0.6 pp | 52472 | 49.3% ± 0.2% | +0.1 pp |
| decel | 79134 | 49.0% ± 0.2% | -0.5 pp | 67909 | 49.5% ± 0.2% | +0.2 pp |
| div | 44700 | 49.9% ± 0.2% | +0.4 pp | 37510 | 49.4% ± 0.3% | +0.1 pp |
| structure | 229 | 51.5% ± 3.3% | +2.0 pp | 235 | 42.6% ± 3.2% | -6.7 pp |
| fakeout | 26803 | 50.2% ± 0.3% | +0.7 pp | 21042 | 50.9% ± 0.3% | +1.6 pp |
| rejection | 17178 | 49.9% ± 0.4% | +0.3 pp | 13224 | 51.0% ± 0.4% | +1.7 pp |
| volume | 63212 | 49.0% ± 0.2% | -0.6 pp | 53489 | 48.6% ± 0.2% | -0.7 pp |
| counter | 29217 | 49.1% ± 0.3% | -0.4 pp | 27150 | 51.0% ± 0.3% | +1.7 pp |
| exhaust | 17549 | 49.8% ± 0.4% | +0.3 pp | 15527 | 50.4% ± 0.4% | +1.1 pp |
| vol | 24498 | 49.5% ± 0.3% | -0.0 pp | 22942 | 49.0% ± 0.3% | -0.3 pp |
| level | 14219 | 47.5% ± 0.4% | -2.0 pp | 12419 | 49.9% ± 0.4% | +0.6 pp |
| perna de 2 a 3 ATR | 24161 | 50.0% ± 0.3% | +0.4 pp | 16938 | 49.2% ± 0.4% | -0.1 pp |
| perna de 3 a 4 ATR | 54084 | 50.0% ± 0.2% | +0.4 pp | 40175 | 49.9% ± 0.2% | +0.6 pp |
| perna de 4 a 6 ATR | 83319 | 49.2% ± 0.2% | -0.4 pp | 71429 | 49.6% ± 0.2% | +0.3 pp |
| perna de 6 a 99 ATR | 36957 | 49.4% ± 0.3% | -0.1 pp | 42876 | 48.3% ± 0.2% | -1.0 pp |
| devolveu 0–10% | 68475 | 49.8% ± 0.2% | +0.3 pp | 67716 | 47.8% ± 0.2% | -1.5 pp |
| devolveu 10–25% | 56348 | 50.1% ± 0.2% | +0.6 pp | 43553 | 50.5% ± 0.2% | +1.2 pp |
| devolveu 25–40% | 40162 | 49.2% ± 0.2% | -0.3 pp | 31777 | 50.3% ± 0.3% | +1.0 pp |
| devolveu 40–62% | 33536 | 48.3% ± 0.3% | -1.3 pp | 28372 | 49.9% ± 0.3% | +0.6 pp |
| 0 evidências | 32126 | 50.2% ± 0.3% | +0.6 pp | 28975 | 48.8% ± 0.3% | -0.5 pp |
| 1 evidências | 57011 | 49.6% ± 0.2% | +0.1 pp | 49558 | 48.9% ± 0.2% | -0.4 pp |
| 2 evidências | 49217 | 49.6% ± 0.2% | +0.1 pp | 41309 | 49.5% ± 0.2% | +0.2 pp |
| 3 evidências | 32482 | 49.2% ± 0.3% | -0.4 pp | 26922 | 49.3% ± 0.3% | +0.0 pp |
| 4 evidências | 17799 | 48.8% ± 0.4% | -0.8 pp | 15418 | 50.6% ± 0.4% | +1.3 pp |
| 5 evidências | 7379 | 49.1% ± 0.6% | -0.4 pp | 6622 | 50.4% ± 0.6% | +1.1 pp |
| 6 evidências ou mais | 2507 | 48.4% ± 1.0% | -1.1 pp | 2614 | 48.4% ± 1.0% | -0.9 pp |

Nenhuma evidência isolada, tamanho de perna ou contagem de evidências se afastou da base com o mesmo sinal e mais de 2 erros-padrão nos dois períodos de forma útil (a maior diferença consistente é menor que 2 pontos percentuais). Em candle fechado de M1, com barreiras iguais de 1 ATR, os sinais clássicos de reversão não separam reversão de continuação. A reversão rápida continua sendo tratada pela leitura segundo a segundo (docs/fast-reversal-lab.md), que é detecção, não previsão.

## 3. Target Engine e cenários — calibração no teste

Para cada candle fechado com lado no consenso: entrada no fechamento, stop a 1 ATR, ALVO 2 = mediana da excursão da condição (o alvo que o Oráculo já usa, não alterado), ALVO 1 = 60% dele, ALVO 3 = quartil superior. O stop é conferido antes do alvo dentro do candle. 497102 casos antes do teste, 142612 no teste.

| Medida | Previsto (antes do teste) | Realizado (teste) | Erro médio por condição |
|---|---|---|---|
| Tocou o ALVO 1 antes do stop | 57.9% | 58.2% | 0.6 pp |
| Tocou o ALVO 2 antes do stop (cenário principal) | 49.0% | 49.6% | 0.7 pp |
| Tocou o ALVO 3 antes do stop | 23.6% | 25.3% | 1.7 pp |
| Stop antes do ALVO 2 (cenário de reversão) | 49.5% | 48.5% | 1.0 pp |
| Nem alvo nem stop em 10 candles (cenário alternativo) | 1.6% | 1.9% | 0.3 pp |

Chance de tocar o ALVO 2 em até k candles (todas as condições, teste): 1: 18.5% (previsto 18.2%) · 2: 30.9% (previsto 30.3%) · 3: 38.1% (previsto 37.4%) · 5: 45.0% (previsto 44.5%) · 10: 49.6% (previsto 49.0%)

## 4. Operation Time Engine — erro da estimativa de duração

Nos 70721 casos do teste que tocaram o ALVO 2. "Hoje" = o intervalo de candles que o Oráculo mostra (quartis da tabela embarcada); "4.0" = intervalo rápido–lento (20% a 80%) da distribuição empírica da condição, com o valor provável na mediana.

| Estimativa | Casos dentro do intervalo | Largura média do intervalo (candles) | Erro absoluto médio do valor central (candles) |
|---|---|---|---|
| Hoje | 78.9% | 3.2 | 1.35 |
| 4.0 | 83.6% | 3.7 | 1.32 |

Tempo restante durante a operação: tabela por (candles já passados × quanto do caminho até o ALVO 2 já foi andado), 36 células. Erro médio da chance de ainda tocar o alvo, previsto contra realizado no teste: 0.5 pp.

| Candles passados | Atrás da entrada | 0–33% do caminho | 33–66% | Mais de 66% |
|---|---|---|---|---|
| 1 | 32% · 1–5 candles | 52% · 1–4 candles | 67% · 1–3 candles | 79% · 1–2 candles |
| 2 | 31% · 2–5 candles | 52% · 1–4 candles | 66% · 1–3 candles | 79% · 1–2 candles |
| 3 | 30% · 2–4 candles | 51% · 1–4 candles | 64% · 1–3 candles | 78% · 1–2 candles |
| 5 | 26% · 2–4 candles | 46% · 1–3 candles | 60% · 1–3 candles | 75% · 1–2 candles |
| 8 | 11% · 1–2 candles | 27% · 1–2 candles | 41% · 1–2 candles | 59% · 1–1 candles |

Cada célula: chance de ainda tocar o ALVO 2 antes do stop · candles que faltaram (20% a 80%) nos casos que tocaram. O tempo é projeção: nenhuma operação é encerrada porque o tempo previsto passou.

## 5. Oráculo atual × Oráculo evoluído

Regra de adoção, escrita antes dos números: a candidata é a alternativa de maior líquido por operação na validação, entre as que superam o Oráculo atual lá com pelo menos 10 operações por dia. Ela só substitui o atual se, no teste, o líquido por operação melhorar em mais de 2 erros-padrão (diferença pareada por dia, reamostragem de dias inteiros), com o mesmo sinal na entrada pela abertura do candle seguinte, e o líquido por dia também melhorar.

### Validação

| Versão | Operações | Por dia | Acerto líquido | Líquido/op | Bruto/op | Profit factor | Drawdown máx. | Líquido/dia | Δ líquido/op contra o atual (± EP) | Saídas por virada ou reversão |
|---|---|---|---|---|---|---|---|---|---|---|
| Oráculo atual | 55395 | 306.0 | 45.1% | -7.76 | -1.36 | 0.73 | 429867 | -2375 | — | 17% |
| saída em reversão CONFIRMADA contra a operação | 55461 | 306.4 | 45.0% | -7.79 | -1.39 | 0.73 | 432180 | -2388 | -0.03 ± 0.01 | 18% |
| saída em reversão EM DESENVOLVIMENTO contra a operação | 56886 | 314.3 | 43.5% | -7.79 | -1.39 | 0.72 | 443139 | -2448 | -0.03 ± 0.07 | 24% |
| sem entrada a favor de perna com reversão EM DESENVOLVIMENTO | 53958 | 298.1 | 45.1% | -7.77 | -1.37 | 0.73 | 419387 | -2317 | -0.01 ± 0.05 | 17% |
| sem entrada a favor de perna com reversão CONFIRMADA | 55393 | 306.0 | 45.1% | -7.76 | -1.36 | 0.73 | 429923 | -2375 | -0.00 ± 0.00 | 17% |
| saída em CONFIRMADA + sem entrada em DESENVOLVIMENTO | 54017 | 298.4 | 45.0% | -7.80 | -1.40 | 0.73 | 421288 | -2327 | -0.04 ± 0.06 | 17% |

### Teste

| Versão | Operações | Por dia | Acerto líquido | Líquido/op | Bruto/op | Profit factor | Drawdown máx. | Líquido/dia | Δ líquido/op contra o atual (± EP) | Saídas por virada ou reversão |
|---|---|---|---|---|---|---|---|---|---|---|
| Oráculo atual | 40386 | 260.6 | 46.2% | -6.47 | -0.07 | 0.73 | 261504 | -1685 | — | 17% |
| saída em reversão CONFIRMADA contra a operação | 40423 | 260.8 | 46.2% | -6.48 | -0.08 | 0.73 | 262314 | -1690 | -0.01 ± 0.01 | 17% |
| saída em reversão EM DESENVOLVIMENTO contra a operação | 41260 | 266.2 | 45.0% | -6.38 | +0.02 | 0.73 | 263547 | -1697 | +0.09 ± 0.06 | 23% |
| sem entrada a favor de perna com reversão EM DESENVOLVIMENTO | 39423 | 254.3 | 46.2% | -6.52 | -0.12 | 0.73 | 257512 | -1659 | -0.06 ± 0.05 | 17% |
| sem entrada a favor de perna com reversão CONFIRMADA | 40384 | 260.5 | 46.2% | -6.46 | -0.06 | 0.73 | 261357 | -1684 | +0.00 ± 0.00 | 17% |
| saída em CONFIRMADA + sem entrada em DESENVOLVIMENTO | 39457 | 254.6 | 46.1% | -6.54 | -0.14 | 0.73 | 258302 | -1664 | -0.07 ± 0.05 | 17% |

Resultado da regra: nenhuma alternativa superou o Oráculo atual na validação.

**O motor de decisão do Oráculo não foi alterado.** A inteligência de reversão entra como aviso e como informação na tela; entradas, stop, alvo principal e saídas são os mesmos da versão anterior.

## 6. Score de oportunidade nas operações reais do teste

Faixas definidas nas operações da validação (cortes em 58, 62, 65, 68).

| Faixa do score | Operações | Líquido por operação | Acerto líquido |
|---|---|---|---|
| 1ª (mais baixa) | 8043 | -6.67 | 45.7% |
| 2ª | 9194 | -5.73 | 46.6% |
| 3ª | 7806 | -7.43 | 45.1% |
| 4ª | 6803 | -7.32 | 45.6% |
| 5ª (mais alta) | 8540 | -5.51 | 47.9% |

O score NÃO ordenou o resultado de forma consistente: ele descreve a leitura, não prevê o lucro. O aplicativo mostra o score como descrição.

## 7. O que não foi medido

- XAUUSD (sem histórico da corretora). - Candle em formação: tudo aqui é candle fechado; as leituras de reversão só mudam no fechamento. - Spread e escorregamento variáveis: custo fixo. - Entrada manual: segundos de reação não estão modelados. - Nada foi validado em aparelho físico.
