# NEXT CANDLE PREDICTION — laboratório (BTCUSDT)

Escrito inteiro por `Backtest nextcandle`. Candles M1 reais de 2024-12-31 a 2026-12-02 (1010880 velas). Alvo: a vela seguinte fecha acima da abertura (COMPRA), abaixo (VENDA) ou com corpo menor que 10% do ATR (NEUTRA). As variáveis usam só as 64 velas até a vela atual; 60 velas são descartadas entre os períodos. Nenhum dado futuro entra em treino, fusão ou previsão.

## 1. Validação walk-forward

| Dobra | Treino | Fusão | Teste | Previsões com lado | Acerto da direção (± EP) | Log loss | Log loss da frequência | Pesos |
|---|---|---|---|---|---|---|---|---|
| 1 | 2025-01-01 a 2025-06-30 | 2025-07-01 a 2025-09-30 | 2025-10-01 a 2025-12-31 | 113438 | 51.7% ± 0.1% | 0.9990 | 1.0051 | dinâmicos |
| 2 | 2025-01-01 a 2025-12-31 | 2026-01-01 a 2026-03-31 | 2026-04-01 a 2026-06-30 | 112267 | 52.3% ± 0.1% | 0.9983 | 1.0009 | dinâmicos |
| 3 | 2025-01-01 a 2025-12-31 | 2026-01-01 a 2026-06-30 | 2026-07-01 a 2026-12-02 | 184616 | 53.7% ± 0.1% | 1.0182 | 1.0292 | dinâmicos |

A última dobra é a que vai para o aplicativo. Tudo abaixo é o período de teste dela (2026-07-01 a 2026-12-02), que nenhum modelo nem a fusão viram.

## 2. Resultado no teste

| Medida | Motor | Referência simples |
|---|---|---|
| Acerto das 3 classes (accuracy) | 44.8% | classe majoritária 41.7% · sorteio pela frequência 37.4% · repetir a vela anterior 41.8% |
| Balanced accuracy | 36.3% | 33,3% (sempre a mesma classe) |
| Acerto da direção (previsões com lado, vela não neutra) | 53.7% ± 0.1% em 184616 | moeda 50% · repetir a vela anterior 51.9% · inverter a vela anterior 48.1% |
| Brier (3 classes) | 0.6195 | frequência histórica 0.6256 |
| Log loss (3 classes) | 1.0182 | frequência histórica 1.0292 |

Frequência real das classes no teste: VENDA 41.7%, NEUTRA 16.8%, COMPRA 41.5%.

| Classe | Precision | Recall | F1 |
|---|---|---|---|
| COMPRA | 44.5% | 56.7% | 0.499 |
| VENDA | 45.1% | 50.0% | 0.474 |
| NEUTRA | 41.4% | 2.1% | 0.040 |

Matriz de confusão (linhas = o que a vela fez, colunas = o que foi previsto):

| Real \ Previsto | VENDA | NEUTRA | COMPRA |
|---|---|---|---|
| VENDA | 46577 | 568 | 45980 |
| NEUTRA | 17161 | 795 | 19503 |
| COMPRA | 39543 | 556 | 52516 |

**Veredito:** a direção prevista acertou +1.8 pontos percentuais acima da melhor referência simples, mais de 2 erros-padrão, e o log loss ficou abaixo do da frequência histórica: há vantagem estatística fora da amostra. Seguir cada previsão com lado rendeu em média +1.51 por vela antes do custo (221280 previsões); o custo de uma operação é 6.40. **A vantagem, quando existe, é menor que o custo: a previsão não é um sinal de entrada.**

## 3. Calibração da chance de COMPRA (entre velas não neutras)

| Chance prevista | Previsões | Chance média prevista | COMPRA realizada |
|---|---|---|---|
| 42% a 45% | 7 | 44.7% | 28.6% |
| 45% a 47% | 230 | 46.5% | 26.1% |
| 47% a 49% | 16132 | 48.6% | 41.5% |
| 49% a 51% | 140690 | 50.0% | 49.3% |
| 51% a 53% | 28339 | 51.5% | 57.4% |
| 53% a 55% | 342 | 53.4% | 69.9% |

