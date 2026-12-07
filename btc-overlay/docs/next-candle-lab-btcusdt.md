# NEXT CANDLE PREDICTION — laboratório (BTCUSDT)

Escrito inteiro por `Backtest nextcandle`. Candles M1 reais de 2024-12-31 a 2026-12-02 (1010880 velas). Alvo: a vela seguinte fecha acima da abertura (COMPRA), abaixo (VENDA) ou com corpo menor que 10% do ATR (NEUTRA). As variáveis usam só as 64 velas até a vela atual; 60 velas são descartadas entre os períodos. Nenhum dado futuro entra em treino, fusão ou previsão.

## 1. Validação walk-forward

| Dobra | Treino | Fusão | Teste | Previsões com lado | Acerto da direção (± EP) | Log loss | Log loss da frequência | Pesos |
|---|---|---|---|---|---|---|---|---|
| 1 | 2025-01-01 a 2025-06-30 | 2025-07-01 a 2025-09-30 | 2025-10-01 a 2025-12-31 | 113439 | 51.3% ± 0.1% | 0.9992 | 1.0051 | dinâmicos |
| 2 | 2025-01-01 a 2025-12-31 | 2026-01-01 a 2026-03-31 | 2026-04-01 a 2026-06-30 | 112233 | 51.9% ± 0.1% | 0.9987 | 1.0009 | dinâmicos |
| 3 | 2025-01-01 a 2025-12-31 | 2026-01-01 a 2026-06-30 | 2026-07-01 a 2026-12-02 | 184559 | 53.5% ± 0.1% | 1.0187 | 1.0292 | dinâmicos |

A última dobra é a que vai para o aplicativo. Tudo abaixo é o período de teste dela (2026-07-01 a 2026-12-02), que nenhum modelo nem a fusão viram.

## 2. Resultado no teste

| Medida | Motor | Referência simples |
|---|---|---|
| Acerto das 3 classes (accuracy) | 44.7% | classe majoritária 41.7% · sorteio pela frequência 37.4% · repetir a vela anterior 41.8% |
| Balanced accuracy | 36.2% | 33,3% (sempre a mesma classe) |
| Acerto da direção (previsões com lado, vela não neutra) | 53.5% ± 0.1% em 184559 | moeda 50% · repetir a vela anterior 51.9% · inverter a vela anterior 48.1% |
| Brier (3 classes) | 0.6200 | frequência histórica 0.6256 |
| Log loss (3 classes) | 1.0187 | frequência histórica 1.0292 |

Frequência real das classes no teste: VENDA 41.7%, NEUTRA 16.8%, COMPRA 41.5%.

| Classe | Precision | Recall | F1 |
|---|---|---|---|
| COMPRA | 44.4% | 59.5% | 0.509 |
| VENDA | 45.0% | 46.9% | 0.460 |
| NEUTRA | 42.1% | 2.3% | 0.044 |

Matriz de confusão (linhas = o que a vela fez, colunas = o que foi previsto):

| Real \ Previsto | VENDA | NEUTRA | COMPRA |
|---|---|---|---|
| VENDA | 43698 | 601 | 48826 |
| NEUTRA | 16458 | 860 | 20141 |
| COMPRA | 36910 | 580 | 55125 |

**Veredito:** a direção prevista acertou +1.7 pontos percentuais acima da melhor referência simples, mais de 2 erros-padrão, e o log loss ficou abaixo do da frequência histórica: há vantagem estatística fora da amostra. Seguir cada previsão com lado rendeu em média +1.52 por vela antes do custo (221158 previsões); o custo de uma operação é 6.40. **A vantagem, quando existe, é menor que o custo: a previsão não é um sinal de entrada.**

## 3. Calibração da chance de COMPRA (entre velas não neutras)

| Chance prevista | Previsões | Chance média prevista | COMPRA realizada |
|---|---|---|---|
| 47% a 49% | 2205 | 48.8% | 35.4% |
| 49% a 51% | 176318 | 50.1% | 49.6% |
| 51% a 53% | 7217 | 51.2% | 61.1% |

Erro médio de calibração: 1.01 pp.

## 4. Por confiança, regime, horário e modelo

### Confiança (faixas definidas no período de fusão: mediana e 85º percentil da distância de 50%)

