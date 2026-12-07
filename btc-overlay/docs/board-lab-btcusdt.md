# ORÁCULO BINARY INTELLIGENCE — laboratório dos 100 especialistas — BTCUSDT

Gerado por `Backtest board` a partir de velas M1 reais e fechadas. Tudo abaixo vem do período de teste, que nenhum modelo, tabela ou peso viu. Desempenho passado não garante resultado futuro.

| Etapa | Período | Para quê |
|---|---|---|
| A | 2024-12-31 a 2025-12-31 | treino dos cinco modelos |
| B | 2026-01-01 a 2026-03-31 | tabela de cada especialista (os medidos nas velas usam A e B) |
| C | 2026-04-01 a 2026-06-30 | pesos da fusão, departamentos, calibração e faixas de força |
| D | 2026-07-01 a 2026-12-02 | **teste** |

Entre as etapas, 60 velas são descartadas. Resultado de uma previsão feita no fechamento da vela *i*: fechamento da vela *i + expiração* contra a abertura da vela *i + 1*. Igual = empate (devolvido).

Conferência do motor: 2302 velas do teste recalculadas pelo motor do aplicativo: maior diferença 0.000 pp; 0 acima de 0,2 pp.

## Expiração de 1 minuto

Velas previstas: 223199 (9690 empates). Fusão dos 100: **53.6% ± 0.1%** de acerto da direção em todas as velas. Regularização da fusão escolhida no último terço de C: 3.0. Peso por desempenho recente: ligado (reduziu o log loss em C: 0.69098 contra 0.69101).

| Referência | Acerto da direção | Log loss | Cobertura |
|---|---|---|---|
| Aleatório | 50.0% | 0.6931 | 100% |
| Classe majoritária | 50.2% | 0.6931 | 100% |
| Persistência (repetir a última vela) | 51.8% | – | 96% |
| Melhor especialista sozinho (Resistências) | 50.5% | – | 22% |
| Modelo: Regressão logística | 52.9% | 0.6910 | 100% |
| Modelo: Modelo bayesiano | 52.0% | 0.6923 | 100% |
| Modelo: Random Forest | 53.3% | 0.6908 | 100% |
| Modelo: Gradient Boosting | 53.3% | 0.6894 | 100% |
| Modelo: Boosting regularizado | 53.4% | 0.6895 | 100% |
| Departamento: PRICE ACTION | 52.5% | 0.6915 | 100% |
| Departamento: ANÁLISE TÉCNICA | 51.0% | 0.6928 | 100% |
| Departamento: ESTATÍSTICA | 53.5% | 0.6898 | 100% |
| Departamento: PADRÕES | 51.7% | 0.6925 | 100% |
| Ensemble dos 4 departamentos | 53.4% | 0.6902 | 100% |
| Fusão dos 100 (calibrada) | 53.6% | 0.6895 | 100% |

Brier 0.2482 (referência 0.2500) · erro de calibração 0.81 pp.

| Chance prevista de verde | Verde de fato | Velas |
|---|---|---|
| 43.8% | 42.6% | 21350 |
| 46.5% | 45.5% | 21351 |
| 47.6% | 47.2% | 21351 |
| 48.5% | 48.0% | 21351 |
| 49.3% | 48.1% | 21351 |
| 50.2% | 50.4% | 21351 |
| 51.1% | 51.6% | 21351 |
| 52.2% | 52.3% | 21351 |
| 53.5% | 54.9% | 21351 |
| 56.0% | 57.7% | 21351 |

**Entradas por chance mínima** (empates devolvidos; ponto de equilíbrio = 1 ÷ (1 + payout): 80% → 55,56%, 83% → 54,64%, 87% → 53,48%, 90% → 52,63%)

| Chance mínima | Entradas | Por dia | Acerto (± EP) | Resultado por entrada a 80% | a 83% | a 87% | a 90% |
|---|---|---|---|---|---|---|---|
| 50.0% | 223199 | 1440.0 | 53.6% ± 0.1% | -0.036 | -0.020 | +0.002 | +0.018 |
| 50.5% | 198620 | 1281.4 | 53.9% ± 0.1% | -0.030 | -0.014 | +0.008 | +0.024 |
| 51.0% | 173828 | 1121.5 | 54.3% ± 0.1% | -0.023 | -0.007 | +0.014 | +0.031 |
| 51.5% | 148842 | 960.3 | 54.7% ± 0.1% | -0.015 | +0.001 | +0.023 | +0.040 |
| 52.0% | 125110 | 807.2 | 55.2% ± 0.1% | -0.006 | +0.011 | +0.033 | +0.049 |
| 52.5% | 103779 | 669.5 | 55.7% ± 0.2% | +0.003 | +0.020 | +0.042 | +0.059 |
| 53.0% | 84765 | 546.9 | 56.2% ± 0.2% | +0.011 | +0.028 | +0.051 | +0.068 |
| 53.5% | 68261 | 440.4 | 56.7% ± 0.2% | +0.021 | +0.038 | +0.061 | +0.078 |
| 54.0% | 54064 | 348.8 | 57.2% ± 0.2% | +0.030 | +0.047 | +0.070 | +0.087 |
| 54.5% | 42337 | 273.1 | 57.9% ± 0.3% | +0.042 | +0.059 | +0.082 | +0.100 |
| 55.0% | 32837 | 211.9 | 58.3% ± 0.3% | +0.050 | +0.067 | +0.091 | +0.108 |
| 55.5% | 25165 | 162.4 | 59.1% ± 0.3% | +0.064 | +0.081 | +0.105 | +0.123 |
| 56.0% | 19191 | 123.8 | 59.5% ± 0.4% | +0.071 | +0.089 | +0.113 | +0.131 |
| 57.0% | 11153 | 72.0 | 60.3% ± 0.5% | +0.086 | +0.104 | +0.128 | +0.146 |
| 58.0% | 6312 | 40.7 | 61.2% ± 0.7% | +0.101 | +0.120 | +0.144 | +0.163 |
| 59.0% | 3387 | 21.9 | 61.5% ± 0.9% | +0.107 | +0.125 | +0.150 | +0.168 |
| 60.0% | 1748 | 11.3 | 62.3% ± 1.2% | +0.122 | +0.141 | +0.166 | +0.184 |
| 61.0% | 862 | 5.6 | 62.5% ± 1.8% | +0.125 | +0.144 | +0.169 | +0.188 |
| 62.0% | 419 | 2.7 | 63.9% ± 2.5% | +0.150 | +0.169 | +0.194 | +0.213 |
| 63.0% | 208 | 1.3 | 63.0% ± 3.6% | +0.135 | +0.154 | +0.179 | +0.198 |
| 64.0% | 104 | 0.7 | 71.7% ± 4.7% | +0.291 | +0.313 | +0.342 | +0.363 |
| 65.0% | 58 | 0.4 | 66.7% ± 6.6% | +0.200 | +0.220 | +0.247 | +0.267 |

**Força da conclusão** (o aplicativo conclui um lado em todas as velas; a força é a faixa da distância de 50%, com limites fixados em C)