Erro médio de calibração: 2.12 pp.

## 4. Por confiança, regime, horário e modelo

### Confiança (faixas definidas no período de fusão: mediana, 85º e 95º percentil da distância de 50%)

| Recorte | Previsões com lado | Acerto da direção (± EP) |
|---|---|---|
| BAIXA | 83587 | 51.2% ± 0.2% |
| MODERADA | 66305 | 54.1% ± 0.2% |
| ALTA | 21204 | 56.8% ± 0.3% |
| MUITO ALTA | 13520 | 61.6% ± 0.4% |

### Divergência entre modelos

| Recorte | Previsões com lado | Acerto da direção (± EP) |
|---|---|---|
| modelos próximos | 140653 | 52.4% ± 0.1% |
| modelos divergem (acima do 80º percentil) | 43963 | 57.9% ± 0.2% |

Medido: quando os modelos divergem o acerto NÃO cai (os modelos de árvore se afastam das tabelas justamente quando têm mais informação). Por isso a divergência é mostrada como indicador à parte e não rebaixa a confiança.

### Regime de volatilidade

| Recorte | Previsões com lado | Acerto da direção (± EP) |
|---|---|---|
| baixa | 31682 | 55.3% ± 0.3% |
| normal-baixa | 72420 | 53.2% ± 0.2% |
| normal-alta | 56983 | 53.3% ± 0.2% |
| elevada | 23531 | 53.8% ± 0.3% |

### Horário (UTC)

| Recorte | Previsões com lado | Acerto da direção (± EP) |
|---|---|---|
| 00–04h | 31027 | 53.8% ± 0.3% |
| 04–08h | 30116 | 54.1% ± 0.3% |
| 08–12h | 30196 | 54.1% ± 0.3% |
| 12–16h | 31488 | 52.5% ± 0.3% |
| 16–20h | 31495 | 53.2% ± 0.3% |
| 20–24h | 30294 | 54.4% ± 0.3% |

### Cada modelo sozinho

| Modelo | Tipo | Acerto da direção | Log loss (moeda = 0,6931) | Peso na fusão |
|---|---|---|---|---|
| Regressão logística | Linear | 53.1% | 0.6908 | +0.13 |
| Gradient Boosting | Árvores em sequência | 53.6% | 0.6888 | +0.43 |
| Random Forest | Floresta de árvores | 53.6% | 0.6904 | +0.15 |
| Markov | Transições das 3 últimas velas | 51.5% | 0.6925 | +0.00 |
| Momentum | Continuação do movimento | 51.1% | 0.6928 | -0.03 |
| Reversão à média | Distância da média e RSI | 50.6% | 0.6932 | +0.01 |
| Regime de volatilidade | Volatilidade × última vela | 51.6% | 0.6923 | -0.01 |
| Sequência de velas | Padrões de candle | 50.7% | 0.6928 | -0.01 |
| Bayes | Bayes | 52.1% | 0.6922 | -0.05 |

XGBoost não foi usado: o Gradient Boosting acima é a implementação própria, do mesmo tipo (árvores em sequência sobre o gradiente), que roda no celular sem biblioteca nativa. Pesos da fusão: regressão logística sobre os log-odds dos modelos, ajustada no período de fusão; o fator dinâmico (log loss das últimas 300 velas de cada modelo) reduziu o log loss no período de fusão e está ligado. INCERTEZA ELEVADA = desvio entre os modelos acima de 0.017 (80º percentil do período de fusão).

## 5. Amplitude

Faixa de 20% a 80% do corpo e da amplitude da vela seguinte, por regime de volatilidade × amplitude da vela atual (tabela do treino). No teste, o corpo caiu dentro da faixa em 58.5% das velas e a amplitude em 57.3% (o esperado para uma faixa de 20% a 80% é 60%).

## 6. Momento da previsão (dados de 1 segundo)

| Momento | Segundo da vela atual | Previsões com lado | Acerto da direção (± EP) |
|---|---|---|---|
| ANTECIPADA | 15 | 53316 | 50.8% ± 0.2% |
| AO VIVO | 40 | 53316 | 51.4% ± 0.2% |
| FINAL | 57 | 53316 | 52.5% ± 0.2% |
| vela fechada (referência) | 60 | 53316 | 53.0% ± 0.2% |

