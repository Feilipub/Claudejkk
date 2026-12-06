# Sinais para opções binárias de 30 segundos — laboratório

## EURUSD

Dados reais de EURUSD em barras de 1 segundo (2026-06-01 a 2026-08-31, 7948798 segundos, 2293546 fora de pregão ou faltando). Um sinal no fechamento de cada candle de 1 minuto: 94178 sinais.
**Escolha:** 2026-06-01 a 2026-07-15. **Teste (fora da amostra):** 2026-07-15 a 2026-08-31, lido uma única vez. Resultado = preço 30 s depois da entrada contra o preço da entrada; preço igual é empate e fica fora do acerto.
O preço é o da fonte dos dados (meio entre compra e venda), não o da IQ Option, que usa a cotação dela; em 30 segundos uma diferença mínima troca o resultado. **Nada aqui foi medido na IQ Option.**

### 1. Todas as regras, entrada 2 s depois do sinal

| Regra | Acerto (escolha) | Sinais | Acerto (teste) | ± erro | Sinais |
|---|---|---|---|---|---|
| Reversão 1 s | 51.22% | 13716 | 49.99% | 0.46% | 12063 |
| Reversão 30 s **(principal)** | 51.17% | 39575 | 50.93% | 0.26% | 38232 |
| Reversão 2 min | 50.98% | 41887 | 50.41% | 0.25% | 40913 |
| Reversão 10 s | 50.88% | 34641 | 50.40% | 0.28% | 32721 |
| Reversão 5 s | 50.84% | 28791 | 50.23% | 0.30% | 26874 |
| Reversão 15 s | 50.82% | 36925 | 50.49% | 0.27% | 35108 |
| Contra o fluxo 10 s (segunda) | 50.81% | 30508 | 50.57% | 0.29% | 28842 |
| Contra o fluxo 5 s | 50.81% | 25309 | 50.32% | 0.32% | 23788 |
| Reversão 1 min | 50.79% | 41146 | 50.64% | 0.25% | 40102 |
| Contra o fluxo 30 s | 50.78% | 36082 | 50.80% | 0.27% | 34701 |
| Contra o fluxo 2 min | 50.63% | 39783 | 50.62% | 0.25% | 38862 |
| Contra o fluxo 15 s | 50.62% | 32834 | 50.67% | 0.28% | 31303 |
| Reversão 5 min | 50.37% | 42367 | 50.38% | 0.25% | 41565 |
| Reversão 3 s | 50.33% | 23831 | 50.28% | 0.34% | 21716 |
| Contra o fluxo 1 min | 50.28% | 38339 | 50.84% | 0.26% | 37305 |
| Contra o fluxo 5 min | 50.06% | 41010 | 50.44% | 0.25% | 40105 |
| Fluxo 5 min | 49.94% | 41010 | 49.56% | 0.25% | 40105 |
| Fluxo 1 min | 49.72% | 38339 | 49.16% | 0.26% | 37305 |
| Continuação 3 s | 49.67% | 23831 | 49.72% | 0.34% | 21716 |
| Continuação 5 min | 49.63% | 42367 | 49.62% | 0.25% | 41565 |
| Fluxo 15 s | 49.38% | 32834 | 49.33% | 0.28% | 31303 |
| Fluxo 2 min | 49.37% | 39783 | 49.38% | 0.25% | 38862 |
| Fluxo 30 s | 49.22% | 36082 | 49.20% | 0.27% | 34701 |
| Continuação 1 min | 49.21% | 41146 | 49.36% | 0.25% | 40102 |
| Fluxo 5 s | 49.19% | 25309 | 49.68% | 0.32% | 23788 |
| Fluxo 10 s | 49.19% | 30508 | 49.43% | 0.29% | 28842 |
| Continuação 15 s | 49.18% | 36925 | 49.51% | 0.27% | 35108 |
| Continuação 5 s | 49.16% | 28791 | 49.77% | 0.30% | 26874 |
| Continuação 10 s | 49.12% | 34641 | 49.60% | 0.28% | 32721 |
| Continuação 2 min | 49.02% | 41887 | 49.59% | 0.25% | 40913 |
| Continuação 30 s | 48.83% | 39575 | 49.07% | 0.26% | 38232 |
| Continuação 1 s | 48.78% | 13716 | 50.01% | 0.46% | 12063 |

Foram comparadas 32 regras: a melhor de muitas parece melhor do que é, por isso só o teste vale. Apostar sempre ACIMA no teste: 49.91%.

### 2. O sinal enviado: Reversão 30 s, confirmado ou não por Contra o fluxo 10 s

Força = tamanho da leitura; terços definidos na escolha (cortes 0.400 e 0.928).

| Força | Segunda regra | Acerto (escolha) | Sinais | Acerto (teste) | ± erro | Sinais | Empates |
|---|---|---|---|---|---|---|---|
| fraco | confirma | 50.74% | 5463 | 51.27% | 0.70% | 5157 | 522 |
| fraco | não confirma | 50.77% | 9260 | 50.55% | 0.51% | 9480 | 1110 |
| médio | confirma | 50.97% | 6576 | 50.81% | 0.63% | 6266 | 578 |
| médio | não confirma | 50.06% | 6658 | 51.45% | 0.62% | 6509 | 656 |
| forte | confirma | 52.24% | 8219 | 50.74% | 0.57% | 7769 | 681 |
| forte | não confirma | 51.87% | 5020 | 50.79% | 0.72% | 4834 | 473 |
| **todos** | | 51.11% | 41196 | 50.90% | 0.25% | 40015 | 4020 |

