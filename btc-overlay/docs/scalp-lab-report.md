# BTC Signal 5.0 — Laboratório de scalping

Dados reais Binance BTCUSDT M1, 2025-01-01 a 2026-12-02 (1009440 candles). Custo por operação: US$ 6.4 por 1 BTC (spread da corretora).
Tudo aqui é simulação sobre preços históricos: nenhuma ordem real foi enviada. Entrada e saída no fechamento do candle M1; nenhum dado futuro entra no sinal.
Livro de ofertas, open interest e liquidações não têm histórico público de 1 minuto, então não participam deste teste. XAUUSD não foi testado: não há histórico da corretora.
A configuração foi escolhida olhando só treino e validação. O período de teste aparece depois, sem ajuste.

## 1. Configurações testadas (treino e validação)

| Configuração | Treino: trades | PF | Expectativa | Validação: trades | PF | Expectativa |
|---|---|---|---|---|---|---|
| conservador · recuo 0.75 ATR | 629 | 0.73 | -16.18 | 324 | 0.74 | -12.44 |
| conservador · recuo 0.75 ATR · só em forte alta/forte baixa | 48 | 0.78 | -9.67 | 29 | 0.95 | -2.07 |
| conservador · recuo 0.75 ATR · só em forte alta/forte baixa/alta volatilidade | 48 | 0.78 | -9.67 | 29 | 0.95 | -2.07 |
| conservador · recuo 0.75 ATR · só em forte alta/forte baixa/alta moderada/baixa moderada | 405 | 0.79 | -12.05 | 224 | 0.67 | -14.82 |
| conservador · recuo 1.5 ATR | 620 | 0.65 | -29.01 | 321 | 0.75 | -16.57 |
| conservador · recuo 1.5 ATR · só em forte alta/forte baixa | 48 | 0.40 | -37.27 | 29 | 0.85 | -8.38 |
| conservador · recuo 1.5 ATR · só em forte alta/forte baixa/alta volatilidade | 48 | 0.40 | -37.27 | 29 | 0.85 | -8.38 |
| conservador · recuo 1.5 ATR · só em forte alta/forte baixa/alta moderada/baixa moderada | 399 | 0.62 | -30.07 | 221 | 0.63 | -24.38 |
| conservador · recuo 2.5 ATR | 612 | 0.79 | -22.04 | 318 | 0.82 | -15.35 |
| conservador · recuo 2.5 ATR · só em forte alta/forte baixa | 48 | 0.46 | -52.77 | 29 | 0.83 | -14.12 |
| conservador · recuo 2.5 ATR · só em forte alta/forte baixa/alta volatilidade | 48 | 0.46 | -52.77 | 29 | 0.83 | -14.12 |
| conservador · recuo 2.5 ATR · só em forte alta/forte baixa/alta moderada/baixa moderada | 394 | 0.76 | -24.07 | 219 | 0.68 | -26.90 |
| equilibrado · recuo 0.75 ATR | 14053 | 0.77 | -10.20 | 6494 | 0.75 | -9.40 |
| equilibrado · recuo 0.75 ATR · só em forte alta/forte baixa | 3300 | 0.77 | -10.04 | 1399 | 0.64 | -14.15 |
| equilibrado · recuo 0.75 ATR · só em forte alta/forte baixa/alta volatilidade | 3393 | 0.79 | -9.42 | 1431 | 0.67 | -13.21 |
| equilibrado · recuo 0.75 ATR · só em forte alta/forte baixa/alta moderada/baixa moderada | 10948 | 0.75 | -11.30 | 5031 | 0.75 | -9.70 |
| equilibrado · recuo 1.5 ATR | 12287 | 0.80 | -12.04 | 5715 | 0.78 | -11.17 |
| equilibrado · recuo 1.5 ATR · só em forte alta/forte baixa | 2984 | 0.82 | -10.66 | 1266 | 0.71 | -14.56 |
| equilibrado · recuo 1.5 ATR · só em forte alta/forte baixa/alta volatilidade | 3077 | 0.83 | -10.06 | 1298 | 0.74 | -13.16 |
| equilibrado · recuo 1.5 ATR · só em forte alta/forte baixa/alta moderada/baixa moderada | 9610 | 0.78 | -13.47 | 4449 | 0.76 | -12.40 |
| equilibrado · recuo 2.5 ATR | 10814 | 0.83 | -13.57 | 5003 | 0.82 | -11.90 |
| equilibrado · recuo 2.5 ATR · só em forte alta/forte baixa | 2684 | 0.85 | -11.10 | 1138 | 0.71 | -19.17 |
| equilibrado · recuo 2.5 ATR · só em forte alta/forte baixa/alta volatilidade | 2774 | 0.86 | -10.60 | 1168 | 0.77 | -15.62 |
| equilibrado · recuo 2.5 ATR · só em forte alta/forte baixa/alta moderada/baixa moderada | 8470 | 0.80 | -16.17 | 3893 | 0.79 | -14.18 |
| agressivo · recuo 0.75 ATR | 50100 | 0.84 | -6.56 | 24435 | 0.79 | -7.74 |
| agressivo · recuo 0.75 ATR · só em forte alta/forte baixa | 7081 | 0.80 | -8.06 | 3189 | 0.60 | -14.90 |
| agressivo · recuo 0.75 ATR · só em forte alta/forte baixa/alta volatilidade | 12199 | 0.81 | -10.08 | 5709 | 0.71 | -13.20 |
| agressivo · recuo 0.75 ATR · só em forte alta/forte baixa/alta moderada/baixa moderada | 24533 | 0.81 | -7.86 | 11888 | 0.73 | -9.26 |
| agressivo · recuo 1.5 ATR | 38859 | 0.87 | -7.36 | 18986 | 0.80 | -9.56 |
| agressivo · recuo 1.5 ATR · só em forte alta/forte baixa | 5866 | 0.79 | -11.28 | 2601 | 0.61 | -18.84 |
| agressivo · recuo 1.5 ATR · só em forte alta/forte baixa/alta volatilidade | 9988 | 0.82 | -12.54 | 4601 | 0.74 | -15.45 |
| agressivo · recuo 1.5 ATR · só em forte alta/forte baixa/alta moderada/baixa moderada | 19247 | 0.84 | -8.99 | 9316 | 0.75 | -11.66 |
| agressivo · recuo 2.5 ATR | 32876 | 0.89 | -7.53 | 15873 | 0.85 | -8.99 |
| agressivo · recuo 2.5 ATR · só em forte alta/forte baixa | 4899 | 0.81 | -13.49 | 2159 | 0.66 | -22.23 |
| agressivo · recuo 2.5 ATR · só em forte alta/forte baixa/alta volatilidade | 8290 | 0.87 | -11.85 | 3788 | 0.77 | -17.90 |
| agressivo · recuo 2.5 ATR · só em forte alta/forte baixa/alta moderada/baixa moderada | 15639 | 0.84 | -11.36 | 7458 | 0.80 | -12.34 |