A vela em formação entra nos modelos como se fechasse naquele segundo, com volume e negócios escalados para o minuto inteiro. Fusão com pesos fixos nesta medida.

## 8. Onde seguir a previsão pagaria o custo

Entrada na abertura da vela prevista, saída no fechamento dela (1 vela) ou das seguintes (2, 3 velas). Recortes por confiança e volatilidade. Um recorte só é **selecionado** pelo período de fusão (bruto médio acima do custo de 6.40 com mais de 2 erros-padrão); o teste diz se a seleção se sustenta. Com 2 e 3 velas as operações se sobrepõem, então o erro-padrão é otimista.

| Confiança | Volatilidade | Velas | Fusão: n | Fusão: bruto | Teste: n | Teste: acerto | Teste: bruto ± EP | Líquido no teste | Selecionado | Confirmou |
|---|---|---|---|---|---|---|---|---|---|---|
| MODERADA ou mais | todas | 1 | 131329 | +1.88 | 124386 | 52.0% | +2.21 ± 0.10 | -4.19 | não | – |
| MODERADA ou mais | todas | 2 | 131329 | +1.92 | 124386 | 52.2% | +2.13 ± 0.14 | -4.27 | não | – |
| MODERADA ou mais | todas | 3 | 131329 | +1.87 | 124385 | 52.2% | +2.15 ± 0.18 | -4.25 | não | – |
| MODERADA ou mais | elevada | 1 | 14487 | +2.11 | 16835 | 52.0% | +2.04 ± 0.38 | -4.36 | não | – |
| MODERADA ou mais | elevada | 2 | 14487 | +2.69 | 16835 | 52.8% | +2.11 ± 0.52 | -4.29 | não | – |
| MODERADA ou mais | elevada | 3 | 14487 | +2.92 | 16835 | 52.2% | +1.88 ± 0.64 | -4.52 | não | – |
| ALTA ou mais | todas | 1 | 40677 | +2.36 | 45327 | 52.7% | +2.47 ± 0.16 | -3.93 | não | – |
| ALTA ou mais | todas | 2 | 40677 | +2.46 | 45327 | 53.1% | +2.56 ± 0.22 | -3.84 | não | – |
| ALTA ou mais | todas | 3 | 40677 | +2.64 | 45327 | 53.1% | +2.68 ± 0.27 | -3.72 | não | – |
| ALTA ou mais | elevada | 1 | 4746 | +2.91 | 6269 | 53.4% | +3.35 ± 0.65 | -3.05 | não | – |
| ALTA ou mais | elevada | 2 | 4746 | +3.66 | 6269 | 54.4% | +3.95 ± 0.85 | -2.45 | não | – |
| ALTA ou mais | elevada | 3 | 4746 | +3.75 | 6269 | 53.5% | +3.85 ± 1.06 | -2.55 | não | – |
| MUITO ALTA | todas | 1 | 14024 | +2.94 | 18922 | 53.0% | +2.42 ± 0.24 | -3.98 | não | – |
| MUITO ALTA | todas | 2 | 14024 | +3.11 | 18922 | 54.3% | +2.63 ± 0.33 | -3.77 | não | – |
| MUITO ALTA | todas | 3 | 14024 | +3.31 | 18922 | 54.0% | +2.68 ± 0.40 | -3.72 | não | – |
| MUITO ALTA | elevada | 1 | 1729 | +5.64 | 2536 | 53.9% | +3.07 ± 1.16 | -3.33 | não | – |
| MUITO ALTA | elevada | 2 | 1729 | +6.01 | 2536 | 55.7% | +2.32 ± 1.47 | -4.08 | não | – |
| MUITO ALTA | elevada | 3 | 1729 | +6.25 | 2536 | 54.3% | +1.74 ± 1.89 | -4.66 | não | – |
| 1% mais forte | todas | 1 | 2972 | +3.55 | 5578 | 53.7% | +2.68 ± 0.44 | -3.72 | não | – |
| 1% mais forte | todas | 2 | 2972 | +4.17 | 5578 | 56.1% | +2.56 ± 0.56 | -3.84 | não | – |
| 1% mais forte | todas | 3 | 2972 | +3.90 | 5578 | 56.2% | +3.32 ± 0.61 | -3.08 | não | – |
| 1% mais forte | elevada | 1 | 338 | +3.30 | 632 | 54.6% | +2.25 ± 3.27 | -4.15 | não | – |
| 1% mais forte | elevada | 2 | 338 | +7.98 | 632 | 57.1% | -0.53 ± 3.50 | -6.93 | não | – |
| 1% mais forte | elevada | 3 | 338 | +2.24 | 632 | 56.3% | -0.02 ± 3.77 | -6.42 | não | – |

