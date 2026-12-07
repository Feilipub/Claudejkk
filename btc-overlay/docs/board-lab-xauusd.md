# ORÁCULO BINARY INTELLIGENCE — laboratório dos 100 especialistas — XAUUSD

Gerado por `Backtest board` a partir de velas M1 reais e fechadas. Tudo abaixo vem do período de teste, que nenhum modelo, tabela ou peso viu. Desempenho passado não garante resultado futuro.

| Etapa | Período | Para quê |
|---|---|---|
| A | 2025-01-01 a 2025-12-31 | treino dos cinco modelos |
| B | 2026-01-01 a 2026-03-31 | tabela de cada especialista (os medidos nas velas usam A e B) |
| C | 2026-04-01 a 2026-06-30 | pesos da fusão, departamentos, calibração e faixas de confiança |
| D | 2026-07-01 a 2026-12-06 | **teste** |

Entre as etapas, 60 velas são descartadas. Resultado de uma previsão feita no fechamento da vela *i*: fechamento da vela *i + expiração* contra a abertura da vela *i + 1*. Igual = empate (devolvido).

Conferência do motor: 2361 velas do teste recalculadas pelo motor do aplicativo: maior diferença 0.000 pp; 0 acima de 0,2 pp.

## Expiração de 1 minuto

Velas previstas: 228926 (65913 empates). Fusão dos 100: **52.8% ± 0.1%** de acerto da direção em todas as velas. Regularização da fusão escolhida no último terço de C: 0.3. Peso por desempenho recente: ligado (reduziu o log loss em C: 0.68847 contra 0.68855).

| Referência | Acerto da direção | Log loss | Cobertura |
|---|---|---|---|
| Aleatório | 50.0% | 0.6931 | 100% |
| Classe majoritária | 50.7% | 0.6931 | 100% |
| Persistência (repetir a última vela) | 52.2% | – | 82% |
| Melhor especialista sozinho (Marubozu) | 53.9% | – | 22% |
| Modelo: Regressão logística | 52.6% | 0.6925 | 100% |
| Modelo: Modelo bayesiano | 52.4% | 0.6924 | 100% |
| Modelo: Random Forest | 52.7% | 0.6909 | 100% |
| Modelo: Gradient Boosting | 52.9% | 0.6922 | 100% |
| Modelo: Boosting regularizado | 52.7% | 0.6917 | 100% |
| Departamento: PRICE ACTION | 52.5% | 0.6911 | 100% |
| Departamento: ANÁLISE TÉCNICA | 51.6% | 0.6920 | 100% |
| Departamento: ESTATÍSTICA | 52.8% | 0.6905 | 100% |
| Departamento: PADRÕES | 52.0% | 0.6919 | 100% |
| Ensemble dos 4 departamentos | 52.7% | 0.6906 | 100% |
| Fusão dos 100 (calibrada) | 52.8% | 0.6907 | 100% |

Brier 0.2488 (referência 0.2500) · erro de calibração 1.17 pp.

| Chance prevista de verde | Verde de fato | Velas |
|---|---|---|
| 41.1% | 42.0% | 16301 |
| 43.5% | 46.3% | 16301 |
| 45.5% | 47.3% | 16301 |
| 47.2% | 47.7% | 16302 |
| 48.4% | 48.9% | 16301 |
| 49.6% | 50.3% | 16301 |
| 50.9% | 51.0% | 16302 |
| 52.5% | 51.3% | 16301 |
| 54.4% | 52.9% | 16301 |
| 57.1% | 55.4% | 16302 |

**Entradas por chance mínima** (empates devolvidos; ponto de equilíbrio = 1 ÷ (1 + payout): 80% → 55,56%, 83% → 54,64%, 87% → 53,48%, 90% → 52,63%)

| Chance mínima | Entradas | Por dia | Acerto (± EP) | Resultado por entrada a 80% | a 83% | a 87% | a 90% |
|---|---|---|---|---|---|---|---|
| 50.0% | 228926 | 1439.8 | 52.8% ± 0.1% | -0.049 | -0.033 | -0.012 | +0.004 |
| 50.5% | 211862 | 1332.5 | 53.0% ± 0.1% | -0.046 | -0.030 | -0.009 | +0.007 |
| 51.0% | 194633 | 1224.1 | 53.3% ± 0.1% | -0.040 | -0.024 | -0.003 | +0.013 |
| 51.5% | 177993 | 1119.5 | 53.6% ± 0.1% | -0.035 | -0.019 | +0.002 | +0.018 |
| 52.0% | 161805 | 1017.7 | 53.9% ± 0.1% | -0.031 | -0.014 | +0.007 | +0.023 |
| 52.5% | 146321 | 920.3 | 54.1% ± 0.2% | -0.025 | -0.009 | +0.013 | +0.029 |
| 53.0% | 132038 | 830.4 | 54.4% ± 0.2% | -0.021 | -0.005 | +0.017 | +0.033 |
| 53.5% | 119089 | 749.0 | 54.6% ± 0.2% | -0.017 | -0.001 | +0.021 | +0.038 |
| 54.0% | 107143 | 673.9 | 54.9% ± 0.2% | -0.011 | +0.005 | +0.027 | +0.044 |
| 54.5% | 96121 | 604.5 | 55.1% ± 0.2% | -0.008 | +0.008 | +0.030 | +0.047 |
| 55.0% | 84932 | 534.2 | 55.4% ± 0.2% | -0.002 | +0.015 | +0.037 | +0.053 |
| 55.5% | 73668 | 463.3 | 55.8% ± 0.2% | +0.004 | +0.020 | +0.043 | +0.059 |
| 56.0% | 62888 | 395.5 | 56.2% ± 0.2% | +0.011 | +0.028 | +0.050 | +0.067 |
| 57.0% | 43720 | 275.0 | 57.2% ± 0.3% | +0.030 | +0.047 | +0.070 | +0.087 |
| 58.0% | 26671 | 167.7 | 58.0% ± 0.4% | +0.044 | +0.061 | +0.085 | +0.102 |
| 59.0% | 14328 | 90.1 | 60.1% ± 0.6% | +0.081 | +0.099 | +0.123 | +0.141 |
| 60.0% | 7037 | 44.3 | 61.7% ± 0.8% | +0.111 | +0.130 | +0.155 | +0.173 |
| 61.0% | 3078 | 19.4 | 62.7% ± 1.3% | +0.129 | +0.148 | +0.173 | +0.192 |
| 62.0% | 1085 | 6.8 | 64.5% ± 2.1% | +0.162 | +0.181 | +0.207 | +0.226 |
| 63.0% | 323 | 2.0 | 70.8% ± 3.8% | +0.275 | +0.296 | +0.325 | +0.346 |