Melhor pela regra definida antes do teste (maior profit factor mínimo entre treino e validação, com pelo menos 300 e 150 trades): **agressivo · recuo 2.5 ATR**, profit factor mínimo 0.85.

**Nenhuma configuração deu lucro depois do custo, nem no treino nem na validação.** O prejuízo médio por operação fica perto do próprio custo do spread: o sinal, antes do custo, empata. Por isso o padrão do aplicativo é o modo que menos opera (**conservador · recuo 2.5 ATR**), e o aplicativo mostra a confiança medida, que fica abaixo de 50%.

## 2. Resultado da configuração padrão do aplicativo (conservador · recuo 2.5 ATR)

| Período | Trades | Por dia | Acerto | Profit factor | Expectativa | Lucro líquido | Drawdown máx. | Candles médios |
|---|---|---|---|---|---|---|---|---|---|
| Treino 2025 | 612 | 1.7 | 32.8% | 0.79 | -22.04 | -13491 | 17392 | 15.1 |
| Validação 2026-S1 | 318 | 1.8 | 33.6% | 0.82 | -15.35 | -4881 | 6690 | 14.7 |
| Teste 2026-S2 | 201 | 1.3 | 32.3% | 0.86 | -10.33 | -2076 | 4310 | 15.5 |

### Teste fora da amostra com custo maior (slippage e latência)

A latência é aproximada por custo extra: cada dólar a mais representa entrar e sair um pouco pior do que o fechamento do candle.