**Nenhum recorte selecionado na fusão pagou o custo no teste.** A previsão informa o lado mais provável, mas não paga uma operação por si só.

## 9. Operação guiada pela previsão

Entra na abertura da vela seguinte a uma previsão forte; a cada vela fechada, continua enquanto a nova previsão mantém o lado (regra A) ou enquanto não aparece previsão contrária de confiança MODERADA ou mais (regra B); sai no fechamento, no máximo em 30 velas. Uma operação por vez, um custo de 6.40 por operação. "ATR mínimo" = só entra quando a amplitude média das últimas 14 velas é pelo menos esse valor (5, 8 e 12 vezes o custo).

| Entrada | ATR mínimo | Saída | Fusão: n | Fusão: líquido | Teste: n | Teste: velas | Teste: ganhou | Teste: bruto ± EP | Teste: líquido |
|---|---|---|---|---|---|---|---|---|---|
| ALTA ou mais | – | A | 28606 | -2.68 | 29758 | 2.5 | 38.2% | +4.59 ± 0.32 | -1.81 |
| ALTA ou mais | – | B | 24735 | -2.79 | 26028 | 4.2 | 38.4% | +4.81 ± 0.49 | -1.59 |
| ALTA ou mais | 32 | A | 9736 | -2.23 | 6494 | 3.0 | 49.6% | +6.55 ± 1.27 | +0.15 |
| ALTA ou mais | 32 | B | 8018 | -3.09 | 5445 | 7.3 | 49.3% | +6.02 ± 2.06 | -0.38 |
| ALTA ou mais | 51 | A | 3995 | -1.62 | 2272 | 3.6 | 54.1% | +8.16 ± 3.11 | +1.76 |
| ALTA ou mais | 51 | B | 3283 | -3.27 | 1914 | 9.9 | 52.3% | +3.76 ± 5.16 | -2.64 |
| ALTA ou mais | 77 | A | 1557 | +0.63 | 741 | 4.2 | 57.8% | +8.87 ± 7.59 | +2.47 |
| ALTA ou mais | 77 | B | 1281 | -1.32 | 617 | 12.6 | 55.6% | -0.38 ± 13.38 | -6.78 |
| MUITO ALTA | – | A | 10852 | -2.37 | 13238 | 2.7 | 36.8% | +4.64 ± 0.50 | -1.76 |
| MUITO ALTA | – | B | 10085 | -3.35 | 12261 | 4.2 | 37.5% | +4.57 ± 0.73 | -1.83 |
| MUITO ALTA | 32 | A | 2659 | -1.91 | 1659 | 3.8 | 53.8% | +4.92 ± 3.46 | -1.48 |
| MUITO ALTA | 32 | B | 2447 | -5.77 | 1539 | 9.1 | 52.2% | +1.09 ± 5.18 | -5.31 |
| MUITO ALTA | 51 | A | 1143 | -0.76 | 605 | 4.6 | 60.2% | +4.99 ± 8.57 | -1.41 |
| MUITO ALTA | 51 | B | 1045 | -6.78 | 559 | 12.7 | 58.0% | -9.84 ± 13.11 | -16.24 |
| MUITO ALTA | 77 | A | 488 | -3.56 | 240 | 5.3 | 56.3% | -14.13 ± 17.65 | -20.53 |
| MUITO ALTA | 77 | B | 449 | -11.80 | 226 | 15.4 | 52.7% | -42.06 ± 27.64 | -48.46 |
| 1% mais forte | – | A | 2425 | -2.01 | 3979 | 2.8 | 35.1% | +4.97 ± 0.84 | -1.43 |
| 1% mais forte | – | B | 2349 | -3.16 | 3773 | 4.1 | 36.2% | +4.56 ± 1.14 | -1.84 |
| 1% mais forte | 32 | A | 367 | -2.68 | 210 | 5.0 | 58.1% | +1.60 ± 13.68 | -4.80 |
| 1% mais forte | 32 | B | 361 | -13.81 | 208 | 12.3 | 53.8% | -12.75 ± 18.42 | -19.15 |
| 1% mais forte | 51 | A | 185 | -12.46 | 97 | 5.4 | 67.0% | +10.44 ± 25.91 | +4.04 |
| 1% mais forte | 51 | B | 182 | -33.61 | 96 | 16.9 | 57.3% | -21.55 ± 36.34 | -27.95 |
| 1% mais forte | 77 | A | 101 | -3.63 | 45 | 5.8 | 60.0% | +8.54 ± 36.85 | +2.14 |
| 1% mais forte | 77 | B | 99 | -23.20 | 44 | 19.1 | 45.5% | -41.57 ± 53.36 | -47.97 |

