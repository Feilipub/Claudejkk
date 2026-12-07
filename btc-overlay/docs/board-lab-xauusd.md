# ORÁCULO BINARY INTELLIGENCE — laboratório dos 100 especialistas — XAUUSD

Gerado por `Backtest board` a partir de velas M1 reais e fechadas. Tudo abaixo vem do período de teste, que nenhum modelo, tabela ou peso viu. Desempenho passado não garante resultado futuro.

| Etapa | Período | Para quê |
|---|---|---|
| A | 2025-01-01 a 2025-12-31 | treino dos cinco modelos |
| B | 2026-01-01 a 2026-03-31 | tabela de cada especialista (os medidos nas velas usam A e B) |
| C | 2026-04-01 a 2026-06-30 | pesos da fusão, departamentos, calibração e faixas de força |
| D | 2026-07-01 a 2026-12-06 | **teste** |

Entre as etapas, 60 velas são descartadas. Resultado de uma previsão feita no fechamento da vela *i*: fechamento da vela *i + expiração* contra a abertura da vela *i + 1*. Igual = empate (devolvido).

Conferência do motor: 2361 velas do teste recalculadas pelo motor do aplicativo: maior diferença 0.000 pp; 0 acima de 0,2 pp.

## Expiração de 1 minuto

Velas previstas: 228926 (65913 empates). Fusão dos 100: **53.0% ± 0.1%** de acerto da direção em todas as velas. Regularização da fusão escolhida no último terço de C: 3.0. Peso por desempenho recente: ligado (reduziu o log loss em C: 0.68826 contra 0.68834).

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
| Departamento: PRICE ACTION | 52.5% | 0.6910 | 100% |
| Departamento: ANÁLISE TÉCNICA | 51.6% | 0.6919 | 100% |
| Departamento: ESTATÍSTICA | 52.9% | 0.6902 | 100% |
| Departamento: PADRÕES | 52.0% | 0.6919 | 100% |
| Ensemble dos 4 departamentos | 52.6% | 0.6905 | 100% |
| Fusão dos 100 (calibrada) | 53.0% | 0.6902 | 100% |

Brier 0.2485 (referência 0.2500) · erro de calibração 0.83 pp.

| Chance prevista de verde | Verde de fato | Velas |
|---|---|---|
| 40.6% | 42.0% | 16301 |
| 44.5% | 45.5% | 16301 |
| 46.1% | 47.8% | 16301 |
| 47.5% | 47.9% | 16302 |
| 48.6% | 49.0% | 16301 |
| 49.6% | 49.9% | 16301 |
| 50.7% | 50.9% | 16302 |
| 51.9% | 51.5% | 16301 |
| 53.6% | 53.2% | 16301 |
| 57.6% | 55.4% | 16302 |

**Entradas por chance mínima** (empates devolvidos; ponto de equilíbrio = 1 ÷ (1 + payout): 80% → 55,56%, 83% → 54,64%, 87% → 53,48%, 90% → 52,63%)

| Chance mínima | Entradas | Por dia | Acerto (± EP) | Resultado por entrada a 80% | a 83% | a 87% | a 90% |
|---|---|---|---|---|---|---|---|
| 50.0% | 228926 | 1439.8 | 53.0% ± 0.1% | -0.046 | -0.031 | -0.009 | +0.007 |
| 50.5% | 208565 | 1311.7 | 53.2% ± 0.1% | -0.043 | -0.027 | -0.006 | +0.010 |
| 51.0% | 188546 | 1185.8 | 53.5% ± 0.1% | -0.037 | -0.021 | -0.000 | +0.016 |
| 51.5% | 169071 | 1063.3 | 53.8% ± 0.1% | -0.032 | -0.016 | +0.006 | +0.022 |
| 52.0% | 150528 | 946.7 | 54.1% ± 0.2% | -0.026 | -0.010 | +0.012 | +0.028 |
| 52.5% | 133723 | 841.0 | 54.4% ± 0.2% | -0.021 | -0.004 | +0.017 | +0.034 |
| 53.0% | 118720 | 746.7 | 54.7% ± 0.2% | -0.015 | +0.002 | +0.024 | +0.040 |
| 53.5% | 104678 | 658.4 | 55.0% ± 0.2% | -0.010 | +0.007 | +0.029 | +0.045 |
| 54.0% | 91686 | 576.6 | 55.4% ± 0.2% | -0.003 | +0.013 | +0.036 | +0.052 |
| 54.5% | 79588 | 500.6 | 55.9% ± 0.2% | +0.006 | +0.022 | +0.045 | +0.062 |
| 55.0% | 68654 | 431.8 | 56.3% ± 0.2% | +0.013 | +0.030 | +0.053 | +0.070 |
| 55.5% | 58755 | 369.5 | 56.8% ± 0.3% | +0.023 | +0.040 | +0.062 | +0.079 |
| 56.0% | 50308 | 316.4 | 57.1% ± 0.3% | +0.028 | +0.045 | +0.067 | +0.085 |
| 57.0% | 36498 | 229.5 | 58.3% ± 0.3% | +0.049 | +0.066 | +0.090 | +0.107 |
| 58.0% | 26237 | 165.0 | 59.6% ± 0.4% | +0.072 | +0.090 | +0.114 | +0.132 |
| 59.0% | 18801 | 118.2 | 60.4% ± 0.5% | +0.088 | +0.106 | +0.130 | +0.148 |
| 60.0% | 13498 | 84.9 | 61.7% ± 0.6% | +0.110 | +0.129 | +0.154 | +0.172 |
| 61.0% | 9748 | 61.3 | 62.8% ± 0.7% | +0.130 | +0.148 | +0.173 | +0.192 |
| 62.0% | 7174 | 45.1 | 63.7% ± 0.8% | +0.146 | +0.165 | +0.191 | +0.210 |
| 63.0% | 5274 | 33.2 | 63.9% ± 0.9% | +0.151 | +0.170 | +0.196 | +0.215 |
| 64.0% | 3950 | 24.8 | 66.0% ± 1.1% | +0.187 | +0.207 | +0.233 | +0.253 |
| 65.0% | 2879 | 18.1 | 67.8% ± 1.3% | +0.220 | +0.241 | +0.268 | +0.288 |
| 66.0% | 2138 | 13.4 | 68.7% ± 1.5% | +0.237 | +0.258 | +0.285 | +0.306 |
| 67.0% | 1525 | 9.6 | 69.2% ± 1.8% | +0.245 | +0.265 | +0.293 | +0.314 |
| 69.0% | 695 | 4.4 | 73.9% ± 2.5% | +0.331 | +0.353 | +0.383 | +0.405 |
| 70.0% | 421 | 2.6 | 76.9% ± 3.1% | +0.385 | +0.408 | +0.438 | +0.462 |