### 3. Atraso entre o sinal e a sua entrada (teste, todos os sinais)

| Atraso | Acerto | ± erro |
|---|---|---|
| 0 s | 51.07% | 0.25% |
| 1 s | 51.07% | 0.25% |
| 2 s | 50.90% | 0.25% |
| 3 s | 50.75% | 0.25% |
| 4 s | 50.83% | 0.25% |
| 5 s | 50.63% | 0.25% |
| 6 s | 50.65% | 0.25% |

### 4. Quanto é preciso acertar

| Payout | Acerto para empatar | Resultado esperado por 1,00 apostado com o acerto do teste (50.90%) |
|---|---|---|
| 80% | 55.56% | -0.084 |
| 85% | 54.05% | -0.058 |
| 90% | 52.63% | -0.033 |

### Veredito

Regra escolhida: Reversão 30 s. No período de teste, entrando 2 s depois do sinal, acertou 50.90% (± 0.25%) de 40015 sinais. Para empatar com payout de 85% é preciso 54.05%. O conjunto de todos os sinais NÃO paga o payout: operar todo candle perde dinheiro no longo prazo. Melhor grupo na escolha (forte, confirmado): 52.24% na escolha e 50.74% (± 0.57%) no teste em 7769 sinais, sem margem segura acima do empate.

Limites: um único período; preço da fonte, não da IQ Option; sem atraso da plataforma além do atraso simulado; ativos OTC da IQ Option não têm dado público e não podem ser medidos.

## GBPUSD

Dados reais de GBPUSD em barras de 1 segundo (2026-06-01 a 2026-08-31, 7948799 segundos, 2294878 fora de pregão ou faltando). Um sinal no fechamento de cada candle de 1 minuto: 94136 sinais.
**Escolha:** 2026-06-01 a 2026-07-15. **Teste (fora da amostra):** 2026-07-15 a 2026-08-31, lido uma única vez. Resultado = preço 30 s depois da entrada contra o preço da entrada; preço igual é empate e fica fora do acerto.
O preço é o da fonte dos dados (meio entre compra e venda), não o da IQ Option, que usa a cotação dela; em 30 segundos uma diferença mínima troca o resultado. **Nada aqui foi medido na IQ Option.**

### 1. Todas as regras, entrada 2 s depois do sinal

| Regra | Acerto (escolha) | Sinais | Acerto (teste) | ± erro | Sinais |
|---|---|---|---|---|---|
| Reversão 30 s **(principal)** | 50.96% | 40828 | 51.21% | 0.25% | 39705 |
| Reversão 1 min | 50.85% | 42076 | 50.84% | 0.25% | 41096 |
| Reversão 5 min | 50.64% | 43175 | 50.39% | 0.24% | 42421 |
| Reversão 2 min | 50.61% | 42705 | 50.75% | 0.24% | 41817 |
| Contra o fluxo 30 s (segunda) | 50.43% | 37235 | 50.62% | 0.26% | 36082 |
| Reversão 5 s | 50.43% | 31383 | 50.45% | 0.29% | 29771 |
| Contra o fluxo 1 min | 50.38% | 39261 | 50.37% | 0.26% | 38256 |
| Reversão 1 s | 50.32% | 16446 | 50.32% | 0.40% | 15860 |
| Reversão 10 s | 50.31% | 36433 | 50.89% | 0.27% | 34978 |
| Fluxo 10 s | 50.28% | 31895 | 49.49% | 0.28% | 30816 |
| Contra o fluxo 2 min | 50.21% | 40762 | 50.19% | 0.25% | 39838 |
| Fluxo 15 s | 50.18% | 34041 | 49.60% | 0.28% | 32977 |
| Reversão 15 s | 50.18% | 38439 | 50.83% | 0.26% | 37083 |
| Reversão 3 s | 50.15% | 26462 | 50.13% | 0.31% | 25235 |
| Contra o fluxo 5 s | 50.12% | 27398 | 50.05% | 0.31% | 26037 |
| Fluxo 5 min | 50.01% | 41875 | 49.44% | 0.25% | 41072 |
| Contra o fluxo 5 min | 49.99% | 41875 | 50.56% | 0.25% | 41072 |
| Fluxo 5 s | 49.88% | 27398 | 49.95% | 0.31% | 26037 |
| Continuação 3 s | 49.85% | 26462 | 49.87% | 0.31% | 25235 |
| Continuação 15 s | 49.82% | 38439 | 49.17% | 0.26% | 37083 |
| Contra o fluxo 15 s | 49.82% | 34041 | 50.40% | 0.28% | 32977 |
| Fluxo 2 min | 49.79% | 40762 | 49.81% | 0.25% | 39838 |
| Contra o fluxo 10 s | 49.72% | 31895 | 50.51% | 0.28% | 30816 |
| Continuação 10 s | 49.69% | 36433 | 49.11% | 0.27% | 34978 |
| Continuação 1 s | 49.68% | 16446 | 49.68% | 0.40% | 15860 |
| Fluxo 1 min | 49.62% | 39261 | 49.63% | 0.26% | 38256 |
| Continuação 5 s | 49.57% | 31383 | 49.55% | 0.29% | 29771 |
| Fluxo 30 s | 49.57% | 37235 | 49.38% | 0.26% | 36082 |
| Continuação 2 min | 49.39% | 42705 | 49.25% | 0.24% | 41817 |
| Continuação 5 min | 49.36% | 43175 | 49.61% | 0.24% | 42421 |
| Continuação 1 min | 49.15% | 42076 | 49.16% | 0.25% | 41096 |
| Continuação 30 s | 49.04% | 40828 | 48.79% | 0.25% | 39705 |

