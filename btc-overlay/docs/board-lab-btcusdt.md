# ORÁCULO BINARY INTELLIGENCE — laboratório dos 100 especialistas — BTCUSDT

Gerado por `Backtest board` a partir de velas M1 reais e fechadas. Tudo abaixo vem do período de teste, que nenhum modelo, tabela ou peso viu. Desempenho passado não garante resultado futuro.

| Etapa | Período | Para quê |
|---|---|---|
| A | 2024-12-31 a 2025-12-31 | treino dos cinco modelos |
| B | 2026-01-01 a 2026-03-31 | tabela de cada especialista (os medidos nas velas usam A e B) |
| C | 2026-04-01 a 2026-06-30 | pesos da fusão, departamentos, calibração e faixas de confiança |
| D | 2026-07-01 a 2026-12-02 | **teste** |

Entre as etapas, 60 velas são descartadas. Resultado de uma previsão feita no fechamento da vela *i*: fechamento da vela *i + expiração* contra a abertura da vela *i + 1*. Igual = empate (devolvido).

Conferência do motor: 2302 velas do teste recalculadas pelo motor do aplicativo: maior diferença 0.000 pp; 0 acima de 0,2 pp.

## Expiração de 1 minuto

Velas previstas: 223199 (9690 empates). Fusão dos 100: **53.4% ± 0.1%** de acerto da direção em todas as velas. Regularização da fusão escolhida no último terço de C: 0.3. Peso por desempenho recente: ligado (reduziu o log loss em C: 0.69105 contra 0.69107).

| Referência | Acerto da direção | Log loss | Cobertura |
|---|---|---|---|
| Aleatório | 50.0% | 0.6931 | 100% |
| Classe majoritária | 50.2% | 0.6931 | 100% |
| Persistência (repetir a última vela) | 51.8% | – | 96% |
| Melhor especialista sozinho (Avaliação de incerteza) | 53.9% | – | 79% |
| Modelo: Regressão logística | 52.9% | 0.6910 | 100% |
| Modelo: Modelo bayesiano | 52.0% | 0.6923 | 100% |
| Modelo: Random Forest | 53.3% | 0.6908 | 100% |
| Modelo: Gradient Boosting | 53.3% | 0.6894 | 100% |
| Modelo: Boosting regularizado | 53.4% | 0.6895 | 100% |
| Departamento: PRICE ACTION | 52.6% | 0.6915 | 100% |
| Departamento: ANÁLISE TÉCNICA | 50.9% | 0.6929 | 100% |
| Departamento: ESTATÍSTICA | 53.5% | 0.6904 | 100% |
| Departamento: PADRÕES | 51.7% | 0.6925 | 100% |
| Ensemble dos 4 departamentos | 53.3% | 0.6905 | 100% |
| Fusão dos 100 (calibrada) | 53.4% | 0.6903 | 100% |

Brier 0.2486 (referência 0.2500) · erro de calibração 0.89 pp.

| Chance prevista de verde | Verde de fato | Velas |
|---|---|---|
| 43.8% | 44.7% | 21350 |
| 46.3% | 44.7% | 21351 |
| 47.6% | 46.3% | 21351 |
| 48.6% | 47.2% | 21351 |
| 49.6% | 49.3% | 21351 |
| 50.5% | 50.9% | 21351 |
| 51.4% | 51.3% | 21351 |
| 52.3% | 52.9% | 21351 |
| 53.3% | 54.3% | 21351 |
| 55.3% | 56.6% | 21351 |

**Entradas por chance mínima** (empates devolvidos; ponto de equilíbrio = 1 ÷ (1 + payout): 80% → 55,56%, 83% → 54,64%, 87% → 53,48%, 90% → 52,63%)

| Chance mínima | Entradas | Por dia | Acerto (± EP) | Resultado por entrada a 80% | a 83% | a 87% | a 90% |
|---|---|---|---|---|---|---|---|
| 50.0% | 223199 | 1440.0 | 53.4% ± 0.1% | -0.039 | -0.023 | -0.002 | +0.014 |
| 50.5% | 198519 | 1280.8 | 53.8% ± 0.1% | -0.032 | -0.016 | +0.005 | +0.021 |
| 51.0% | 174227 | 1124.1 | 54.1% ± 0.1% | -0.026 | -0.009 | +0.012 | +0.028 |
| 51.5% | 150389 | 970.3 | 54.5% ± 0.1% | -0.019 | -0.003 | +0.019 | +0.035 |
| 52.0% | 127311 | 821.4 | 54.9% ± 0.1% | -0.013 | +0.004 | +0.026 | +0.042 |
| 52.5% | 105673 | 681.8 | 55.2% ± 0.2% | -0.006 | +0.011 | +0.033 | +0.050 |
| 53.0% | 85602 | 552.3 | 55.5% ± 0.2% | -0.000 | +0.016 | +0.039 | +0.055 |
| 53.5% | 67235 | 433.8 | 55.8% ± 0.2% | +0.004 | +0.020 | +0.043 | +0.059 |
| 54.0% | 51123 | 329.8 | 56.0% ± 0.2% | +0.009 | +0.025 | +0.048 | +0.065 |
| 54.5% | 38010 | 245.2 | 56.1% ± 0.3% | +0.009 | +0.026 | +0.048 | +0.065 |
| 55.0% | 27987 | 180.6 | 56.4% ± 0.3% | +0.015 | +0.032 | +0.055 | +0.072 |
| 55.5% | 20397 | 131.6 | 56.2% ± 0.4% | +0.012 | +0.029 | +0.052 | +0.069 |
| 56.0% | 14806 | 95.5 | 56.4% ± 0.4% | +0.015 | +0.032 | +0.054 | +0.071 |
| 57.0% | 7804 | 50.3 | 56.9% ± 0.6% | +0.024 | +0.041 | +0.064 | +0.081 |
| 58.0% | 4207 | 27.1 | 57.6% ± 0.8% | +0.036 | +0.054 | +0.077 | +0.094 |
| 59.0% | 2161 | 13.9 | 57.1% ± 1.1% | +0.027 | +0.044 | +0.067 | +0.084 |
| 60.0% | 1071 | 6.9 | 58.3% ± 1.5% | +0.050 | +0.067 | +0.090 | +0.108 |
| 61.0% | 560 | 3.6 | 58.8% ± 2.1% | +0.059 | +0.076 | +0.100 | +0.117 |
| 62.0% | 228 | 1.5 | 58.7% ± 3.3% | +0.057 | +0.074 | +0.098 | +0.116 |
| 63.0% | 76 | 0.5 | 58.1% ± 5.7% | +0.046 | +0.063 | +0.087 | +0.104 |