**Força da conclusão** (o aplicativo conclui um lado em todas as velas; a força é a faixa da distância de 50%, com limites fixados em C)

| Força | Velas | Por dia | Acerto (± EP) |
|---|---|---|---|
| FRACA | 81179 | 510.6 | 51.2% ± 0.2% |
| MÉDIA | 57878 | 364.0 | 53.4% ± 0.2% |
| FORTE | 16715 | 105.1 | 56.2% ± 0.4% |
| MUITO FORTE | 6054 | 38.1 | 60.3% ± 0.6% |
| EXTREMA | 1187 | 7.5 | 68.0% ± 1.4% |

**As velas de maior convicção** (os 15%, 5% e 1% mais convictos de cada previsor, limites fixados em C)

| Previsor | 15% mais convictos | 5% | 1% |
|---|---|---|---|
| Modelo: Regressão logística | 56.1% ± 0.3% (154/dia) | 57.9% ± 0.5% (51/dia) | 60.5% ± 1.4% (8/dia) |
| Modelo: Modelo bayesiano | 54.6% ± 0.3% (150/dia) | 56.3% ± 0.6% (50/dia) | 59.7% ± 1.3% (9/dia) |
| Modelo: Random Forest | 56.6% ± 0.3% (162/dia) | 59.0% ± 0.6% (50/dia) | 63.9% ± 1.3% (9/dia) |
| Modelo: Gradient Boosting | 57.1% ± 0.3% (162/dia) | 61.2% ± 0.5% (50/dia) | 64.9% ± 1.3% (9/dia) |
| Modelo: Boosting regularizado | 56.9% ± 0.3% (161/dia) | 60.5% ± 0.5% (51/dia) | 63.1% ± 1.3% (8/dia) |
| Fusão dos 100 | 57.8% ± 0.3% (151/dia) | 61.6% ± 0.6% (46/dia) | 68.0% ± 1.4% (7/dia) |

| Horário (UTC) | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| 0h–4h | 28367 | 52.7% | 5670 | 56.9% |
| 4h–8h | 27048 | 53.1% | 6239 | 57.0% |
| 8h–12h | 27438 | 52.6% | 6155 | 55.8% |
| 12h–16h | 30520 | 52.1% | 3936 | 56.4% |
| 16h–20h | 27472 | 53.2% | 6249 | 56.2% |
| 20h–24h | 22168 | 54.5% | 6785 | 58.5% |

| Regime | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| tendência de baixa · volatilidade baixa | 15061 | 53.9% | 4482 | 58.3% |
| tendência de baixa · volatilidade normal | 41780 | 52.7% | 8046 | 56.9% |
| tendência de baixa · volatilidade alta | 11352 | 53.2% | 2616 | 58.6% |
| sem tendência · volatilidade baixa | 5009 | 52.5% | 994 | 56.7% |
| sem tendência · volatilidade normal | 20458 | 52.8% | 2562 | 55.2% |
| sem tendência · volatilidade alta | 4291 | 52.5% | 665 | 54.4% |
| tendência de alta · volatilidade baixa | 15011 | 54.1% | 4710 | 57.7% |
| tendência de alta · volatilidade normal | 38673 | 52.5% | 8098 | 55.6% |
| tendência de alta · volatilidade alta | 11378 | 53.1% | 2861 | 57.0% |

Matriz de confusão da regra a 83% de payout (linhas = real, colunas = VENDA / não cobre o payout / COMPRA): vermelha 13169 / 64223 / 5246; verde 9872 / 63756 / 6747. Precision COMPRA 56.3%, VENDA 57.2%; recall COMPRA 8.4%, VENDA 15.9%; F1 COMPRA 0.146, VENDA 0.249; balanced accuracy das entradas 56.7%.

## Expiração de 2 minutos

Velas previstas: 228925 (35215 empates). Fusão dos 100: **51.9% ± 0.1%** de acerto da direção em todas as velas. Regularização da fusão escolhida no último terço de C: 30.0. Peso por desempenho recente: desligado (não reduziu o log loss em C — só é avaliado na expiração de 1 minuto).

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
| Departamento: PRICE ACTION | 51.8% | 0.6920 | 100% |
| Departamento: ANÁLISE TÉCNICA | 51.1% | 0.6926 | 100% |
| Departamento: ESTATÍSTICA | 52.0% | 0.6916 | 100% |
| Departamento: PADRÕES | 51.2% | 0.6926 | 100% |
| Ensemble dos 4 departamentos | 51.9% | 0.6917 | 100% |
| Fusão dos 100 (calibrada) | 51.9% | 0.6917 | 100% |

Brier 0.2493 (referência 0.2499) · erro de calibração 0.95 pp.

| Chance prevista de verde | Verde de fato | Velas |
|---|---|---|
| 42.5% | 44.2% | 19371 |
| 45.8% | 47.1% | 19371 |
| 47.2% | 48.2% | 19371 |
| 48.1% | 48.4% | 19371 |
| 48.8% | 49.2% | 19371 |
| 49.5% | 50.1% | 19371 |
| 50.3% | 49.4% | 19371 |
| 51.3% | 50.9% | 19371 |
| 52.7% | 51.3% | 19371 |
| 55.8% | 54.2% | 19371 |

**Entradas por chance mínima** (empates devolvidos; ponto de equilíbrio = 1 ÷ (1 + payout): 80% → 55,56%, 83% → 54,64%, 87% → 53,48%, 90% → 52,63%)