| Recorte | Previsões com lado | Acerto da direção (± EP) |
|---|---|---|
| BAIXA | 82350 | 51.1% ± 0.2% |
| MODERADA | 67054 | 54.3% ± 0.2% |
| ALTA | 35155 | 57.9% ± 0.3% |

### Divergência entre modelos

| Recorte | Previsões com lado | Acerto da direção (± EP) |
|---|---|---|
| modelos próximos | 139579 | 52.3% ± 0.1% |
| modelos divergem (acima do 80º percentil) | 44980 | 57.3% ± 0.2% |

Medido: quando os modelos divergem o acerto NÃO cai (os modelos de árvore se afastam das tabelas justamente quando têm mais informação). Por isso a divergência é mostrada como indicador à parte e não rebaixa a confiança.

### Regime de volatilidade

| Recorte | Previsões com lado | Acerto da direção (± EP) |
|---|---|---|
| baixa | 31636 | 55.2% ± 0.3% |
| normal-baixa | 72412 | 53.0% ± 0.2% |
| normal-alta | 56981 | 53.2% ± 0.2% |
| elevada | 23530 | 53.7% ± 0.3% |

### Horário (UTC)

| Recorte | Previsões com lado | Acerto da direção (± EP) |
|---|---|---|
| 00–04h | 31018 | 53.2% ± 0.3% |
| 04–08h | 30107 | 54.1% ± 0.3% |
| 08–12h | 30186 | 53.9% ± 0.3% |
| 12–16h | 31484 | 52.5% ± 0.3% |
| 16–20h | 31490 | 53.1% ± 0.3% |
| 20–24h | 30274 | 54.5% ± 0.3% |

### Cada modelo sozinho

| Modelo | Tipo | Acerto da direção | Log loss (moeda = 0,6931) | Peso na fusão |
|---|---|---|---|---|
| Regressão logística | Linear | 53.0% | 0.6909 | +0.12 |
| Gradient Boosting | Árvores em sequência | 53.6% | 0.6892 | +0.34 |
| Random Forest | Floresta de árvores | 53.6% | 0.6903 | +0.18 |
| Markov | Transições das 3 últimas velas | 51.5% | 0.6925 | +0.01 |
| Momentum | Continuação do movimento | 51.1% | 0.6928 | -0.03 |
| Reversão à média | Distância da média e RSI | 50.6% | 0.6932 | +0.02 |
| Regime de volatilidade | Volatilidade × última vela | 51.6% | 0.6923 | +0.00 |
| Sequência de velas | Padrões de candle | 50.7% | 0.6928 | -0.01 |
| Bayes | Bayes | 52.1% | 0.6922 | -0.04 |

XGBoost não foi usado: o Gradient Boosting acima é a implementação própria, do mesmo tipo (árvores em sequência sobre o gradiente), que roda no celular sem biblioteca nativa. Pesos da fusão: regressão logística sobre os log-odds dos modelos, ajustada no período de fusão; o fator dinâmico (log loss das últimas 300 velas de cada modelo) reduziu o log loss no período de fusão e está ligado. INCERTEZA ELEVADA = desvio entre os modelos acima de 0.016 (80º percentil do período de fusão).

## 5. Amplitude

Faixa de 20% a 80% do corpo e da amplitude da vela seguinte, por regime de volatilidade × amplitude da vela atual (tabela do treino). No teste, o corpo caiu dentro da faixa em 58.5% das velas e a amplitude em 57.3% (o esperado para uma faixa de 20% a 80% é 60%).

## 6. Momento da previsão (dados de 1 segundo)

| Momento | Segundo da vela atual | Previsões com lado | Acerto da direção (± EP) |
|---|---|---|---|
| ANTECIPADA | 15 | 53316 | 50.6% ± 0.2% |
| AO VIVO | 40 | 53316 | 51.4% ± 0.2% |
| FINAL | 57 | 53316 | 52.6% ± 0.2% |
| vela fechada (referência) | 60 | 53316 | 52.9% ± 0.2% |

A vela em formação entra nos modelos como se fechasse naquele segundo, com volume e negócios escalados para o minuto inteiro. Fusão com pesos fixos nesta medida.

## 7. O que não foi medido

- Latência do aparelho e da rede entre a previsão final e a abertura da vela. - Custo variável (spread e escorregamento reais). - Qualquer ativo além de BTCUSDT: cada ativo tem o seu pacote. - Nada foi validado em aparelho físico.