Foram comparadas 32 regras: a melhor de muitas parece melhor do que é, por isso só o teste vale. Apostar sempre ACIMA no teste: 49.59%.

### 2. O sinal enviado: Reversão 30 s, confirmado ou não por Contra o fluxo 30 s

Força = tamanho da leitura; terços definidos na escolha (cortes 0.357 e 0.910).

| Força | Segunda regra | Acerto (escolha) | Sinais | Acerto (teste) | ± erro | Sinais | Empates |
|---|---|---|---|---|---|---|---|
| fraco | confirma | 50.70% | 7883 | 51.07% | 0.56% | 7928 | 755 |
| fraco | não confirma | 50.61% | 7123 | 50.92% | 0.59% | 7123 | 612 |
| médio | confirma | 50.47% | 10119 | 51.69% | 0.50% | 10006 | 845 |
| médio | não confirma | 52.62% | 3506 | 52.24% | 0.86% | 3390 | 241 |
| forte | confirma | 50.93% | 12145 | 50.49% | 0.47% | 11334 | 859 |
| forte | não confirma | 53.70% | 1512 | 51.49% | 1.31% | 1445 | 112 |
| **todos** | | 50.96% | 42288 | 51.15% | 0.25% | 41226 | 3424 |

### 3. Atraso entre o sinal e a sua entrada (teste, todos os sinais)

| Atraso | Acerto | ± erro |
|---|---|---|
| 0 s | 51.72% | 0.25% |
| 1 s | 51.47% | 0.25% |
| 2 s | 51.15% | 0.25% |
| 3 s | 51.27% | 0.25% |
| 4 s | 51.21% | 0.25% |
| 5 s | 51.07% | 0.25% |
| 6 s | 51.01% | 0.25% |

### 4. Quanto é preciso acertar

| Payout | Acerto para empatar | Resultado esperado por 1,00 apostado com o acerto do teste (51.15%) |
|---|---|---|
| 80% | 55.56% | -0.079 |
| 85% | 54.05% | -0.054 |
| 90% | 52.63% | -0.028 |

### Veredito

Regra escolhida: Reversão 30 s. No período de teste, entrando 2 s depois do sinal, acertou 51.15% (± 0.25%) de 41226 sinais. Para empatar com payout de 85% é preciso 54.05%. O conjunto de todos os sinais NÃO paga o payout: operar todo candle perde dinheiro no longo prazo. Melhor grupo na escolha (forte, sem confirmação): 53.70% na escolha e 51.49% (± 1.31%) no teste em 1445 sinais, sem margem segura acima do empate.

Limites: um único período; preço da fonte, não da IQ Option; sem atraso da plataforma além do atraso simulado; ativos OTC da IQ Option não têm dado público e não podem ser medidos.

## USDJPY

Dados reais de USDJPY em barras de 1 segundo (2026-06-01 a 2026-08-31, 7948800 segundos, 2293924 fora de pregão ou faltando). Um sinal no fechamento de cada candle de 1 minuto: 94167 sinais.
**Escolha:** 2026-06-01 a 2026-07-15. **Teste (fora da amostra):** 2026-07-15 a 2026-08-31, lido uma única vez. Resultado = preço 30 s depois da entrada contra o preço da entrada; preço igual é empate e fica fora do acerto.
O preço é o da fonte dos dados (meio entre compra e venda), não o da IQ Option, que usa a cotação dela; em 30 segundos uma diferença mínima troca o resultado. **Nada aqui foi medido na IQ Option.**

### 1. Todas as regras, entrada 2 s depois do sinal