| Força | Velas | Por dia | Acerto (± EP) |
|---|---|---|---|
| FRACA | 104133 | 671.8 | 51.6% ± 0.2% |
| MÉDIA | 74029 | 477.6 | 54.2% ± 0.2% |
| FORTE | 22416 | 144.6 | 57.0% ± 0.3% |
| MUITO FORTE | 10026 | 64.7 | 59.5% ± 0.5% |
| EXTREMA | 2905 | 18.7 | 61.5% ± 0.9% |

**As velas de maior convicção** (os 15%, 5% e 1% mais convictos de cada previsor, limites fixados em C)

| Previsor | 15% mais convictos | 5% | 1% |
|---|---|---|---|
| Modelo: Regressão logística | 55.9% ± 0.3% (200/dia) | 57.5% ± 0.5% (68/dia) | 57.3% ± 1.1% (14/dia) |
| Modelo: Modelo bayesiano | 54.3% ± 0.3% (210/dia) | 54.5% ± 0.5% (78/dia) | 55.4% ± 1.0% (17/dia) |
| Modelo: Random Forest | 57.8% ± 0.3% (234/dia) | 59.9% ± 0.5% (76/dia) | 64.4% ± 0.9% (17/dia) |
| Modelo: Gradient Boosting | 58.0% ± 0.3% (236/dia) | 60.6% ± 0.4% (93/dia) | 63.2% ± 0.8% (26/dia) |
| Modelo: Boosting regularizado | 58.1% ± 0.3% (234/dia) | 61.2% ± 0.4% (88/dia) | 64.7% ± 0.8% (22/dia) |
| Fusão dos 100 | 58.1% ± 0.3% (228/dia) | 60.0% ± 0.4% (83/dia) | 61.5% ± 0.9% (19/dia) |

| Horário (UTC) | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| 0h–4h | 35676 | 53.4% | 3499 | 58.7% |
| 4h–8h | 35138 | 54.3% | 3888 | 59.9% |
| 8h–12h | 35216 | 53.6% | 3561 | 58.9% |
| 12h–16h | 36047 | 52.5% | 2891 | 58.1% |
| 16h–20h | 36027 | 53.5% | 2628 | 61.0% |
| 20h–24h | 35405 | 54.1% | 4457 | 59.1% |

| Regime | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| tendência de baixa · volatilidade baixa | 14622 | 55.0% | 2635 | 60.9% |
| tendência de baixa · volatilidade normal | 56233 | 53.2% | 4449 | 60.1% |
| tendência de baixa · volatilidade alta | 11320 | 54.0% | 1501 | 58.5% |
| sem tendência · volatilidade baixa | 8241 | 53.9% | 792 | 62.5% |
| sem tendência · volatilidade normal | 37056 | 53.3% | 1604 | 60.0% |
| sem tendência · volatilidade alta | 4537 | 53.4% | 309 | 61.2% |
| tendência de alta · volatilidade baixa | 15342 | 54.7% | 2621 | 58.8% |
| tendência de alta · volatilidade normal | 54355 | 53.3% | 4979 | 57.7% |
| tendência de alta · volatilidade alta | 11803 | 54.0% | 2034 | 58.2% |

Matriz de confusão da regra a 83% de payout (linhas = real, colunas = VENDA / não cobre o payout / COMPRA): vermelha 6329 / 96698 / 4096; verde 4425 / 95887 / 6074. Precision COMPRA 59.7%, VENDA 58.9%; recall COMPRA 5.7%, VENDA 5.9%; F1 COMPRA 0.104, VENDA 0.107; balanced accuracy das entradas 59.3%.

**Atraso da entrada** (dados de 1 segundo, 43 dias; entradas a 83%; o preço de referência passa a ser o do segundo da entrada)

| Segundos depois da abertura | Entradas | Acerto (± EP) |
|---|---|---|
| 0 | 4501 | 58.3% ± 0.8% |
| 1 | 4501 | 57.8% ± 0.8% |
| 2 | 4501 | 57.5% ± 0.8% |
| 3 | 4501 | 56.6% ± 0.8% |
| 5 | 4501 | 56.4% ± 0.8% |
| 10 | 4501 | 55.0% ± 0.8% |
| 15 | 4501 | 54.3% ± 0.8% |
| 30 | 4501 | 54.1% ± 0.8% |

**Momento da previsão** (vela atual ainda aberta; motor sem memória recente)

| Segundo da vela atual | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| 15 | 60527 | 50.9% | 5929 | 52.2% ± 0.6% |
| 40 | 60527 | 51.5% | 4080 | 55.0% ± 0.8% |
| 57 | 60527 | 52.3% | 3947 | 56.8% ± 0.8% |

## Expiração de 2 minutos

Velas previstas: 223198 (4314 empates). Fusão dos 100: **52.3% ± 0.1%** de acerto da direção em todas as velas. Regularização da fusão escolhida no último terço de C: 0.3. Peso por desempenho recente: desligado (não reduziu o log loss em C — só é avaliado na expiração de 1 minuto).

| Referência | Acerto da direção | Log loss | Cobertura |
|---|---|---|---|
| Aleatório | 50.0% | 0.6931 | 100% |
| Classe majoritária | 50.4% | 0.6931 | 100% |
| Persistência (repetir a última vela) | 50.6% | – | 96% |
| Melhor especialista sozinho (Resistências) | 51.5% | – | 22% |
| Modelo: Regressão logística | 52.0% | 0.6921 | 100% |
| Modelo: Modelo bayesiano | 51.2% | 0.6929 | 100% |
| Modelo: Random Forest | 52.4% | 0.6920 | 100% |
| Modelo: Gradient Boosting | 52.3% | 0.6914 | 100% |
| Modelo: Boosting regularizado | 52.6% | 0.6914 | 100% |
| Departamento: PRICE ACTION | 51.7% | 0.6923 | 100% |
| Departamento: ANÁLISE TÉCNICA | 51.2% | 0.6928 | 100% |
| Departamento: ESTATÍSTICA | 52.5% | 0.6913 | 100% |
| Departamento: PADRÕES | 51.2% | 0.6929 | 100% |
| Ensemble dos 4 departamentos | 52.3% | 0.6917 | 100% |
| Fusão dos 100 (calibrada) | 52.3% | 0.6916 | 100% |

Brier 0.2492 (referência 0.2500) · erro de calibração 0.46 pp.

| Chance prevista de verde | Verde de fato | Velas |
|---|---|---|
| 43.7% | 44.9% | 21888 |
| 46.6% | 46.0% | 21888 |
| 47.8% | 47.4% | 21889 |
| 48.7% | 48.5% | 21888 |
| 49.5% | 49.5% | 21889 |
| 50.2% | 49.6% | 21888 |
| 51.0% | 50.9% | 21888 |
| 51.8% | 51.5% | 21889 |
| 53.0% | 52.4% | 21888 |
| 55.7% | 55.0% | 21889 |