| Confiança | Velas | Acerto |
|---|---|---|
| BAIXA | 80904 | 51.1% ± 0.2% |
| MODERADA | 59012 | 53.4% ± 0.2% |
| ALTA | 16228 | 56.2% ± 0.4% |
| MUITO ALTA | 6869 | 60.4% ± 0.6% |

| Horário (UTC) | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| 0h–4h | 28367 | 52.6% | 7743 | 55.4% |
| 4h–8h | 27048 | 53.0% | 8217 | 56.2% |
| 8h–12h | 27438 | 52.5% | 8048 | 55.0% |
| 12h–16h | 30520 | 51.8% | 6092 | 54.3% |
| 16h–20h | 27472 | 53.1% | 8052 | 55.7% |
| 20h–24h | 22168 | 54.3% | 7902 | 58.1% |

| Regime | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| tendência de baixa · volatilidade baixa | 15061 | 54.1% | 5896 | 57.5% |
| tendência de baixa · volatilidade normal | 41780 | 52.5% | 9765 | 55.4% |
| tendência de baixa · volatilidade alta | 11352 | 53.1% | 3374 | 57.8% |
| sem tendência · volatilidade baixa | 5009 | 52.6% | 1620 | 54.8% |
| sem tendência · volatilidade normal | 20458 | 52.5% | 3857 | 54.7% |
| sem tendência · volatilidade alta | 4291 | 52.3% | 1077 | 53.5% |
| tendência de alta · volatilidade baixa | 15011 | 53.9% | 6338 | 56.7% |
| tendência de alta · volatilidade normal | 38673 | 52.3% | 10399 | 54.8% |
| tendência de alta · volatilidade alta | 11378 | 53.3% | 3728 | 56.3% |

Matriz de confusão da regra a 83% de payout (linhas = real, colunas = VENDA / AGUARDAR / COMPRA): vermelha 17500 / 58508 / 6630; verde 13711 / 58451 / 8213. Precision COMPRA 55.3%, VENDA 56.1%; recall COMPRA 10.2%, VENDA 21.2%; F1 COMPRA 0.173, VENDA 0.307; balanced accuracy das entradas 55.7%.

## Expiração de 2 minutos

Velas previstas: 228925 (35215 empates). Fusão dos 100: **51.8% ± 0.1%** de acerto da direção em todas as velas. Regularização da fusão escolhida no último terço de C: 1.0. Peso por desempenho recente: desligado (não reduziu o log loss em C — só é avaliado na expiração de 1 minuto).

| Referência | Acerto da direção | Log loss | Cobertura |
|---|---|---|---|
| Aleatório | 50.0% | 0.6931 | 100% |
| Classe majoritária | 50.7% | 0.6930 | 100% |
| Persistência (repetir a última vela) | 51.5% | – | 78% |
| Melhor especialista sozinho (Marubozu) | 52.8% | – | 22% |
| Modelo: Regressão logística | 51.6% | 0.6933 | 100% |
| Modelo: Modelo bayesiano | 51.4% | 0.6928 | 100% |
| Modelo: Random Forest | 51.6% | 0.6922 | 100% |
| Modelo: Gradient Boosting | 51.9% | 0.6936 | 100% |
| Modelo: Boosting regularizado | 51.7% | 0.6928 | 100% |
| Departamento: PRICE ACTION | 51.7% | 0.6921 | 100% |
| Departamento: ANÁLISE TÉCNICA | 51.1% | 0.6928 | 100% |
| Departamento: ESTATÍSTICA | 51.9% | 0.6918 | 100% |
| Departamento: PADRÕES | 51.2% | 0.6926 | 100% |
| Ensemble dos 4 departamentos | 51.9% | 0.6919 | 100% |
| Fusão dos 100 (calibrada) | 51.8% | 0.6922 | 100% |

Brier 0.2495 (referência 0.2499) · erro de calibração 1.14 pp.

| Chance prevista de verde | Verde de fato | Velas |
|---|---|---|
| 43.1% | 44.9% | 19371 |
| 45.3% | 46.5% | 19371 |
| 46.7% | 48.6% | 19371 |
| 47.8% | 48.7% | 19371 |
| 48.6% | 49.1% | 19371 |
| 49.5% | 49.8% | 19371 |
| 50.5% | 49.3% | 19371 |
| 51.6% | 50.8% | 19371 |
| 52.9% | 51.8% | 19371 |
| 55.4% | 53.5% | 19371 |

