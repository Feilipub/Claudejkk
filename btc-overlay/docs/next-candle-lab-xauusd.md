# NEXT CANDLE PREDICTION — laboratório (XAUUSD)

Escrito inteiro por `Backtest nextcandle`. Candles M1 reais de 2025-01-01 a 2026-12-06 (1015200 velas). Alvo: a vela seguinte fecha acima da abertura (COMPRA), abaixo (VENDA) ou com corpo menor que 10% do ATR (NEUTRA). As variáveis usam só as 64 velas até a vela atual; 60 velas são descartadas entre os períodos. Nenhum dado futuro entra em treino, fusão ou previsão.

## 1. Validação walk-forward

| Dobra | Treino | Fusão | Teste | Previsões com lado | Acerto da direção (± EP) | Log loss | Log loss da frequência | Pesos |
|---|---|---|---|---|---|---|---|---|
| 1 | 2025-01-01 a 2025-06-30 | 2025-07-01 a 2025-09-30 | 2025-10-01 a 2025-12-31 | 6824 | 57.9% ± 0.6% | 1.1222 | 1.0962 | dinâmicos |
| 2 | 2025-01-01 a 2025-12-31 | 2026-01-01 a 2026-03-31 | 2026-04-01 a 2026-06-30 | 31428 | 54.5% ± 0.3% | 1.0893 | 1.0982 | dinâmicos |
| 3 | 2025-01-01 a 2025-12-31 | 2026-01-01 a 2026-06-30 | 2026-07-01 a 2026-12-06 | 51169 | 53.3% ± 0.2% | 1.0645 | 1.0920 | dinâmicos |

A última dobra é a que vai para o aplicativo. Tudo abaixo é o período de teste dela (2026-07-01 a 2026-12-06), que nenhum modelo nem a fusão viram.

## 2. Resultado no teste

| Medida | Motor | Referência simples |
|---|---|---|
| Acerto das 3 classes (accuracy) | 41.5% | classe majoritária 38.8% · sorteio pela frequência 33.8% · repetir a vela anterior 45.0% |
| Balanced accuracy | 38.4% | 33,3% (sempre a mesma classe) |
| Acerto da direção (previsões com lado, vela não neutra) | 53.3% ± 0.2% em 51169 | moeda 50% · repetir a vela anterior 52.4% · inverter a vela anterior 47.6% |
| Brier (3 classes) | 0.6429 | frequência histórica 0.6622 |
| Log loss (3 classes) | 1.0645 | frequência histórica 1.0920 |

Frequência real das classes no teste: VENDA 30.9%, NEUTRA 38.8%, COMPRA 30.3%.

| Classe | Precision | Recall | F1 |
|---|---|---|---|
| COMPRA | 37.7% | 19.4% | 0.256 |
| VENDA | 37.7% | 19.5% | 0.257 |
| NEUTRA | 43.2% | 76.2% | 0.552 |

Matriz de confusão (linhas = o que a vela fez, colunas = o que foi previsto):

| Real \ Previsto | VENDA | NEUTRA | COMPRA |
|---|---|---|---|
| VENDA | 13817 | 44985 | 11959 |
| NEUTRA | 10887 | 67722 | 10213 |
| COMPRA | 11954 | 43950 | 13439 |

**Veredito:** a direção prevista acertou +0.8 pontos percentuais acima da melhor referência simples, mais de 2 erros-padrão, e o log loss ficou abaixo do da frequência histórica: há vantagem estatística fora da amostra. Seguir cada previsão com lado rendeu em média +0.06 por vela antes do custo (72269 previsões); o custo de uma operação é 0.20. **A vantagem, quando existe, é menor que o custo: a previsão não é um sinal de entrada.**

## 3. Calibração da chance de COMPRA (entre velas não neutras)

