# BTC Sinal 2.0 — Relatório de backtest

Gerado por `engine/src/main/kotlin/btc/engine/Backtest.kt` com velas reais de 1 minuto BTCUSDT (Binance spot).
Custo por operação (ida e volta): US$ 6.40 por 1 BTC. Decisão no fechamento da vela, preço de execução = fechamento dessa vela.
Sem dados futuros: topos/fundos só são usados 3 velas depois de formados; todo indicador no índice i usa apenas velas 0..i.

| Período | De | Até | Velas | Uso |
|---|---|---|---|---|
| Treino | 2025-01-01 | 2025-12-31 | 525600 | calibrar limites de regime e auditar indicadores |
| Validação | 2026-01-01 | 2026-06-30 | 260640 | escolher consenso, nota mínima e saída; calibrar a confiança por nota |
| Teste | 2026-07-01 | 2026-12-02 | 223200 | medido uma única vez com a configuração escolhida |

## 1. Auditoria dos indicadores (treino)

Acerto de cada indicador sozinho prevendo a direção da vela seguinte (50% = acaso):

| Indicador | Grupo | Acerto vela seguinte |
|---|---|---|
| SMMA(3) | Médias móveis | 50.2% |
| EMA 3/8 | Médias móveis | 49.9% |
| SMA(5) incl. | Médias móveis | 50.0% |
| WMA 5/10 | Médias móveis | 49.7% |
| HMA(9) | Médias móveis | 49.8% |
| DEMA(5) | Médias móveis | 50.3% |
| TEMA(5) | Médias móveis | 50.5% |
| KAMA(5) | Médias móveis | 50.1% |
| MACD | Momentum | 50.0% |
| RSI(7) | Osciladores | 50.0% |
| Estocastico | Osciladores | 50.6% |
| StochRSI | Osciladores | 0.0% |
| CCI(7) | Osciladores | 49.9% |
| Williams %R | Osciladores | 50.0% |
| Momentum(4) | Momentum | 49.9% |
| ROC(3) | Momentum | 49.9% |
| Awesome Osc. | Momentum | 49.8% |
| Parabolic SAR | Tendência | 49.6% |
| Supertrend | Tendência | 49.8% |
| Bollinger(10) | Canais | 50.0% |
| Keltner(10) | Canais | 50.1% |
| Donchian(10) | Canais | 49.9% |
| Ichimoku T/K | Tendência | 49.6% |
| DMI +DI/-DI | Tendência | 49.5% |
| Aroon(7) | Tendência | 49.5% |
| TRIX(5) | Momentum | 49.7% |
| Ultimate Osc. | Osciladores | 50.2% |
| MFI(7) | Osciladores | 49.5% |
| OBV | Volume | 50.0% |
| VWAP(30) | Volume | 49.8% |
| Heikin-Ashi | Velas | 49.8% |
| Chaikin MF | Volume | 49.8% |
| Vortex(7) | Tendência | 49.5% |
| Regressao Linear | Tendência | 49.6% |
| Elder Ray | Velas | 49.5% |
| Vela atual | Velas | 50.6% |

Pares com correlação de voto ≥ 0,80 (votam praticamente igual; por isso o consenso ponderado usa a média do grupo):

| Indicador A | Indicador B | Correlação |
|---|---|---|
| RSI(7) | Keltner(10) | 0.91 |
| DEMA(5) | TEMA(5) | 0.87 |
| Bollinger(10) | Keltner(10) | 0.87 |
| EMA 3/8 | RSI(7) | 0.87 |
| Bollinger(10) | Donchian(10) | 0.86 |
| Aroon(7) | Vortex(7) | 0.85 |
| EMA 3/8 | Keltner(10) | 0.84 |
| EMA 3/8 | Elder Ray | 0.84 |
| Keltner(10) | Donchian(10) | 0.84 |
| Vortex(7) | Regressao Linear | 0.83 |
| Williams %R | Bollinger(10) | 0.83 |
| EMA 3/8 | Bollinger(10) | 0.83 |
| CCI(7) | Williams %R | 0.83 |
| EMA 3/8 | Donchian(10) | 0.82 |
| Williams %R | Donchian(10) | 0.82 |
| CCI(7) | Bollinger(10) | 0.81 |
| RSI(7) | Bollinger(10) | 0.81 |
| SMMA(3) | DEMA(5) | 0.81 |
| EMA 3/8 | WMA 5/10 | 0.81 |
| RSI(7) | Donchian(10) | 0.80 |
| Aroon(7) | Regressao Linear | 0.80 |
| KAMA(5) | Keltner(10) | 0.80 |
| SMA(5) incl. | CCI(7) | 0.80 |