| Chance mínima | Entradas | Por dia | Acerto (± EP) | Resultado por entrada a 80% | a 83% | a 87% | a 90% |
|---|---|---|---|---|---|---|---|
| 50.0% | 228925 | 1439.8 | 51.9% ± 0.1% | -0.066 | -0.050 | -0.030 | -0.014 |
| 50.5% | 200077 | 1258.4 | 52.2% ± 0.1% | -0.060 | -0.044 | -0.023 | -0.008 |
| 51.0% | 172712 | 1086.3 | 52.6% ± 0.1% | -0.053 | -0.037 | -0.016 | -0.000 |
| 51.5% | 147088 | 925.1 | 52.8% ± 0.1% | -0.049 | -0.033 | -0.012 | +0.004 |
| 52.0% | 124141 | 780.8 | 53.2% ± 0.2% | -0.042 | -0.026 | -0.005 | +0.011 |
| 52.5% | 104205 | 655.4 | 53.5% ± 0.2% | -0.037 | -0.021 | +0.001 | +0.017 |
| 53.0% | 86790 | 545.9 | 53.9% ± 0.2% | -0.029 | -0.013 | +0.008 | +0.025 |
| 53.5% | 71858 | 451.9 | 54.4% ± 0.2% | -0.021 | -0.004 | +0.017 | +0.034 |
| 54.0% | 59485 | 374.1 | 54.9% ± 0.2% | -0.012 | +0.005 | +0.027 | +0.043 |
| 54.5% | 49548 | 311.6 | 55.3% ± 0.3% | -0.005 | +0.012 | +0.034 | +0.050 |
| 55.0% | 41072 | 258.3 | 55.9% ± 0.3% | +0.006 | +0.023 | +0.045 | +0.062 |
| 55.5% | 33838 | 212.8 | 56.1% ± 0.3% | +0.010 | +0.027 | +0.049 | +0.066 |
| 56.0% | 27574 | 173.4 | 56.8% ± 0.3% | +0.022 | +0.039 | +0.062 | +0.079 |
| 57.0% | 18082 | 113.7 | 57.7% ± 0.4% | +0.038 | +0.055 | +0.078 | +0.096 |
| 58.0% | 12046 | 75.8 | 59.6% ± 0.5% | +0.072 | +0.090 | +0.114 | +0.132 |
| 59.0% | 8248 | 51.9 | 60.5% ± 0.7% | +0.089 | +0.107 | +0.131 | +0.149 |
| 60.0% | 5751 | 36.2 | 61.7% ± 0.8% | +0.110 | +0.129 | +0.153 | +0.172 |
| 61.0% | 3992 | 25.1 | 63.0% ± 0.9% | +0.134 | +0.153 | +0.178 | +0.197 |
| 62.0% | 2819 | 17.7 | 64.5% ± 1.1% | +0.161 | +0.180 | +0.206 | +0.225 |
| 63.0% | 1915 | 12.0 | 64.6% ± 1.4% | +0.163 | +0.182 | +0.208 | +0.228 |
| 64.0% | 1245 | 7.8 | 65.6% ± 1.7% | +0.181 | +0.201 | +0.227 | +0.247 |
| 65.0% | 763 | 4.8 | 69.0% ± 2.2% | +0.242 | +0.262 | +0.290 | +0.311 |
| 66.0% | 406 | 2.6 | 74.9% ± 2.8% | +0.348 | +0.371 | +0.401 | +0.423 |
| 67.0% | 176 | 1.1 | 88.0% ± 3.2% | +0.584 | +0.610 | +0.646 | +0.672 |

**Força da conclusão** (o aplicativo conclui um lado em todas as velas; a força é a faixa da distância de 50%, com limites fixados em C)

| Força | Velas | Por dia | Acerto (± EP) |
|---|---|---|---|
| FRACA | 96020 | 603.9 | 50.5% ± 0.2% |
| MÉDIA | 67957 | 427.4 | 52.0% ± 0.2% |
| FORTE | 20572 | 129.4 | 54.8% ± 0.3% |
| MUITO FORTE | 7521 | 47.3 | 57.7% ± 0.6% |
| EXTREMA | 1640 | 10.3 | 64.1% ± 1.2% |

**As velas de maior convicção** (os 15%, 5% e 1% mais convictos de cada previsor, limites fixados em C)

| Previsor | 15% mais convictos | 5% | 1% |
|---|---|---|---|
| Modelo: Regressão logística | 54.4% ± 0.3% (187/dia) | 56.9% ± 0.5% (61/dia) | 61.7% ± 1.2% (11/dia) |
| Modelo: Modelo bayesiano | 53.6% ± 0.3% (177/dia) | 54.2% ± 0.5% (58/dia) | 56.1% ± 1.2% (11/dia) |
| Modelo: Random Forest | 54.6% ± 0.3% (197/dia) | 57.8% ± 0.5% (61/dia) | 61.5% ± 1.2% (11/dia) |
| Modelo: Gradient Boosting | 55.4% ± 0.3% (198/dia) | 58.8% ± 0.5% (62/dia) | 63.4% ± 1.1% (12/dia) |
| Modelo: Boosting regularizado | 55.3% ± 0.3% (197/dia) | 58.9% ± 0.5% (62/dia) | 63.4% ± 1.2% (10/dia) |
| Fusão dos 100 | 56.0% ± 0.3% (187/dia) | 58.8% ± 0.5% (58/dia) | 64.1% ± 1.2% (10/dia) |

| Horário (UTC) | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| 0h–4h | 32965 | 51.9% | 3546 | 56.1% |
| 4h–8h | 32377 | 51.8% | 4163 | 55.2% |
| 8h–12h | 32696 | 52.0% | 3926 | 55.9% |
| 12h–16h | 33464 | 51.4% | 2509 | 55.6% |
| 16h–20h | 32612 | 51.7% | 4280 | 55.8% |
| 20h–24h | 29596 | 52.7% | 5523 | 57.8% |

| Regime | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| tendência de baixa · volatilidade baixa | 19860 | 52.6% | 4008 | 57.2% |
| tendência de baixa · volatilidade normal | 47852 | 51.8% | 5406 | 55.2% |
| tendência de baixa · volatilidade alta | 13808 | 52.4% | 2337 | 58.2% |
| sem tendência · volatilidade baixa | 6142 | 51.3% | 615 | 59.2% |
| sem tendência · volatilidade normal | 22895 | 52.1% | 1266 | 54.9% |
| sem tendência · volatilidade alta | 5025 | 51.0% | 362 | 52.5% |
| tendência de alta · volatilidade baixa | 19943 | 52.7% | 3356 | 56.5% |
| tendência de alta · volatilidade normal | 44463 | 51.2% | 4544 | 55.2% |
| tendência de alta · volatilidade alta | 13722 | 52.0% | 2053 | 56.6% |