**Nenhuma regra ficou acima do custo na fusão e no teste ao mesmo tempo.**

## 10. Operação com stop e alvo (rótulo de tripla barreira)

Método de rotulagem por tripla barreira com filtro de confiança (meta-labeling), reimplementado aqui: para cada vela, simula-se uma operação aberta na vela seguinte com alvo e stop a `b` × ATR e limite de `H` velas; um Gradient Boosting aprende, no período de treino, qual barreira é tocada primeiro. Na mesma vela, stop e alvo juntos contam como stop. A confiança mínima é escolhida no período de fusão; o teste julga. Uma operação por vez.

| b × ATR | H | Confiança mínima | Fusão: n | Fusão: líquido ± EP | Teste: n | Teste: ganhou | Teste: bruto ± EP | Teste: líquido | Selecionado | Confirmou |
|---|---|---|---|---|---|---|---|---|---|---|
| 1.5 | 15 | 53.6% (80º percentil) | 27498 | -3.28 ± 0.45 | 27384 | 49.7% | +2.51 ± 0.35 | -3.89 | não | – |
| 1.5 | 15 | 54.7% (90º percentil) | 16081 | -3.23 ± 0.56 | 16952 | 48.5% | +2.04 ± 0.42 | -4.36 | não | – |
| 1.5 | 15 | 55.8% (95º percentil) | 8838 | -2.81 ± 0.72 | 10074 | 47.3% | +1.87 ± 0.50 | -4.53 | não | – |
| 1.5 | 15 | 57.2% (98º percentil) | 3872 | -1.51 ± 1.04 | 4916 | 43.8% | +1.98 ± 0.62 | -4.42 | não | – |
| 2.5 | 30 | 53.6% (80º percentil) | 14999 | -1.85 ± 1.04 | 14864 | 50.4% | +1.48 ± 0.80 | -4.92 | não | – |
| 2.5 | 30 | 54.8% (90º percentil) | 9384 | -0.35 ± 1.28 | 9843 | 50.7% | +2.62 ± 0.93 | -3.78 | não | – |
| 2.5 | 30 | 55.9% (95º percentil) | 5421 | +1.15 ± 1.65 | 6031 | 49.9% | +3.73 ± 1.08 | -2.67 | não | – |
| 2.5 | 30 | 57.3% (98º percentil) | 2563 | -2.37 ± 2.28 | 3006 | 49.0% | +3.46 ± 1.37 | -2.94 | não | – |
| 4.0 | 60 | 53.9% (80º percentil) | 7888 | -1.54 ± 2.30 | 7855 | 50.3% | +1.98 ± 1.71 | -4.42 | não | – |
| 4.0 | 60 | 55.1% (90º percentil) | 5564 | +1.63 ± 2.64 | 5656 | 50.8% | +4.48 ± 1.91 | -1.92 | não | – |
| 4.0 | 60 | 56.3% (95º percentil) | 3590 | +0.42 ± 3.23 | 3804 | 51.0% | +4.28 ± 2.23 | -2.12 | não | – |
| 4.0 | 60 | 57.6% (98º percentil) | 1896 | -1.07 ± 4.03 | 2126 | 51.1% | +4.72 ± 2.72 | -1.68 | não | – |