## 2. Calibração do regime (treino)

ADX lateral < 20.2 (percentil 35) · ADX tendência forte ≥ 31.2 (percentil 75) · inclinação forte da EMA50 ≥ 1.31 ATR/10 velas (percentil 75).

## 3. Validação: grade de parâmetros

| Config | Operações | /dia | Acerto | Expectativa (US$) | Profit factor | Drawdown máx (US$) | Líquido (US$) | Falsos | Duração média (min) | Saídas |
|---|---|---|---|---|---|---|---|---|---|---|
| consenso 95% · nota ≥ A+ · saída desligada | 13 | 0.1 | 38.5% | 1213.90 | 1.57 | 14350 | 15781 | 0 | 19366.2 | 0 |
| consenso 95% · nota ≥ A+ · saída ligada | 27 | 0.1 | 18.5% | -74.86 | 0.30 | 2021 | -2021 | 5 | 10.2 | 27 |
| consenso 90% · nota ≥ A+ · saída ligada | 118 | 0.7 | 26.3% | -20.56 | 0.76 | 4458 | -2426 | 24 | 16.8 | 118 |
| consenso 85% · nota ≥ A+ · saída ligada | 175 | 1.0 | 22.9% | -22.90 | 0.74 | 5127 | -4008 | 35 | 18.6 | 175 |
| consenso 60% · nota ≥ A+ · saída ligada | 198 | 1.1 | 22.2% | -22.19 | 0.75 | 5600 | -4394 | 33 | 22.0 | 198 |
| consenso 80% · nota ≥ A+ · saída ligada | 199 | 1.1 | 22.6% | -22.15 | 0.75 | 5715 | -4409 | 38 | 19.6 | 199 |
| consenso 65% · nota ≥ A+ · saída ligada | 198 | 1.1 | 22.2% | -22.42 | 0.75 | 5660 | -4438 | 33 | 22.0 | 198 |
| consenso 55% · nota ≥ A+ · saída ligada | 198 | 1.1 | 22.2% | -22.44 | 0.75 | 5648 | -4442 | 33 | 22.0 | 198 |
| consenso 70% · nota ≥ A+ · saída ligada | 198 | 1.1 | 22.2% | -26.10 | 0.71 | 6390 | -5168 | 36 | 20.5 | 198 |
| consenso 75% · nota ≥ A+ · saída ligada | 198 | 1.1 | 21.2% | -27.19 | 0.70 | 6590 | -5384 | 35 | 20.9 | 198 |
| consenso 85% · nota ≥ A+ · saída desligada | 91 | 0.5 | 40.7% | -195.11 | 0.78 | 36718 | -17755 | 0 | 2852.4 | 0 |
| consenso 95% · nota ≥ A · saída ligada | 1023 | 5.7 | 28.3% | -19.98 | 0.75 | 21217 | -20442 | 106 | 15.9 | 1008 |
| consenso 55% · nota ≥ A+ · saída desligada | 101 | 0.6 | 38.6% | -267.57 | 0.71 | 45395 | -27024 | 0 | 2570.0 | 0 |
| consenso 60% · nota ≥ A+ · saída desligada | 101 | 0.6 | 38.6% | -267.57 | 0.71 | 45395 | -27024 | 0 | 2570.0 | 0 |
| consenso 65% · nota ≥ A+ · saída desligada | 101 | 0.6 | 38.6% | -267.57 | 0.71 | 45395 | -27024 | 0 | 2570.0 | 0 |
| consenso 70% · nota ≥ A+ · saída desligada | 101 | 0.6 | 38.6% | -267.57 | 0.71 | 45395 | -27024 | 0 | 2570.0 | 0 |
| consenso 75% · nota ≥ A+ · saída desligada | 101 | 0.6 | 38.6% | -267.57 | 0.71 | 45395 | -27024 | 0 | 2570.0 | 0 |
| consenso 80% · nota ≥ A+ · saída desligada | 101 | 0.6 | 38.6% | -267.57 | 0.71 | 45395 | -27024 | 0 | 2570.0 | 0 |
| consenso 90% · nota ≥ A+ · saída desligada | 57 | 0.3 | 33.3% | -569.91 | 0.59 | 49747 | -32485 | 0 | 4521.6 | 0 |
| consenso 85% · nota ≥ A · saída desligada | 2117 | 11.7 | 38.1% | -16.28 | 0.90 | 42851 | -34472 | 12 | 123.1 | 0 |
| consenso 80% · nota ≥ A · saída desligada | 2405 | 13.3 | 37.0% | -15.19 | 0.90 | 43967 | -36540 | 19 | 108.4 | 0 |
| consenso 95% · nota ≥ A · saída desligada | 511 | 2.8 | 41.5% | -80.27 | 0.80 | 46208 | -41018 | 0 | 509.5 | 0 |
| consenso 60% · nota ≥ A · saída desligada | 2555 | 14.1 | 36.4% | -17.57 | 0.89 | 51970 | -44886 | 35 | 102.0 | 0 |
| consenso 55% · nota ≥ A · saída desligada | 2557 | 14.1 | 36.4% | -17.56 | 0.89 | 51975 | -44906 | 37 | 101.9 | 0 |
| consenso 90% · nota ≥ A · saída desligada | 1490 | 8.2 | 39.3% | -30.39 | 0.86 | 53571 | -45275 | 3 | 174.9 | 0 |
| consenso 65% · nota ≥ A · saída desligada | 2551 | 14.1 | 36.4% | -17.80 | 0.88 | 52423 | -45400 | 34 | 102.2 | 0 |
| consenso 70% · nota ≥ A · saída desligada | 2533 | 14.0 | 36.4% | -18.60 | 0.88 | 53586 | -47116 | 31 | 102.9 | 0 |
| consenso 75% · nota ≥ A · saída desligada | 2497 | 13.8 | 36.3% | -18.90 | 0.88 | 52763 | -47196 | 25 | 104.4 | 0 |
| consenso 95% · nota ≥ B · saída desligada | 3459 | 19.1 | 36.7% | -15.29 | 0.89 | 58392 | -52889 | 0 | 75.3 | 0 |
| consenso 90% · nota ≥ A · saída ligada | 2893 | 16.0 | 26.7% | -18.78 | 0.75 | 55449 | -54317 | 333 | 16.8 | 2714 |
| consenso 85% · nota ≥ A · saída ligada | 3833 | 21.2 | 26.3% | -15.11 | 0.80 | 58863 | -57904 | 478 | 18.4 | 3448 |
| consenso 80% · nota ≥ A · saída ligada | 4250 | 23.5 | 26.0% | -14.36 | 0.81 | 61889 | -61025 | 534 | 19.7 | 3734 |
| consenso 75% · nota ≥ A · saída ligada | 4326 | 23.9 | 25.4% | -15.03 | 0.80 | 66085 | -65010 | 504 | 20.9 | 3717 |
| consenso 95% · nota ≥ C · saída desligada | 5005 | 27.7 | 37.0% | -13.10 | 0.88 | 68149 | -65557 | 1 | 52.1 | 0 |
| consenso 65% · nota ≥ A · saída ligada | 4380 | 24.2 | 25.5% | -15.40 | 0.80 | 68845 | -67433 | 471 | 21.6 | 3710 |
| consenso 70% · nota ≥ A · saída ligada | 4389 | 24.2 | 25.5% | -15.46 | 0.80 | 68888 | -67850 | 490 | 21.0 | 3761 |
| consenso 60% · nota ≥ A · saída ligada | 4376 | 24.2 | 25.3% | -15.51 | 0.80 | 69522 | -67888 | 442 | 21.8 | 3699 |
| consenso 55% · nota ≥ A · saída ligada | 4371 | 24.1 | 25.3% | -15.74 | 0.79 | 70462 | -68817 | 438 | 22.0 | 3689 |
| consenso 95% · nota ≥ B · saída ligada | 5575 | 30.8 | 29.2% | -13.74 | 0.80 | 81019 | -76619 | 434 | 16.4 | 5186 |
| consenso 90% · nota ≥ B · saída desligada | 7711 | 42.6 | 34.3% | -11.01 | 0.88 | 86877 | -84900 | 78 | 33.8 | 0 |
| consenso 95% · nota ≥ C · saída ligada | 7142 | 39.5 | 29.6% | -12.87 | 0.81 | 96330 | -91923 | 531 | 16.5 | 6488 |
| consenso 90% · nota ≥ C · saída desligada | 10455 | 57.8 | 34.7% | -9.96 | 0.87 | 106625 | -104171 | 137 | 24.9 | 0 |
| consenso 90% · nota ≥ B · saída ligada | 9847 | 54.4 | 29.3% | -11.02 | 0.83 | 110482 | -108559 | 940 | 16.0 | 7272 |
| consenso 85% · nota ≥ B · saída desligada | 9833 | 54.3 | 33.7% | -11.30 | 0.86 | 113970 | -111157 | 233 | 26.5 | 0 |
| consenso 75% · nota ≥ B · saída desligada | 12047 | 66.6 | 32.8% | -10.06 | 0.86 | 122083 | -121191 | 696 | 21.6 | 0 |
| consenso 80% · nota ≥ B · saída desligada | 11239 | 62.1 | 33.2% | -10.87 | 0.85 | 124009 | -122135 | 431 | 23.2 | 0 |
| consenso 90% · nota ≥ C · saída ligada | 12155 | 67.2 | 30.4% | -10.13 | 0.83 | 123968 | -123170 | 1162 | 15.7 | 8044 |
| consenso 85% · nota ≥ B · saída ligada | 11851 | 65.5 | 29.9% | -10.39 | 0.83 | 125480 | -123175 | 1329 | 15.7 | 7002 |
| consenso 70% · nota ≥ B · saída desligada | 12595 | 69.6 | 32.5% | -9.95 | 0.86 | 126139 | -125354 | 952 | 20.7 | 0 |
| consenso 85% · nota ≥ C · saída desligada | 14213 | 78.5 | 33.0% | -8.89 | 0.86 | 128881 | -126405 | 575 | 18.3 | 0 |
| consenso 80% · nota ≥ B · saída ligada | 13041 | 72.0 | 29.9% | -9.77 | 0.84 | 128239 | -127465 | 1551 | 15.4 | 6367 |
| consenso 65% · nota ≥ B · saída desligada | 13061 | 72.2 | 32.1% | -9.87 | 0.85 | 129970 | -128954 | 1199 | 20.0 | 0 |
| consenso 75% · nota ≥ B · saída ligada | 13710 | 75.7 | 29.6% | -9.61 | 0.84 | 133011 | -131773 | 1651 | 15.3 | 5670 |
| consenso 70% · nota ≥ B · saída ligada | 14211 | 78.5 | 29.4% | -9.64 | 0.84 | 137473 | -137024 | 1813 | 15.0 | 5496 |
| consenso 60% · nota ≥ B · saída desligada | 13349 | 73.8 | 31.8% | -10.30 | 0.85 | 138258 | -137438 | 1373 | 19.5 | 0 |
| consenso 55% · nota ≥ B · saída desligada | 13537 | 74.8 | 31.6% | -10.24 | 0.85 | 139484 | -138615 | 1486 | 19.3 | 0 |
| consenso 85% · nota ≥ C · saída ligada | 15271 | 84.4 | 30.8% | -9.29 | 0.84 | 143352 | -141793 | 1760 | 14.7 | 6499 |
| consenso 65% · nota ≥ B · saída ligada | 14637 | 80.9 | 29.4% | -9.96 | 0.83 | 146415 | -145811 | 2001 | 14.8 | 5283 |
| consenso 80% · nota ≥ C · saída desligada | 17536 | 96.9 | 31.9% | -8.75 | 0.85 | 155677 | -153442 | 1451 | 14.9 | 0 |
| consenso 55% · nota ≥ B · saída ligada | 15030 | 83.0 | 28.9% | -10.24 | 0.82 | 154672 | -153914 | 2213 | 14.5 | 5125 |
| consenso 60% · nota ≥ B · saída ligada | 14866 | 82.1 | 29.0% | -10.37 | 0.82 | 154631 | -154123 | 2111 | 14.6 | 5162 |
| consenso 80% · nota ≥ C · saída ligada | 18059 | 99.8 | 30.5% | -8.64 | 0.84 | 157047 | -155984 | 2519 | 13.3 | 4424 |
| consenso 75% · nota ≥ C · saída desligada | 20784 | 114.8 | 31.2% | -7.87 | 0.85 | 164877 | -163524 | 2884 | 12.5 | 0 |
| consenso 75% · nota ≥ C · saída ligada | 21085 | 116.5 | 30.4% | -8.06 | 0.84 | 171815 | -169889 | 3604 | 11.9 | 2486 |
| consenso 70% · nota ≥ C · saída desligada | 24296 | 134.2 | 30.0% | -8.14 | 0.84 | 199232 | -197818 | 4886 | 10.7 | 0 |
| consenso 70% · nota ≥ C · saída ligada | 24423 | 134.9 | 29.7% | -8.11 | 0.83 | 199458 | -198152 | 5305 | 10.4 | 1481 |
| consenso 65% · nota ≥ C · saída ligada | 27809 | 153.6 | 28.8% | -8.01 | 0.82 | 223829 | -222670 | 7406 | 9.3 | 802 |
| consenso 65% · nota ≥ C · saída desligada | 27734 | 153.2 | 29.0% | -8.06 | 0.83 | 224789 | -223652 | 7147 | 9.4 | 0 |
| consenso 60% · nota ≥ C · saída ligada | 31927 | 176.4 | 27.9% | -7.56 | 0.82 | 242127 | -241354 | 10399 | 8.1 | 402 |
| consenso 60% · nota ≥ C · saída desligada | 31895 | 176.2 | 28.0% | -7.58 | 0.82 | 242072 | -241611 | 10258 | 8.2 | 0 |
| consenso 55% · nota ≥ C · saída ligada | 36787 | 203.2 | 26.9% | -7.23 | 0.81 | 266385 | -265921 | 14364 | 7.1 | 240 |
| consenso 55% · nota ≥ C · saída desligada | 36759 | 203.1 | 27.0% | -7.24 | 0.82 | 266777 | -266313 | 14262 | 7.1 | 0 |