| Chance prevista | Previsões | Chance média prevista | COMPRA realizada |
|---|---|---|---|
| 0% a 42% | 9924 | 38.7% | 39.7% |
| 42% a 45% | 13352 | 43.7% | 44.8% |
| 45% a 47% | 14436 | 46.0% | 47.6% |
| 47% a 49% | 19479 | 48.1% | 48.1% |
| 49% a 51% | 24148 | 50.0% | 49.4% |
| 51% a 53% | 19475 | 52.0% | 50.7% |
| 53% a 55% | 14392 | 53.9% | 52.4% |
| 55% a 58% | 14471 | 56.3% | 54.0% |
| 58% a 100% | 10427 | 61.3% | 57.9% |

Erro médio de calibração: 1.27 pp.

## 4. Por confiança, regime, horário e modelo

### Confiança (faixas definidas no período de fusão: mediana, 85º e 95º percentil da distância de 50%)

| Recorte | Previsões com lado | Acerto da direção (± EP) |
|---|---|---|
| BAIXA | 18913 | 51.2% ± 0.4% |
| MODERADA | 19571 | 52.2% ± 0.4% |
| ALTA | 8215 | 55.3% ± 0.5% |
| MUITO ALTA | 4470 | 63.0% ± 0.7% |

### Divergência entre modelos

| Recorte | Previsões com lado | Acerto da direção (± EP) |
|---|---|---|
| modelos próximos | 36026 | 51.9% ± 0.3% |
| modelos divergem (acima do 80º percentil) | 15143 | 56.5% ± 0.4% |

Medido: quando os modelos divergem o acerto NÃO cai (os modelos de árvore se afastam das tabelas justamente quando têm mais informação). Por isso a divergência é mostrada como indicador à parte e não rebaixa a confiança.

### Regime de volatilidade

| Recorte | Previsões com lado | Acerto da direção (± EP) |
|---|---|---|
| baixa | 6844 | 54.3% ± 0.6% |
| normal-baixa | 17099 | 52.5% ± 0.4% |
| normal-alta | 17391 | 53.2% ± 0.4% |
| elevada | 9835 | 54.1% ± 0.5% |

### Horário (UTC)

| Recorte | Previsões com lado | Acerto da direção (± EP) |
|---|---|---|
| 00–04h | 2257 | 54.1% ± 1.0% |
| 04–08h | 6575 | 54.4% ± 0.6% |
| 08–12h | 12622 | 53.0% ± 0.4% |
| 12–16h | 16924 | 52.0% ± 0.4% |
| 16–20h | 9351 | 53.8% ± 0.5% |
| 20–24h | 3440 | 56.9% ± 0.8% |

### Cada modelo sozinho

| Modelo | Tipo | Acerto da direção | Log loss (moeda = 0,6931) | Peso na fusão |
|---|---|---|---|---|
| Regressão logística | Linear | 52.9% | 0.6913 | +0.12 |
| Gradient Boosting | Árvores em sequência | 53.0% | 0.6909 | +0.59 |
| Random Forest | Floresta de árvores | 53.0% | 0.6900 | +0.29 |
| Markov | Transições das 3 últimas velas | 52.2% | 0.6922 | +0.03 |
| Momentum | Continuação do movimento | 51.8% | 0.6928 | -0.03 |
| Reversão à média | Distância da média e RSI | 50.9% | 0.6931 | -0.03 |
| Regime de volatilidade | Volatilidade × última vela | 51.6% | 0.6928 | -0.02 |
| Sequência de velas | Padrões de candle | 50.5% | 0.6930 | -0.00 |
| Bayes | Bayes | 52.8% | 0.6917 | -0.04 |

XGBoost não foi usado: o Gradient Boosting acima é a implementação própria, do mesmo tipo (árvores em sequência sobre o gradiente), que roda no celular sem biblioteca nativa. Pesos da fusão: regressão logística sobre os log-odds dos modelos, ajustada no período de fusão; o fator dinâmico (log loss das últimas 300 velas de cada modelo) reduziu o log loss no período de fusão e está ligado. INCERTEZA ELEVADA = desvio entre os modelos acima de 0.032 (80º percentil do período de fusão).

## 5. Amplitude

