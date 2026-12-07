# NEXT CANDLE PREDICTION — laboratório (XAUUSD)

Escrito inteiro por `Backtest nextcandle`. Candles M1 reais de 2025-01-01 a 2026-12-06 (1015200 velas). Alvo: a vela seguinte fecha acima da abertura (COMPRA), abaixo (VENDA) ou com corpo menor que 10% do ATR (NEUTRA). As variáveis usam só as 64 velas até a vela atual; 60 velas são descartadas entre os períodos. Nenhum dado futuro entra em treino, fusão ou previsão.

## 1. Validação walk-forward

| Dobra | Treino | Fusão | Teste | Previsões com lado | Acerto da direção (± EP) | Log loss | Log loss da frequência | Pesos |
|---|---|---|---|---|---|---|---|---|
| 1 | 2025-01-01 a 2025-06-30 | 2025-07-01 a 2025-09-30 | 2025-10-01 a 2025-12-31 | 7001 | 57.2% ± 0.6% | 1.1223 | 1.0962 | dinâmicos |
| 2 | 2025-01-01 a 2025-12-31 | 2026-01-01 a 2026-03-31 | 2026-04-01 a 2026-06-30 | 31373 | 54.2% ± 0.3% | 1.0896 | 1.0982 | dinâmicos |
| 3 | 2025-01-01 a 2025-12-31 | 2026-01-01 a 2026-06-30 | 2026-07-01 a 2026-12-06 | 50813 | 53.1% ± 0.2% | 1.0647 | 1.0920 | dinâmicos |

A última dobra é a que vai para o aplicativo. Tudo abaixo é o período de teste dela (2026-07-01 a 2026-12-06), que nenhum modelo nem a fusão viram.

## 2. Resultado no teste

| Medida | Motor | Referência simples |
|---|---|---|
| Acerto das 3 classes (accuracy) | 41.6% | classe majoritária 38.8% · sorteio pela frequência 33.8% · repetir a vela anterior 45.0% |
| Balanced accuracy | 38.4% | 33,3% (sempre a mesma classe) |
| Acerto da direção (previsões com lado, vela não neutra) | 53.1% ± 0.2% em 50813 | moeda 50% · repetir a vela anterior 52.4% · inverter a vela anterior 47.6% |
| Brier (3 classes) | 0.6429 | frequência histórica 0.6622 |
| Log loss (3 classes) | 1.0647 | frequência histórica 1.0920 |

Frequência real das classes no teste: VENDA 30.9%, NEUTRA 38.8%, COMPRA 30.3%.

| Classe | Precision | Recall | F1 |
|---|---|---|---|
| COMPRA | 37.7% | 18.9% | 0.252 |
| VENDA | 37.9% | 19.6% | 0.258 |
| NEUTRA | 43.3% | 76.8% | 0.554 |

Matriz de confusão (linhas = o que a vela fez, colunas = o que foi previsto):

| Real \ Previsto | VENDA | NEUTRA | COMPRA |
|---|---|---|---|
| VENDA | 13859 | 45179 | 11723 |
| NEUTRA | 10635 | 68215 | 9972 |
| COMPRA | 12092 | 44112 | 13139 |

**Veredito:** a direção prevista acertou +0.7 pontos percentuais acima da melhor referência simples, mais de 2 erros-padrão, e o log loss ficou abaixo do da frequência histórica: há vantagem estatística fora da amostra. Seguir cada previsão com lado rendeu em média +0.06 por vela antes do custo (71420 previsões); o custo de uma operação é 0.20. **A vantagem, quando existe, é menor que o custo: a previsão não é um sinal de entrada.**

## 3. Calibração da chance de COMPRA (entre velas não neutras)

| Chance prevista | Previsões | Chance média prevista | COMPRA realizada |
|---|---|---|---|
| 0% a 42% | 9866 | 39.2% | 40.8% |
| 42% a 45% | 12762 | 43.7% | 45.0% |
| 45% a 47% | 14911 | 46.0% | 46.1% |
| 47% a 49% | 18920 | 48.1% | 48.4% |
| 49% a 51% | 25233 | 50.0% | 49.6% |
| 51% a 53% | 19449 | 52.0% | 50.5% |
| 53% a 55% | 14891 | 53.9% | 52.6% |
| 55% a 58% | 14212 | 56.4% | 54.2% |
| 58% a 100% | 9860 | 60.8% | 57.5% |