**Escolhida na validação** (maior profit factor com pelo menos 100 operações): consenso 85% · nota ≥ A · saída desligada.

Expectativa antes do custo (bruta) da escolhida: US$ -9.88 por operação, contra custo de US$ 6.40.

Confiança calibrada (acerto real por nota na validação, consenso 85%):

| Nota | Operações | Acerto | Expectativa (US$) |
|---|---|---|---|
| A+ | 36 | 27.8% | -19.63 |
| A | 1420 | 31.5% | -17.69 |
| B | 6208 | 33.5% | -6.57 |
| C | 6549 | 33.0% | -9.13 |

## 4. Teste (fora da amostra, medido uma vez)

| Config | Operações | /dia | Acerto | Expectativa (US$) | Profit factor | Drawdown máx (US$) | Líquido (US$) | Falsos | Duração média (min) | Saídas |
|---|---|---|---|---|---|---|---|---|---|---|
| **Escolhida:** consenso 85% · nota ≥ A · saída desligada | 1557 | 10.0 | 36.5% | -28.91 | 0.82 | 51944 | -45012 | 7 | 143.3 | 0 |
| mesma config, consenso 55% | 1991 | 12.8 | 34.6% | -27.50 | 0.80 | 60037 | -54761 | 35 | 112.1 | 0 |
| mesma config, consenso 60% | 1991 | 12.8 | 34.6% | -27.57 | 0.80 | 60162 | -54886 | 35 | 112.1 | 0 |
| mesma config, consenso 65% | 1985 | 12.8 | 34.6% | -27.67 | 0.80 | 60197 | -54921 | 33 | 112.4 | 0 |
| mesma config, consenso 70% | 1969 | 12.7 | 34.8% | -27.52 | 0.80 | 59460 | -54184 | 28 | 113.3 | 0 |
| mesma config, consenso 75% | 1919 | 12.4 | 35.1% | -27.35 | 0.81 | 57643 | -52491 | 18 | 116.3 | 0 |
| mesma config, consenso 80% | 1823 | 11.8 | 35.8% | -24.63 | 0.83 | 52719 | -44907 | 14 | 122.4 | 0 |
| mesma config, consenso 85% | 1557 | 10.0 | 36.5% | -28.91 | 0.82 | 51944 | -45012 | 7 | 143.3 | 0 |
| mesma config, consenso 90% | 1101 | 7.1 | 39.1% | -28.14 | 0.85 | 38169 | -30977 | 3 | 202.7 | 0 |
| mesma config, consenso 95% | 320 | 2.1 | 37.5% | -179.39 | 0.58 | 66008 | -57406 | 0 | 697.4 | 0 |
| mesma config, saída ligada | 2862 | 18.5 | 25.8% | -8.26 | 0.86 | 28947 | -23651 | 379 | 18.2 | 2565 |
| v1 (36 votos iguais, 80%, sempre posicionado) | 17661 | 113.9 | 30.1% | -7.44 | 0.83 | 132922 | -131343 | 2136 | 12.6 | 0 |