Faixa de 20% a 80% do corpo e da amplitude da vela seguinte, por regime de volatilidade × amplitude da vela atual (tabela do treino). No teste, o corpo caiu dentro da faixa em 81.4% das velas e a amplitude em 75.0% (o esperado para uma faixa de 20% a 80% é 60%).

## 8. Onde seguir a previsão pagaria o custo

Entrada na abertura da vela prevista, saída no fechamento dela (1 vela) ou das seguintes (2, 3 velas). Recortes por confiança e volatilidade. Um recorte só é **selecionado** pelo período de fusão (bruto médio acima do custo de 0.20 com mais de 2 erros-padrão); o teste diz se a seleção se sustenta. Com 2 e 3 velas as operações se sobrepõem, então o erro-padrão é otimista.

| Confiança | Volatilidade | Velas | Fusão: n | Fusão: bruto | Teste: n | Teste: acerto | Teste: bruto ± EP | Líquido no teste | Selecionado | Confirmou |
|---|---|---|---|---|---|---|---|---|---|---|
| MODERADA ou mais | todas | 1 | 49851 | +0.13 | 48558 | 41.5% | +0.07 ± 0.01 | -0.13 | não | – |
| MODERADA ou mais | todas | 2 | 49851 | +0.14 | 48558 | 47.5% | +0.08 ± 0.01 | -0.12 | não | – |
| MODERADA ou mais | todas | 3 | 49851 | +0.15 | 48558 | 48.8% | +0.08 ± 0.01 | -0.12 | não | – |
| MODERADA ou mais | elevada | 1 | 10968 | +0.12 | 10557 | 38.2% | +0.08 ± 0.01 | -0.12 | não | – |
| MODERADA ou mais | elevada | 2 | 10968 | +0.15 | 10557 | 44.4% | +0.08 ± 0.02 | -0.12 | não | – |
| MODERADA ou mais | elevada | 3 | 10968 | +0.17 | 10557 | 47.2% | +0.08 ± 0.02 | -0.12 | não | – |
| ALTA ou mais | todas | 1 | 21499 | +0.14 | 22353 | 38.3% | +0.09 ± 0.01 | -0.11 | não | – |
| ALTA ou mais | todas | 2 | 21499 | +0.16 | 22353 | 46.3% | +0.11 ± 0.01 | -0.09 | não | – |
| ALTA ou mais | todas | 3 | 21499 | +0.18 | 22353 | 48.8% | +0.12 ± 0.01 | -0.08 | não | – |
| ALTA ou mais | elevada | 1 | 5298 | +0.13 | 5425 | 34.6% | +0.07 ± 0.01 | -0.13 | não | – |
| ALTA ou mais | elevada | 2 | 5298 | +0.17 | 5425 | 42.9% | +0.09 ± 0.02 | -0.11 | não | – |
| ALTA ou mais | elevada | 3 | 5298 | +0.21 | 5425 | 46.7% | +0.10 ± 0.02 | -0.10 | não | – |
| MUITO ALTA | todas | 1 | 10459 | +0.13 | 9584 | 34.4% | +0.08 ± 0.01 | -0.12 | não | – |
| MUITO ALTA | todas | 2 | 10459 | +0.17 | 9584 | 44.1% | +0.12 ± 0.01 | -0.08 | não | – |
| MUITO ALTA | todas | 3 | 10459 | +0.20 | 9584 | 47.7% | +0.13 ± 0.01 | -0.07 | não | – |
| MUITO ALTA | elevada | 1 | 2803 | +0.09 | 2767 | 32.1% | +0.08 ± 0.01 | -0.12 | não | – |
| MUITO ALTA | elevada | 2 | 2803 | +0.15 | 2767 | 41.3% | +0.10 ± 0.02 | -0.10 | não | – |
| MUITO ALTA | elevada | 3 | 2803 | +0.19 | 2767 | 46.0% | +0.12 ± 0.02 | -0.08 | não | – |
| 1% mais forte | todas | 1 | 2949 | +0.14 | 2422 | 31.0% | +0.07 ± 0.01 | -0.13 | não | – |
| 1% mais forte | todas | 2 | 2949 | +0.19 | 2422 | 42.9% | +0.11 ± 0.01 | -0.09 | não | – |
| 1% mais forte | todas | 3 | 2949 | +0.24 | 2422 | 48.0% | +0.14 ± 0.01 | -0.06 | sim | não |
| 1% mais forte | elevada | 1 | 752 | +0.12 | 770 | 29.6% | +0.05 ± 0.01 | -0.15 | não | – |
| 1% mais forte | elevada | 2 | 752 | +0.22 | 770 | 41.9% | +0.07 ± 0.02 | -0.13 | não | – |
| 1% mais forte | elevada | 3 | 752 | +0.29 | 770 | 47.5% | +0.10 ± 0.02 | -0.10 | sim | não |