| Confiança | Velas | Acerto |
|---|---|---|
| BAIXA | 106383 | 51.7% ± 0.2% |
| MODERADA | 74267 | 54.6% ± 0.2% |
| ALTA | 21903 | 55.9% ± 0.3% |
| MUITO ALTA | 10956 | 56.8% ± 0.5% |

| Horário (UTC) | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| 0h–4h | 35676 | 53.2% | 2819 | 55.9% |
| 4h–8h | 35138 | 54.0% | 3017 | 56.6% |
| 8h–12h | 35216 | 53.4% | 3137 | 55.6% |
| 12h–16h | 36047 | 52.4% | 3007 | 53.6% |
| 16h–20h | 36027 | 53.5% | 2182 | 58.4% |
| 20h–24h | 35405 | 53.8% | 3244 | 57.8% |

| Regime | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| tendência de baixa · volatilidade baixa | 14622 | 54.4% | 866 | 56.9% |
| tendência de baixa · volatilidade normal | 56233 | 53.1% | 2135 | 56.8% |
| tendência de baixa · volatilidade alta | 11320 | 53.6% | 3203 | 57.2% |
| sem tendência · volatilidade baixa | 8241 | 54.6% | 306 | 59.5% |
| sem tendência · volatilidade normal | 37056 | 52.9% | 583 | 52.0% |
| sem tendência · volatilidade alta | 4537 | 52.7% | 609 | 56.5% |
| tendência de alta · volatilidade baixa | 15342 | 54.0% | 1135 | 57.4% |
| tendência de alta · volatilidade normal | 54355 | 53.2% | 4907 | 55.2% |
| tendência de alta · volatilidade alta | 11803 | 54.3% | 3662 | 56.3% |

Matriz de confusão da regra a 83% de payout (linhas = real, colunas = VENDA / AGUARDAR / COMPRA): vermelha 6150 / 98197 / 2776; verde 4840 / 97906 / 3640. Precision COMPRA 56.7%, VENDA 56.0%; recall COMPRA 3.4%, VENDA 5.7%; F1 COMPRA 0.065, VENDA 0.104; balanced accuracy das entradas 56.3%.

**Atraso da entrada** (dados de 1 segundo, 43 dias; entradas a 83%; o preço de referência passa a ser o do segundo da entrada)

| Segundos depois da abertura | Entradas | Acerto (± EP) |
|---|---|---|
| 0 | 4249 | 55.3% ± 0.8% |
| 1 | 4249 | 54.7% ± 0.8% |
| 2 | 4249 | 54.5% ± 0.8% |
| 3 | 4249 | 54.1% ± 0.8% |
| 5 | 4249 | 53.9% ± 0.8% |
| 10 | 4249 | 53.4% ± 0.8% |
| 15 | 4249 | 52.8% ± 0.8% |
| 30 | 4249 | 53.5% ± 0.8% |

**Momento da previsão** (vela atual ainda aberta; motor sem memória recente)

| Segundo da vela atual | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| 15 | 60527 | 51.0% | 4792 | 52.5% ± 0.7% |
| 40 | 60527 | 51.8% | 3818 | 53.7% ± 0.8% |
| 57 | 60527 | 52.4% | 3916 | 54.2% ± 0.8% |

## Expiração de 2 minutos

Velas previstas: 223198 (4314 empates). Fusão dos 100: **52.3% ± 0.1%** de acerto da direção em todas as velas. Regularização da fusão escolhida no último terço de C: 0.1. Peso por desempenho recente: desligado (não reduziu o log loss em C — só é avaliado na expiração de 1 minuto).

| Referência | Acerto da direção | Log loss | Cobertura |
|---|---|---|---|
| Aleatório | 50.0% | 0.6931 | 100% |
| Classe majoritária | 50.4% | 0.6931 | 100% |
| Persistência (repetir a última vela) | 50.6% | – | 96% |
| Melhor especialista sozinho (Validação estatística) | 51.7% | – | 29% |
| Modelo: Regressão logística | 52.0% | 0.6921 | 100% |
| Modelo: Modelo bayesiano | 51.2% | 0.6929 | 100% |
| Modelo: Random Forest | 52.4% | 0.6920 | 100% |
| Modelo: Gradient Boosting | 52.3% | 0.6914 | 100% |
| Modelo: Boosting regularizado | 52.6% | 0.6914 | 100% |
| Departamento: PRICE ACTION | 51.7% | 0.6923 | 100% |
| Departamento: ANÁLISE TÉCNICA | 51.1% | 0.6929 | 100% |
| Departamento: ESTATÍSTICA | 52.4% | 0.6916 | 100% |
| Departamento: PADRÕES | 51.2% | 0.6928 | 100% |
| Ensemble dos 4 departamentos | 52.2% | 0.6919 | 100% |
| Fusão dos 100 (calibrada) | 52.3% | 0.6919 | 100% |

Brier 0.2494 (referência 0.2500) · erro de calibração 0.65 pp.

| Chance prevista de verde | Verde de fato | Velas |
|---|---|---|
| 43.3% | 45.2% | 21888 |
| 46.5% | 46.1% | 21888 |
| 47.8% | 47.4% | 21889 |
| 48.8% | 48.2% | 21888 |
| 49.7% | 49.8% | 21889 |
| 50.4% | 50.1% | 21888 |
| 51.2% | 50.9% | 21888 |
| 52.0% | 51.4% | 21889 |
| 53.0% | 52.6% | 21888 |
| 55.5% | 54.1% | 21889 |