Matriz de confusão da regra a 83% de payout (linhas = real, colunas = VENDA / não cobre o payout / COMPRA): vermelha 9233 / 85817 / 3186; verde 7307 / 83946 / 4221. Precision COMPRA 57.0%, VENDA 55.8%; recall COMPRA 4.4%, VENDA 9.4%; F1 COMPRA 0.082, VENDA 0.161; balanced accuracy das entradas 56.4%.

## Expiração de 3 minutos

Velas previstas: 228924 (26205 empates). Fusão dos 100: **51.6% ± 0.1%** de acerto da direção em todas as velas. Regularização da fusão escolhida no último terço de C: 100.0. Peso por desempenho recente: desligado (não reduziu o log loss em C — só é avaliado na expiração de 1 minuto).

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
| Departamento: PRICE ACTION | 51.4% | 0.6923 | 100% |
| Departamento: ANÁLISE TÉCNICA | 51.1% | 0.6927 | 100% |
| Departamento: ESTATÍSTICA | 51.6% | 0.6922 | 100% |
| Departamento: PADRÕES | 50.9% | 0.6929 | 100% |
| Ensemble dos 4 departamentos | 51.5% | 0.6922 | 100% |
| Fusão dos 100 (calibrada) | 51.6% | 0.6920 | 100% |

Brier 0.2494 (referência 0.2500) · erro de calibração 1.04 pp.

| Chance prevista de verde | Verde de fato | Velas |
|---|---|---|
| 43.1% | 44.7% | 20271 |
| 46.2% | 47.8% | 20272 |
| 47.5% | 48.3% | 20272 |
| 48.3% | 48.8% | 20272 |
| 49.1% | 49.6% | 20272 |
| 49.7% | 49.7% | 20272 |
| 50.5% | 50.0% | 20272 |
| 51.4% | 50.2% | 20272 |
| 52.6% | 50.7% | 20272 |
| 55.7% | 53.9% | 20272 |

**Entradas por chance mínima** (empates devolvidos; ponto de equilíbrio = 1 ÷ (1 + payout): 80% → 55,56%, 83% → 54,64%, 87% → 53,48%, 90% → 52,63%)

| Chance mínima | Entradas | Por dia | Acerto (± EP) | Resultado por entrada a 80% | a 83% | a 87% | a 90% |
|---|---|---|---|---|---|---|---|
| 50.0% | 228924 | 1439.8 | 51.6% ± 0.1% | -0.072 | -0.056 | -0.036 | -0.020 |
| 50.5% | 198121 | 1246.1 | 51.8% ± 0.1% | -0.067 | -0.051 | -0.031 | -0.015 |
| 51.0% | 168558 | 1060.1 | 52.1% ± 0.1% | -0.062 | -0.046 | -0.025 | -0.009 |
| 51.5% | 141598 | 890.6 | 52.4% ± 0.1% | -0.056 | -0.041 | -0.020 | -0.004 |
| 52.0% | 117532 | 739.2 | 52.8% ± 0.2% | -0.050 | -0.034 | -0.013 | +0.002 |
| 52.5% | 96848 | 609.1 | 53.2% ± 0.2% | -0.042 | -0.026 | -0.004 | +0.011 |
| 53.0% | 79571 | 500.5 | 53.6% ± 0.2% | -0.035 | -0.019 | +0.003 | +0.019 |
| 53.5% | 65275 | 410.5 | 54.1% ± 0.2% | -0.025 | -0.009 | +0.013 | +0.029 |
| 54.0% | 53257 | 335.0 | 54.7% ± 0.2% | -0.016 | +0.001 | +0.023 | +0.039 |
| 54.5% | 43401 | 273.0 | 55.2% ± 0.3% | -0.006 | +0.010 | +0.032 | +0.049 |
| 55.0% | 34987 | 220.0 | 55.9% ± 0.3% | +0.006 | +0.023 | +0.045 | +0.062 |
| 55.5% | 28111 | 176.8 | 56.5% ± 0.3% | +0.017 | +0.033 | +0.056 | +0.073 |
| 56.0% | 22516 | 141.6 | 57.0% ± 0.4% | +0.025 | +0.043 | +0.065 | +0.082 |
| 57.0% | 14786 | 93.0 | 58.3% ± 0.5% | +0.049 | +0.066 | +0.089 | +0.107 |
| 58.0% | 10093 | 63.5 | 60.1% ± 0.6% | +0.082 | +0.100 | +0.124 | +0.142 |
| 59.0% | 7193 | 45.2 | 61.1% ± 0.7% | +0.100 | +0.118 | +0.143 | +0.161 |
| 60.0% | 5012 | 31.5 | 62.5% ± 0.8% | +0.125 | +0.144 | +0.169 | +0.188 |
| 61.0% | 3431 | 21.6 | 63.5% ± 1.0% | +0.142 | +0.161 | +0.187 | +0.206 |
| 62.0% | 2280 | 14.3 | 65.0% ± 1.2% | +0.171 | +0.190 | +0.216 | +0.236 |
| 63.0% | 1481 | 9.3 | 66.7% ± 1.5% | +0.201 | +0.221 | +0.248 | +0.268 |
| 64.0% | 898 | 5.6 | 69.8% ± 1.8% | +0.257 | +0.278 | +0.306 | +0.327 |
| 65.0% | 495 | 3.1 | 74.0% ± 2.4% | +0.332 | +0.354 | +0.384 | +0.406 |
| 66.0% | 236 | 1.5 | 78.2% ± 3.2% | +0.407 | +0.431 | +0.462 | +0.485 |
| 67.0% | 86 | 0.5 | 79.7% ± 5.2% | +0.434 | +0.458 | +0.490 | +0.514 |

**Força da conclusão** (o aplicativo conclui um lado em todas as velas; a força é a faixa da distância de 50%, com limites fixados em C)