Alertas no teste com a configuração escolhida: SAIA DA OPERAÇÃO 8934 · POSSÍVEL REVERSÃO 4673.

### Por regime de mercado na entrada (teste, configuração escolhida)

| Regime | Operações | /dia | Acerto | Expectativa (US$) | Profit factor | Drawdown máx (US$) | Líquido (US$) | Falsos | Duração média (min) | Saídas |
|---|---|---|---|---|---|---|---|---|---|---|
| Forte alta | 135 | 0.9 | 37.8% | 19.26 | 1.19 | 3489 | 2600 | 0 | 137.9 | 0 |
| Alta moderada | 440 | 2.8 | 33.9% | -64.88 | 0.60 | 31073 | -28549 | 2 | 139.8 | 0 |
| Lateral | 228 | 1.5 | 39.9% | -13.53 | 0.93 | 12208 | -3086 | 0 | 151.3 | 0 |
| Baixa moderada | 392 | 2.5 | 38.8% | -16.82 | 0.89 | 15017 | -6594 | 3 | 154.9 | 0 |
| Forte baixa | 94 | 0.6 | 28.7% | -26.09 | 0.82 | 7943 | -2453 | 2 | 126.2 | 0 |
| Alta volatilidade | 248 | 1.6 | 37.9% | -24.78 | 0.86 | 10948 | -6145 | 0 | 133.3 | 0 |
| Mercado instável | 20 | 0.1 | 25.0% | -39.23 | 0.73 | 866 | -785 | 0 | 144.9 | 0 |