| Custo total | Trades | Por dia | Acerto | Profit factor | Expectativa | Lucro líquido | Drawdown máx. | Candles médios |
|---|---|---|---|---|---|---|---|---|---|
| US$ 6.4 | 201 | 1.3 | 32.3% | 0.86 | -10.33 | -2076 | 4310 | 15.5 |
| US$ 8.4 | 201 | 1.3 | 31.3% | 0.83 | -12.33 | -2478 | 4550 | 15.5 |
| US$ 10.4 | 201 | 1.3 | 30.3% | 0.81 | -14.33 | -2880 | 4790 | 15.5 |
| US$ 14.4 | 201 | 1.3 | 29.9% | 0.77 | -18.33 | -3684 | 5270 | 15.5 |

### Teste fora da amostra por condição de mercado no candle de entrada

| Regime | Trades | Por dia | Acerto | Profit factor | Expectativa | Lucro líquido | Drawdown máx. | Candles médios |
|---|---|---|---|---|---|---|---|---|---|
| Forte alta | 12 | 0.1 | 8.3% | 0.00 | -77.74 | -933 | 933 | 14.4 |
| Alta moderada | 51 | 0.3 | 29.4% | 0.70 | -18.04 | -920 | 1626 | 16.3 |
| Lateral | 72 | 0.5 | 34.7% | 0.82 | -12.85 | -925 | 3032 | 15.3 |
| Baixa moderada | 56 | 0.4 | 39.3% | 1.18 | 14.68 | 822 | 1503 | 15.1 |
| Forte baixa | 10 | 0.1 | 20.0% | 0.82 | -12.04 | -120 | 315 | 15.8 |

### Motivo das saídas (teste)

| Motivo | Trades | Acerto | Expectativa |
|---|---|---|---|
| o preço devolveu x ATR desde o melhor ponto | 168 | 23.2% | -48.39 |
| tempo máximo de 30 candles | 33 | 78.8% | 183.41 |

## 3. Cada família de indicadores sozinha

Chamada = a média dos votos da família passa de 0,5 para um lado. Cada chamada é seguida com a mesma regra de saída (recuo de 2.5 ATR, máximo 30 candles).

| Família | Validação: chamadas | Acerto líquido | Expectativa | Teste: chamadas | Acerto líquido | Expectativa |
|---|---|---|---|---|---|---|
| Tendência | 178199 | 34.9% | -11.59 | 153840 | 34.1% | -8.21 |
| Momentum | 170120 | 35.2% | -10.67 | 148428 | 34.3% | -8.00 |
| Volatilidade | 62530 | 34.6% | -11.89 | 55692 | 33.9% | -7.06 |
| Volume | 107011 | 34.3% | -12.34 | 90749 | 33.9% | -9.09 |
| Livro de ofertas | 0 | 0.0% | 0.00 | 0 | 0.0% | 0.00 |
| Fluxo de negócios | 131735 | 35.3% | -10.13 | 116235 | 34.4% | -8.58 |
| Candles | 130011 | 35.3% | -9.79 | 117327 | 34.6% | -6.92 |
| Estrutura de preço | 62728 | 35.2% | -9.21 | 59460 | 34.1% | -6.99 |
| Reversão à média | 20750 | 37.0% | -4.65 | 17927 | 35.2% | -6.79 |
| Derivativos | 96581 | 37.7% | -4.18 | 83881 | 37.5% | -1.96 |

## 4. Qualidade do sinal e confiança calibrada

Sinais do motor por nota de qualidade. A confiança mostrada no aplicativo é o acerto líquido da validação; o teste mostra se ela se manteve.

| Qualidade | Validação: chamadas | Acerto líquido | Expectativa | Teste: chamadas | Acerto líquido | Expectativa |
|---|---|---|---|---|---|---|
| A+ | 352 | 34.4% | -16.39 | 230 | 32.6% | -10.91 |
| A | 10553 | 33.3% | -16.44 | 9450 | 34.2% | -10.59 |
| B | 58566 | 34.3% | -12.71 | 51827 | 33.9% | -8.69 |

## 5. Especialistas

Chamada = o especialista toma um lado no candle. Mesma regra de saída. O livro de ofertas não tem histórico, então o especialista de liquidez foi medido só pelas varreduras.