| Força | Velas | Por dia | Acerto (± EP) |
|---|---|---|---|
| FRACA | 99989 | 628.9 | 50.4% ± 0.2% |
| MÉDIA | 71450 | 449.4 | 51.5% ± 0.2% |
| FORTE | 21938 | 138.0 | 54.1% ± 0.3% |
| MUITO FORTE | 7543 | 47.4 | 57.4% ± 0.6% |
| EXTREMA | 1799 | 11.3 | 64.8% ± 1.1% |

**As velas de maior convicção** (os 15%, 5% e 1% mais convictos de cada previsor, limites fixados em C)

| Previsor | 15% mais convictos | 5% | 1% |
|---|---|---|---|
| Modelo: Regressão logística | 54.0% ± 0.3% (199/dia) | 56.2% ± 0.5% (64/dia) | 61.0% ± 1.1% (13/dia) |
| Modelo: Modelo bayesiano | 53.2% ± 0.3% (186/dia) | 54.0% ± 0.5% (61/dia) | 56.5% ± 1.1% (13/dia) |
| Modelo: Random Forest | 54.7% ± 0.3% (207/dia) | 57.7% ± 0.5% (64/dia) | 63.4% ± 1.1% (12/dia) |
| Modelo: Gradient Boosting | 55.0% ± 0.3% (208/dia) | 58.2% ± 0.5% (66/dia) | 63.6% ± 1.1% (13/dia) |
| Modelo: Boosting regularizado | 54.9% ± 0.3% (209/dia) | 58.8% ± 0.5% (66/dia) | 63.4% ± 1.1% (12/dia) |
| Fusão dos 100 | 55.5% ± 0.3% (197/dia) | 58.8% ± 0.5% (59/dia) | 64.8% ± 1.1% (11/dia) |

| Horário (UTC) | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| 0h–4h | 34211 | 51.3% | 2884 | 56.6% |
| 4h–8h | 33756 | 51.6% | 3348 | 55.0% |
| 8h–12h | 34126 | 51.6% | 3167 | 56.0% |
| 12h–16h | 34457 | 51.1% | 2285 | 57.9% |
| 16h–20h | 33986 | 51.5% | 3488 | 55.9% |
| 20h–24h | 32183 | 52.4% | 5122 | 57.8% |

| Regime | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| tendência de baixa · volatilidade baixa | 21595 | 51.4% | 3823 | 55.7% |
| tendência de baixa · volatilidade normal | 49233 | 51.1% | 3880 | 56.4% |
| tendência de baixa · volatilidade alta | 14648 | 52.6% | 2140 | 58.7% |
| sem tendência · volatilidade baixa | 6457 | 51.4% | 477 | 61.0% |
| sem tendência · volatilidade normal | 23404 | 51.7% | 692 | 55.1% |
| sem tendência · volatilidade alta | 5254 | 52.2% | 260 | 49.6% |
| tendência de alta · volatilidade baixa | 21732 | 52.3% | 3431 | 57.5% |
| tendência de alta · volatilidade normal | 45925 | 51.4% | 3652 | 55.3% |
| tendência de alta · volatilidade alta | 14471 | 51.8% | 1939 | 57.5% |

Matriz de confusão da regra a 83% de payout (linhas = real, colunas = VENDA / não cobre o payout / COMPRA): vermelha 7315 / 92250 / 3080; verde 5730 / 90175 / 4169. Precision COMPRA 57.5%, VENDA 56.1%; recall COMPRA 4.2%, VENDA 7.1%; F1 COMPRA 0.078, VENDA 0.126; balanced accuracy das entradas 56.8%.

## Expiração de 5 minutos

Velas previstas: 228922 (18457 empates). Fusão dos 100: **51.4% ± 0.1%** de acerto da direção em todas as velas. Regularização da fusão escolhida no último terço de C: 100.0. Peso por desempenho recente: desligado (não reduziu o log loss em C — só é avaliado na expiração de 1 minuto).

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
| Departamento: PRICE ACTION | 51.2% | 0.6925 | 100% |
| Departamento: ANÁLISE TÉCNICA | 50.8% | 0.6929 | 100% |
| Departamento: ESTATÍSTICA | 51.5% | 0.6923 | 100% |
| Departamento: PADRÕES | 51.0% | 0.6928 | 100% |
| Ensemble dos 4 departamentos | 51.4% | 0.6923 | 100% |
| Fusão dos 100 (calibrada) | 51.4% | 0.6922 | 100% |

Brier 0.2495 (referência 0.2500) · erro de calibração 1.13 pp.

| Chance prevista de verde | Verde de fato | Velas |
|---|---|---|
| 43.3% | 45.1% | 21046 |
| 46.3% | 48.0% | 21047 |
| 47.4% | 48.8% | 21046 |
| 48.3% | 48.6% | 21047 |
| 49.1% | 49.6% | 21046 |
| 49.8% | 49.4% | 21047 |
| 50.5% | 49.9% | 21046 |
| 51.3% | 49.7% | 21047 |
| 52.4% | 51.0% | 21046 |
| 55.1% | 53.5% | 21047 |

**Entradas por chance mínima** (empates devolvidos; ponto de equilíbrio = 1 ÷ (1 + payout): 80% → 55,56%, 83% → 54,64%, 87% → 53,48%, 90% → 52,63%)