**Entradas por chance mínima** (empates devolvidos; ponto de equilíbrio = 1 ÷ (1 + payout): 80% → 55,56%, 83% → 54,64%, 87% → 53,48%, 90% → 52,63%)

| Chance mínima | Entradas | Por dia | Acerto (± EP) | Resultado por entrada a 80% | a 83% | a 87% | a 90% |
|---|---|---|---|---|---|---|---|
| 50.0% | 228925 | 1439.8 | 51.8% ± 0.1% | -0.067 | -0.052 | -0.031 | -0.016 |
| 50.5% | 206875 | 1301.1 | 52.0% ± 0.1% | -0.063 | -0.048 | -0.027 | -0.011 |
| 51.0% | 183453 | 1153.8 | 52.3% ± 0.1% | -0.059 | -0.043 | -0.022 | -0.007 |
| 51.5% | 159296 | 1001.9 | 52.5% ± 0.1% | -0.055 | -0.039 | -0.018 | -0.002 |
| 52.0% | 136964 | 861.4 | 52.8% ± 0.1% | -0.050 | -0.034 | -0.013 | +0.003 |
| 52.5% | 117449 | 738.7 | 53.1% ± 0.2% | -0.045 | -0.029 | -0.008 | +0.008 |
| 53.0% | 100175 | 630.0 | 53.5% ± 0.2% | -0.037 | -0.021 | +0.001 | +0.017 |
| 53.5% | 83696 | 526.4 | 53.9% ± 0.2% | -0.030 | -0.014 | +0.007 | +0.024 |
| 54.0% | 68810 | 432.8 | 54.2% ± 0.2% | -0.024 | -0.008 | +0.014 | +0.030 |
| 54.5% | 56231 | 353.7 | 54.6% ± 0.2% | -0.018 | -0.001 | +0.020 | +0.037 |
| 55.0% | 44068 | 277.2 | 54.8% ± 0.3% | -0.014 | +0.002 | +0.024 | +0.041 |
| 55.5% | 32779 | 206.2 | 55.3% ± 0.3% | -0.004 | +0.013 | +0.035 | +0.051 |
| 56.0% | 23931 | 150.5 | 55.8% ± 0.4% | +0.004 | +0.020 | +0.043 | +0.059 |
| 57.0% | 13217 | 83.1 | 56.8% ± 0.5% | +0.023 | +0.040 | +0.062 | +0.079 |
| 58.0% | 7083 | 44.5 | 57.7% ± 0.7% | +0.039 | +0.057 | +0.080 | +0.097 |
| 59.0% | 3260 | 20.5 | 58.6% ± 1.0% | +0.055 | +0.073 | +0.096 | +0.114 |
| 60.0% | 1030 | 6.5 | 59.9% ± 1.8% | +0.078 | +0.096 | +0.120 | +0.138 |
| 61.0% | 225 | 1.4 | 63.4% ± 4.0% | +0.142 | +0.161 | +0.186 | +0.206 |

| Confiança | Velas | Acerto |
|---|---|---|
| BAIXA | 96316 | 50.6% ± 0.2% |
| MODERADA | 69426 | 52.2% ± 0.2% |
| ALTA | 19083 | 54.3% ± 0.4% |
| MUITO ALTA | 8885 | 57.1% ± 0.5% |

| Horário (UTC) | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| 0h–4h | 32965 | 51.7% | 3459 | 56.2% |
| 4h–8h | 32377 | 52.0% | 3830 | 53.8% |
| 8h–12h | 32696 | 51.9% | 3512 | 56.1% |
| 12h–16h | 33464 | 51.1% | 2532 | 55.3% |
| 16h–20h | 32612 | 51.7% | 3922 | 54.5% |
| 20h–24h | 29596 | 52.5% | 5342 | 56.1% |

| Regime | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| tendência de baixa · volatilidade baixa | 19860 | 52.3% | 5714 | 55.8% |
| tendência de baixa · volatilidade normal | 47852 | 51.6% | 2416 | 56.1% |
| tendência de baixa · volatilidade alta | 13808 | 51.9% | 2562 | 56.4% |
| sem tendência · volatilidade baixa | 6142 | 51.1% | 1163 | 55.1% |
| sem tendência · volatilidade normal | 22895 | 52.0% | 456 | 56.4% |
| sem tendência · volatilidade alta | 5025 | 51.5% | 642 | 50.3% |
| tendência de alta · volatilidade baixa | 19943 | 52.7% | 4958 | 54.6% |
| tendência de alta · volatilidade normal | 44463 | 51.4% | 1643 | 56.5% |
| tendência de alta · volatilidade alta | 13722 | 51.8% | 3043 | 54.7% |

Matriz de confusão da regra a 83% de payout (linhas = real, colunas = VENDA / AGUARDAR / COMPRA): vermelha 8972 / 86439 / 2825; verde 7262 / 84674 / 3538. Precision COMPRA 55.6%, VENDA 55.3%; recall COMPRA 3.7%, VENDA 9.1%; F1 COMPRA 0.069, VENDA 0.157; balanced accuracy das entradas 55.4%.

## Expiração de 3 minutos

Velas previstas: 228924 (26205 empates). Fusão dos 100: **51.5% ± 0.1%** de acerto da direção em todas as velas. Regularização da fusão escolhida no último terço de C: 3.0. Peso por desempenho recente: desligado (não reduziu o log loss em C — só é avaliado na expiração de 1 minuto).