**Entradas por chance mínima** (empates devolvidos; ponto de equilíbrio = 1 ÷ (1 + payout): 80% → 55,56%, 83% → 54,64%, 87% → 53,48%, 90% → 52,63%)

| Chance mínima | Entradas | Por dia | Acerto (± EP) | Resultado por entrada a 80% | a 83% | a 87% | a 90% |
|---|---|---|---|---|---|---|---|
| 50.0% | 223198 | 1440.0 | 52.3% ± 0.1% | -0.058 | -0.042 | -0.021 | -0.005 |
| 50.5% | 192917 | 1244.6 | 52.7% ± 0.1% | -0.051 | -0.035 | -0.014 | +0.001 |
| 51.0% | 163756 | 1056.5 | 53.1% ± 0.1% | -0.045 | -0.029 | -0.008 | +0.008 |
| 51.5% | 136431 | 880.2 | 53.4% ± 0.1% | -0.039 | -0.023 | -0.002 | +0.014 |
| 52.0% | 112250 | 724.2 | 53.7% ± 0.2% | -0.033 | -0.017 | +0.004 | +0.020 |
| 52.5% | 90835 | 586.0 | 54.2% ± 0.2% | -0.025 | -0.009 | +0.013 | +0.029 |
| 53.0% | 72399 | 467.1 | 54.5% ± 0.2% | -0.019 | -0.003 | +0.019 | +0.035 |
| 53.5% | 57258 | 369.4 | 54.9% ± 0.2% | -0.012 | +0.005 | +0.027 | +0.043 |
| 54.0% | 44772 | 288.9 | 55.1% ± 0.2% | -0.009 | +0.007 | +0.030 | +0.046 |
| 54.5% | 35023 | 226.0 | 55.2% ± 0.3% | -0.006 | +0.010 | +0.032 | +0.049 |
| 55.0% | 27347 | 176.4 | 55.7% ± 0.3% | +0.002 | +0.019 | +0.041 | +0.058 |
| 55.5% | 21408 | 138.1 | 55.8% ± 0.3% | +0.004 | +0.021 | +0.043 | +0.060 |
| 56.0% | 16781 | 108.3 | 55.5% ± 0.4% | -0.001 | +0.016 | +0.038 | +0.055 |
| 57.0% | 10350 | 66.8 | 55.5% ± 0.5% | -0.002 | +0.015 | +0.037 | +0.054 |
| 58.0% | 6295 | 40.6 | 56.5% ± 0.6% | +0.018 | +0.035 | +0.057 | +0.074 |
| 59.0% | 3784 | 24.4 | 57.7% ± 0.8% | +0.039 | +0.056 | +0.079 | +0.096 |
| 60.0% | 2190 | 14.1 | 56.1% ± 1.1% | +0.009 | +0.026 | +0.048 | +0.065 |
| 61.0% | 1198 | 7.7 | 55.6% ± 1.4% | +0.001 | +0.017 | +0.039 | +0.056 |
| 62.0% | 633 | 4.1 | 53.9% ± 2.0% | -0.030 | -0.014 | +0.008 | +0.024 |
| 63.0% | 345 | 2.2 | 51.9% ± 2.7% | -0.066 | -0.051 | -0.030 | -0.014 |
| 64.0% | 191 | 1.2 | 49.7% ± 3.6% | -0.105 | -0.090 | -0.070 | -0.055 |
| 65.0% | 95 | 0.6 | 48.4% ± 5.1% | -0.128 | -0.114 | -0.095 | -0.080 |
| 66.0% | 49 | 0.3 | 44.9% ± 7.1% | -0.192 | -0.178 | -0.160 | -0.147 |

**Força da conclusão** (o aplicativo conclui um lado em todas as velas; a força é a faixa da distância de 50%, com limites fixados em C)

| Força | Velas | Por dia | Acerto (± EP) |
|---|---|---|---|
| FRACA | 108378 | 699.2 | 51.0% ± 0.2% |
| MÉDIA | 76441 | 493.2 | 53.0% ± 0.2% |
| FORTE | 22836 | 147.3 | 55.0% ± 0.3% |
| MUITO FORTE | 9001 | 58.1 | 55.5% ± 0.5% |
| EXTREMA | 2228 | 14.4 | 56.2% ± 1.1% |

**As velas de maior convicção** (os 15%, 5% e 1% mais convictos de cada previsor, limites fixados em C)

| Previsor | 15% mais convictos | 5% | 1% |
|---|---|---|---|
| Modelo: Regressão logística | 54.4% ± 0.3% (201/dia) | 55.3% ± 0.5% (66/dia) | 57.2% ± 1.1% (13/dia) |
| Modelo: Modelo bayesiano | 53.1% ± 0.3% (211/dia) | 53.4% ± 0.5% (74/dia) | 53.4% ± 1.0% (16/dia) |
| Modelo: Random Forest | 54.9% ± 0.3% (221/dia) | 55.5% ± 0.5% (72/dia) | 55.1% ± 1.1% (14/dia) |
| Modelo: Gradient Boosting | 55.7% ± 0.3% (232/dia) | 56.7% ± 0.4% (86/dia) | 59.6% ± 0.9% (20/dia) |
| Modelo: Boosting regularizado | 55.4% ± 0.3% (226/dia) | 56.5% ± 0.4% (79/dia) | 58.2% ± 1.0% (16/dia) |
| Fusão dos 100 | 55.2% ± 0.3% (220/dia) | 55.7% ± 0.5% (72/dia) | 56.2% ± 1.1% (14/dia) |

| Horário (UTC) | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| 0h–4h | 36570 | 52.3% | 3061 | 55.9% |
| 4h–8h | 36255 | 52.5% | 3210 | 57.2% |
| 8h–12h | 36263 | 52.3% | 3588 | 54.9% |
| 12h–16h | 36644 | 52.0% | 3592 | 54.5% |
| 16h–20h | 36654 | 52.6% | 2535 | 57.8% |
| 20h–24h | 36498 | 52.4% | 3477 | 54.8% |

| Regime | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| tendência de baixa · volatilidade baixa | 15379 | 53.5% | 1153 | 60.5% |
| tendência de baixa · volatilidade normal | 57411 | 52.0% | 3729 | 54.0% |
| tendência de baixa · volatilidade alta | 11568 | 53.1% | 2497 | 55.5% |
| sem tendência · volatilidade baixa | 8532 | 52.2% | 311 | 58.5% |
| sem tendência · volatilidade normal | 37685 | 51.8% | 584 | 57.2% |
| sem tendência · volatilidade alta | 4670 | 51.6% | 314 | 54.1% |
| tendência de alta · volatilidade baixa | 16064 | 52.6% | 1195 | 59.2% |
| tendência de alta · volatilidade normal | 55484 | 52.4% | 6441 | 55.0% |
| tendência de alta · volatilidade alta | 12091 | 53.4% | 3239 | 55.9% |