| Chance mínima | Entradas | Por dia | Acerto (± EP) | Resultado por entrada a 80% | a 83% | a 87% | a 90% |
|---|---|---|---|---|---|---|---|
| 50.0% | 228922 | 1439.8 | 51.4% ± 0.1% | -0.074 | -0.059 | -0.038 | -0.023 |
| 50.5% | 197127 | 1239.8 | 51.6% ± 0.1% | -0.071 | -0.055 | -0.035 | -0.019 |
| 51.0% | 166550 | 1047.5 | 51.9% ± 0.1% | -0.065 | -0.050 | -0.029 | -0.014 |
| 51.5% | 138684 | 872.2 | 52.3% ± 0.1% | -0.059 | -0.043 | -0.022 | -0.006 |
| 52.0% | 113959 | 716.7 | 52.6% ± 0.2% | -0.054 | -0.038 | -0.017 | -0.001 |
| 52.5% | 92551 | 582.1 | 53.0% ± 0.2% | -0.047 | -0.031 | -0.010 | +0.006 |
| 53.0% | 75190 | 472.9 | 53.4% ± 0.2% | -0.038 | -0.022 | -0.001 | +0.015 |
| 53.5% | 60195 | 378.6 | 53.9% ± 0.2% | -0.030 | -0.014 | +0.008 | +0.024 |
| 54.0% | 47822 | 300.8 | 54.3% ± 0.2% | -0.022 | -0.006 | +0.016 | +0.032 |
| 54.5% | 37807 | 237.8 | 55.0% ± 0.3% | -0.010 | +0.007 | +0.029 | +0.045 |
| 55.0% | 29811 | 187.5 | 55.8% ± 0.3% | +0.005 | +0.021 | +0.044 | +0.061 |
| 55.5% | 23618 | 148.5 | 56.5% ± 0.4% | +0.017 | +0.034 | +0.057 | +0.074 |
| 56.0% | 18642 | 117.2 | 57.2% ± 0.4% | +0.029 | +0.046 | +0.069 | +0.086 |
| 57.0% | 12189 | 76.7 | 58.6% ± 0.5% | +0.054 | +0.072 | +0.095 | +0.113 |
| 58.0% | 8237 | 51.8 | 59.7% ± 0.6% | +0.075 | +0.093 | +0.117 | +0.134 |
| 59.0% | 5643 | 35.5 | 61.2% ± 0.7% | +0.102 | +0.120 | +0.145 | +0.163 |
| 60.0% | 3788 | 23.8 | 63.0% ± 0.9% | +0.135 | +0.154 | +0.179 | +0.198 |
| 61.0% | 2463 | 15.5 | 64.6% ± 1.1% | +0.162 | +0.181 | +0.207 | +0.226 |
| 62.0% | 1519 | 9.6 | 66.5% ± 1.4% | +0.196 | +0.216 | +0.243 | +0.263 |
| 63.0% | 919 | 5.8 | 67.7% ± 1.8% | +0.219 | +0.240 | +0.267 | +0.287 |
| 64.0% | 490 | 3.1 | 71.5% ± 2.3% | +0.288 | +0.309 | +0.338 | +0.359 |
| 65.0% | 242 | 1.5 | 76.3% ± 3.2% | +0.373 | +0.396 | +0.426 | +0.449 |
| 66.0% | 92 | 0.6 | 79.1% ± 5.0% | +0.424 | +0.448 | +0.479 | +0.503 |

**Força da conclusão** (o aplicativo conclui um lado em todas as velas; a força é a faixa da distância de 50%, com limites fixados em C)

| Força | Velas | Por dia | Acerto (± EP) |
|---|---|---|---|
| FRACA | 102555 | 645.0 | 50.4% ± 0.2% |
| MÉDIA | 75385 | 474.1 | 51.4% ± 0.2% |
| FORTE | 22355 | 140.6 | 53.4% ± 0.3% |
| MUITO FORTE | 8115 | 51.0 | 56.8% ± 0.5% |
| EXTREMA | 2055 | 12.9 | 64.3% ± 1.1% |

**As velas de maior convicção** (os 15%, 5% e 1% mais convictos de cada previsor, limites fixados em C)

| Previsor | 15% mais convictos | 5% | 1% |
|---|---|---|---|
| Modelo: Regressão logística | 53.1% ± 0.3% (207/dia) | 54.6% ± 0.5% (68/dia) | 58.3% ± 1.1% (13/dia) |
| Modelo: Modelo bayesiano | 53.0% ± 0.3% (194/dia) | 54.0% ± 0.5% (64/dia) | 57.5% ± 1.1% (12/dia) |
| Modelo: Random Forest | 53.8% ± 0.3% (225/dia) | 57.7% ± 0.5% (71/dia) | 62.8% ± 1.1% (13/dia) |
| Modelo: Gradient Boosting | 54.4% ± 0.3% (220/dia) | 57.6% ± 0.5% (72/dia) | 62.9% ± 1.0% (15/dia) |
| Modelo: Boosting regularizado | 54.3% ± 0.3% (223/dia) | 57.4% ± 0.5% (70/dia) | 64.1% ± 1.0% (14/dia) |
| Fusão dos 100 | 55.0% ± 0.3% (205/dia) | 58.3% ± 0.5% (64/dia) | 64.3% ± 1.1% (13/dia) |

| Horário (UTC) | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| 0h–4h | 35287 | 50.9% | 2562 | 56.4% |
| 4h–8h | 34916 | 51.5% | 2905 | 55.1% |
| 8h–12h | 35119 | 51.2% | 2795 | 56.6% |
| 12h–16h | 35429 | 51.3% | 2181 | 58.4% |
| 16h–20h | 35269 | 51.7% | 3002 | 55.9% |
| 20h–24h | 34445 | 52.1% | 4525 | 57.4% |

| Regime | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| tendência de baixa · volatilidade baixa | 23253 | 51.4% | 3557 | 55.6% |
| tendência de baixa · volatilidade normal | 50323 | 50.9% | 2944 | 57.5% |
| tendência de baixa · volatilidade alta | 15363 | 52.7% | 1983 | 59.2% |
| sem tendência · volatilidade baixa | 6716 | 50.4% | 401 | 56.4% |
| sem tendência · volatilidade normal | 23721 | 51.2% | 463 | 56.6% |
| sem tendência · volatilidade alta | 5429 | 50.4% | 191 | 42.9% |
| tendência de alta · volatilidade baixa | 23368 | 52.4% | 3334 | 56.8% |
| tendência de alta · volatilidade normal | 47018 | 51.5% | 3123 | 55.8% |
| tendência de alta · volatilidade alta | 15274 | 51.7% | 1974 | 57.1% |

Matriz de confusão da regra a 83% de payout (linhas = real, colunas = VENDA / não cobre o payout / COMPRA): vermelha 6849 / 97289 / 2440; verde 5352 / 95206 / 3329. Precision COMPRA 57.7%, VENDA 56.1%; recall COMPRA 3.2%, VENDA 6.4%; F1 COMPRA 0.061, VENDA 0.115; balanced accuracy das entradas 56.9%.

## Os 100 especialistas no teste (expiração de 1 minuto)