| Referência | Acerto da direção | Log loss | Cobertura |
|---|---|---|---|
| Aleatório | 50.0% | 0.6931 | 100% |
| Classe majoritária | 50.6% | 0.6931 | 100% |
| Persistência (repetir a última vela) | 51.2% | – | 76% |
| Melhor especialista sozinho (Marubozu) | 52.5% | – | 22% |
| Modelo: Regressão logística | 51.3% | 0.6935 | 100% |
| Modelo: Modelo bayesiano | 51.3% | 0.6928 | 100% |
| Modelo: Random Forest | 51.3% | 0.6924 | 100% |
| Modelo: Gradient Boosting | 51.4% | 0.6937 | 100% |
| Modelo: Boosting regularizado | 51.3% | 0.6929 | 100% |
| Departamento: PRICE ACTION | 51.3% | 0.6925 | 100% |
| Departamento: ANÁLISE TÉCNICA | 51.1% | 0.6928 | 100% |
| Departamento: ESTATÍSTICA | 51.6% | 0.6923 | 100% |
| Departamento: PADRÕES | 50.9% | 0.6929 | 100% |
| Ensemble dos 4 departamentos | 51.5% | 0.6924 | 100% |
| Fusão dos 100 (calibrada) | 51.5% | 0.6925 | 100% |

Brier 0.2497 (referência 0.2500) · erro de calibração 1.07 pp.

| Chance prevista de verde | Verde de fato | Velas |
|---|---|---|
| 43.7% | 45.7% | 20271 |
| 46.3% | 47.1% | 20272 |
| 47.4% | 48.9% | 20272 |
| 48.2% | 49.0% | 20272 |
| 48.9% | 49.3% | 20272 |
| 49.6% | 49.4% | 20272 |
| 50.4% | 49.6% | 20272 |
| 51.3% | 50.4% | 20272 |
| 52.5% | 51.1% | 20272 |
| 55.1% | 53.3% | 20272 |

**Entradas por chance mínima** (empates devolvidos; ponto de equilíbrio = 1 ÷ (1 + payout): 80% → 55,56%, 83% → 54,64%, 87% → 53,48%, 90% → 52,63%)

| Chance mínima | Entradas | Por dia | Acerto (± EP) | Resultado por entrada a 80% | a 83% | a 87% | a 90% |
|---|---|---|---|---|---|---|---|
| 50.0% | 228924 | 1439.8 | 51.5% ± 0.1% | -0.073 | -0.057 | -0.037 | -0.021 |
| 50.5% | 201949 | 1270.1 | 51.7% ± 0.1% | -0.069 | -0.054 | -0.033 | -0.017 |
| 51.0% | 173987 | 1094.3 | 51.9% ± 0.1% | -0.065 | -0.049 | -0.029 | -0.013 |
| 51.5% | 146442 | 921.0 | 52.2% ± 0.1% | -0.060 | -0.044 | -0.023 | -0.008 |
| 52.0% | 120828 | 759.9 | 52.5% ± 0.2% | -0.055 | -0.039 | -0.018 | -0.003 |
| 52.5% | 97287 | 611.9 | 52.9% ± 0.2% | -0.047 | -0.031 | -0.010 | +0.006 |
| 53.0% | 78037 | 490.8 | 53.3% ± 0.2% | -0.040 | -0.024 | -0.003 | +0.013 |
| 53.5% | 62371 | 392.3 | 53.7% ± 0.2% | -0.033 | -0.017 | +0.005 | +0.021 |
| 54.0% | 48768 | 306.7 | 54.1% ± 0.2% | -0.026 | -0.010 | +0.012 | +0.028 |
| 54.5% | 36648 | 230.5 | 54.4% ± 0.3% | -0.021 | -0.004 | +0.018 | +0.034 |
| 55.0% | 28042 | 176.4 | 54.6% ± 0.3% | -0.017 | -0.001 | +0.021 | +0.038 |
| 55.5% | 21974 | 138.2 | 54.9% ± 0.4% | -0.011 | +0.005 | +0.027 | +0.044 |
| 56.0% | 17204 | 108.2 | 55.4% ± 0.4% | -0.003 | +0.013 | +0.035 | +0.052 |
| 57.0% | 10443 | 65.7 | 55.9% ± 0.5% | +0.005 | +0.022 | +0.045 | +0.061 |
| 58.0% | 6048 | 38.0 | 56.8% ± 0.7% | +0.022 | +0.039 | +0.061 | +0.079 |
| 59.0% | 3112 | 19.6 | 58.2% ± 1.0% | +0.047 | +0.064 | +0.088 | +0.105 |
| 60.0% | 1328 | 8.4 | 58.6% ± 1.5% | +0.055 | +0.073 | +0.096 | +0.114 |
| 61.0% | 503 | 3.2 | 57.3% ± 2.5% | +0.032 | +0.049 | +0.072 | +0.089 |
| 62.0% | 68 | 0.4 | 58.8% ± 6.9% | +0.059 | +0.076 | +0.100 | +0.118 |

| Confiança | Velas | Acerto |
|---|---|---|
| BAIXA | 101931 | 50.5% ± 0.2% |
| MODERADA | 71963 | 51.8% ± 0.2% |
| ALTA | 19696 | 53.9% ± 0.4% |
| MUITO ALTA | 9129 | 55.7% ± 0.5% |