**Nenhuma configuração ficou acima do custo na fusão e no teste ao mesmo tempo.**

## 11. Entrada com os dois modelos de acordo

Entra como na seção 9 (previsão da próxima vela ALTA ou mais), mas só quando o modelo de tripla barreira aponta o mesmo lado com confiança acima do percentil indicado do período de fusão. Sai quando a previsão da próxima vela vira (A) ou só quando os dois modelos viram (AB), no máximo em 30 velas (A) ou H velas (AB).

| Modelo longo (H) | Percentil | Saída | Fusão: n | Fusão: líquido ± EP | Teste: n | Teste: velas | Teste: ganhou | Teste: bruto ± EP | Teste: líquido | Confirmou |
|---|---|---|---|---|---|---|---|---|---|---|
| 30 | mesmo lado | A | 23190 | -2.25 ± 0.48 | 24161 | 2.5 | 38.8% | +4.93 ± 0.37 | -1.47 | não |
| 30 | mesmo lado | AB | 19002 | -1.64 ± 0.74 | 19488 | 5.0 | 41.8% | +5.43 ± 0.56 | -0.97 | não |
| 30 | 50º | A | 16574 | -1.27 ± 0.57 | 17781 | 2.6 | 38.6% | +4.73 ± 0.44 | -1.67 | não |
| 30 | 50º | AB | 13073 | -0.43 ± 0.97 | 13789 | 5.8 | 42.5% | +5.34 ± 0.72 | -1.06 | não |
| 30 | 80º | A | 9530 | -0.56 ± 0.80 | 10848 | 2.6 | 38.5% | +4.88 ± 0.59 | -1.52 | não |
| 30 | 80º | AB | 7309 | +1.81 ± 1.45 | 8095 | 7.0 | 43.9% | +5.59 ± 1.05 | -0.81 | não |
| 60 | mesmo lado | A | 20552 | -1.89 ± 0.50 | 21394 | 2.5 | 38.2% | +4.77 ± 0.39 | -1.63 | não |
| 60 | mesmo lado | AB | 15068 | +0.55 ± 0.94 | 15428 | 7.0 | 42.2% | +5.30 ± 0.77 | -1.10 | não |
| 60 | 50º | A | 13631 | -0.90 ± 0.62 | 14593 | 2.6 | 37.8% | +4.92 ± 0.49 | -1.48 | não |
| 60 | 50º | AB | 9340 | +3.37 ± 1.35 | 9809 | 8.7 | 44.1% | +6.04 ± 1.08 | -0.36 | não |
| 60 | 80º | A | 7388 | -1.15 ± 0.86 | 8194 | 2.6 | 36.9% | +5.09 ± 0.66 | -1.31 | não |
| 60 | 80º | AB | 4933 | +5.05 ± 2.12 | 5341 | 11.0 | 45.5% | +6.71 ± 1.67 | +0.31 | sim |

**Uma combinação ficou acima do custo na fusão (mais de 2 erros-padrão) e no teste.**

Leitura: as seções 8 a 11 testaram 72 configurações no mesmo período de teste. Uma configuração positiva entre tantas pode ser acaso: vale o conjunto (o resultado melhora de forma ordenada quando a exigência aumenta), não uma linha isolada.

Regra que o aplicativo usa mesmo assim (a de melhor líquido no período de fusão, sem filtro de ATR): líquido -1.76 por operação no teste, 13238 operações, 2.7 velas em média. Ela não paga o custo de 6.40; pagaria com custo abaixo de 4.64.

## 7. O que não foi medido

- Latência do aparelho e da rede entre a previsão final e a abertura da vela. - Custo variável (spread e escorregamento reais). - Qualquer ativo além de BTCUSDT: cada ativo tem o seu pacote. - Nada foi validado em aparelho físico.