Erro médio de calibração: 1.15 pp.

## 4. Por confiança, regime, horário e modelo

### Confiança (faixas definidas no período de fusão: mediana e 85º percentil da distância de 50%)

| Recorte | Previsões com lado | Acerto da direção (± EP) |
|---|---|---|
| BAIXA | 19403 | 50.9% ± 0.4% |
| MODERADA | 17938 | 52.6% ± 0.4% |
| ALTA | 13472 | 57.1% ± 0.4% |

### Divergência entre modelos

| Recorte | Previsões com lado | Acerto da direção (± EP) |
|---|---|---|
| modelos próximos | 35379 | 51.8% ± 0.3% |
| modelos divergem (acima do 80º percentil) | 15434 | 56.1% ± 0.4% |

Medido: quando os modelos divergem o acerto NÃO cai (os modelos de árvore se afastam das tabelas justamente quando têm mais informação). Por isso a divergência é mostrada como indicador à parte e não rebaixa a confiança.

### Regime de volatilidade

| Recorte | Previsões com lado | Acerto da direção (± EP) |
|---|---|---|
| baixa | 6651 | 54.5% ± 0.6% |
| normal-baixa | 17084 | 52.3% ± 0.4% |
| normal-alta | 17335 | 52.8% ± 0.4% |
| elevada | 9743 | 54.3% ± 0.5% |

### Horário (UTC)

| Recorte | Previsões com lado | Acerto da direção (± EP) |
|---|---|---|
| 00–04h | 2186 | 53.6% ± 1.1% |
| 04–08h | 6528 | 54.3% ± 0.6% |
| 08–12h | 12631 | 53.2% ± 0.4% |
| 12–16h | 16911 | 51.6% ± 0.4% |
| 16–20h | 9303 | 53.8% ± 0.5% |
| 20–24h | 3254 | 56.4% ± 0.9% |

### Cada modelo sozinho

| Modelo | Tipo | Acerto da direção | Log loss (moeda = 0,6931) | Peso na fusão |
|---|---|---|---|---|
| Regressão logística | Linear | 52.9% | 0.6914 | +0.12 |
| Gradient Boosting | Árvores em sequência | 53.1% | 0.6909 | +0.54 |
| Random Forest | Floresta de árvores | 53.0% | 0.6903 | +0.34 |
| Markov | Transições das 3 últimas velas | 52.2% | 0.6922 | +0.04 |
| Momentum | Continuação do movimento | 51.8% | 0.6928 | -0.03 |
| Reversão à média | Distância da média e RSI | 50.9% | 0.6931 | -0.03 |
| Regime de volatilidade | Volatilidade × última vela | 51.6% | 0.6928 | -0.02 |
| Sequência de velas | Padrões de candle | 50.5% | 0.6930 | +0.00 |
| Bayes | Bayes | 52.8% | 0.6917 | -0.04 |

XGBoost não foi usado: o Gradient Boosting acima é a implementação própria, do mesmo tipo (árvores em sequência sobre o gradiente), que roda no celular sem biblioteca nativa. Pesos da fusão: regressão logística sobre os log-odds dos modelos, ajustada no período de fusão; o fator dinâmico (log loss das últimas 300 velas de cada modelo) reduziu o log loss no período de fusão e está ligado. INCERTEZA ELEVADA = desvio entre os modelos acima de 0.031 (80º percentil do período de fusão).

## 5. Amplitude

Faixa de 20% a 80% do corpo e da amplitude da vela seguinte, por regime de volatilidade × amplitude da vela atual (tabela do treino). No teste, o corpo caiu dentro da faixa em 81.4% das velas e a amplitude em 75.0% (o esperado para uma faixa de 20% a 80% é 60%).

## 7. O que não foi medido

- Latência do aparelho e da rede entre a previsão final e a abertura da vela. - Custo variável (spread e escorregamento reais). - Qualquer ativo além de XAUUSD: cada ativo tem o seu pacote. - Nada foi validado em aparelho físico.