| Regra | Acerto (escolha) | Sinais | Acerto (teste) | ± erro | Sinais |
|---|---|---|---|---|---|
| Reversão 2 min **(principal)** | 51.83% | 41084 | 50.69% | 0.24% | 42488 |
| Reversão 1 min | 51.76% | 40333 | 51.12% | 0.24% | 41817 |
| Reversão 30 s | 51.70% | 38456 | 50.87% | 0.25% | 40229 |
| Contra o fluxo 30 s (segunda) | 51.66% | 34771 | 50.52% | 0.26% | 36517 |
| Reversão 15 s | 51.55% | 35364 | 50.93% | 0.26% | 37551 |
| Reversão 10 s | 51.41% | 32773 | 50.68% | 0.27% | 35514 |
| Contra o fluxo 10 s | 51.31% | 28790 | 50.47% | 0.28% | 30969 |
| Contra o fluxo 15 s | 51.29% | 31399 | 50.50% | 0.27% | 33481 |
| Contra o fluxo 1 min | 51.23% | 37377 | 50.91% | 0.25% | 38819 |
| Reversão 5 min | 51.22% | 41739 | 50.95% | 0.24% | 42940 |
| Reversão 5 s | 51.07% | 27012 | 50.12% | 0.29% | 30226 |
| Contra o fluxo 5 s | 51.01% | 23821 | 50.04% | 0.31% | 26260 |
| Reversão 1 s | 50.98% | 13084 | 50.41% | 0.39% | 16092 |
| Contra o fluxo 2 min | 50.90% | 38880 | 50.60% | 0.25% | 40241 |
| Reversão 3 s | 50.90% | 22074 | 50.10% | 0.31% | 25667 |
| Contra o fluxo 5 min | 50.54% | 40237 | 50.24% | 0.25% | 41482 |
| Fluxo 5 min | 49.46% | 40237 | 49.76% | 0.25% | 41482 |
| Continuação 3 s | 49.10% | 22074 | 49.90% | 0.31% | 25667 |
| Fluxo 2 min | 49.10% | 38880 | 49.40% | 0.25% | 40241 |
| Continuação 1 s | 49.02% | 13084 | 49.59% | 0.39% | 16092 |
| Fluxo 5 s | 48.99% | 23821 | 49.96% | 0.31% | 26260 |
| Continuação 5 s | 48.93% | 27012 | 49.88% | 0.29% | 30226 |
| Continuação 5 min | 48.78% | 41739 | 49.05% | 0.24% | 42940 |
| Fluxo 1 min | 48.77% | 37377 | 49.09% | 0.25% | 38819 |
| Fluxo 15 s | 48.71% | 31399 | 49.50% | 0.27% | 33481 |
| Fluxo 10 s | 48.69% | 28790 | 49.53% | 0.28% | 30969 |
| Continuação 10 s | 48.59% | 32773 | 49.32% | 0.27% | 35514 |
| Continuação 15 s | 48.45% | 35364 | 49.07% | 0.26% | 37551 |
| Fluxo 30 s | 48.34% | 34771 | 49.48% | 0.26% | 36517 |
| Continuação 30 s | 48.30% | 38456 | 49.13% | 0.25% | 40229 |
| Continuação 1 min | 48.24% | 40333 | 48.88% | 0.24% | 41817 |
| Continuação 2 min | 48.17% | 41084 | 49.31% | 0.24% | 42488 |

Foram comparadas 32 regras: a melhor de muitas parece melhor do que é, por isso só o teste vale. Apostar sempre ACIMA no teste: 50.88%.

### 2. O sinal enviado: Reversão 2 min, confirmado ou não por Contra o fluxo 30 s

Força = tamanho da leitura; terços definidos na escolha (cortes 0.370 e 0.902).

| Força | Segunda regra | Acerto (escolha) | Sinais | Acerto (teste) | ± erro | Sinais | Empates |
|---|---|---|---|---|---|---|---|
| fraco | confirma | 52.38% | 5882 | 50.06% | 0.66% | 5723 | 502 |
| fraco | não confirma | 49.51% | 8611 | 50.11% | 0.56% | 8052 | 845 |
| médio | confirma | 53.28% | 6865 | 49.64% | 0.59% | 7170 | 520 |
| médio | não confirma | 50.36% | 6904 | 50.16% | 0.59% | 7151 | 527 |
| forte | confirma | 53.38% | 8372 | 52.62% | 0.52% | 9109 | 599 |
| forte | não confirma | 52.01% | 5478 | 51.28% | 0.64% | 6067 | 451 |
| **todos** | | 51.76% | 42112 | 50.73% | 0.24% | 43272 | 3444 |

### 3. Atraso entre o sinal e a sua entrada (teste, todos os sinais)

| Atraso | Acerto | ± erro |
|---|---|---|
| 0 s | 50.67% | 0.24% |
| 1 s | 50.71% | 0.24% |
| 2 s | 50.73% | 0.24% |
| 3 s | 50.73% | 0.24% |
| 4 s | 50.60% | 0.24% |
| 5 s | 50.56% | 0.24% |
| 6 s | 50.72% | 0.24% |

### 4. Quanto é preciso acertar

| Payout | Acerto para empatar | Resultado esperado por 1,00 apostado com o acerto do teste (50.73%) |
|---|---|---|
| 80% | 55.56% | -0.087 |
| 85% | 54.05% | -0.062 |
| 90% | 52.63% | -0.036 |

### Veredito

Regra escolhida: Reversão 2 min. No período de teste, entrando 2 s depois do sinal, acertou 50.73% (± 0.24%) de 43272 sinais. Para empatar com payout de 85% é preciso 54.05%. O conjunto de todos os sinais NÃO paga o payout: operar todo candle perde dinheiro no longo prazo. Melhor grupo na escolha (forte, confirmado): 53.38% na escolha e 52.62% (± 0.52%) no teste em 9109 sinais, sem margem segura acima do empate.

Limites: um único período; preço da fonte, não da IQ Option; sem atraso da plataforma além do atraso simulado; ativos OTC da IQ Option não têm dado público e não podem ser medidos.

## AUDUSD

Dados reais de AUDUSD em barras de 1 segundo (2026-06-01 a 2026-08-31, 7948796 segundos, 2293596 fora de pregão ou faltando). Um sinal no fechamento de cada candle de 1 minuto: 94178 sinais.
**Escolha:** 2026-06-01 a 2026-07-15. **Teste (fora da amostra):** 2026-07-15 a 2026-08-31, lido uma única vez. Resultado = preço 30 s depois da entrada contra o preço da entrada; preço igual é empate e fica fora do acerto.
O preço é o da fonte dos dados (meio entre compra e venda), não o da IQ Option, que usa a cotação dela; em 30 segundos uma diferença mínima troca o resultado. **Nada aqui foi medido na IQ Option.**

### 1. Todas as regras, entrada 2 s depois do sinal

