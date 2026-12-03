# Laboratório das criptomoedas — scalp M1 e swing H1, H4 e D1

Candles reais da Binance (API pública). Mede exatamente o que a tela Criptomoedas mostra: o lado da equipe de 150 traders (maioria simples) e o plano de swing (stop a 2 ATR, alvo no primeiro nível real a pelo menos 2 ATR, ou 3 ATR). Nenhum parâmetro foi escolhido nestes dados. Resultado em % do preço. O custo de 0.20% (ida e volta) é uma SUPOSIÇÃO de taxa de corretora à vista; o custo real depende da sua corretora.

## Scalp M1

Entrada quando o lado da equipe muda; saída depois de 1, 2 ou 5 candles. O BTCUSDT em M1 está no laboratório das salas (`rooms-lab.md`), com mais de um ano de dados.

| Moeda · período | Operações | No lucro (líquido) | Média bruta | Média líquida | Saiu no alvo | Saiu no stop | Profit factor |
|---|---|---|---|---|---|---|---|---|
| ETHUSDT · 2026-10-04 a 2026-12-03 · 1 min | 9433 | 1.3% | +0.002% | -0.198% | 0% | 0% | 0.01 |
| ETHUSDT · 2026-10-04 a 2026-12-03 · 2 min | 9433 | 2.5% | +0.000% | -0.200% | 0% | 0% | 0.02 |
| ETHUSDT · 2026-10-04 a 2026-12-03 · 5 min | 9433 | 7.1% | +0.000% | -0.200% | 0% | 0% | 0.05 |
| SOLUSDT · 2026-10-04 a 2026-12-03 · 1 min | 9175 | 1.8% | +0.002% | -0.198% | 0% | 0% | 0.01 |
| SOLUSDT · 2026-10-04 a 2026-12-03 · 2 min | 9175 | 4.0% | +0.003% | -0.197% | 0% | 0% | 0.03 |
| SOLUSDT · 2026-10-04 a 2026-12-03 · 5 min | 9175 | 9.8% | +0.000% | -0.200% | 0% | 0% | 0.07 |
| BNBUSDT · 2026-10-04 a 2026-12-03 · 1 min | 9137 | 0.6% | +0.002% | -0.198% | 0% | 0% | 0.00 |
| BNBUSDT · 2026-10-04 a 2026-12-03 · 2 min | 9137 | 1.6% | +0.001% | -0.199% | 0% | 0% | 0.01 |
| BNBUSDT · 2026-10-04 a 2026-12-03 · 5 min | 9137 | 4.5% | +0.000% | -0.200% | 0% | 0% | 0.03 |
| XRPUSDT · 2026-10-04 a 2026-12-03 · 1 min | 9294 | 1.3% | -0.000% | -0.200% | 0% | 0% | 0.01 |
| XRPUSDT · 2026-10-04 a 2026-12-03 · 2 min | 9294 | 3.6% | -0.000% | -0.200% | 0% | 0% | 0.02 |
| XRPUSDT · 2026-10-04 a 2026-12-03 · 5 min | 9294 | 9.0% | -0.000% | -0.200% | 0% | 0% | 0.06 |
| BCHUSDT · 2026-10-04 a 2026-11-14 · 1 min | 5904 | 2.2% | -0.001% | -0.201% | 0% | 0% | 0.01 |
| BCHUSDT · 2026-10-04 a 2026-11-14 · 2 min | 5904 | 5.2% | +0.001% | -0.199% | 0% | 0% | 0.03 |
| BCHUSDT · 2026-10-04 a 2026-11-14 · 5 min | 5904 | 12.0% | +0.000% | -0.200% | 0% | 0% | 0.08 |
| LTCUSDT · 2026-10-04 a 2026-12-03 · 1 min | 9331 | 1.7% | -0.001% | -0.201% | 0% | 0% | 0.01 |
| LTCUSDT · 2026-10-04 a 2026-12-03 · 2 min | 9330 | 4.3% | -0.002% | -0.202% | 0% | 0% | 0.02 |
| LTCUSDT · 2026-10-04 a 2026-12-03 · 5 min | 9330 | 10.3% | -0.003% | -0.203% | 0% | 0% | 0.06 |
| DOGEUSDT · 2026-10-04 a 2026-12-03 · 1 min | 9294 | 1.5% | +0.000% | -0.200% | 0% | 0% | 0.01 |
| DOGEUSDT · 2026-10-04 a 2026-12-03 · 2 min | 9294 | 3.9% | +0.000% | -0.200% | 0% | 0% | 0.02 |
| DOGEUSDT · 2026-10-04 a 2026-12-03 · 5 min | 9294 | 9.1% | -0.002% | -0.202% | 0% | 0% | 0.06 |