**Nenhum recorte selecionado na fusão pagou o custo no teste.** A previsão informa o lado mais provável, mas não paga uma operação por si só.

## 9. Operação guiada pela previsão

Entra na abertura da vela seguinte a uma previsão forte; a cada vela fechada, continua enquanto a nova previsão mantém o lado (regra A) ou enquanto não aparece previsão contrária de confiança MODERADA ou mais (regra B); sai no fechamento, no máximo em 30 velas. Uma operação por vez, um custo de 0.20 por operação. "ATR mínimo" = só entra quando a amplitude média das últimas 14 velas é pelo menos esse valor (5, 8 e 12 vezes o custo).

| Entrada | ATR mínimo | Saída | Fusão: n | Fusão: líquido | Teste: n | Teste: velas | Teste: ganhou | Teste: bruto ± EP | Teste: líquido |
|---|---|---|---|---|---|---|---|---|---|
| ALTA ou mais | – | A | 24885 | +0.07 | 24935 | 3.2 | 32.4% | +0.19 ± 0.01 | -0.01 |
| ALTA ou mais | – | B | 21291 | +0.10 | 21216 | 5.3 | 34.9% | +0.24 ± 0.02 | +0.04 |
| ALTA ou mais | 1 | A | 7037 | +0.10 | 6179 | 2.6 | 39.8% | +0.23 ± 0.03 | +0.03 |
| ALTA ou mais | 1 | B | 6272 | +0.10 | 5502 | 5.0 | 40.4% | +0.29 ± 0.05 | +0.09 |
| ALTA ou mais | 2 | A | 2686 | +0.11 | 1772 | 2.6 | 40.6% | +0.22 ± 0.06 | +0.02 |
| ALTA ou mais | 2 | B | 2452 | +0.12 | 1620 | 5.6 | 41.0% | +0.30 ± 0.11 | +0.10 |
| ALTA ou mais | 2 | A | 865 | +0.02 | 344 | 2.5 | 38.4% | +0.10 ± 0.17 | -0.10 |
| ALTA ou mais | 2 | B | 810 | +0.06 | 326 | 6.4 | 40.2% | +0.34 ± 0.33 | +0.14 |
| MUITO ALTA | – | A | 8913 | +0.10 | 8390 | 4.1 | 31.3% | +0.21 ± 0.01 | +0.01 |
| MUITO ALTA | – | B | 7924 | +0.14 | 7485 | 6.3 | 34.4% | +0.25 ± 0.02 | +0.05 |
| MUITO ALTA | 1 | A | 753 | +0.16 | 609 | 3.0 | 39.9% | +0.30 ± 0.10 | +0.10 |
| MUITO ALTA | 1 | B | 720 | +0.19 | 589 | 5.0 | 38.5% | +0.31 ± 0.13 | +0.11 |
| MUITO ALTA | 2 | A | 175 | -0.11 | 120 | 2.9 | 35.0% | +0.00 ± 0.23 | -0.20 |
| MUITO ALTA | 2 | B | 173 | -0.09 | 118 | 5.5 | 36.4% | +0.16 ± 0.35 | -0.04 |
| MUITO ALTA | 2 | A | 48 | -0.54 | 14 | 2.6 | 35.7% | +0.52 ± 1.02 | +0.32 |
| MUITO ALTA | 2 | B | 48 | -0.17 | 14 | 4.7 | 35.7% | +1.87 ± 1.64 | +1.67 |
| 1% mais forte | – | A | 2077 | +0.16 | 1765 | 5.8 | 31.6% | +0.23 ± 0.02 | +0.03 |
| 1% mais forte | – | B | 1936 | +0.21 | 1655 | 8.4 | 36.1% | +0.27 ± 0.03 | +0.07 |
| 1% mais forte | 1 | A | 18 | +1.12 | 7 | 4.1 | 57.1% | +0.67 ± 0.64 | +0.47 |
| 1% mais forte | 1 | B | 18 | +1.60 | 7 | 4.9 | 57.1% | +0.11 ± 0.90 | -0.09 |
| 1% mais forte | 2 | A | 2 | +8.37 | 1 | 3.0 | 100.0% | +0.61 ± – | +0.41 |
| 1% mais forte | 2 | B | 2 | +10.25 | 1 | 3.0 | 100.0% | +0.61 ± – | +0.41 |
| 1% mais forte | 2 | A | 0 | – | 0 | 0.0 | 0.0% | – ± – | – |
| 1% mais forte | 2 | B | 0 | – | 0 | 0.0 | 0.0% | – ± – | – |