| Horário (UTC) | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| 0h–4h | 34211 | 51.5% | 2578 | 56.2% |
| 4h–8h | 33756 | 51.8% | 2500 | 53.9% |
| 8h–12h | 34126 | 51.3% | 2336 | 55.1% |
| 12h–16h | 34457 | 50.9% | 1961 | 55.8% |
| 16h–20h | 33986 | 51.6% | 2837 | 53.6% |
| 20h–24h | 32183 | 52.1% | 4238 | 55.5% |

| Regime | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| tendência de baixa · volatilidade baixa | 21595 | 51.4% | 5840 | 54.6% |
| tendência de baixa · volatilidade normal | 49233 | 51.1% | 1 | 100.0% |
| tendência de baixa · volatilidade alta | 14648 | 52.0% | 1581 | 57.7% |
| sem tendência · volatilidade baixa | 6457 | 51.2% | 1077 | 56.6% |
| sem tendência · volatilidade normal | 23404 | 51.7% | 0 | 0.0% |
| sem tendência · volatilidade alta | 5254 | 52.2% | 306 | 48.0% |
| tendência de alta · volatilidade baixa | 21732 | 52.1% | 4785 | 54.4% |
| tendência de alta · volatilidade normal | 45925 | 51.4% | 154 | 59.1% |
| tendência de alta · volatilidade alta | 14471 | 51.7% | 2706 | 55.2% |

Matriz de confusão da regra a 83% de payout (linhas = real, colunas = VENDA / AGUARDAR / COMPRA): vermelha 5901 / 94204 / 2540; verde 4859 / 92065 / 3150. Precision COMPRA 55.4%, VENDA 54.8%; recall COMPRA 3.1%, VENDA 5.7%; F1 COMPRA 0.060, VENDA 0.104; balanced accuracy das entradas 55.1%.

## Expiração de 5 minutos

Velas previstas: 228922 (18457 empates). Fusão dos 100: **51.4% ± 0.1%** de acerto da direção em todas as velas. Regularização da fusão escolhida no último terço de C: 3.0. Peso por desempenho recente: desligado (não reduziu o log loss em C — só é avaliado na expiração de 1 minuto).

| Referência | Acerto da direção | Log loss | Cobertura |
|---|---|---|---|
| Aleatório | 50.0% | 0.6931 | 100% |
| Classe majoritária | 50.6% | 0.6931 | 100% |
| Persistência (repetir a última vela) | 50.9% | – | 75% |
| Melhor especialista sozinho (Marubozu) | 52.1% | – | 21% |
| Modelo: Regressão logística | 51.1% | 0.6935 | 100% |
| Modelo: Modelo bayesiano | 51.0% | 0.6928 | 100% |
| Modelo: Random Forest | 51.0% | 0.6926 | 100% |
| Modelo: Gradient Boosting | 51.2% | 0.6938 | 100% |
| Modelo: Boosting regularizado | 51.1% | 0.6931 | 100% |
| Departamento: PRICE ACTION | 51.2% | 0.6926 | 100% |
| Departamento: ANÁLISE TÉCNICA | 51.1% | 0.6929 | 100% |
| Departamento: ESTATÍSTICA | 51.5% | 0.6925 | 100% |
| Departamento: PADRÕES | 51.0% | 0.6928 | 100% |
| Ensemble dos 4 departamentos | 51.3% | 0.6925 | 100% |
| Fusão dos 100 (calibrada) | 51.4% | 0.6927 | 100% |

Brier 0.2498 (referência 0.2500) · erro de calibração 1.07 pp.

| Chance prevista de verde | Verde de fato | Velas |
|---|---|---|
| 43.6% | 46.6% | 21046 |
| 46.2% | 47.3% | 21047 |
| 47.4% | 48.4% | 21046 |
| 48.2% | 49.0% | 21047 |
| 49.0% | 49.0% | 21046 |
| 49.7% | 49.5% | 21047 |
| 50.4% | 49.8% | 21046 |
| 51.2% | 50.0% | 21047 |
| 52.3% | 51.0% | 21046 |
| 54.6% | 53.0% | 21047 |

**Entradas por chance mínima** (empates devolvidos; ponto de equilíbrio = 1 ÷ (1 + payout): 80% → 55,56%, 83% → 54,64%, 87% → 53,48%, 90% → 52,63%)