**Entradas por chance mínima** (empates devolvidos; ponto de equilíbrio = 1 ÷ (1 + payout): 80% → 55,56%, 83% → 54,64%, 87% → 53,48%, 90% → 52,63%)

| Chance mínima | Entradas | Por dia | Acerto (± EP) | Resultado por entrada a 80% | a 83% | a 87% | a 90% |
|---|---|---|---|---|---|---|---|
| 50.0% | 223198 | 1440.0 | 52.3% ± 0.1% | -0.059 | -0.044 | -0.023 | -0.007 |
| 50.5% | 193670 | 1249.5 | 52.6% ± 0.1% | -0.054 | -0.038 | -0.017 | -0.001 |
| 51.0% | 165168 | 1065.6 | 52.8% ± 0.1% | -0.049 | -0.033 | -0.012 | +0.004 |
| 51.5% | 138283 | 892.2 | 53.2% ± 0.1% | -0.043 | -0.027 | -0.006 | +0.010 |
| 52.0% | 113668 | 733.4 | 53.6% ± 0.1% | -0.036 | -0.020 | +0.002 | +0.018 |
| 52.5% | 92042 | 593.8 | 53.9% ± 0.2% | -0.029 | -0.013 | +0.008 | +0.024 |
| 53.0% | 73277 | 472.8 | 54.1% ± 0.2% | -0.026 | -0.010 | +0.012 | +0.028 |
| 53.5% | 57814 | 373.0 | 54.3% ± 0.2% | -0.022 | -0.006 | +0.016 | +0.032 |
| 54.0% | 45133 | 291.2 | 54.6% ± 0.2% | -0.017 | -0.000 | +0.022 | +0.038 |
| 54.5% | 35199 | 227.1 | 54.6% ± 0.3% | -0.017 | -0.001 | +0.021 | +0.037 |
| 55.0% | 27584 | 178.0 | 54.7% ± 0.3% | -0.016 | +0.001 | +0.023 | +0.039 |
| 55.5% | 21772 | 140.5 | 54.8% ± 0.3% | -0.014 | +0.003 | +0.025 | +0.041 |
| 56.0% | 17381 | 112.1 | 55.0% ± 0.4% | -0.010 | +0.006 | +0.028 | +0.045 |
| 57.0% | 11155 | 72.0 | 55.4% ± 0.5% | -0.003 | +0.014 | +0.036 | +0.052 |
| 58.0% | 7064 | 45.6 | 55.2% ± 0.6% | -0.007 | +0.009 | +0.031 | +0.048 |
| 59.0% | 4499 | 29.0 | 55.7% ± 0.7% | +0.003 | +0.020 | +0.042 | +0.059 |
| 60.0% | 2565 | 16.5 | 55.8% ± 1.0% | +0.005 | +0.022 | +0.044 | +0.061 |
| 61.0% | 1437 | 9.3 | 57.4% ± 1.3% | +0.033 | +0.050 | +0.073 | +0.090 |
| 62.0% | 762 | 4.9 | 56.0% ± 1.8% | +0.008 | +0.024 | +0.047 | +0.064 |
| 63.0% | 372 | 2.4 | 55.8% ± 2.6% | +0.004 | +0.021 | +0.043 | +0.060 |
| 64.0% | 160 | 1.0 | 56.3% ± 3.9% | +0.013 | +0.029 | +0.052 | +0.069 |
| 65.0% | 55 | 0.4 | 54.5% ± 6.7% | -0.018 | -0.002 | +0.020 | +0.036 |

| Confiança | Velas | Acerto |
|---|---|---|
| BAIXA | 109887 | 50.9% ± 0.2% |
| MODERADA | 76828 | 53.1% ± 0.2% |
| ALTA | 21232 | 54.3% ± 0.3% |
| MUITO ALTA | 10937 | 55.4% ± 0.5% |

| Horário (UTC) | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| 0h–4h | 36570 | 52.2% | 3212 | 55.4% |
| 4h–8h | 36255 | 52.5% | 3320 | 55.7% |
| 8h–12h | 36263 | 52.1% | 3771 | 53.2% |
| 12h–16h | 36644 | 51.7% | 3906 | 53.0% |
| 16h–20h | 36654 | 52.9% | 2611 | 58.1% |
| 20h–24h | 36498 | 52.1% | 3259 | 55.2% |

| Regime | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| tendência de baixa · volatilidade baixa | 15379 | 52.8% | 104 | 51.9% |
| tendência de baixa · volatilidade normal | 57411 | 51.9% | 1854 | 53.8% |
| tendência de baixa · volatilidade alta | 11568 | 53.0% | 3931 | 55.0% |
| sem tendência · volatilidade baixa | 8532 | 52.9% | 63 | 58.7% |
| sem tendência · volatilidade normal | 37685 | 51.6% | 764 | 56.5% |
| sem tendência · volatilidade alta | 4670 | 52.3% | 768 | 53.9% |
| tendência de alta · volatilidade baixa | 16064 | 52.5% | 281 | 56.9% |
| tendência de alta · volatilidade normal | 55484 | 52.4% | 8133 | 54.6% |
| tendência de alta · volatilidade alta | 12091 | 53.4% | 4181 | 55.6% |

Matriz de confusão da regra a 83% de payout (linhas = real, colunas = VENDA / AGUARDAR / COMPRA): vermelha 7369 / 99988 / 3017; verde 6041 / 98817 / 3652. Precision COMPRA 54.8%, VENDA 55.0%; recall COMPRA 3.4%, VENDA 6.7%; F1 COMPRA 0.063, VENDA 0.119; balanced accuracy das entradas 54.9%.

**Atraso da entrada** (dados de 1 segundo, 43 dias; entradas a 83%; o preço de referência passa a ser o do segundo da entrada)

| Segundos depois da abertura | Entradas | Acerto (± EP) |
|---|---|---|
| 0 | 5313 | 55.0% ± 0.7% |
| 1 | 5313 | 54.1% ± 0.7% |
| 2 | 5313 | 53.8% ± 0.7% |
| 3 | 5313 | 53.8% ± 0.7% |
| 5 | 5313 | 53.5% ± 0.7% |
| 10 | 5313 | 53.3% ± 0.7% |
| 15 | 5313 | 53.5% ± 0.7% |
| 30 | 5313 | 53.0% ± 0.7% |