| Regra | Acerto (escolha) | Sinais | Acerto (teste) | ± erro | Sinais |
|---|---|---|---|---|---|
| Reversão 30 s **(principal)** | 51.60% | 39459 | 50.99% | 0.26% | 37638 |
| Reversão 2 min | 51.41% | 41780 | 50.22% | 0.25% | 40607 |
| Reversão 1 min | 51.34% | 41082 | 50.71% | 0.25% | 39643 |
| Reversão 15 s | 51.30% | 36659 | 50.87% | 0.27% | 34192 |
| Reversão 5 min | 51.21% | 42286 | 50.47% | 0.25% | 41226 |
| Reversão 10 s | 51.08% | 34418 | 50.92% | 0.28% | 31578 |
| Contra o fluxo 30 s (segunda) | 51.04% | 36081 | 50.70% | 0.27% | 34220 |
| Contra o fluxo 10 s | 50.92% | 30469 | 50.38% | 0.30% | 28129 |
| Contra o fluxo 1 min | 50.91% | 38444 | 50.22% | 0.26% | 37024 |
| Contra o fluxo 2 min | 50.91% | 39830 | 50.18% | 0.25% | 38464 |
| Contra o fluxo 15 s | 50.82% | 32812 | 50.28% | 0.29% | 30596 |
| Reversão 5 s | 50.76% | 28792 | 50.50% | 0.31% | 25432 |
| Contra o fluxo 5 s | 50.68% | 25461 | 50.25% | 0.33% | 22756 |
| Reversão 3 s | 50.63% | 23925 | 50.46% | 0.35% | 20236 |
| Contra o fluxo 5 min | 50.62% | 41089 | 50.37% | 0.25% | 39981 |
| Continuação 1 s | 50.26% | 13974 | 50.70% | 0.48% | 11007 |
| Reversão 1 s | 49.74% | 13974 | 49.30% | 0.48% | 11007 |
| Fluxo 5 min | 49.38% | 41089 | 49.63% | 0.25% | 39981 |
| Continuação 3 s | 49.37% | 23925 | 49.54% | 0.35% | 20236 |
| Fluxo 5 s | 49.32% | 25461 | 49.75% | 0.33% | 22756 |
| Continuação 5 s | 49.24% | 28792 | 49.50% | 0.31% | 25432 |
| Fluxo 15 s | 49.18% | 32812 | 49.72% | 0.29% | 30596 |
| Fluxo 2 min | 49.09% | 39830 | 49.82% | 0.25% | 38464 |
| Fluxo 1 min | 49.09% | 38444 | 49.78% | 0.26% | 37024 |
| Fluxo 10 s | 49.08% | 30469 | 49.62% | 0.30% | 28129 |
| Fluxo 30 s | 48.96% | 36081 | 49.30% | 0.27% | 34220 |
| Continuação 10 s | 48.92% | 34418 | 49.08% | 0.28% | 31578 |
| Continuação 5 min | 48.79% | 42286 | 49.53% | 0.25% | 41226 |
| Continuação 15 s | 48.70% | 36659 | 49.13% | 0.27% | 34192 |
| Continuação 1 min | 48.66% | 41082 | 49.29% | 0.25% | 39643 |
| Continuação 2 min | 48.59% | 41780 | 49.78% | 0.25% | 40607 |
| Continuação 30 s | 48.40% | 39459 | 49.01% | 0.26% | 37638 |

Foram comparadas 32 regras: a melhor de muitas parece melhor do que é, por isso só o teste vale. Apostar sempre ACIMA no teste: 49.66%.

### 2. O sinal enviado: Reversão 30 s, confirmado ou não por Contra o fluxo 30 s

Força = tamanho da leitura; terços definidos na escolha (cortes 0.414 e 0.945).

| Força | Segunda regra | Acerto (escolha) | Sinais | Acerto (teste) | ± erro | Sinais | Empates |
|---|---|---|---|---|---|---|---|
| fraco | confirma | 51.14% | 7853 | 49.63% | 0.57% | 7650 | 918 |
| fraco | não confirma | 50.11% | 6741 | 51.39% | 0.61% | 6673 | 616 |
| médio | confirma | 51.00% | 10298 | 51.40% | 0.50% | 9987 | 1075 |
| médio | não confirma | 52.01% | 2857 | 49.96% | 1.00% | 2522 | 258 |
| forte | confirma | 52.32% | 12253 | 51.37% | 0.46% | 11613 | 1204 |
| forte | não confirma | 53.51% | 955 | 53.72% | 1.76% | 806 | 89 |
| **todos** | | 51.41% | 40957 | 51.00% | 0.25% | 39251 | 4160 |

### 3. Atraso entre o sinal e a sua entrada (teste, todos os sinais)

| Atraso | Acerto | ± erro |
|---|---|---|
| 0 s | 51.33% | 0.25% |
| 1 s | 51.14% | 0.25% |
| 2 s | 51.00% | 0.25% |
| 3 s | 50.81% | 0.25% |
| 4 s | 50.70% | 0.25% |
| 5 s | 50.63% | 0.25% |
| 6 s | 50.65% | 0.25% |

### 4. Quanto é preciso acertar

| Payout | Acerto para empatar | Resultado esperado por 1,00 apostado com o acerto do teste (51.00%) |
|---|---|---|
| 80% | 55.56% | -0.082 |
| 85% | 54.05% | -0.057 |
| 90% | 52.63% | -0.031 |

### Veredito