Matriz de confusão da regra a 83% de payout (linhas = real, colunas = VENDA / não cobre o payout / COMPRA): vermelha 6402 / 100379 / 3593; verde 5024 / 99042 / 4444. Precision COMPRA 55.3%, VENDA 56.0%; recall COMPRA 4.1%, VENDA 5.8%; F1 COMPRA 0.076, VENDA 0.105; balanced accuracy das entradas 55.7%.

**Atraso da entrada** (dados de 1 segundo, 43 dias; entradas a 83%; o preço de referência passa a ser o do segundo da entrada)

| Segundos depois da abertura | Entradas | Acerto (± EP) |
|---|---|---|
| 0 | 4709 | 55.5% ± 0.7% |
| 1 | 4709 | 54.7% ± 0.7% |
| 2 | 4709 | 54.3% ± 0.7% |
| 3 | 4709 | 54.5% ± 0.7% |
| 5 | 4709 | 54.0% ± 0.7% |
| 10 | 4709 | 53.6% ± 0.7% |
| 15 | 4709 | 54.2% ± 0.7% |
| 30 | 4709 | 53.8% ± 0.7% |

**Momento da previsão** (vela atual ainda aberta; motor sem memória recente)

| Segundo da vela atual | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| 15 | 61423 | 51.1% | 4294 | 53.6% ± 0.8% |
| 40 | 61423 | 51.4% | 4380 | 53.7% ± 0.8% |
| 57 | 61423 | 51.6% | 4694 | 54.3% ± 0.7% |

## Expiração de 3 minutos

Velas previstas: 223197 (2487 empates). Fusão dos 100: **52.3% ± 0.1%** de acerto da direção em todas as velas. Regularização da fusão escolhida no último terço de C: 0.3. Peso por desempenho recente: desligado (não reduziu o log loss em C — só é avaliado na expiração de 1 minuto).

| Referência | Acerto da direção | Log loss | Cobertura |
|---|---|---|---|
| Aleatório | 50.0% | 0.6931 | 100% |
| Classe majoritária | 50.5% | 0.6931 | 100% |
| Persistência (repetir a última vela) | 50.2% | – | 96% |
| Melhor especialista sozinho (Resistências) | 52.0% | – | 22% |
| Modelo: Regressão logística | 51.9% | 0.6921 | 100% |
| Modelo: Modelo bayesiano | 51.5% | 0.6928 | 100% |
| Modelo: Random Forest | 51.9% | 0.6923 | 100% |
| Modelo: Gradient Boosting | 52.0% | 0.6920 | 100% |
| Modelo: Boosting regularizado | 52.1% | 0.6919 | 100% |
| Departamento: PRICE ACTION | 51.6% | 0.6925 | 100% |
| Departamento: ANÁLISE TÉCNICA | 51.5% | 0.6927 | 100% |
| Departamento: ESTATÍSTICA | 52.2% | 0.6918 | 100% |
| Departamento: PADRÕES | 51.2% | 0.6928 | 100% |
| Ensemble dos 4 departamentos | 52.1% | 0.6921 | 100% |
| Fusão dos 100 (calibrada) | 52.3% | 0.6919 | 100% |

Brier 0.2494 (referência 0.2500) · erro de calibração 0.65 pp.

| Chance prevista de verde | Verde de fato | Velas |
|---|---|---|
| 43.8% | 45.4% | 22071 |
| 46.7% | 46.5% | 22071 |
| 47.9% | 47.6% | 22071 |
| 48.7% | 48.2% | 22071 |
| 49.5% | 48.6% | 22071 |
| 50.2% | 50.5% | 22071 |
| 50.9% | 50.5% | 22071 |
| 51.8% | 51.5% | 22071 |
| 52.9% | 52.5% | 22071 |
| 55.5% | 53.8% | 22071 |

**Entradas por chance mínima** (empates devolvidos; ponto de equilíbrio = 1 ÷ (1 + payout): 80% → 55,56%, 83% → 54,64%, 87% → 53,48%, 90% → 52,63%)

| Chance mínima | Entradas | Por dia | Acerto (± EP) | Resultado por entrada a 80% | a 83% | a 87% | a 90% |
|---|---|---|---|---|---|---|---|
| 50.0% | 223197 | 1440.0 | 52.3% ± 0.1% | -0.059 | -0.044 | -0.023 | -0.007 |
| 50.5% | 192241 | 1240.3 | 52.5% ± 0.1% | -0.054 | -0.039 | -0.018 | -0.002 |
| 51.0% | 162621 | 1049.2 | 52.7% ± 0.1% | -0.051 | -0.035 | -0.014 | +0.002 |
| 51.5% | 134551 | 868.1 | 53.1% ± 0.1% | -0.044 | -0.028 | -0.007 | +0.009 |
| 52.0% | 109217 | 704.6 | 53.4% ± 0.2% | -0.038 | -0.022 | -0.001 | +0.015 |
| 52.5% | 86867 | 560.4 | 53.7% ± 0.2% | -0.034 | -0.018 | +0.004 | +0.020 |
| 53.0% | 68237 | 440.2 | 54.0% ± 0.2% | -0.028 | -0.012 | +0.009 | +0.026 |
| 53.5% | 53238 | 343.5 | 54.1% ± 0.2% | -0.026 | -0.009 | +0.012 | +0.028 |
| 54.0% | 41516 | 267.8 | 54.5% ± 0.2% | -0.020 | -0.003 | +0.018 | +0.035 |
| 54.5% | 32412 | 209.1 | 54.7% ± 0.3% | -0.015 | +0.002 | +0.024 | +0.040 |
| 55.0% | 25464 | 164.3 | 54.9% ± 0.3% | -0.012 | +0.004 | +0.026 | +0.043 |
| 55.5% | 19981 | 128.9 | 54.9% ± 0.4% | -0.011 | +0.005 | +0.027 | +0.044 |
| 56.0% | 15670 | 101.1 | 54.9% ± 0.4% | -0.011 | +0.005 | +0.027 | +0.044 |
| 57.0% | 9723 | 62.7 | 55.2% ± 0.5% | -0.007 | +0.010 | +0.032 | +0.049 |
| 58.0% | 5849 | 37.7 | 55.7% ± 0.7% | +0.003 | +0.020 | +0.042 | +0.059 |
| 59.0% | 3396 | 21.9 | 56.6% ± 0.9% | +0.018 | +0.035 | +0.058 | +0.075 |
| 60.0% | 1925 | 12.4 | 56.7% ± 1.1% | +0.021 | +0.038 | +0.060 | +0.077 |
| 61.0% | 1045 | 6.7 | 54.8% ± 1.5% | -0.013 | +0.003 | +0.025 | +0.041 |
| 62.0% | 554 | 3.6 | 55.7% ± 2.1% | +0.003 | +0.020 | +0.042 | +0.059 |
| 63.0% | 295 | 1.9 | 54.3% ± 2.9% | -0.023 | -0.007 | +0.015 | +0.031 |
| 64.0% | 151 | 1.0 | 54.3% ± 4.1% | -0.023 | -0.006 | +0.015 | +0.032 |
| 65.0% | 72 | 0.5 | 50.0% ± 5.9% | -0.100 | -0.085 | -0.065 | -0.050 |
| 66.0% | 30 | 0.2 | 43.3% ± 9.0% | -0.220 | -0.207 | -0.190 | -0.177 |