**Momento da previsão** (vela atual ainda aberta; motor sem memória recente)

| Segundo da vela atual | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| 15 | 61423 | 51.2% | 4389 | 53.1% ± 0.8% |
| 40 | 61423 | 51.3% | 4796 | 53.7% ± 0.7% |
| 57 | 61423 | 51.7% | 5218 | 54.0% ± 0.7% |

## Expiração de 3 minutos

Velas previstas: 223197 (2487 empates). Fusão dos 100: **52.2% ± 0.1%** de acerto da direção em todas as velas. Regularização da fusão escolhida no último terço de C: 0.3. Peso por desempenho recente: desligado (não reduziu o log loss em C — só é avaliado na expiração de 1 minuto).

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
| Departamento: ANÁLISE TÉCNICA | 51.4% | 0.6927 | 100% |
| Departamento: ESTATÍSTICA | 52.1% | 0.6919 | 100% |
| Departamento: PADRÕES | 51.2% | 0.6929 | 100% |
| Ensemble dos 4 departamentos | 51.9% | 0.6922 | 100% |
| Fusão dos 100 (calibrada) | 52.2% | 0.6921 | 100% |

Brier 0.2495 (referência 0.2500) · erro de calibração 0.62 pp.

| Chance prevista de verde | Verde de fato | Velas |
|---|---|---|
| 43.6% | 45.4% | 22071 |
| 46.6% | 46.7% | 22071 |
| 47.9% | 47.6% | 22071 |
| 48.8% | 48.3% | 22071 |
| 49.5% | 49.2% | 22071 |
| 50.1% | 49.9% | 22071 |
| 50.8% | 50.7% | 22071 |
| 51.7% | 51.6% | 22071 |
| 52.9% | 52.2% | 22071 |
| 55.7% | 53.7% | 22071 |

**Entradas por chance mínima** (empates devolvidos; ponto de equilíbrio = 1 ÷ (1 + payout): 80% → 55,56%, 83% → 54,64%, 87% → 53,48%, 90% → 52,63%)

| Chance mínima | Entradas | Por dia | Acerto (± EP) | Resultado por entrada a 80% | a 83% | a 87% | a 90% |
|---|---|---|---|---|---|---|---|
| 50.0% | 223197 | 1440.0 | 52.2% ± 0.1% | -0.061 | -0.046 | -0.025 | -0.009 |
| 50.5% | 189807 | 1224.6 | 52.4% ± 0.1% | -0.056 | -0.040 | -0.019 | -0.004 |
| 51.0% | 158621 | 1023.4 | 52.8% ± 0.1% | -0.050 | -0.034 | -0.013 | +0.003 |
| 51.5% | 130504 | 842.0 | 53.0% ± 0.1% | -0.045 | -0.029 | -0.008 | +0.008 |
| 52.0% | 106169 | 685.0 | 53.3% ± 0.2% | -0.041 | -0.025 | -0.003 | +0.013 |
| 52.5% | 85803 | 553.6 | 53.5% ± 0.2% | -0.038 | -0.022 | -0.000 | +0.016 |
| 53.0% | 68940 | 444.8 | 53.6% ± 0.2% | -0.034 | -0.018 | +0.003 | +0.019 |
| 53.5% | 55435 | 357.7 | 54.1% ± 0.2% | -0.027 | -0.011 | +0.011 | +0.027 |
| 54.0% | 44463 | 286.9 | 54.3% ± 0.2% | -0.022 | -0.006 | +0.016 | +0.032 |
| 54.5% | 35329 | 227.9 | 54.4% ± 0.3% | -0.020 | -0.004 | +0.018 | +0.034 |
| 55.0% | 28028 | 180.8 | 54.4% ± 0.3% | -0.021 | -0.004 | +0.017 | +0.034 |
| 55.5% | 22165 | 143.0 | 54.7% ± 0.3% | -0.015 | +0.001 | +0.023 | +0.040 |
| 56.0% | 17513 | 113.0 | 54.9% ± 0.4% | -0.011 | +0.005 | +0.027 | +0.043 |
| 57.0% | 10705 | 69.1 | 55.6% ± 0.5% | +0.001 | +0.018 | +0.040 | +0.056 |
| 58.0% | 6358 | 41.0 | 55.8% ± 0.6% | +0.005 | +0.021 | +0.044 | +0.060 |
| 59.0% | 3604 | 23.3 | 56.5% ± 0.8% | +0.018 | +0.035 | +0.057 | +0.074 |
| 60.0% | 2123 | 13.7 | 55.7% ± 1.1% | +0.002 | +0.018 | +0.041 | +0.057 |
| 61.0% | 1302 | 8.4 | 54.4% ± 1.4% | -0.021 | -0.005 | +0.017 | +0.033 |
| 62.0% | 733 | 4.7 | 55.3% ± 1.8% | -0.005 | +0.011 | +0.033 | +0.050 |
| 63.0% | 364 | 2.3 | 56.4% ± 2.6% | +0.014 | +0.031 | +0.054 | +0.071 |
| 64.0% | 157 | 1.0 | 58.6% ± 3.9% | +0.055 | +0.072 | +0.096 | +0.113 |
| 65.0% | 39 | 0.3 | 56.4% ± 7.9% | +0.015 | +0.032 | +0.055 | +0.072 |

| Confiança | Velas | Acerto |
|---|---|---|
| BAIXA | 111388 | 51.1% ± 0.1% |
| MODERADA | 76725 | 52.8% ± 0.2% |
| ALTA | 21219 | 53.7% ± 0.3% |
| MUITO ALTA | 11378 | 55.5% ± 0.5% |

| Horário (UTC) | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| 0h–4h | 36846 | 51.9% | 3267 | 56.2% |
| 4h–8h | 36646 | 52.1% | 3269 | 55.1% |
| 8h–12h | 36632 | 51.9% | 3787 | 53.2% |
| 12h–16h | 36885 | 52.2% | 4261 | 53.4% |
| 16h–20h | 36869 | 52.8% | 2683 | 57.7% |
| 20h–24h | 36832 | 52.1% | 3336 | 54.2% |