**Uma regra ficou acima do custo, com mais de 2 erros-padrão, na fusão e no teste.**

## 10. Operação com stop e alvo (rótulo de tripla barreira)

Método de rotulagem por tripla barreira com filtro de confiança (meta-labeling), reimplementado aqui: para cada vela, simula-se uma operação aberta na vela seguinte com alvo e stop a `b` × ATR e limite de `H` velas; um Gradient Boosting aprende, no período de treino, qual barreira é tocada primeiro. Na mesma vela, stop e alvo juntos contam como stop. A confiança mínima é escolhida no período de fusão; o teste julga. Uma operação por vez.

| b × ATR | H | Confiança mínima | Fusão: n | Fusão: líquido ± EP | Teste: n | Teste: ganhou | Teste: bruto ± EP | Teste: líquido | Selecionado | Confirmou |
|---|---|---|---|---|---|---|---|---|---|---|
| 1.5 | 15 | 55.2% (80º percentil) | 23941 | -0.13 ± 0.01 | 24704 | 37.9% | +0.04 ± 0.01 | -0.16 | não | – |
| 1.5 | 15 | 57.5% (90º percentil) | 12808 | -0.13 ± 0.01 | 13774 | 31.3% | +0.04 ± 0.01 | -0.16 | não | – |
| 1.5 | 15 | 60.1% (95º percentil) | 6934 | -0.13 ± 0.01 | 7441 | 22.9% | +0.04 ± 0.01 | -0.16 | não | – |
| 1.5 | 15 | 64.1% (98º percentil) | 3272 | -0.15 ± 0.01 | 3480 | 14.8% | +0.03 ± 0.01 | -0.17 | não | – |
| 2.5 | 30 | 55.3% (80º percentil) | 15413 | -0.08 ± 0.03 | 15003 | 43.1% | +0.07 ± 0.02 | -0.13 | não | – |
| 2.5 | 30 | 57.4% (90º percentil) | 9244 | -0.08 ± 0.03 | 9351 | 40.0% | +0.08 ± 0.02 | -0.12 | não | – |
| 2.5 | 30 | 59.7% (95º percentil) | 5495 | -0.11 ± 0.02 | 5712 | 33.8% | +0.06 ± 0.02 | -0.14 | não | – |
| 2.5 | 30 | 62.9% (98º percentil) | 2712 | -0.10 ± 0.01 | 2830 | 27.4% | +0.05 ± 0.01 | -0.15 | não | – |
| 4.0 | 60 | 55.8% (80º percentil) | 8817 | -0.18 ± 0.07 | 8450 | 46.9% | +0.08 ± 0.04 | -0.12 | não | – |
| 4.0 | 60 | 58.0% (90º percentil) | 5896 | -0.15 ± 0.06 | 5869 | 44.9% | +0.09 ± 0.04 | -0.11 | não | – |
| 4.0 | 60 | 60.2% (95º percentil) | 3803 | -0.02 ± 0.06 | 3910 | 41.8% | +0.05 ± 0.04 | -0.15 | não | – |
| 4.0 | 60 | 63.1% (98º percentil) | 2054 | -0.06 ± 0.04 | 2228 | 37.3% | +0.06 ± 0.03 | -0.14 | não | – |