**Força da conclusão** (o aplicativo conclui um lado em todas as velas; a força é a faixa da distância de 50%, com limites fixados em C)

| Força | Velas | Por dia | Acerto (± EP) |
|---|---|---|---|
| FRACA | 110999 | 716.1 | 51.1% ± 0.2% |
| MÉDIA | 77141 | 497.7 | 52.9% ± 0.2% |
| FORTE | 21858 | 141.0 | 54.6% ± 0.3% |
| MUITO FORTE | 8582 | 55.4 | 54.7% ± 0.5% |
| EXTREMA | 2130 | 13.7 | 56.6% ± 1.1% |

**As velas de maior convicção** (os 15%, 5% e 1% mais convictos de cada previsor, limites fixados em C)

| Previsor | 15% mais convictos | 5% | 1% |
|---|---|---|---|
| Modelo: Regressão logística | 54.4% ± 0.3% (205/dia) | 55.2% ± 0.5% (67/dia) | 56.8% ± 1.1% (13/dia) |
| Modelo: Modelo bayesiano | 52.4% ± 0.3% (217/dia) | 52.4% ± 0.5% (76/dia) | 52.2% ± 1.0% (17/dia) |
| Modelo: Random Forest | 54.3% ± 0.3% (205/dia) | 55.2% ± 0.5% (68/dia) | 56.8% ± 1.1% (13/dia) |
| Modelo: Gradient Boosting | 54.4% ± 0.3% (229/dia) | 55.5% ± 0.5% (79/dia) | 55.4% ± 1.0% (16/dia) |
| Modelo: Boosting regularizado | 54.6% ± 0.3% (217/dia) | 55.0% ± 0.5% (71/dia) | 54.3% ± 1.1% (13/dia) |
| Fusão dos 100 | 54.7% ± 0.3% (210/dia) | 55.1% ± 0.5% (69/dia) | 56.6% ± 1.1% (14/dia) |

| Horário (UTC) | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| 0h–4h | 36846 | 52.0% | 2886 | 56.0% |
| 4h–8h | 36646 | 52.1% | 2897 | 55.1% |
| 8h–12h | 36632 | 52.1% | 3402 | 53.5% |
| 12h–16h | 36885 | 52.2% | 3746 | 53.3% |
| 16h–20h | 36869 | 53.0% | 2502 | 59.2% |
| 20h–24h | 36832 | 52.2% | 2975 | 54.2% |

| Regime | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| tendência de baixa · volatilidade baixa | 15694 | 52.0% | 376 | 59.6% |
| tendência de baixa · volatilidade normal | 57758 | 52.1% | 4327 | 54.1% |
| tendência de baixa · volatilidade alta | 11696 | 52.5% | 2323 | 54.8% |
| sem tendência · volatilidade baixa | 8614 | 52.9% | 66 | 56.1% |
| sem tendência · volatilidade normal | 37846 | 51.6% | 402 | 56.7% |
| sem tendência · volatilidade alta | 4713 | 52.6% | 287 | 54.4% |
| tendência de alta · volatilidade baixa | 16384 | 51.7% | 577 | 53.6% |
| tendência de alta · volatilidade normal | 55817 | 52.8% | 6481 | 55.5% |
| tendência de alta · volatilidade alta | 12188 | 53.0% | 3569 | 54.9% |

Matriz de confusão da regra a 83% de payout (linhas = real, colunas = VENDA / não cobre o payout / COMPRA): vermelha 6009 / 101995 / 3407; verde 4879 / 100307 / 4113. Precision COMPRA 54.7%, VENDA 55.2%; recall COMPRA 3.8%, VENDA 5.4%; F1 COMPRA 0.070, VENDA 0.098; balanced accuracy das entradas 54.9%.

**Atraso da entrada** (dados de 1 segundo, 43 dias; entradas a 83%; o preço de referência passa a ser o do segundo da entrada)

| Segundos depois da abertura | Entradas | Acerto (± EP) |
|---|---|---|
| 0 | 4733 | 54.3% ± 0.7% |
| 1 | 4733 | 54.0% ± 0.7% |
| 2 | 4733 | 53.8% ± 0.7% |
| 3 | 4733 | 53.5% ± 0.7% |
| 5 | 4733 | 53.5% ± 0.7% |
| 10 | 4733 | 53.2% ± 0.7% |
| 15 | 4733 | 53.0% ± 0.7% |
| 30 | 4733 | 53.4% ± 0.7% |

**Momento da previsão** (vela atual ainda aberta; motor sem memória recente)

| Segundo da vela atual | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| 15 | 61644 | 51.6% | 3534 | 54.1% ± 0.8% |
| 40 | 61644 | 51.8% | 4139 | 54.4% ± 0.8% |
| 57 | 61644 | 52.1% | 4646 | 54.5% ± 0.7% |

## Expiração de 5 minutos

Velas previstas: 223195 (1162 empates). Fusão dos 100: **52.2% ± 0.1%** de acerto da direção em todas as velas. Regularização da fusão escolhida no último terço de C: 0.3. Peso por desempenho recente: desligado (não reduziu o log loss em C — só é avaliado na expiração de 1 minuto).

| Referência | Acerto da direção | Log loss | Cobertura |
|---|---|---|---|
| Aleatório | 50.0% | 0.6931 | 100% |
| Classe majoritária | 50.6% | 0.6931 | 100% |
| Persistência (repetir a última vela) | 49.8% | – | 96% |
| Melhor especialista sozinho (Validação estatística) | 52.7% | – | 29% |
| Modelo: Regressão logística | 51.9% | 0.6921 | 100% |
| Modelo: Modelo bayesiano | 51.8% | 0.6926 | 100% |
| Modelo: Random Forest | 52.0% | 0.6921 | 100% |
| Modelo: Gradient Boosting | 51.8% | 0.6922 | 100% |
| Modelo: Boosting regularizado | 52.0% | 0.6920 | 100% |
| Departamento: PRICE ACTION | 51.8% | 0.6922 | 100% |
| Departamento: ANÁLISE TÉCNICA | 51.7% | 0.6925 | 100% |
| Departamento: ESTATÍSTICA | 52.1% | 0.6919 | 100% |
| Departamento: PADRÕES | 51.7% | 0.6925 | 100% |
| Ensemble dos 4 departamentos | 52.1% | 0.6920 | 100% |
| Fusão dos 100 (calibrada) | 52.2% | 0.6919 | 100% |

Brier 0.2494 (referência 0.2500) · erro de calibração 0.72 pp.

| Chance prevista de verde | Verde de fato | Velas |
|---|---|---|
| 43.6% | 45.4% | 22203 |
| 46.9% | 46.4% | 22203 |
| 48.1% | 47.7% | 22203 |
| 48.9% | 48.4% | 22204 |
| 49.6% | 48.7% | 22203 |
| 50.2% | 49.3% | 22203 |
| 50.9% | 50.4% | 22204 |
| 51.6% | 51.1% | 22203 |
| 52.7% | 52.2% | 22203 |
| 55.3% | 54.4% | 22204 |