| Chance mínima | Entradas | Por dia | Acerto (± EP) | Resultado por entrada a 80% | a 83% | a 87% | a 90% |
|---|---|---|---|---|---|---|---|
| 50.0% | 228922 | 1439.8 | 51.4% ± 0.1% | -0.075 | -0.059 | -0.039 | -0.023 |
| 50.5% | 197013 | 1239.1 | 51.6% ± 0.1% | -0.071 | -0.055 | -0.035 | -0.019 |
| 51.0% | 166925 | 1049.9 | 51.9% ± 0.1% | -0.066 | -0.051 | -0.030 | -0.014 |
| 51.5% | 139690 | 878.6 | 52.1% ± 0.1% | -0.062 | -0.047 | -0.026 | -0.010 |
| 52.0% | 114865 | 722.4 | 52.4% ± 0.2% | -0.058 | -0.042 | -0.021 | -0.005 |
| 52.5% | 92851 | 584.0 | 52.7% ± 0.2% | -0.051 | -0.036 | -0.015 | +0.001 |
| 53.0% | 73465 | 462.1 | 53.0% ± 0.2% | -0.047 | -0.031 | -0.010 | +0.006 |
| 53.5% | 57198 | 359.7 | 53.3% ± 0.2% | -0.041 | -0.025 | -0.004 | +0.012 |
| 54.0% | 44509 | 279.9 | 53.5% ± 0.3% | -0.037 | -0.020 | +0.001 | +0.017 |
| 54.5% | 33862 | 213.0 | 53.7% ± 0.3% | -0.033 | -0.017 | +0.004 | +0.020 |
| 55.0% | 25125 | 158.0 | 54.3% ± 0.3% | -0.022 | -0.006 | +0.016 | +0.032 |
| 55.5% | 19801 | 124.5 | 54.4% ± 0.4% | -0.021 | -0.005 | +0.017 | +0.033 |
| 56.0% | 15611 | 98.2 | 54.7% ± 0.4% | -0.015 | +0.002 | +0.024 | +0.040 |
| 57.0% | 9525 | 59.9 | 55.6% ± 0.5% | +0.001 | +0.017 | +0.040 | +0.056 |
| 58.0% | 5363 | 33.7 | 56.7% ± 0.7% | +0.021 | +0.038 | +0.061 | +0.078 |
| 59.0% | 2754 | 17.3 | 58.1% ± 1.0% | +0.045 | +0.062 | +0.086 | +0.103 |
| 60.0% | 1332 | 8.4 | 59.8% ± 1.4% | +0.076 | +0.094 | +0.118 | +0.136 |
| 61.0% | 679 | 4.3 | 58.6% ± 2.0% | +0.054 | +0.072 | +0.095 | +0.113 |
| 62.0% | 201 | 1.3 | 57.0% ± 3.7% | +0.026 | +0.043 | +0.066 | +0.083 |

| Confiança | Velas | Acerto |
|---|---|---|
| BAIXA | 105141 | 50.5% ± 0.2% |
| MODERADA | 75209 | 51.7% ± 0.2% |
| ALTA | 20798 | 53.1% ± 0.3% |
| MUITO ALTA | 9317 | 55.2% ± 0.5% |

| Horário (UTC) | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| 0h–4h | 35287 | 51.2% | 2432 | 56.5% |
| 4h–8h | 34916 | 51.4% | 2348 | 53.2% |
| 8h–12h | 35119 | 51.2% | 2259 | 52.1% |
| 12h–16h | 35429 | 51.1% | 1869 | 55.0% |
| 16h–20h | 35269 | 51.6% | 2690 | 54.1% |
| 20h–24h | 34445 | 51.9% | 4105 | 54.6% |

| Regime | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| tendência de baixa · volatilidade baixa | 23253 | 51.3% | 5836 | 54.0% |
| tendência de baixa · volatilidade normal | 50323 | 50.8% | 0 | 0.0% |
| tendência de baixa · volatilidade alta | 15363 | 52.5% | 1104 | 58.1% |
| sem tendência · volatilidade baixa | 6716 | 50.0% | 963 | 53.9% |
| sem tendência · volatilidade normal | 23721 | 51.3% | 0 | 0.0% |
| sem tendência · volatilidade alta | 5429 | 50.9% | 174 | 46.0% |
| tendência de alta · volatilidade baixa | 23368 | 52.4% | 5294 | 54.3% |
| tendência de alta · volatilidade normal | 47018 | 51.4% | 3 | 66.7% |
| tendência de alta · volatilidade alta | 15274 | 51.8% | 2329 | 54.1% |

Matriz de confusão da regra a 83% de payout (linhas = real, colunas = VENDA / AGUARDAR / COMPRA): vermelha 6183 / 98499 / 1896; verde 5283 / 96263 / 2341. Precision COMPRA 55.3%, VENDA 53.9%; recall COMPRA 2.3%, VENDA 5.8%; F1 COMPRA 0.043, VENDA 0.105; balanced accuracy das entradas 54.6%.

## Os 100 especialistas no teste (expiração de 1 minuto)

Opina = parcela das velas em que o especialista teve evidência. Acerto = lado da tabela dele contra a vela seguinte, só quando opinou. Peso = coeficiente na fusão (ajustado em conjunto: especialistas parecidos dividem o peso; negativo = a fusão usa a leitura para descontar outro especialista parecido).