**Nenhuma configuração ficou acima do custo na fusão e no teste ao mesmo tempo.**

## 11. Entrada com os dois modelos de acordo

Entra como na seção 9 (previsão da próxima vela ALTA ou mais), mas só quando o modelo de tripla barreira aponta o mesmo lado com confiança acima do percentil indicado do período de fusão. Sai quando a previsão da próxima vela vira (A) ou só quando os dois modelos viram (AB), no máximo em 30 velas (A) ou H velas (AB).

| Modelo longo (H) | Percentil | Saída | Fusão: n | Fusão: líquido ± EP | Teste: n | Teste: velas | Teste: ganhou | Teste: bruto ± EP | Teste: líquido | Confirmou |
|---|---|---|---|---|---|---|---|---|---|---|
| 30 | mesmo lado | A | 22480 | +0.07 ± 0.01 | 22811 | 3.3 | 32.7% | +0.20 ± 0.01 | -0.00 | não |
| 30 | mesmo lado | AB | 19162 | +0.12 ± 0.02 | 19681 | 5.2 | 36.9% | +0.23 ± 0.01 | +0.03 | sim |
| 30 | 50º | A | 18293 | +0.07 ± 0.01 | 18723 | 3.4 | 32.3% | +0.19 ± 0.01 | -0.01 | não |
| 30 | 50º | AB | 15210 | +0.12 ± 0.02 | 15814 | 5.7 | 37.3% | +0.23 ± 0.02 | +0.03 | sim |
| 30 | 80º | A | 12129 | +0.07 ± 0.02 | 12534 | 3.7 | 31.5% | +0.20 ± 0.01 | +0.00 | sim |
| 30 | 80º | AB | 9712 | +0.16 ± 0.03 | 10303 | 6.8 | 38.1% | +0.26 ± 0.02 | +0.06 | sim |
| 60 | mesmo lado | A | 20486 | +0.07 ± 0.01 | 21139 | 3.3 | 32.6% | +0.19 ± 0.01 | -0.01 | não |
| 60 | mesmo lado | AB | 15981 | +0.13 ± 0.02 | 16943 | 6.5 | 38.3% | +0.22 ± 0.02 | +0.02 | sim |
| 60 | 50º | A | 15266 | +0.07 ± 0.01 | 15754 | 3.5 | 32.1% | +0.20 ± 0.01 | -0.00 | não |
| 60 | 50º | AB | 11258 | +0.17 ± 0.03 | 12014 | 7.9 | 39.3% | +0.23 ± 0.02 | +0.03 | sim |
| 60 | 80º | A | 9498 | +0.07 ± 0.02 | 9642 | 4.0 | 30.8% | +0.20 ± 0.01 | +0.00 | sim |
| 60 | 80º | AB | 6604 | +0.19 ± 0.04 | 7015 | 10.0 | 40.7% | +0.27 ± 0.03 | +0.07 | sim |

**Uma combinação ficou acima do custo na fusão (mais de 2 erros-padrão) e no teste.**

Leitura: as seções 8 a 11 testaram 72 configurações no mesmo período de teste. Uma configuração positiva entre tantas pode ser acaso: vale o conjunto (o resultado melhora de forma ordenada quando a exigência aumenta), não uma linha isolada.


## 7. O que não foi medido

- Latência do aparelho e da rede entre a previsão final e a abertura da vela. - Custo variável (spread e escorregamento reais). - Qualquer ativo além de XAUUSD: cada ativo tem o seu pacote. - Nada foi validado em aparelho físico.