**Entradas por chance mínima** (empates devolvidos; ponto de equilíbrio = 1 ÷ (1 + payout): 80% → 55,56%, 83% → 54,64%, 87% → 53,48%, 90% → 52,63%)

| Chance mínima | Entradas | Por dia | Acerto (± EP) | Resultado por entrada a 80% | a 83% | a 87% | a 90% |
|---|---|---|---|---|---|---|---|
| 50.0% | 223195 | 1440.0 | 52.2% ± 0.1% | -0.061 | -0.045 | -0.024 | -0.009 |
| 50.5% | 188485 | 1216.1 | 52.5% ± 0.1% | -0.054 | -0.039 | -0.018 | -0.002 |
| 51.0% | 155401 | 1002.6 | 52.8% ± 0.1% | -0.049 | -0.033 | -0.012 | +0.004 |
| 51.5% | 125556 | 810.1 | 53.2% ± 0.1% | -0.042 | -0.026 | -0.005 | +0.011 |
| 52.0% | 99952 | 644.9 | 53.6% ± 0.2% | -0.036 | -0.020 | +0.001 | +0.018 |
| 52.5% | 78892 | 509.0 | 54.0% ± 0.2% | -0.029 | -0.013 | +0.009 | +0.025 |
| 53.0% | 62302 | 402.0 | 54.4% ± 0.2% | -0.021 | -0.005 | +0.017 | +0.033 |
| 53.5% | 49366 | 318.5 | 54.4% ± 0.2% | -0.021 | -0.005 | +0.017 | +0.033 |
| 54.0% | 39228 | 253.1 | 54.7% ± 0.3% | -0.016 | +0.001 | +0.023 | +0.039 |
| 54.5% | 31220 | 201.4 | 55.0% ± 0.3% | -0.010 | +0.007 | +0.029 | +0.045 |
| 55.0% | 24806 | 160.0 | 55.3% ± 0.3% | -0.005 | +0.012 | +0.034 | +0.050 |
| 55.5% | 19610 | 126.5 | 55.3% ± 0.4% | -0.004 | +0.013 | +0.035 | +0.052 |
| 56.0% | 15600 | 100.6 | 55.7% ± 0.4% | +0.002 | +0.019 | +0.041 | +0.058 |
| 57.0% | 9830 | 63.4 | 56.0% ± 0.5% | +0.008 | +0.025 | +0.048 | +0.064 |
| 58.0% | 6088 | 39.3 | 56.4% ± 0.6% | +0.015 | +0.031 | +0.054 | +0.071 |
| 59.0% | 3718 | 24.0 | 56.3% ± 0.8% | +0.014 | +0.031 | +0.053 | +0.070 |
| 60.0% | 2265 | 14.6 | 56.2% ± 1.0% | +0.012 | +0.029 | +0.051 | +0.068 |
| 61.0% | 1361 | 8.8 | 54.7% ± 1.4% | -0.015 | +0.001 | +0.023 | +0.040 |
| 62.0% | 814 | 5.3 | 54.7% ± 1.8% | -0.015 | +0.001 | +0.023 | +0.039 |
| 63.0% | 436 | 2.8 | 56.4% ± 2.4% | +0.014 | +0.031 | +0.054 | +0.071 |
| 64.0% | 236 | 1.5 | 53.6% ± 3.3% | -0.035 | -0.019 | +0.003 | +0.019 |
| 65.0% | 104 | 0.7 | 50.0% ± 4.9% | -0.100 | -0.085 | -0.065 | -0.050 |
| 66.0% | 45 | 0.3 | 62.2% ± 7.2% | +0.120 | +0.139 | +0.164 | +0.182 |

**Força da conclusão** (o aplicativo conclui um lado em todas as velas; a força é a faixa da distância de 50%, com limites fixados em C)

| Força | Velas | Por dia | Acerto (± EP) |
|---|---|---|---|
| FRACA | 111034 | 716.4 | 50.9% ± 0.2% |
| MÉDIA | 77714 | 501.4 | 52.8% ± 0.2% |
| FORTE | 22182 | 143.1 | 54.5% ± 0.3% |
| MUITO FORTE | 8738 | 56.4 | 55.7% ± 0.5% |
| EXTREMA | 2365 | 15.3 | 56.4% ± 1.0% |

**As velas de maior convicção** (os 15%, 5% e 1% mais convictos de cada previsor, limites fixados em C)

| Previsor | 15% mais convictos | 5% | 1% |
|---|---|---|---|
| Modelo: Regressão logística | 54.1% ± 0.3% (210/dia) | 55.2% ± 0.5% (69/dia) | 56.1% ± 1.1% (13/dia) |
| Modelo: Modelo bayesiano | 52.8% ± 0.3% (222/dia) | 52.9% ± 0.5% (78/dia) | 53.8% ± 1.0% (17/dia) |
| Modelo: Random Forest | 54.8% ± 0.3% (214/dia) | 55.3% ± 0.5% (72/dia) | 55.2% ± 1.0% (15/dia) |
| Modelo: Gradient Boosting | 54.4% ± 0.3% (224/dia) | 54.9% ± 0.5% (75/dia) | 54.9% ± 1.0% (15/dia) |
| Modelo: Boosting regularizado | 54.8% ± 0.3% (216/dia) | 55.1% ± 0.5% (70/dia) | 55.0% ± 1.1% (13/dia) |
| Fusão dos 100 | 54.9% ± 0.3% (215/dia) | 55.8% ± 0.5% (72/dia) | 56.4% ± 1.0% (15/dia) |

| Horário (UTC) | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| 0h–4h | 37044 | 51.9% | 2757 | 57.3% |
| 4h–8h | 36954 | 52.1% | 2877 | 56.4% |
| 8h–12h | 36914 | 51.6% | 3504 | 53.2% |
| 12h–16h | 37040 | 51.9% | 3955 | 53.3% |
| 16h–20h | 37047 | 53.0% | 2413 | 59.1% |
| 20h–24h | 37034 | 52.4% | 2774 | 55.9% |

| Regime | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| tendência de baixa · volatilidade baixa | 15931 | 51.0% | 174 | 56.9% |
| tendência de baixa · volatilidade normal | 57972 | 52.2% | 3599 | 55.9% |
| tendência de baixa · volatilidade alta | 11779 | 52.7% | 2702 | 55.0% |
| sem tendência · volatilidade baixa | 8681 | 51.5% | 9 | 55.6% |
| sem tendência · volatilidade normal | 37939 | 51.4% | 315 | 57.8% |
| sem tendência · volatilidade alta | 4746 | 50.7% | 446 | 52.0% |
| tendência de alta · volatilidade baixa | 16629 | 51.3% | 262 | 54.6% |
| tendência de alta · volatilidade normal | 56049 | 53.1% | 6484 | 56.3% |
| tendência de alta · volatilidade alta | 12307 | 53.6% | 4289 | 54.6% |