Opina = parcela das velas em que o especialista teve evidência. Acerto = lado da tabela dele contra a vela seguinte, só quando opinou. Peso = coeficiente na fusão (ajustado em conjunto: especialistas parecidos dividem o peso; negativo = a fusão usa a leitura para descontar outro especialista parecido).

| Código | Especialista | Tipo | Opina | Acerto (± EP) | Peso |
|---|---|---|---|---|---|
| PA-01 | Estrutura de mercado | medido nas velas | 100% | 49.5% ± 0.1% | 0.019 |
| PA-02 | Microestrutura de candles | medido nas velas | 100% | 51.5% ± 0.1% | 0.011 |
| PA-03 | Pressão compradora | medido nas velas | 92% | 51.6% ± 0.1% | -0.012 |
| PA-04 | Pressão vendedora | medido nas velas | 84% | 51.0% ± 0.1% | -0.011 |
| PA-05 | Momentum de preço | medido nas velas | 100% | 51.1% ± 0.1% | 0.000 |
| PA-06 | Aceleração direcional | medido nas velas | 100% | 50.7% ± 0.1% | -0.005 |
| PA-07 | Desaceleração | medido nas velas | 29% | 50.2% ± 0.2% | -0.021 |
| PA-08 | Rejeições de preço | medido nas velas | 86% | 50.2% ± 0.1% | 0.033 |
| PA-09 | Suportes | medido nas velas | 26% | 51.9% ± 0.2% | -0.012 |
| PA-10 | Resistências | medido nas velas | 24% | 51.1% ± 0.3% | 0.006 |
| PA-11 | Rompimentos | medido nas velas | 17% | 52.5% ± 0.3% | 0.001 |
| PA-12 | Falsos rompimentos | medido nas velas | 5% | 52.1% ± 0.6% | 0.010 |
| PA-13 | Retrações | medido nas velas | 82% | 50.1% ± 0.1% | 0.024 |
| PA-14 | Continuação de movimento | medido nas velas | 49% | 52.5% ± 0.2% | 0.004 |
| PA-15 | Exaustão compradora | medido nas velas | 6% | 51.2% ± 0.5% | -0.006 |
| PA-16 | Exaustão vendedora | medido nas velas | 6% | 48.5% ± 0.5% | 0.004 |
| PA-17 | Mudanças de estrutura | medido nas velas | 4% | 52.8% ± 0.6% | 0.004 |
| PA-18 | Sequências direcionais | medido nas velas | 100% | 51.4% ± 0.1% | 0.009 |
| PA-19 | Corpos e pavios | medido nas velas | 86% | 52.1% ± 0.1% | 0.006 |
| PA-20 | Posição do fechamento | medido nas velas | 86% | 52.3% ± 0.1% | 0.009 |
| PA-21 | Expansão de candles | medido nas velas | 17% | 52.7% ± 0.3% | -0.005 |
| PA-22 | Compressão de candles | medido nas velas | 22% | 50.5% ± 0.3% | -0.000 |
| PA-23 | Microtendências | medido nas velas | 100% | 50.7% ± 0.1% | 0.004 |
| PA-24 | Reversões | medido nas velas | 10% | 52.1% ± 0.4% | -0.010 |
| PA-25 | Contexto do price action | medido nas velas | 100% | 51.9% ± 0.1% | 0.004 |
| AT-01 | RSI | medido nas velas | 100% | 49.9% ± 0.1% | 0.008 |
| AT-02 | MACD | medido nas velas | 100% | 50.0% ± 0.1% | 0.009 |
| AT-03 | Estocástico | medido nas velas | 100% | 51.3% ± 0.1% | 0.001 |
| AT-04 | Bollinger Bands | medido nas velas | 100% | 50.8% ± 0.1% | -0.002 |
| AT-05 | ATR | medido nas velas | 100% | 49.7% ± 0.1% | 0.011 |
| AT-06 | EMA | medido nas velas | 100% | 49.8% ± 0.1% | 0.006 |
| AT-07 | SMA | medido nas velas | 100% | 50.0% ± 0.1% | -0.006 |
| AT-08 | VWAP | medido nas velas | 100% | 50.2% ± 0.1% | -0.000 |
| AT-09 | ADX | medido nas velas | 94% | 49.7% ± 0.1% | 0.011 |
| AT-10 | CCI | medido nas velas | 100% | 50.5% ± 0.1% | -0.007 |
| AT-11 | Williams %R | medido nas velas | 100% | 50.7% ± 0.1% | 0.014 |
| AT-12 | Momentum | medido nas velas | 100% | 50.4% ± 0.1% | 0.006 |
| AT-13 | ROC | medido nas velas | 100% | 49.8% ± 0.1% | 0.002 |
| AT-14 | MFI | medido nas velas | 100% | 49.7% ± 0.1% | -0.002 |
| AT-15 | OBV | medido nas velas | 100% | 50.1% ± 0.1% | -0.000 |
| AT-16 | Parabolic SAR | medido nas velas | 100% | 50.4% ± 0.1% | 0.002 |
| AT-17 | Supertrend | medido nas velas | 100% | 50.9% ± 0.1% | -0.002 |
| AT-18 | Ichimoku | medido nas velas | 100% | 50.2% ± 0.1% | 0.008 |
| AT-19 | Keltner Channels | medido nas velas | 100% | 50.7% ± 0.1% | 0.002 |
| AT-20 | Donchian Channels | medido nas velas | 100% | 50.6% ± 0.1% | 0.012 |
| AT-21 | Volume Profile | medido nas velas | 100% | 50.0% ± 0.1% | -0.003 |
| AT-22 | Divergências | medido nas velas | 10% | 50.2% ± 0.4% | -0.001 |
| AT-23 | Confluência de indicadores | medido nas velas | 100% | 50.7% ± 0.1% | 0.002 |
| AT-24 | Regimes de volatilidade | medido nas velas | 100% | 49.7% ± 0.1% | -0.038 |
| AT-25 | Contexto técnico combinado | medido nas velas | 100% | 50.0% ± 0.1% | 0.005 |
| ES-01 | Probabilidade condicional | medido nas velas | 100% | 51.2% ± 0.1% | -0.001 |
| ES-02 | Distribuição de retornos | medido nas velas | 100% | 51.1% ± 0.1% | 0.001 |
| ES-03 | Cadeias de Markov | medido nas velas | 100% | 51.8% ± 0.1% | 0.005 |
| ES-04 | Autocorrelação | medido nas velas | 100% | 49.4% ± 0.1% | -0.028 |
| ES-05 | Regressão logística | modelo treinado | 100% | 52.6% ± 0.1% | 0.082 |
| ES-06 | Modelo bayesiano | modelo treinado | 100% | 52.4% ± 0.1% | -0.173 |
| ES-07 | Random Forest | modelo treinado | 100% | 52.7% ± 0.1% | 0.228 |
| ES-08 | Gradient Boosting | modelo treinado | 100% | 52.9% ± 0.1% | 0.259 |
| ES-09 | Boosting regularizado | modelo treinado | 100% | 52.7% ± 0.1% | 0.239 |
| ES-10 | Séries temporais | medido nas velas | 100% | 49.7% ± 0.1% | -0.013 |
| ES-11 | Análise de volatilidade | medido nas velas | 99% | 50.0% ± 0.1% | 0.012 |
| ES-12 | Reversão à média | medido nas velas | 100% | 50.8% ± 0.1% | -0.002 |
| ES-13 | Modelo de continuidade | medido nas velas | 100% | 50.0% ± 0.1% | -0.001 |
| ES-14 | Entropia de mercado | medido nas velas | 60% | 50.3% ± 0.2% | 0.006 |
| ES-15 | Análise de assimetria | medido nas velas | 100% | 49.7% ± 0.1% | 0.002 |
| ES-16 | Distribuição de amplitude | medido nas velas | 100% | 51.5% ± 0.1% | 0.004 |
| ES-17 | Frequência de transições | medido nas velas | 100% | 51.6% ± 0.1% | 0.002 |
| ES-18 | Probabilidade de sequência | medido nas velas | 100% | 51.2% ± 0.1% | -0.000 |
| ES-19 | Modelagem de regimes | medido nas velas | 100% | 51.2% ± 0.1% | -0.001 |
| ES-20 | Mudanças estruturais | medido nas velas | 100% | 50.2% ± 0.1% | -0.009 |
| ES-21 | Ensemble de previsões | derivado dos modelos | 100% | 52.4% ± 0.1% | 0.004 |
| ES-22 | Calibração de probabilidades | derivado dos modelos | 100% | 52.3% ± 0.1% | 0.002 |
| ES-23 | Detecção de anomalias | medido nas velas | 12% | 51.3% ± 0.4% | -0.027 |
| ES-24 | Validação estatística | medido nas velas | 35% | 50.5% ± 0.2% | -0.006 |
| ES-25 | Avaliação de incerteza | derivado dos modelos | 85% | 53.2% ± 0.1% | 0.003 |
| PD-01 | Engolfo de alta | medido nas velas | 4% | 51.2% ± 0.6% | -0.004 |
| PD-02 | Engolfo de baixa | medido nas velas | 4% | 51.5% ± 0.6% | -0.024 |
| PD-03 | Martelo | medido nas velas | 7% | 51.2% ± 0.5% | 0.028 |
| PD-04 | Estrela cadente | medido nas velas | 7% | 52.6% ± 0.5% | 0.013 |
| PD-05 | Doji | medido nas velas | 7% | 52.4% ± 0.5% | 0.025 |
| PD-06 | Estrela da manhã | medido nas velas | 1% | 52.0% ± 1.0% | -0.008 |
| PD-07 | Estrela da tarde | medido nas velas | 1% | 50.9% ± 1.0% | -0.025 |
| PD-08 | Harami | medido nas velas | 8% | 51.0% ± 0.4% | 0.013 |
| PD-09 | Inside bar | medido nas velas | 26% | 50.5% ± 0.2% | 0.042 |
| PD-10 | Outside bar | medido nas velas | 7% | 51.7% ± 0.5% | -0.009 |
| PD-11 | Pin bar | medido nas velas | 4% | 51.3% ± 0.7% | 0.037 |
| PD-12 | Marubozu | medido nas velas | 22% | 53.9% ± 0.3% | 0.003 |
| PD-13 | Tweezer top | medido nas velas | 3% | 54.8% ± 0.7% | -0.007 |
| PD-14 | Tweezer bottom | medido nas velas | 3% | 51.6% ± 0.7% | -0.020 |
| PD-15 | Três soldados brancos | medido nas velas | 2% | 50.8% ± 0.8% | -0.018 |
| PD-16 | Três corvos negros | medido nas velas | 2% | 51.9% ± 0.8% | -0.015 |
| PD-17 | Três métodos de alta | medido nas velas | 0% | 57.8% ± 2.7% | -0.017 |
| PD-18 | Três métodos de baixa | medido nas velas | 0% | 50.9% ± 2.6% | 0.016 |
| PD-19 | Sequências de reversão | medido nas velas | 5% | 50.4% ± 0.6% | 0.007 |
| PD-20 | Sequências de continuidade | medido nas velas | 9% | 51.9% ± 0.4% | -0.007 |
| PD-21 | Padrões de exaustão | medido nas velas | 1% | 49.5% ± 1.5% | -0.082 |
| PD-22 | Padrões de compressão | medido nas velas | 11% | 49.5% ± 0.4% | 0.012 |
| PD-23 | Padrões de expansão | medido nas velas | 14% | 52.5% ± 0.3% | 0.003 |
| PD-24 | Padrões probabilísticos | medido nas velas | 100% | 52.0% ± 0.1% | 0.006 |
| PD-25 | Padrões combinados | medido nas velas | 100% | 50.6% ± 0.1% | -0.004 |

Especialistas que não opinaram nenhuma vez no teste: 0. Especialistas com acerto acima de 50% por mais de 2 erros-padrão: 63.

## O que não foi medido

- A cotação da corretora: as velas são da Binance (PAXG/USDT, referência do ouro, não é o XAUUSD da corretora). A vela da corretora pode abrir e fechar em outro preço.
- Ativos OTC: não existem neste laboratório e não são simulados.
- Latência do aparelho e da rede, e o atraso do toque humano além do que a tabela de atraso mostra.
- Payout variável ao longo do dia: o aplicativo usa o payout que você informa.
- Nada foi validado em aparelho físico.