Regra escolhida: Reversão 30 s. No período de teste, entrando 2 s depois do sinal, acertou 51.00% (± 0.25%) de 39251 sinais. Para empatar com payout de 85% é preciso 54.05%. O conjunto de todos os sinais NÃO paga o payout: operar todo candle perde dinheiro no longo prazo. Melhor grupo na escolha (forte, sem confirmação): 53.51% na escolha e 53.72% (± 1.76%) no teste em 806 sinais, sem margem segura acima do empate.

Limites: um único período; preço da fonte, não da IQ Option; sem atraso da plataforma além do atraso simulado; ativos OTC da IQ Option não têm dado público e não podem ser medidos.

## EURJPY

Dados reais de EURJPY em barras de 1 segundo (2026-06-01 a 2026-08-31, 7948800 segundos, 2294480 fora de pregão ou faltando). Um sinal no fechamento de cada candle de 1 minuto: 94148 sinais.
**Escolha:** 2026-06-01 a 2026-07-15. **Teste (fora da amostra):** 2026-07-15 a 2026-08-31, lido uma única vez. Resultado = preço 30 s depois da entrada contra o preço da entrada; preço igual é empate e fica fora do acerto.
O preço é o da fonte dos dados (meio entre compra e venda), não o da IQ Option, que usa a cotação dela; em 30 segundos uma diferença mínima troca o resultado. **Nada aqui foi medido na IQ Option.**

### 1. Todas as regras, entrada 2 s depois do sinal

| Regra | Acerto (escolha) | Sinais | Acerto (teste) | ± erro | Sinais |
|---|---|---|---|---|---|
| Reversão 5 min **(principal)** | 51.39% | 44619 | 51.02% | 0.24% | 44492 |
| Contra o fluxo 30 s (segunda) | 51.30% | 39451 | 50.78% | 0.25% | 39023 |
| Reversão 2 min | 51.19% | 44301 | 51.21% | 0.24% | 44124 |
| Reversão 10 s | 51.11% | 40319 | 50.98% | 0.25% | 39960 |
| Reversão 30 s | 51.04% | 43153 | 51.22% | 0.24% | 42894 |
| Reversão 1 min | 51.01% | 43951 | 51.07% | 0.24% | 43745 |
| Reversão 1 s | 50.97% | 22853 | 50.46% | 0.34% | 22193 |
| Contra o fluxo 2 min | 50.97% | 42348 | 50.78% | 0.24% | 42088 |
| Contra o fluxo 1 min | 50.89% | 41199 | 50.93% | 0.25% | 40845 |
| Reversão 5 s | 50.86% | 36903 | 50.63% | 0.26% | 36359 |
| Reversão 3 s | 50.85% | 33131 | 50.31% | 0.28% | 32476 |
| Contra o fluxo 5 s | 50.83% | 31587 | 50.35% | 0.28% | 30929 |
| Contra o fluxo 5 min | 50.79% | 43273 | 50.81% | 0.24% | 43104 |
| Reversão 15 s | 50.78% | 41714 | 51.32% | 0.25% | 41192 |
| Contra o fluxo 10 s | 50.54% | 35118 | 50.87% | 0.27% | 34783 |
| Contra o fluxo 15 s | 50.51% | 36999 | 50.92% | 0.26% | 36443 |
| Fluxo 15 s | 49.49% | 36999 | 49.08% | 0.26% | 36443 |
| Fluxo 10 s | 49.46% | 35118 | 49.13% | 0.27% | 34783 |
| Continuação 15 s | 49.22% | 41714 | 48.68% | 0.25% | 41192 |
| Fluxo 5 min | 49.21% | 43273 | 49.19% | 0.24% | 43104 |
| Fluxo 5 s | 49.17% | 31587 | 49.65% | 0.28% | 30929 |
| Continuação 3 s | 49.15% | 33131 | 49.69% | 0.28% | 32476 |
| Continuação 5 s | 49.14% | 36903 | 49.37% | 0.26% | 36359 |
| Fluxo 1 min | 49.11% | 41199 | 49.07% | 0.25% | 40845 |
| Fluxo 2 min | 49.03% | 42348 | 49.22% | 0.24% | 42088 |
| Continuação 1 s | 49.03% | 22853 | 49.54% | 0.34% | 22193 |
| Continuação 1 min | 48.99% | 43951 | 48.93% | 0.24% | 43745 |
| Continuação 30 s | 48.96% | 43153 | 48.78% | 0.24% | 42894 |
| Continuação 10 s | 48.89% | 40319 | 49.02% | 0.25% | 39960 |
| Continuação 2 min | 48.81% | 44301 | 48.79% | 0.24% | 44124 |
| Fluxo 30 s | 48.70% | 39451 | 49.22% | 0.25% | 39023 |
| Continuação 5 min | 48.61% | 44619 | 48.98% | 0.24% | 44492 |

Foram comparadas 32 regras: a melhor de muitas parece melhor do que é, por isso só o teste vale. Apostar sempre ACIMA no teste: 50.63%.

### 2. O sinal enviado: Reversão 5 min, confirmado ou não por Contra o fluxo 30 s

Força = tamanho da leitura; terços definidos na escolha (cortes 0.396 e 0.880).