| Regime | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| tendência de baixa · volatilidade baixa | 15694 | 51.9% | 25 | 60.0% |
| tendência de baixa · volatilidade normal | 57758 | 51.9% | 3884 | 53.5% |
| tendência de baixa · volatilidade alta | 11696 | 52.5% | 4058 | 54.7% |
| sem tendência · volatilidade baixa | 8614 | 52.8% | 14 | 57.1% |
| sem tendência · volatilidade normal | 37846 | 51.4% | 601 | 57.4% |
| sem tendência · volatilidade alta | 4713 | 52.3% | 583 | 52.5% |
| tendência de alta · volatilidade baixa | 16384 | 52.0% | 189 | 57.7% |
| tendência de alta · volatilidade normal | 55817 | 52.8% | 6497 | 55.3% |
| tendência de alta · volatilidade alta | 12188 | 52.7% | 4752 | 54.8% |

Matriz de confusão da regra a 83% de payout (linhas = real, colunas = VENDA / AGUARDAR / COMPRA): vermelha 6578 / 100888 / 3945; verde 5376 / 99219 / 4704. Precision COMPRA 54.4%, VENDA 55.0%; recall COMPRA 4.3%, VENDA 5.9%; F1 COMPRA 0.080, VENDA 0.107; balanced accuracy das entradas 54.7%.

**Atraso da entrada** (dados de 1 segundo, 43 dias; entradas a 83%; o preço de referência passa a ser o do segundo da entrada)

| Segundos depois da abertura | Entradas | Acerto (± EP) |
|---|---|---|
| 0 | 5426 | 53.8% ± 0.7% |
| 1 | 5426 | 53.5% ± 0.7% |
| 2 | 5426 | 53.3% ± 0.7% |
| 3 | 5426 | 53.1% ± 0.7% |
| 5 | 5426 | 53.1% ± 0.7% |
| 10 | 5426 | 52.8% ± 0.7% |
| 15 | 5426 | 52.7% ± 0.7% |
| 30 | 5426 | 53.2% ± 0.7% |

**Momento da previsão** (vela atual ainda aberta; motor sem memória recente)

| Segundo da vela atual | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| 15 | 61644 | 51.7% | 3939 | 53.9% ± 0.8% |
| 40 | 61644 | 51.8% | 4788 | 53.8% ± 0.7% |
| 57 | 61644 | 51.9% | 5345 | 54.7% ± 0.7% |

## Expiração de 5 minutos

Velas previstas: 223195 (1162 empates). Fusão dos 100: **52.2% ± 0.1%** de acerto da direção em todas as velas. Regularização da fusão escolhida no último terço de C: 0.3. Peso por desempenho recente: desligado (não reduziu o log loss em C — só é avaliado na expiração de 1 minuto).

| Referência | Acerto da direção | Log loss | Cobertura |
|---|---|---|---|
| Aleatório | 50.0% | 0.6931 | 100% |
| Classe majoritária | 50.6% | 0.6931 | 100% |
| Persistência (repetir a última vela) | 49.8% | – | 96% |
| Melhor especialista sozinho (Validação estatística) | 52.8% | – | 29% |
| Modelo: Regressão logística | 51.9% | 0.6921 | 100% |
| Modelo: Modelo bayesiano | 51.8% | 0.6926 | 100% |
| Modelo: Random Forest | 52.0% | 0.6921 | 100% |
| Modelo: Gradient Boosting | 51.8% | 0.6922 | 100% |
| Modelo: Boosting regularizado | 52.0% | 0.6920 | 100% |
| Departamento: PRICE ACTION | 51.7% | 0.6922 | 100% |
| Departamento: ANÁLISE TÉCNICA | 51.7% | 0.6923 | 100% |
| Departamento: ESTATÍSTICA | 52.0% | 0.6919 | 100% |
| Departamento: PADRÕES | 51.7% | 0.6925 | 100% |
| Ensemble dos 4 departamentos | 52.1% | 0.6920 | 100% |
| Fusão dos 100 (calibrada) | 52.2% | 0.6919 | 100% |

Brier 0.2494 (referência 0.2500) · erro de calibração 0.67 pp.

| Chance prevista de verde | Verde de fato | Velas |
|---|---|---|
| 43.6% | 45.3% | 22203 |
| 46.8% | 46.3% | 22203 |
| 48.1% | 47.8% | 22203 |
| 48.9% | 48.0% | 22204 |
| 49.5% | 48.4% | 22203 |
| 50.1% | 50.1% | 22203 |
| 50.8% | 50.5% | 22204 |
| 51.5% | 51.1% | 22203 |
| 52.6% | 52.0% | 22203 |
| 55.3% | 54.4% | 22204 |

**Entradas por chance mínima** (empates devolvidos; ponto de equilíbrio = 1 ÷ (1 + payout): 80% → 55,56%, 83% → 54,64%, 87% → 53,48%, 90% → 52,63%)