Matriz de confusão da regra a 83% de payout (linhas = real, colunas = VENDA / não cobre o payout / COMPRA): vermelha 6422 / 102963 / 2980; verde 5148 / 100790 / 3730. Precision COMPRA 55.6%, VENDA 55.5%; recall COMPRA 3.4%, VENDA 5.7%; F1 COMPRA 0.064, VENDA 0.104; balanced accuracy das entradas 55.5%.

**Atraso da entrada** (dados de 1 segundo, 43 dias; entradas a 83%; o preço de referência passa a ser o do segundo da entrada)

| Segundos depois da abertura | Entradas | Acerto (± EP) |
|---|---|---|
| 0 | 4515 | 55.7% ± 0.7% |
| 1 | 4515 | 55.5% ± 0.7% |
| 2 | 4515 | 55.6% ± 0.7% |
| 3 | 4515 | 55.7% ± 0.7% |
| 5 | 4515 | 55.6% ± 0.7% |
| 10 | 4515 | 55.1% ± 0.7% |
| 15 | 4515 | 55.1% ± 0.7% |
| 30 | 4515 | 55.2% ± 0.7% |

**Momento da previsão** (vela atual ainda aberta; motor sem memória recente)

| Segundo da vela atual | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| 15 | 61794 | 51.8% | 3091 | 54.9% ± 0.9% |
| 40 | 61794 | 52.2% | 3941 | 55.0% ± 0.8% |
| 57 | 61794 | 52.4% | 4485 | 55.5% ± 0.7% |

## Os 100 especialistas no teste (expiração de 1 minuto)

Opina = parcela das velas em que o especialista teve evidência. Acerto = lado da tabela dele contra a vela seguinte, só quando opinou. Peso = coeficiente na fusão (ajustado em conjunto: especialistas parecidos dividem o peso; negativo = a fusão usa a leitura para descontar outro especialista parecido).