| Força | Segunda regra | Acerto (escolha) | Sinais | Acerto (teste) | ± erro | Sinais | Empates |
|---|---|---|---|---|---|---|---|
| fraco | confirma | 51.34% | 6814 | 50.44% | 0.60% | 6913 | 294 |
| fraco | não confirma | 49.54% | 8359 | 50.74% | 0.54% | 8604 | 480 |
| médio | confirma | 52.24% | 7259 | 51.23% | 0.59% | 7258 | 316 |
| médio | não confirma | 50.35% | 7569 | 49.44% | 0.56% | 8044 | 438 |
| forte | confirma | 53.35% | 8519 | 53.04% | 0.57% | 7547 | 312 |
| forte | não confirma | 51.44% | 6458 | 51.36% | 0.62% | 6494 | 307 |
| **todos** | | 51.38% | 44978 | 51.02% | 0.24% | 44860 | 2147 |

### 3. Atraso entre o sinal e a sua entrada (teste, todos os sinais)

| Atraso | Acerto | ± erro |
|---|---|---|
| 0 s | 51.07% | 0.24% |
| 1 s | 51.02% | 0.24% |
| 2 s | 51.02% | 0.24% |
| 3 s | 51.11% | 0.24% |
| 4 s | 50.95% | 0.24% |
| 5 s | 50.83% | 0.24% |
| 6 s | 51.02% | 0.24% |

### 4. Quanto é preciso acertar

| Payout | Acerto para empatar | Resultado esperado por 1,00 apostado com o acerto do teste (51.02%) |
|---|---|---|
| 80% | 55.56% | -0.082 |
| 85% | 54.05% | -0.056 |
| 90% | 52.63% | -0.031 |

### Veredito

Regra escolhida: Reversão 5 min. No período de teste, entrando 2 s depois do sinal, acertou 51.02% (± 0.24%) de 44860 sinais. Para empatar com payout de 85% é preciso 54.05%. O conjunto de todos os sinais NÃO paga o payout: operar todo candle perde dinheiro no longo prazo. Melhor grupo na escolha (forte, confirmado): 53.35% na escolha e 53.04% (± 0.57%) no teste em 7547 sinais, sem margem segura acima do empate.

Limites: um único período; preço da fonte, não da IQ Option; sem atraso da plataforma além do atraso simulado; ativos OTC da IQ Option não têm dado público e não podem ser medidos.

## GBPJPY

Dados reais de GBPJPY em barras de 1 segundo (2026-06-01 a 2026-08-31, 7948800 segundos, 2308988 fora de pregão ou faltando). Um sinal no fechamento de cada candle de 1 minuto: 93807 sinais.
**Escolha:** 2026-06-01 a 2026-07-16. **Teste (fora da amostra):** 2026-07-16 a 2026-08-31, lido uma única vez. Resultado = preço 30 s depois da entrada contra o preço da entrada; preço igual é empate e fica fora do acerto.
O preço é o da fonte dos dados (meio entre compra e venda), não o da IQ Option, que usa a cotação dela; em 30 segundos uma diferença mínima troca o resultado. **Nada aqui foi medido na IQ Option.**

### 1. Todas as regras, entrada 2 s depois do sinal

| Regra | Acerto (escolha) | Sinais | Acerto (teste) | ± erro | Sinais |
|---|---|---|---|---|---|
| Reversão 2 min **(principal)** | 51.26% | 44687 | 51.19% | 0.24% | 44456 |
| Reversão 5 min | 51.20% | 44892 | 50.84% | 0.24% | 44687 |
| Reversão 30 s | 51.04% | 43664 | 50.82% | 0.24% | 43362 |
| Contra o fluxo 30 s (segunda) | 51.01% | 39243 | 50.81% | 0.25% | 39342 |
| Reversão 1 min | 50.97% | 44317 | 50.98% | 0.24% | 44094 |
| Reversão 10 s | 50.83% | 40939 | 50.73% | 0.25% | 40990 |
| Contra o fluxo 2 min | 50.79% | 42364 | 50.74% | 0.24% | 42315 |
| Contra o fluxo 15 s | 50.75% | 36742 | 50.65% | 0.26% | 37044 |
| Reversão 15 s | 50.70% | 42177 | 50.98% | 0.24% | 42173 |
| Reversão 1 s | 50.66% | 21145 | 50.21% | 0.32% | 24012 |
| Contra o fluxo 5 min | 50.62% | 43440 | 50.74% | 0.24% | 43341 |
| Contra o fluxo 1 min | 50.61% | 41230 | 50.80% | 0.25% | 41182 |
| Contra o fluxo 5 s | 50.60% | 31019 | 50.52% | 0.28% | 31636 |
| Reversão 5 s | 50.56% | 36953 | 50.57% | 0.26% | 37514 |
| Reversão 3 s | 50.53% | 32381 | 49.91% | 0.27% | 33782 |
| Contra o fluxo 10 s | 50.32% | 34830 | 50.73% | 0.27% | 35164 |
| Fluxo 10 s | 49.68% | 34830 | 49.27% | 0.27% | 35164 |
| Continuação 3 s | 49.47% | 32381 | 50.09% | 0.27% | 33782 |
| Continuação 5 s | 49.44% | 36953 | 49.43% | 0.26% | 37514 |
| Fluxo 5 s | 49.40% | 31019 | 49.48% | 0.28% | 31636 |
| Fluxo 1 min | 49.39% | 41230 | 49.20% | 0.25% | 41182 |
| Fluxo 5 min | 49.38% | 43440 | 49.26% | 0.24% | 43341 |
| Continuação 1 s | 49.34% | 21145 | 49.79% | 0.32% | 24012 |
| Continuação 15 s | 49.30% | 42177 | 49.02% | 0.24% | 42173 |
| Fluxo 15 s | 49.25% | 36742 | 49.35% | 0.26% | 37044 |
| Fluxo 2 min | 49.21% | 42364 | 49.26% | 0.24% | 42315 |
| Continuação 10 s | 49.17% | 40939 | 49.27% | 0.25% | 40990 |
| Continuação 1 min | 49.03% | 44317 | 49.02% | 0.24% | 44094 |
| Fluxo 30 s | 48.99% | 39243 | 49.19% | 0.25% | 39342 |
| Continuação 30 s | 48.96% | 43664 | 49.18% | 0.24% | 43362 |
| Continuação 5 min | 48.80% | 44892 | 49.16% | 0.24% | 44687 |
| Continuação 2 min | 48.74% | 44687 | 48.81% | 0.24% | 44456 |