## Swing H1

Entrada no fechamento do candle em que o lado da equipe muda; saída no stop (verificado primeiro), no alvo, quando a equipe vira para o outro lado, ou depois de 60 candles.

| Moeda · período | Operações | No lucro (líquido) | Média bruta | Média líquida | Saiu no alvo | Saiu no stop | Profit factor |
|---|---|---|---|---|---|---|---|---|
| BTCUSDT · 2024-12-03 a 2026-12-03 | 1659 | 21.3% | -0.003% | -0.203% | 17% | 8% | 0.57 |
| ETHUSDT · 2024-12-03 a 2026-12-03 | 1757 | 21.6% | -0.034% | -0.234% | 18% | 8% | 0.63 |
| SOLUSDT · 2024-12-03 a 2026-12-03 | 1543 | 25.1% | +0.075% | -0.125% | 18% | 7% | 0.82 |
| BNBUSDT · 2024-12-03 a 2026-12-03 | 1741 | 21.2% | -0.057% | -0.257% | 17% | 6% | 0.53 |
| XRPUSDT · 2024-12-03 a 2026-12-03 | 1633 | 22.0% | +0.013% | -0.187% | 17% | 6% | 0.71 |
| BCHUSDT · 2024-12-03 a 2026-12-03 | 1713 | 22.8% | -0.022% | -0.222% | 18% | 8% | 0.69 |
| LTCUSDT · 2024-12-03 a 2026-12-03 | 1705 | 21.6% | -0.075% | -0.275% | 17% | 7% | 0.63 |
| DOGEUSDT · 2024-12-03 a 2026-12-03 | 1637 | 22.9% | +0.031% | -0.169% | 18% | 7% | 0.77 |

## Swing H4

Entrada no fechamento do candle em que o lado da equipe muda; saída no stop (verificado primeiro), no alvo, quando a equipe vira para o outro lado, ou depois de 60 candles.

| Moeda · período | Operações | No lucro (líquido) | Média bruta | Média líquida | Saiu no alvo | Saiu no stop | Profit factor |
|---|---|---|---|---|---|---|---|---|
| BTCUSDT · 2022-12-05 a 2026-12-03 | 715 | 25.3% | -0.059% | -0.259% | 19% | 11% | 0.72 |
| ETHUSDT · 2022-12-05 a 2026-12-03 | 811 | 21.7% | -0.188% | -0.388% | 17% | 9% | 0.67 |
| SOLUSDT · 2022-12-05 a 2026-12-03 | 721 | 25.0% | -0.029% | -0.229% | 19% | 7% | 0.85 |
| BNBUSDT · 2022-12-05 a 2026-12-03 | 793 | 23.3% | -0.005% | -0.205% | 16% | 7% | 0.78 |
| XRPUSDT · 2022-12-05 a 2026-12-03 | 790 | 23.5% | -0.042% | -0.242% | 16% | 8% | 0.80 |
| BCHUSDT · 2022-12-05 a 2026-12-03 | 762 | 24.8% | +0.063% | -0.137% | 18% | 9% | 0.90 |
| LTCUSDT · 2022-12-05 a 2026-12-03 | 803 | 24.3% | -0.062% | -0.262% | 17% | 8% | 0.80 |
| DOGEUSDT · 2022-12-05 a 2026-12-03 | 722 | 25.1% | +0.083% | -0.117% | 17% | 7% | 0.92 |

## Swing D1

Entrada no fechamento do candle em que o lado da equipe muda; saída no stop (verificado primeiro), no alvo, quando a equipe vira para o outro lado, ou depois de 60 candles.