| Código | Especialista | Tipo | Opina | Acerto (± EP) | Peso |
|---|---|---|---|---|---|
| PA-01 | Estrutura de mercado | medido nas velas | 100% | 50.5% ± 0.1% | 0.022 |
| PA-02 | Microestrutura de candles | medido nas velas | 100% | 50.2% ± 0.1% | 0.007 |
| PA-03 | Pressão compradora | medido nas velas | 100% | 50.3% ± 0.1% | -0.004 |
| PA-04 | Pressão vendedora | medido nas velas | 100% | 51.1% ± 0.1% | 0.005 |
| PA-05 | Momentum de preço | medido nas velas | 100% | 50.2% ± 0.1% | 0.016 |
| PA-06 | Aceleração direcional | medido nas velas | 100% | 50.8% ± 0.1% | 0.005 |
| PA-07 | Desaceleração | medido nas velas | 38% | 50.4% ± 0.2% | -0.013 |
| PA-08 | Rejeições de preço | medido nas velas | 100% | 51.7% ± 0.1% | 0.006 |
| PA-09 | Suportes | medido nas velas | 24% | 50.1% ± 0.2% | -0.008 |
| PA-10 | Resistências | medido nas velas | 22% | 50.5% ± 0.2% | 0.080 |
| PA-11 | Rompimentos | medido nas velas | 15% | 50.3% ± 0.3% | -0.006 |
| PA-12 | Falsos rompimentos | medido nas velas | 6% | 52.1% ± 0.4% | 0.003 |
| PA-13 | Retrações | medido nas velas | 77% | 51.0% ± 0.1% | 0.031 |
| PA-14 | Continuação de movimento | medido nas velas | 58% | 51.0% ± 0.1% | -0.034 |
| PA-15 | Exaustão compradora | medido nas velas | 8% | 53.1% ± 0.4% | 0.016 |
| PA-16 | Exaustão vendedora | medido nas velas | 8% | 49.9% ± 0.4% | 0.010 |
| PA-17 | Mudanças de estrutura | medido nas velas | 4% | 51.4% ± 0.5% | -0.148 |
| PA-18 | Sequências direcionais | medido nas velas | 100% | 50.1% ± 0.1% | 0.012 |
| PA-19 | Corpos e pavios | medido nas velas | 100% | 51.8% ± 0.1% | -0.007 |
| PA-20 | Posição do fechamento | medido nas velas | 100% | 52.6% ± 0.1% | -0.001 |
| PA-21 | Expansão de candles | medido nas velas | 19% | 51.4% ± 0.3% | -0.002 |
| PA-22 | Compressão de candles | medido nas velas | 22% | 50.4% ± 0.2% | -0.055 |
| PA-23 | Microtendências | medido nas velas | 100% | 50.3% ± 0.1% | 0.031 |
| PA-24 | Reversões | medido nas velas | 9% | 52.3% ± 0.4% | -0.031 |
| PA-25 | Contexto do price action | medido nas velas | 100% | 51.0% ± 0.1% | -0.031 |
| AT-01 | RSI | medido nas velas | 100% | 50.3% ± 0.1% | 0.022 |
| AT-02 | MACD | medido nas velas | 100% | 50.2% ± 0.1% | 0.015 |
| AT-03 | Estocástico | medido nas velas | 100% | 51.3% ± 0.1% | -0.050 |
| AT-04 | Bollinger Bands | medido nas velas | 99% | 50.3% ± 0.1% | 0.009 |
| AT-05 | ATR | medido nas velas | 100% | 50.5% ± 0.1% | -0.026 |
| AT-06 | EMA | medido nas velas | 100% | 50.7% ± 0.1% | 0.015 |
| AT-07 | SMA | medido nas velas | 100% | 50.5% ± 0.1% | 0.028 |
| AT-08 | VWAP | medido nas velas | 100% | 50.5% ± 0.1% | 0.006 |
| AT-09 | ADX | medido nas velas | 94% | 50.8% ± 0.1% | 0.027 |
| AT-10 | CCI | medido nas velas | 100% | 50.6% ± 0.1% | 0.014 |
| AT-11 | Williams %R | medido nas velas | 100% | 50.8% ± 0.1% | 0.008 |
| AT-12 | Momentum | medido nas velas | 100% | 50.5% ± 0.1% | 0.010 |
| AT-13 | ROC | medido nas velas | 100% | 50.0% ± 0.1% | -0.038 |
| AT-14 | MFI | medido nas velas | 100% | 50.8% ± 0.1% | 0.046 |
| AT-15 | OBV | medido nas velas | 100% | 50.4% ± 0.1% | 0.030 |
| AT-16 | Parabolic SAR | medido nas velas | 100% | 50.6% ± 0.1% | -0.006 |
| AT-17 | Supertrend | medido nas velas | 100% | 50.9% ± 0.1% | 0.004 |
| AT-18 | Ichimoku | medido nas velas | 100% | 50.5% ± 0.1% | 0.032 |
| AT-19 | Keltner Channels | medido nas velas | 100% | 50.3% ± 0.1% | 0.017 |
| AT-20 | Donchian Channels | medido nas velas | 100% | 50.9% ± 0.1% | 0.011 |
| AT-21 | Volume Profile | medido nas velas | 100% | 50.5% ± 0.1% | 0.008 |
| AT-22 | Divergências | medido nas velas | 10% | 51.3% ± 0.3% | 0.043 |
| AT-23 | Confluência de indicadores | medido nas velas | 100% | 50.7% ± 0.1% | 0.032 |
| AT-24 | Regimes de volatilidade | medido nas velas | 100% | 50.1% ± 0.1% | -0.001 |
| AT-25 | Contexto técnico combinado | medido nas velas | 100% | 50.6% ± 0.1% | 0.019 |
| ES-01 | Probabilidade condicional | medido nas velas | 100% | 51.3% ± 0.1% | -0.013 |
| ES-02 | Distribuição de retornos | medido nas velas | 100% | 51.5% ± 0.1% | 0.003 |
| ES-03 | Cadeias de Markov | medido nas velas | 100% | 51.2% ± 0.1% | 0.002 |
| ES-04 | Autocorrelação | medido nas velas | 100% | 49.8% ± 0.1% | -0.059 |
| ES-05 | Regressão logística | modelo treinado | 100% | 52.9% ± 0.1% | 0.151 |
| ES-06 | Modelo bayesiano | modelo treinado | 100% | 52.0% ± 0.1% | -0.834 |
| ES-07 | Random Forest | modelo treinado | 100% | 53.3% ± 0.1% | 0.302 |
| ES-08 | Gradient Boosting | modelo treinado | 100% | 53.3% ± 0.1% | 0.336 |
| ES-09 | Boosting regularizado | modelo treinado | 100% | 53.4% ± 0.1% | 0.365 |
| ES-10 | Séries temporais | medido nas velas | 100% | 49.9% ± 0.1% | 0.000 |
| ES-11 | Análise de volatilidade | medido nas velas | 100% | 50.4% ± 0.1% | -0.001 |
| ES-12 | Reversão à média | medido nas velas | 99% | 50.3% ± 0.1% | 0.009 |
| ES-13 | Modelo de continuidade | medido nas velas | 100% | 51.0% ± 0.1% | 0.006 |
| ES-14 | Entropia de mercado | medido nas velas | 72% | 50.5% ± 0.1% | 0.036 |
| ES-15 | Análise de assimetria | medido nas velas | 100% | 50.4% ± 0.1% | 0.038 |
| ES-16 | Distribuição de amplitude | medido nas velas | 100% | 52.0% ± 0.1% | -0.006 |
| ES-17 | Frequência de transições | medido nas velas | 100% | 50.9% ± 0.1% | 0.004 |
| ES-18 | Probabilidade de sequência | medido nas velas | 100% | 51.2% ± 0.1% | 0.005 |
| ES-19 | Modelagem de regimes | medido nas velas | 100% | 51.4% ± 0.1% | -0.002 |
| ES-20 | Mudanças estruturais | medido nas velas | 100% | 50.0% ± 0.1% | 0.005 |
| ES-21 | Ensemble de previsões | derivado dos modelos | 100% | 53.3% ± 0.1% | 0.009 |
| ES-22 | Calibração de probabilidades | derivado dos modelos | 100% | 53.1% ± 0.1% | 0.002 |
| ES-23 | Detecção de anomalias | medido nas velas | 11% | 51.1% ± 0.3% | 0.028 |
| ES-24 | Validação estatística | medido nas velas | 29% | 51.0% ± 0.2% | 0.020 |
| ES-25 | Avaliação de incerteza | derivado dos modelos | 79% | 53.9% ± 0.1% | -0.001 |
| PD-01 | Engolfo de alta | medido nas velas | 8% | 51.5% ± 0.4% | 0.018 |
| PD-02 | Engolfo de baixa | medido nas velas | 8% | 51.8% ± 0.4% | -0.012 |
| PD-03 | Martelo | medido nas velas | 9% | 51.6% ± 0.4% | -0.011 |
| PD-04 | Estrela cadente | medido nas velas | 9% | 52.2% ± 0.4% | 0.020 |
| PD-05 | Doji | medido nas velas | 8% | 51.9% ± 0.4% | 0.018 |
| PD-06 | Estrela da manhã | medido nas velas | 2% | 51.8% ± 0.8% | -0.044 |
| PD-07 | Estrela da tarde | medido nas velas | 2% | 50.3% ± 0.8% | -0.001 |
| PD-08 | Harami | medido nas velas | 14% | 51.8% ± 0.3% | 0.060 |
| PD-09 | Inside bar | medido nas velas | 22% | 50.8% ± 0.2% | 0.034 |
| PD-10 | Outside bar | medido nas velas | 7% | 50.0% ± 0.4% | -0.002 |
| PD-11 | Pin bar | medido nas velas | 4% | 53.6% ± 0.5% | 0.039 |
| PD-12 | Marubozu | medido nas velas | 22% | 53.8% ± 0.2% | -0.012 |
| PD-13 | Tweezer top | medido nas velas | 3% | 52.4% ± 0.6% | 0.052 |
| PD-14 | Tweezer bottom | medido nas velas | 3% | 52.6% ± 0.6% | -0.028 |
| PD-15 | Três soldados brancos | medido nas velas | 4% | 49.4% ± 0.6% | 0.002 |
| PD-16 | Três corvos negros | medido nas velas | 4% | 50.3% ± 0.6% | -0.012 |
| PD-17 | Três métodos de alta | medido nas velas | 0% | 55.3% ± 2.4% | -0.014 |
| PD-18 | Três métodos de baixa | medido nas velas | 0% | 51.9% ± 2.2% | 0.192 |
| PD-19 | Sequências de reversão | medido nas velas | 7% | 51.6% ± 0.4% | 0.016 |
| PD-20 | Sequências de continuidade | medido nas velas | 12% | 49.7% ± 0.3% | 0.001 |
| PD-21 | Padrões de exaustão | medido nas velas | 1% | 48.9% ± 1.0% | -0.003 |
| PD-22 | Padrões de compressão | medido nas velas | 14% | 50.1% ± 0.3% | 0.018 |
| PD-23 | Padrões de expansão | medido nas velas | 14% | 51.9% ± 0.3% | 0.011 |
| PD-24 | Padrões probabilísticos | medido nas velas | 100% | 51.6% ± 0.1% | -0.002 |
| PD-25 | Padrões combinados | medido nas velas | 100% | 51.0% ± 0.1% | 0.011 |

Especialistas que não opinaram nenhuma vez no teste: 0. Especialistas com acerto acima de 50% por mais de 2 erros-padrão: 79.

## O que não foi medido

- A cotação da corretora: as velas são da Binance (BTCUSDT). A vela da corretora pode abrir e fechar em outro preço.
- Ativos OTC: não existem neste laboratório e não são simulados.
- Latência do aparelho e da rede, e o atraso do toque humano além do que a tabela de atraso mostra.
- Payout variável ao longo do dia: o aplicativo usa o payout que você informa.
- Nada foi validado em aparelho físico.