| Código | Especialista | Tipo | Opina | Acerto (± EP) | Peso |
|---|---|---|---|---|---|
| PA-01 | Estrutura de mercado | medido nas velas | 100% | 49.5% ± 0.1% | 0.142 |
| PA-02 | Microestrutura de candles | medido nas velas | 100% | 51.5% ± 0.1% | 0.068 |
| PA-03 | Pressão compradora | medido nas velas | 92% | 51.6% ± 0.1% | -0.036 |
| PA-04 | Pressão vendedora | medido nas velas | 84% | 51.0% ± 0.1% | -0.027 |
| PA-05 | Momentum de preço | medido nas velas | 100% | 51.1% ± 0.1% | 0.017 |
| PA-06 | Aceleração direcional | medido nas velas | 100% | 50.7% ± 0.1% | -0.034 |
| PA-07 | Desaceleração | medido nas velas | 29% | 50.2% ± 0.2% | -0.146 |
| PA-08 | Rejeições de preço | medido nas velas | 86% | 50.2% ± 0.1% | 0.245 |
| PA-09 | Suportes | medido nas velas | 26% | 51.9% ± 0.2% | -0.065 |
| PA-10 | Resistências | medido nas velas | 24% | 51.1% ± 0.3% | 0.053 |
| PA-11 | Rompimentos | medido nas velas | 17% | 52.5% ± 0.3% | 0.048 |
| PA-12 | Falsos rompimentos | medido nas velas | 5% | 52.4% ± 0.6% | 0.006 |
| PA-13 | Retrações | medido nas velas | 82% | 50.1% ± 0.1% | 0.150 |
| PA-14 | Continuação de movimento | medido nas velas | 49% | 52.5% ± 0.2% | 0.014 |
| PA-15 | Exaustão compradora | medido nas velas | 6% | 51.3% ± 0.5% | -0.007 |
| PA-16 | Exaustão vendedora | medido nas velas | 6% | 48.6% ± 0.5% | 0.036 |
| PA-17 | Mudanças de estrutura | medido nas velas | 4% | 52.8% ± 0.6% | 0.015 |
| PA-18 | Sequências direcionais | medido nas velas | 100% | 51.4% ± 0.1% | 0.063 |
| PA-19 | Corpos e pavios | medido nas velas | 86% | 52.1% ± 0.1% | 0.081 |
| PA-20 | Posição do fechamento | medido nas velas | 86% | 52.3% ± 0.1% | 0.090 |
| PA-21 | Expansão de candles | medido nas velas | 17% | 52.7% ± 0.3% | -0.000 |
| PA-22 | Compressão de candles | medido nas velas | 22% | 50.6% ± 0.3% | 0.052 |
| PA-23 | Microtendências | medido nas velas | 100% | 50.7% ± 0.1% | 0.006 |
| PA-24 | Reversões | medido nas velas | 10% | 52.1% ± 0.4% | -0.014 |
| PA-25 | Contexto do price action | medido nas velas | 100% | 51.9% ± 0.1% | 0.021 |
| AT-01 | RSI | medido nas velas | 100% | 50.1% ± 0.1% | 0.014 |
| AT-02 | MACD | medido nas velas | 100% | 50.2% ± 0.1% | 0.063 |
| AT-03 | Estocástico | medido nas velas | 100% | 51.3% ± 0.1% | -0.022 |
| AT-04 | Bollinger Bands | medido nas velas | 100% | 50.8% ± 0.1% | -0.029 |
| AT-05 | ATR | medido nas velas | 100% | 49.7% ± 0.1% | -0.108 |
| AT-06 | EMA | medido nas velas | 100% | 49.6% ± 0.1% | -0.085 |
| AT-07 | SMA | medido nas velas | 100% | 50.2% ± 0.1% | -0.131 |
| AT-08 | VWAP | medido nas velas | 100% | 50.3% ± 0.1% | -0.058 |
| AT-09 | ADX | medido nas velas | 94% | 49.6% ± 0.1% | 0.051 |
| AT-10 | CCI | medido nas velas | 100% | 50.7% ± 0.1% | -0.074 |
| AT-11 | Williams %R | medido nas velas | 100% | 50.8% ± 0.1% | 0.107 |
| AT-12 | Momentum | medido nas velas | 100% | 50.4% ± 0.1% | -0.004 |
| AT-13 | ROC | medido nas velas | 100% | 49.8% ± 0.1% | 0.003 |
| AT-14 | MFI | medido nas velas | 100% | 49.6% ± 0.1% | 0.044 |
| AT-15 | OBV | medido nas velas | 100% | 50.1% ± 0.1% | -0.016 |
| AT-16 | Parabolic SAR | medido nas velas | 100% | 50.4% ± 0.1% | 0.054 |
| AT-17 | Supertrend | medido nas velas | 100% | 50.9% ± 0.1% | -0.019 |
| AT-18 | Ichimoku | medido nas velas | 100% | 50.2% ± 0.1% | 0.090 |
| AT-19 | Keltner Channels | medido nas velas | 100% | 50.7% ± 0.1% | -0.030 |
| AT-20 | Donchian Channels | medido nas velas | 100% | 50.6% ± 0.1% | 0.121 |
| AT-21 | Volume Profile | medido nas velas | 100% | 50.2% ± 0.1% | -0.074 |
| AT-22 | Divergências | medido nas velas | 10% | 50.2% ± 0.4% | -0.021 |
| AT-23 | Confluência de indicadores | medido nas velas | 100% | 50.7% ± 0.1% | -0.051 |
| AT-24 | Regimes de volatilidade | medido nas velas | 100% | 49.6% ± 0.1% | -0.213 |
| AT-25 | Contexto técnico combinado | medido nas velas | 100% | 50.1% ± 0.1% | 0.122 |
| ES-01 | Probabilidade condicional | medido nas velas | 100% | 51.2% ± 0.1% | -0.022 |
| ES-02 | Distribuição de retornos | medido nas velas | 100% | 51.1% ± 0.1% | -0.020 |
| ES-03 | Cadeias de Markov | medido nas velas | 100% | 51.8% ± 0.1% | 0.039 |
| ES-04 | Autocorrelação | medido nas velas | 100% | 49.3% ± 0.1% | -0.071 |
| ES-05 | Regressão logística | modelo treinado | 100% | 52.4% ± 0.1% | 0.042 |
| ES-06 | Modelo bayesiano | modelo treinado | 100% | 52.2% ± 0.1% | -0.018 |
| ES-07 | Random Forest | modelo treinado | 100% | 52.5% ± 0.1% | 0.078 |
| ES-08 | Gradient Boosting | modelo treinado | 100% | 52.7% ± 0.1% | 0.114 |
| ES-09 | Boosting regularizado | modelo treinado | 100% | 52.7% ± 0.1% | 0.091 |
| ES-10 | Séries temporais | medido nas velas | 100% | 49.7% ± 0.1% | 0.030 |
| ES-11 | Análise de volatilidade | medido nas velas | 99% | 50.0% ± 0.1% | 0.083 |
| ES-12 | Reversão à média | medido nas velas | 100% | 50.8% ± 0.1% | -0.029 |
| ES-13 | Modelo de continuidade | medido nas velas | 100% | 50.0% ± 0.1% | -0.024 |
| ES-14 | Entropia de mercado | medido nas velas | 60% | 50.4% ± 0.2% | 0.045 |
| ES-15 | Análise de assimetria | medido nas velas | 100% | 49.4% ± 0.1% | -0.016 |
| ES-16 | Distribuição de amplitude | medido nas velas | 100% | 51.6% ± 0.1% | 0.021 |
| ES-17 | Frequência de transições | medido nas velas | 100% | 51.6% ± 0.1% | 0.013 |
| ES-18 | Probabilidade de sequência | medido nas velas | 100% | 51.2% ± 0.1% | -0.018 |
| ES-19 | Modelagem de regimes | medido nas velas | 100% | 51.2% ± 0.1% | -0.022 |
| ES-20 | Mudanças estruturais | medido nas velas | 100% | 50.3% ± 0.1% | -0.122 |
| ES-21 | Ensemble de previsões | derivado dos modelos | 100% | 52.4% ± 0.1% | 0.076 |
| ES-22 | Calibração de probabilidades | derivado dos modelos | 100% | 52.3% ± 0.1% | 0.011 |
| ES-23 | Detecção de anomalias | medido nas velas | 12% | 51.2% ± 0.4% | -0.210 |
| ES-24 | Validação estatística | medido nas velas | 35% | 50.3% ± 0.2% | -0.033 |
| ES-25 | Avaliação de incerteza | derivado dos modelos | 85% | 53.2% ± 0.1% | 0.053 |
| PD-01 | Engolfo de alta | medido nas velas | 4% | 51.4% ± 0.6% | -0.048 |
| PD-02 | Engolfo de baixa | medido nas velas | 4% | 51.6% ± 0.6% | -0.160 |
| PD-03 | Martelo | medido nas velas | 7% | 51.1% ± 0.5% | 0.138 |
| PD-04 | Estrela cadente | medido nas velas | 7% | 52.7% ± 0.5% | 0.003 |
| PD-05 | Doji | medido nas velas | 7% | 52.4% ± 0.5% | 0.072 |
| PD-06 | Estrela da manhã | medido nas velas | 2% | 51.6% ± 1.0% | -0.054 |
| PD-07 | Estrela da tarde | medido nas velas | 2% | 51.6% ± 1.0% | -0.159 |
| PD-08 | Harami | medido nas velas | 8% | 51.0% ± 0.4% | 0.089 |
| PD-09 | Inside bar | medido nas velas | 26% | 50.5% ± 0.2% | 0.256 |
| PD-10 | Outside bar | medido nas velas | 7% | 51.7% ± 0.5% | -0.059 |
| PD-11 | Pin bar | medido nas velas | 4% | 51.3% ± 0.7% | 0.189 |
| PD-12 | Marubozu | medido nas velas | 22% | 53.9% ± 0.3% | 0.065 |
| PD-13 | Tweezer top | medido nas velas | 3% | 54.8% ± 0.7% | 0.024 |
| PD-14 | Tweezer bottom | medido nas velas | 3% | 51.6% ± 0.7% | -0.090 |
| PD-15 | Três soldados brancos | medido nas velas | 2% | 50.8% ± 0.8% | -0.083 |
| PD-16 | Três corvos negros | medido nas velas | 2% | 51.9% ± 0.8% | -0.032 |
| PD-17 | Três métodos de alta | medido nas velas | 0% | 57.8% ± 2.7% | -0.060 |
| PD-18 | Três métodos de baixa | medido nas velas | 0% | 50.9% ± 2.6% | 0.140 |
| PD-19 | Sequências de reversão | medido nas velas | 5% | 50.4% ± 0.6% | 0.058 |
| PD-20 | Sequências de continuidade | medido nas velas | 9% | 52.0% ± 0.4% | -0.069 |
| PD-21 | Padrões de exaustão | medido nas velas | 1% | 50.2% ± 1.4% | -0.446 |
| PD-22 | Padrões de compressão | medido nas velas | 11% | 49.1% ± 0.4% | 0.019 |
| PD-23 | Padrões de expansão | medido nas velas | 14% | 52.5% ± 0.3% | 0.068 |
| PD-24 | Padrões probabilísticos | medido nas velas | 100% | 52.0% ± 0.1% | 0.037 |
| PD-25 | Padrões combinados | medido nas velas | 100% | 50.6% ± 0.1% | -0.022 |

Especialistas que não opinaram nenhuma vez no teste: 0. Especialistas com acerto acima de 50% por mais de 2 erros-padrão: 66.

## O que não foi medido

- A cotação da corretora: as velas são da Binance (PAXG/USDT, referência do ouro, não é o XAUUSD da corretora). A vela da corretora pode abrir e fechar em outro preço.
- Ativos OTC: não existem neste laboratório e não são simulados.
- Latência do aparelho e da rede, e o atraso do toque humano além do que a tabela de atraso mostra.
- Payout variável ao longo do dia: o aplicativo usa o payout que você informa.
- Nada foi validado em aparelho físico.