Foram comparadas 32 regras: a melhor de muitas parece melhor do que é, por isso só o teste vale. Apostar sempre ACIMA no teste: 50.22%.

### 2. O sinal enviado: Reversão 2 min, confirmado ou não por Contra o fluxo 30 s

Força = tamanho da leitura; terços definidos na escolha (cortes 0.382 e 0.873).

| Força | Segunda regra | Acerto (escolha) | Sinais | Acerto (teste) | ± erro | Sinais | Empates |
|---|---|---|---|---|---|---|---|
| fraco | confirma | 51.98% | 6799 | 51.11% | 0.60% | 6914 | 256 |
| fraco | não confirma | 48.76% | 8477 | 50.50% | 0.54% | 8640 | 425 |
| médio | confirma | 50.95% | 7760 | 51.89% | 0.56% | 7863 | 264 |
| médio | não confirma | 50.55% | 7151 | 49.76% | 0.58% | 7362 | 317 |
| forte | confirma | 52.74% | 9378 | 51.69% | 0.54% | 8656 | 298 |
| forte | não confirma | 52.83% | 5554 | 52.45% | 0.67% | 5491 | 216 |
| **todos** | | 51.23% | 45119 | 51.18% | 0.24% | 44926 | 1776 |

### 3. Atraso entre o sinal e a sua entrada (teste, todos os sinais)

| Atraso | Acerto | ± erro |
|---|---|---|
| 0 s | 51.57% | 0.24% |
| 1 s | 51.32% | 0.24% |
| 2 s | 51.18% | 0.24% |
| 3 s | 51.28% | 0.24% |
| 4 s | 51.20% | 0.24% |
| 5 s | 51.18% | 0.24% |
| 6 s | 51.37% | 0.24% |

### 4. Quanto é preciso acertar

| Payout | Acerto para empatar | Resultado esperado por 1,00 apostado com o acerto do teste (51.18%) |
|---|---|---|
| 80% | 55.56% | -0.079 |
| 85% | 54.05% | -0.053 |
| 90% | 52.63% | -0.028 |

### Veredito

Regra escolhida: Reversão 2 min. No período de teste, entrando 2 s depois do sinal, acertou 51.18% (± 0.24%) de 44926 sinais. Para empatar com payout de 85% é preciso 54.05%. O conjunto de todos os sinais NÃO paga o payout: operar todo candle perde dinheiro no longo prazo. Melhor grupo na escolha (forte, sem confirmação): 52.83% na escolha e 52.45% (± 0.67%) no teste em 5491 sinais, sem margem segura acima do empate.

Limites: um único período; preço da fonte, não da IQ Option; sem atraso da plataforma além do atraso simulado; ativos OTC da IQ Option não têm dado público e não podem ser medidos.


## A fonte ao vivo do app: EURUSDT da Binance

O app "Sinal 30s" foi pedido sem cadastro em provedor de cotações. A única cotação de EUR/USD em tempo real e sem chave que pôde ser
testada daqui é o par EURUSDT da Binance. O que foi verificado sobre ela:

- **Histórico de 60 dias em barras de 1 segundo (último negócio):** o preço muda em 7% dos segundos e 54% das janelas de 30 segundos
  terminam empatadas. A regra de reversão "acerta" de 57% a 67% ali, mas isso é o último negócio alternando entre compra e venda num par
  de passo de 1 pip (bid-ask bounce), não previsão: nos ticks reais de EUR/USD a mesma regra fica em 51%. Por isso esses números **não**
  são usados nem mostrados no app.
- **O app lê o meio entre a melhor compra e a melhor venda** (`bookTicker`), que não tem esse efeito. A Binance não guarda histórico do
  livro, então não existe medição dos sinais nessa série; o app aplica a regra medida no EUR/USD real e diz isso na tela.
- **Teste ao vivo de 6 minutos (domingo, 22:27 UTC, logo após a abertura do câmbio):** conexão e relógio funcionaram, 357 segundos
  seguidos sem falha, e o meio mudou **1 vez**. Em horário parado a fonte fica imóvel; nesses candles o app usa a janela maior da mesma
  regra (leitura marcada como fraca) ou diz que não há nada para ler.
- Conclusão: é uma aproximação grosseira. Para sinais de 30 segundos em pares de moedas de verdade é preciso uma fonte de ticks de
  câmbio (conta gratuita em provedor), e mesmo com ela o acerto medido acima é de cerca de 51%, abaixo do empate.

Reproduzir o teste ao vivo: `java -cp <classes>:<okhttp>:<okio>:<kotlin-stdlib> btc.engine.SecondFeedProbeKt EURUSDT 360 mid`.