### Por horário de entrada, UTC (teste, configuração escolhida)

| Hora UTC | Operações | /dia | Acerto | Expectativa (US$) | Profit factor | Drawdown máx (US$) | Líquido (US$) | Falsos | Duração média (min) | Saídas |
|---|---|---|---|---|---|---|---|---|---|---|
| 00 h | 70 | 0.5 | 35.7% | -11.90 | 0.93 | 3152 | -833 | 0 | 147.7 | 0 |
| 01 h | 69 | 0.4 | 27.5% | -50.60 | 0.70 | 5033 | -3491 | 0 | 154.7 | 0 |
| 02 h | 60 | 0.4 | 38.3% | 33.31 | 1.22 | 2943 | 1999 | 0 | 176.6 | 0 |
| 03 h | 70 | 0.5 | 27.1% | -19.07 | 0.88 | 4177 | -1335 | 0 | 156.4 | 0 |
| 04 h | 57 | 0.4 | 42.1% | -6.85 | 0.95 | 3740 | -390 | 0 | 150.9 | 0 |
| 05 h | 56 | 0.4 | 48.2% | 22.72 | 1.21 | 1997 | 1272 | 0 | 147.5 | 0 |
| 06 h | 57 | 0.4 | 22.8% | 26.09 | 1.15 | 5132 | 1487 | 0 | 155.2 | 0 |
| 07 h | 69 | 0.4 | 37.7% | -24.40 | 0.85 | 5385 | -1684 | 0 | 152.3 | 0 |
| 08 h | 55 | 0.4 | 43.6% | 12.62 | 1.10 | 3167 | 694 | 0 | 138.6 | 0 |
| 09 h | 62 | 0.4 | 38.7% | -13.42 | 0.91 | 3187 | -832 | 0 | 166.5 | 0 |
| 10 h | 48 | 0.3 | 35.4% | -98.15 | 0.40 | 5340 | -4711 | 1 | 123.8 | 0 |
| 11 h | 56 | 0.4 | 41.1% | 27.96 | 1.17 | 4406 | 1566 | 0 | 131.4 | 0 |
| 12 h | 74 | 0.5 | 32.4% | -51.99 | 0.72 | 6330 | -3847 | 0 | 111.6 | 0 |
| 13 h | 93 | 0.6 | 34.4% | -105.42 | 0.56 | 12053 | -9804 | 0 | 112.8 | 0 |
| 14 h | 90 | 0.6 | 35.6% | -146.96 | 0.41 | 13227 | -13227 | 0 | 139.5 | 0 |
| 15 h | 80 | 0.5 | 46.3% | 25.65 | 1.16 | 4658 | 2052 | 0 | 145.3 | 0 |
| 16 h | 63 | 0.4 | 39.7% | -23.52 | 0.82 | 2792 | -1482 | 0 | 128.9 | 0 |
| 17 h | 62 | 0.4 | 35.5% | -62.38 | 0.53 | 4787 | -3867 | 0 | 116.6 | 0 |
| 18 h | 57 | 0.4 | 52.6% | 62.93 | 1.84 | 1231 | 3587 | 2 | 200.7 | 0 |
| 19 h | 53 | 0.3 | 30.2% | -60.14 | 0.55 | 4277 | -3187 | 1 | 158.2 | 0 |
| 20 h | 68 | 0.4 | 33.8% | -47.36 | 0.69 | 6625 | -3221 | 0 | 138.9 | 0 |
| 21 h | 54 | 0.3 | 38.9% | 1.72 | 1.01 | 2485 | 93 | 0 | 166.5 | 0 |
| 22 h | 78 | 0.5 | 30.8% | -48.19 | 0.66 | 5307 | -3759 | 3 | 119.7 | 0 |
| 23 h | 56 | 0.4 | 33.9% | -37.32 | 0.73 | 3108 | -2090 | 0 | 130.0 | 0 |

### Por nota na entrada (teste)

| Nota | Operações | /dia | Acerto | Expectativa (US$) | Profit factor | Drawdown máx (US$) | Líquido (US$) | Falsos | Duração média (min) | Saídas |
|---|---|---|---|---|---|---|---|---|---|---|
| A+ | 30 | 0.2 | 20.0% | -96.18 | 0.54 | 4565 | -2885 | 1 | 150.8 | 0 |
| A | 1527 | 9.9 | 36.9% | -27.59 | 0.82 | 49785 | -42126 | 6 | 143.2 | 0 |

## 5. Valores de produção

```
threshold=0.85 minGrade=A exitEnabled=false
adxLow=20.19 adxStrong=31.15 slopeStrong=1.306
gradeWinRate=A_PLUS=0.278, A=0.315, B=0.335, C=0.330
```

Tempo de execução: 31s.