| # | Especialista | Validação: chamadas | Acerto líquido | Expectativa | Teste: chamadas | Acerto líquido | Expectativa |
|---|---|---|---|---|---|---|
| 1 | Tendência | 162548 | 34.4% | -12.31 | 140037 | 34.0% | -8.28 |
| 2 | Momentum | 144101 | 35.8% | -8.94 | 125032 | 34.9% | -6.90 |
| 3 | Volume | 81569 | 34.2% | -13.11 | 71127 | 33.7% | -9.66 |
| 4 | Price action | 108033 | 35.1% | -11.29 | 95391 | 34.6% | -7.13 |
| 5 | Rompimentos | 65795 | 34.4% | -11.59 | 62193 | 33.2% | -8.70 |
| 6 | Reversões | 14939 | 38.3% | -5.68 | 13066 | 36.3% | -6.95 |
| 7 | Volatilidade | 90378 | 35.1% | -11.18 | 79638 | 34.5% | -7.48 |
| 8 | Liquidez | 117990 | 37.1% | -5.89 | 99982 | 36.0% | -6.05 |
| 9 | Fluxo comprador e vendedor | 175267 | 35.4% | -10.09 | 152792 | 34.6% | -8.48 |
| 10 | Estrutura de mercado | 127097 | 34.5% | -12.92 | 107365 | 34.4% | -7.82 |
| 11 | Indicadores | 157095 | 35.0% | -10.81 | 137281 | 34.4% | -7.56 |
| 12 | Padrões de candles | 133087 | 35.3% | -9.75 | 119737 | 34.6% | -7.14 |
| 13 | BTC | 96581 | 37.7% | -4.18 | 83881 | 37.5% | -1.96 |
| 14 | XAUUSD | 0 | 0.0% | 0.00 | 0 | 0.0% | 0.00 |

## 6. Duração das operações em candles

Duração = candles até o preço devolver 2.5 ATR desde o melhor fechamento (ou 30 candles). Histórico de treino + validação, por condição de mercado no candle do sinal.

| Condição | Sinais | Mais provável (25–75%) | Intervalo esperado (10–90%) | Terminaram no prejuízo |
|---|---|---|---|---|
| tendência fraca, volatilidade baixa, volume abaixo da média | 13767 | 6–20 | 4–30 | 64.1% |
| tendência fraca, volatilidade baixa, volume acima da média | 20658 | 6–19 | 3–30 | 64.5% |
| tendência fraca, volatilidade alta, volume abaixo da média | 8686 | 7–24 | 4–30 | 63.4% |
| tendência fraca, volatilidade alta, volume acima da média | 12633 | 7–23 | 4–30 | 64.4% |
| tendência moderada, volatilidade baixa, volume abaixo da média | 26989 | 6–19 | 3–30 | 65.9% |
| tendência moderada, volatilidade baixa, volume acima da média | 29230 | 6–18 | 3–29 | 66.7% |
| tendência moderada, volatilidade alta, volume abaixo da média | 20106 | 8–24 | 4–30 | 63.9% |
| tendência moderada, volatilidade alta, volume acima da média | 24439 | 6–22 | 4–30 | 65.1% |
| tendência forte, volatilidade baixa, volume abaixo da média | 13124 | 5–17 | 3–28 | 66.8% |
| tendência forte, volatilidade baixa, volume acima da média | 14435 | 5–16 | 3–26 | 67.9% |
| tendência forte, volatilidade alta, volume abaixo da média | 15020 | 7–23 | 4–30 | 65.5% |
| tendência forte, volatilidade alta, volume acima da média | 21201 | 6–20 | 3–30 | 66.4% |

Conferência no período de teste (61507 sinais): 52.2% das durações reais caíram dentro da faixa "mais provável" e 89.2% dentro do "intervalo esperado". Como as durações são números inteiros de candles, as faixas cobrem um pouco mais do que os 50% e 80% nominais.

## 7. Velocidade

Neste computador de teste: recalcular os indicadores sobre a janela de 500 candles leva 3.8 ms e a decisão completa do motor 21 microssegundos. No celular os tempos são maiores; o painel mostra a latência medida em cada análise.