| Moeda · período | Operações | No lucro (líquido) | Média bruta | Média líquida | Saiu no alvo | Saiu no stop | Profit factor |
|---|---|---|---|---|---|---|---|---|
| BTCUSDT · 2018-09-17 a 2026-12-02 | 219 | 27.9% | +0.645% | +0.445% | 21% | 5% | 1.18 |
| ETHUSDT · 2018-09-17 a 2026-12-02 | 219 | 24.2% | +0.302% | +0.102% | 17% | 9% | 1.03 |
| SOLUSDT · 2020-08-11 a 2026-12-02 | 167 | 29.9% | +0.720% | +0.520% | 19% | 4% | 1.12 |
| BNBUSDT · 2018-09-17 a 2026-12-02 | 220 | 29.1% | +1.425% | +1.225% | 20% | 5% | 1.46 |
| XRPUSDT · 2018-09-17 a 2026-12-02 | 247 | 22.3% | +0.380% | +0.180% | 17% | 12% | 1.05 |
| BCHUSDT · 2019-11-28 a 2026-12-02 | 229 | 26.6% | +0.300% | +0.100% | 18% | 7% | 1.03 |
| LTCUSDT · 2018-09-17 a 2026-12-02 | 250 | 20.8% | +0.297% | +0.097% | 16% | 9% | 1.03 |
| DOGEUSDT · 2019-07-05 a 2026-12-02 | 173 | 34.1% | +1.913% | +1.713% | 23% | 6% | 1.42 |

## O D1 positivo é real?

Quatro testes simples, líquidos do custo: (1) compra e venda separadas; (2) primeira e segunda metade do período; (3) quanto renderia simplesmente ficar comprado pelo mesmo número de dias (a alta do mercado, sem sinal nenhum); (4) quanto do ganho total veio das 5% melhores operações.

| Moeda | Compras | Média compra | Vendas | Média venda | 1ª metade | 2ª metade | Dias médios | Só ficar comprado | Ganho vindo das 5% melhores |
|---|---|---|---|---|---|---|---|---|---|
| BTCUSDT | 109 | +0.69% | 110 | +0.20% | +0.68% | +0.24% | 6.8 | +1.04% | 183% |
| ETHUSDT | 109 | +0.85% | 110 | -0.64% | +0.22% | -0.02% | 6.9 | +1.28% | 545% |
| SOLUSDT | 83 | +2.20% | 84 | -1.15% | -0.08% | +1.04% | 7.1 | +2.35% | 251% |
| BNBUSDT | 110 | +1.72% | 110 | +0.73% | +1.93% | +0.54% | 7.0 | +1.70% | 119% |
| XRPUSDT | 123 | -0.02% | 124 | +0.38% | +1.19% | -0.67% | 6.5 | +1.09% | 496% |
| BCHUSDT | 114 | +0.41% | 115 | -0.21% | +0.29% | -0.11% | 6.6 | +0.73% | 457% |
| LTCUSDT | 125 | +0.65% | 125 | -0.46% | +2.48% | -1.27% | 6.7 | +0.74% | 530% |
| DOGEUSDT | 86 | +2.73% | 87 | +0.70% | +2.69% | +0.62% | 7.8 | +3.04% | 96% |

Leitura: o D1 positivo NÃO é vantagem do sinal. Em quase todas as moedas as compras renderam menos do que simplesmente ficar comprado pelos mesmos dias; as vendas ficam perto de zero ou negativas; na segunda metade do período o resultado some ou vira perda em cinco das oito moedas; e as 5% melhores operações respondem por mais do que o ganho inteiro (o resto, somado, perde). O que apareceu foi a alta do mercado, não acerto da equipe.

## Como ler

"Média bruta" é o que o sinal entregou antes de qualquer custo: se ela for menor que o custo da sua corretora, o sinal perde. Poucas operações (menos de ~100) não provam nada: o D1 tem poucas e o resultado delas é ruído. Nada aqui é previsão.

O D1 saiu positivo nas oito moedas, com acerto baixo (20% a 34%). A seção "O D1 positivo é real?" mostra que esse ganho veio da alta do mercado e de poucas operações grandes, não do sinal.