| Chance mínima | Entradas | Por dia | Acerto (± EP) | Resultado por entrada a 80% | a 83% | a 87% | a 90% |
|---|---|---|---|---|---|---|---|
| 50.0% | 223195 | 1440.0 | 52.2% ± 0.1% | -0.061 | -0.045 | -0.024 | -0.009 |
| 50.5% | 186409 | 1202.7 | 52.5% ± 0.1% | -0.055 | -0.039 | -0.018 | -0.002 |
| 51.0% | 152314 | 982.7 | 52.8% ± 0.1% | -0.049 | -0.033 | -0.012 | +0.004 |
| 51.5% | 122422 | 789.8 | 53.2% ± 0.1% | -0.042 | -0.026 | -0.005 | +0.011 |
| 52.0% | 97589 | 629.6 | 53.5% ± 0.2% | -0.036 | -0.020 | +0.001 | +0.017 |
| 52.5% | 77503 | 500.0 | 53.9% ± 0.2% | -0.029 | -0.013 | +0.008 | +0.025 |
| 53.0% | 61973 | 399.8 | 54.1% ± 0.2% | -0.026 | -0.009 | +0.012 | +0.029 |
| 53.5% | 49632 | 320.2 | 54.5% ± 0.2% | -0.019 | -0.003 | +0.019 | +0.035 |
| 54.0% | 39650 | 255.8 | 54.6% ± 0.3% | -0.016 | +0.000 | +0.022 | +0.038 |
| 54.5% | 31775 | 205.0 | 54.9% ± 0.3% | -0.012 | +0.005 | +0.027 | +0.043 |
| 55.0% | 25327 | 163.4 | 55.2% ± 0.3% | -0.006 | +0.010 | +0.032 | +0.049 |
| 55.5% | 20244 | 130.6 | 55.4% ± 0.3% | -0.003 | +0.013 | +0.035 | +0.052 |
| 56.0% | 16110 | 103.9 | 55.5% ± 0.4% | -0.001 | +0.016 | +0.038 | +0.054 |
| 57.0% | 9768 | 63.0 | 56.1% ± 0.5% | +0.010 | +0.027 | +0.050 | +0.066 |
| 58.0% | 5736 | 37.0 | 55.6% ± 0.7% | +0.001 | +0.017 | +0.039 | +0.056 |
| 59.0% | 3500 | 22.6 | 56.1% ± 0.8% | +0.011 | +0.027 | +0.050 | +0.067 |
| 60.0% | 2263 | 14.6 | 56.4% ± 1.0% | +0.015 | +0.032 | +0.054 | +0.071 |
| 61.0% | 1522 | 9.8 | 55.5% ± 1.3% | -0.001 | +0.016 | +0.038 | +0.054 |
| 62.0% | 1029 | 6.6 | 55.9% ± 1.5% | +0.006 | +0.023 | +0.045 | +0.062 |
| 63.0% | 622 | 4.0 | 57.1% ± 2.0% | +0.028 | +0.045 | +0.068 | +0.085 |
| 64.0% | 361 | 2.3 | 56.4% ± 2.6% | +0.015 | +0.032 | +0.054 | +0.071 |
| 65.0% | 190 | 1.2 | 57.1% ± 3.6% | +0.029 | +0.046 | +0.069 | +0.086 |
| 66.0% | 52 | 0.3 | 53.8% ± 6.9% | -0.031 | -0.015 | +0.007 | +0.023 |

| Confiança | Velas | Acerto |
|---|---|---|
| BAIXA | 111452 | 51.0% ± 0.1% |
| MODERADA | 76894 | 52.7% ± 0.2% |
| ALTA | 22069 | 54.1% ± 0.3% |
| MUITO ALTA | 11618 | 56.2% ± 0.5% |

| Horário (UTC) | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| 0h–4h | 37044 | 51.7% | 2905 | 57.3% |
| 4h–8h | 36954 | 52.0% | 3040 | 57.0% |
| 8h–12h | 36914 | 51.6% | 3469 | 52.9% |
| 12h–16h | 37040 | 51.9% | 4005 | 53.5% |
| 16h–20h | 37047 | 53.0% | 2444 | 59.0% |
| 20h–24h | 37034 | 52.7% | 3007 | 55.2% |

| Regime | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| tendência de baixa · volatilidade baixa | 15931 | 51.6% | 1 | 0.0% |
| tendência de baixa · volatilidade normal | 57972 | 52.2% | 3366 | 56.1% |
| tendência de baixa · volatilidade alta | 11779 | 52.8% | 3674 | 55.4% |
| sem tendência · volatilidade baixa | 8681 | 51.7% | 2 | 0.0% |
| sem tendência · volatilidade normal | 37939 | 51.2% | 406 | 58.4% |
| sem tendência · volatilidade alta | 4746 | 50.5% | 578 | 52.2% |
| tendência de alta · volatilidade baixa | 16629 | 51.6% | 14 | 57.1% |
| tendência de alta · volatilidade normal | 56049 | 53.0% | 5739 | 55.7% |
| tendência de alta · volatilidade alta | 12307 | 53.4% | 5090 | 55.2% |

Matriz de confusão da regra a 83% de payout (linhas = real, colunas = VENDA / AGUARDAR / COMPRA): vermelha 6383 / 102750 / 3232; verde 5163 / 100413 / 4092. Precision COMPRA 55.9%, VENDA 55.3%; recall COMPRA 3.7%, VENDA 5.7%; F1 COMPRA 0.070, VENDA 0.103; balanced accuracy das entradas 55.6%.

**Atraso da entrada** (dados de 1 segundo, 43 dias; entradas a 83%; o preço de referência passa a ser o do segundo da entrada)

| Segundos depois da abertura | Entradas | Acerto (± EP) |
|---|---|---|
| 0 | 4807 | 55.8% ± 0.7% |
| 1 | 4807 | 55.7% ± 0.7% |
| 2 | 4807 | 55.8% ± 0.7% |
| 3 | 4807 | 55.8% ± 0.7% |
| 5 | 4807 | 55.7% ± 0.7% |
| 10 | 4807 | 55.3% ± 0.7% |
| 15 | 4807 | 55.4% ± 0.7% |
| 30 | 4807 | 55.5% ± 0.7% |

**Momento da previsão** (vela atual ainda aberta; motor sem memória recente)

| Segundo da vela atual | Velas | Acerto | Entradas a 83% | Acerto das entradas |
|---|---|---|---|---|
| 15 | 61794 | 52.1% | 3122 | 55.1% ± 0.9% |
| 40 | 61794 | 52.1% | 4151 | 55.7% ± 0.8% |
| 57 | 61794 | 52.4% | 4765 | 56.4% ± 0.7% |

## Os 100 especialistas no teste (expiração de 1 minuto)

Opina = parcela das velas em que o especialista teve evidência. Acerto = lado da tabela dele contra a vela seguinte, só quando opinou. Peso = coeficiente na fusão (ajustado em conjunto: especialistas parecidos dividem o peso; negativo = a fusão usa a leitura para descontar outro especialista parecido).

| Código | Especialista | Tipo | Opina | Acerto (± EP) | Peso |
|---|---|---|---|---|---|
| PA-01 | Estrutura de mercado | medido nas velas | 100% | 50.6% ± 0.1% | -0.030 |
| PA-02 | Microestrutura de candles | medido nas velas | 100% | 50.2% ± 0.1% | 0.081 |
| PA-03 | Pressão compradora | medido nas velas | 100% | 50.1% ± 0.1% | -0.095 |
| PA-04 | Pressão vendedora | medido nas velas | 100% | 51.1% ± 0.1% | 0.040 |
| PA-05 | Momentum de preço | medido nas velas | 100% | 50.2% ± 0.1% | 0.137 |
| PA-06 | Aceleração direcional | medido nas velas | 100% | 50.8% ± 0.1% | -0.004 |
| PA-07 | Desaceleração | medido nas velas | 38% | 50.4% ± 0.2% | -0.017 |
| PA-08 | Rejeições de preço | medido nas velas | 100% | 51.7% ± 0.1% | 0.121 |
| PA-09 | Suportes | medido nas velas | 24% | 50.1% ± 0.2% | -0.122 |
| PA-10 | Resistências | medido nas velas | 22% | 50.5% ± 0.2% | 0.439 |
| PA-11 | Rompimentos | medido nas velas | 15% | 50.4% ± 0.3% | -0.029 |
| PA-12 | Falsos rompimentos | medido nas velas | 6% | 52.3% ± 0.4% | -0.054 |
| PA-13 | Retrações | medido nas velas | 77% | 51.2% ± 0.1% | 0.190 |
| PA-14 | Continuação de movimento | medido nas velas | 58% | 51.0% ± 0.1% | -0.195 |
| PA-15 | Exaustão compradora | medido nas velas | 8% | 53.1% ± 0.4% | 0.163 |
| PA-16 | Exaustão vendedora | medido nas velas | 8% | 49.8% ± 0.4% | 0.124 |
| PA-17 | Mudanças de estrutura | medido nas velas | 4% | 51.4% ± 0.5% | -0.847 |
| PA-18 | Sequências direcionais | medido nas velas | 100% | 50.1% ± 0.1% | 0.017 |
| PA-19 | Corpos e pavios | medido nas velas | 100% | 51.8% ± 0.1% | 0.019 |
| PA-20 | Posição do fechamento | medido nas velas | 100% | 52.6% ± 0.1% | 0.108 |
| PA-21 | Expansão de candles | medido nas velas | 19% | 51.5% ± 0.3% | 0.066 |
| PA-22 | Compressão de candles | medido nas velas | 22% | 50.3% ± 0.2% | -0.300 |
| PA-23 | Microtendências | medido nas velas | 100% | 50.3% ± 0.1% | 0.170 |
| PA-24 | Reversões | medido nas velas | 9% | 52.3% ± 0.4% | -0.191 |
| PA-25 | Contexto do price action | medido nas velas | 100% | 50.9% ± 0.1% | -0.158 |
| AT-01 | RSI | medido nas velas | 100% | 50.3% ± 0.1% | 0.028 |
| AT-02 | MACD | medido nas velas | 100% | 50.2% ± 0.1% | 0.088 |
| AT-03 | Estocástico | medido nas velas | 100% | 51.4% ± 0.1% | -0.283 |
| AT-04 | Bollinger Bands | medido nas velas | 99% | 50.3% ± 0.1% | 0.018 |
| AT-05 | ATR | medido nas velas | 100% | 50.5% ± 0.1% | -0.080 |
| AT-06 | EMA | medido nas velas | 100% | 50.7% ± 0.1% | -0.064 |
| AT-07 | SMA | medido nas velas | 100% | 50.5% ± 0.1% | 0.105 |
| AT-08 | VWAP | medido nas velas | 100% | 50.5% ± 0.1% | -0.015 |
| AT-09 | ADX | medido nas velas | 94% | 50.8% ± 0.1% | 0.117 |
| AT-10 | CCI | medido nas velas | 100% | 50.6% ± 0.1% | 0.034 |
| AT-11 | Williams %R | medido nas velas | 100% | 50.6% ± 0.1% | -0.011 |
| AT-12 | Momentum | medido nas velas | 100% | 50.4% ± 0.1% | 0.003 |
| AT-13 | ROC | medido nas velas | 100% | 50.0% ± 0.1% | -0.207 |
| AT-14 | MFI | medido nas velas | 100% | 50.8% ± 0.1% | 0.241 |
| AT-15 | OBV | medido nas velas | 100% | 50.4% ± 0.1% | 0.135 |
| AT-16 | Parabolic SAR | medido nas velas | 100% | 50.5% ± 0.1% | -0.124 |
| AT-17 | Supertrend | medido nas velas | 100% | 50.9% ± 0.1% | 0.005 |
| AT-18 | Ichimoku | medido nas velas | 100% | 50.5% ± 0.1% | 0.078 |
| AT-19 | Keltner Channels | medido nas velas | 100% | 50.3% ± 0.1% | 0.069 |
| AT-20 | Donchian Channels | medido nas velas | 100% | 50.5% ± 0.1% | 0.023 |
| AT-21 | Volume Profile | medido nas velas | 100% | 50.5% ± 0.1% | -0.003 |
| AT-22 | Divergências | medido nas velas | 10% | 51.3% ± 0.3% | 0.099 |
| AT-23 | Confluência de indicadores | medido nas velas | 100% | 50.7% ± 0.1% | 0.075 |
| AT-24 | Regimes de volatilidade | medido nas velas | 100% | 50.1% ± 0.1% | -0.058 |
| AT-25 | Contexto técnico combinado | medido nas velas | 100% | 50.6% ± 0.1% | -0.001 |
| ES-01 | Probabilidade condicional | medido nas velas | 100% | 51.3% ± 0.1% | -0.060 |
| ES-02 | Distribuição de retornos | medido nas velas | 100% | 51.3% ± 0.1% | -0.029 |
| ES-03 | Cadeias de Markov | medido nas velas | 100% | 51.2% ± 0.1% | 0.006 |
| ES-04 | Autocorrelação | medido nas velas | 100% | 49.8% ± 0.1% | -0.473 |
| ES-05 | Regressão logística | modelo treinado | 100% | 52.5% ± 0.1% | 0.103 |
| ES-06 | Modelo bayesiano | modelo treinado | 100% | 49.2% ± 0.1% | 0.149 |
| ES-07 | Random Forest | modelo treinado | 100% | 53.2% ± 0.1% | 0.163 |
| ES-08 | Gradient Boosting | modelo treinado | 100% | 52.9% ± 0.1% | 0.179 |
| ES-09 | Boosting regularizado | modelo treinado | 100% | 53.1% ± 0.1% | 0.167 |
| ES-10 | Séries temporais | medido nas velas | 100% | 50.0% ± 0.1% | -0.028 |
| ES-11 | Análise de volatilidade | medido nas velas | 100% | 50.5% ± 0.1% | -0.055 |
| ES-12 | Reversão à média | medido nas velas | 99% | 50.3% ± 0.1% | 0.018 |
| ES-13 | Modelo de continuidade | medido nas velas | 100% | 51.0% ± 0.1% | -0.001 |
| ES-14 | Entropia de mercado | medido nas velas | 72% | 50.6% ± 0.1% | 0.112 |
| ES-15 | Análise de assimetria | medido nas velas | 100% | 50.4% ± 0.1% | 0.236 |
| ES-16 | Distribuição de amplitude | medido nas velas | 100% | 51.9% ± 0.1% | -0.013 |
| ES-17 | Frequência de transições | medido nas velas | 100% | 50.9% ± 0.1% | 0.033 |
| ES-18 | Probabilidade de sequência | medido nas velas | 100% | 51.2% ± 0.1% | 0.021 |
| ES-19 | Modelagem de regimes | medido nas velas | 100% | 51.4% ± 0.1% | -0.096 |
| ES-20 | Mudanças estruturais | medido nas velas | 100% | 49.9% ± 0.1% | -0.004 |
| ES-21 | Ensemble de previsões | derivado dos modelos | 100% | 53.3% ± 0.1% | 0.133 |
| ES-22 | Calibração de probabilidades | derivado dos modelos | 100% | 53.1% ± 0.1% | 0.056 |
| ES-23 | Detecção de anomalias | medido nas velas | 11% | 51.2% ± 0.3% | 0.323 |
| ES-24 | Validação estatística | medido nas velas | 29% | 51.0% ± 0.2% | 0.050 |
| ES-25 | Avaliação de incerteza | derivado dos modelos | 79% | 53.9% ± 0.1% | 0.069 |
| PD-01 | Engolfo de alta | medido nas velas | 8% | 51.7% ± 0.4% | 0.135 |
| PD-02 | Engolfo de baixa | medido nas velas | 8% | 51.8% ± 0.4% | 0.025 |
| PD-03 | Martelo | medido nas velas | 9% | 51.9% ± 0.4% | -0.105 |
| PD-04 | Estrela cadente | medido nas velas | 9% | 52.3% ± 0.4% | 0.061 |
| PD-05 | Doji | medido nas velas | 8% | 51.9% ± 0.4% | 0.153 |
| PD-06 | Estrela da manhã | medido nas velas | 2% | 51.7% ± 0.8% | -0.323 |
| PD-07 | Estrela da tarde | medido nas velas | 2% | 50.0% ± 0.8% | -0.065 |
| PD-08 | Harami | medido nas velas | 14% | 51.8% ± 0.3% | 0.230 |
| PD-09 | Inside bar | medido nas velas | 22% | 50.9% ± 0.2% | 0.156 |
| PD-10 | Outside bar | medido nas velas | 7% | 50.0% ± 0.4% | 0.082 |
| PD-11 | Pin bar | medido nas velas | 4% | 53.6% ± 0.5% | 0.159 |
| PD-12 | Marubozu | medido nas velas | 22% | 53.8% ± 0.2% | 0.001 |
| PD-13 | Tweezer top | medido nas velas | 3% | 52.4% ± 0.6% | 0.257 |
| PD-14 | Tweezer bottom | medido nas velas | 3% | 52.6% ± 0.6% | -0.250 |
| PD-15 | Três soldados brancos | medido nas velas | 4% | 49.6% ± 0.6% | 0.096 |
| PD-16 | Três corvos negros | medido nas velas | 4% | 50.4% ± 0.6% | -0.085 |
| PD-17 | Três métodos de alta | medido nas velas | 0% | 55.3% ± 2.4% | 0.009 |
| PD-18 | Três métodos de baixa | medido nas velas | 0% | 51.9% ± 2.2% | 1.202 |
| PD-19 | Sequências de reversão | medido nas velas | 7% | 51.6% ± 0.4% | 0.009 |
| PD-20 | Sequências de continuidade | medido nas velas | 12% | 49.6% ± 0.3% | 0.043 |
| PD-21 | Padrões de exaustão | medido nas velas | 1% | 49.3% ± 1.0% | -0.022 |
| PD-22 | Padrões de compressão | medido nas velas | 14% | 50.2% ± 0.3% | 0.177 |
| PD-23 | Padrões de expansão | medido nas velas | 14% | 51.9% ± 0.3% | 0.177 |
| PD-24 | Padrões probabilísticos | medido nas velas | 100% | 51.6% ± 0.1% | -0.018 |
| PD-25 | Padrões combinados | medido nas velas | 100% | 51.0% ± 0.1% | 0.015 |

Especialistas que não opinaram nenhuma vez no teste: 0. Especialistas com acerto acima de 50% por mais de 2 erros-padrão: 77.

## O que não foi medido

- A cotação da corretora: as velas são da Binance (BTCUSDT). A vela da corretora pode abrir e fechar em outro preço.
- Ativos OTC: não existem neste laboratório e não são simulados.
- Latência do aparelho e da rede, e o atraso do toque humano além do que a tabela de atraso mostra.
- Payout variável ao longo do dia: o aplicativo usa o payout que você informa.
- Nada foi validado em aparelho físico.
