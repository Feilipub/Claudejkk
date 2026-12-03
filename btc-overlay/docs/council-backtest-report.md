# BTC Signal 4.0 — Backtest do conselho de 15 especialistas

Dados reais Binance BTCUSDT 1m, 2025-01-01 a 2026-12-02 (1009440 velas). Custo por operação: US$ 6.4 por 1 BTC (spread).
Decisão só em vela fechada. Livro de ofertas, open interest e liquidações não têm histórico público de 1 minuto: nesses dados o especialista 10 fica sempre indisponível e o 11 usa só o basis perpétuo-spot. XAUUSD não foi testado (sem histórico da corretora neste servidor).

## Acerto de cada especialista (chamada direcional avaliada 5 velas depois)

Acerto bruto = o preço andou a favor. Acerto líquido = andou a favor mais do que o custo de US$ 6.4. Expectativa em US$ por 1 BTC, já com custo.

| # | Especialista | Período | Chamadas | % das velas | Acerto bruto | Acerto líquido | Expectativa |
|---|---|---|---|---|---|---|---|
| 1 | Master Trend Scalper | Treino 2025 | 336605 | 64.0% | 48.7% | 45.2% | -7.89 |
| 1 | Master Trend Scalper | Validação 2026-S1 | 162560 | 62.4% | 47.2% | 42.9% | -7.98 |
| 1 | Master Trend Scalper | Teste 2026-S2 | 140048 | 62.7% | 47.5% | 41.6% | -7.36 |
| 2 | Momentum Specialist | Treino 2025 | 292737 | 55.7% | 49.8% | 46.4% | -6.35 |
| 2 | Momentum Specialist | Validação 2026-S1 | 144116 | 55.3% | 48.3% | 43.9% | -7.11 |
| 2 | Momentum Specialist | Teste 2026-S2 | 125043 | 56.0% | 48.8% | 43.0% | -6.70 |
| 3 | Order Flow Specialist | Treino 2025 | 358859 | 68.3% | 49.4% | 46.0% | -7.16 |
| 3 | Order Flow Specialist | Validação 2026-S1 | 175282 | 67.3% | 48.4% | 44.0% | -7.30 |
| 3 | Order Flow Specialist | Teste 2026-S2 | 152806 | 68.5% | 49.0% | 43.1% | -6.51 |
| 4 | Liquidity Hunter | Treino 2025 | 242571 | 46.2% | 50.4% | 47.3% | -5.07 |
| 4 | Liquidity Hunter | Validação 2026-S1 | 117995 | 45.3% | 50.0% | 45.9% | -5.83 |
| 4 | Liquidity Hunter | Teste 2026-S2 | 99989 | 44.8% | 50.5% | 45.2% | -5.09 |
| 5 | Price Action Expert | Treino 2025 | 224452 | 42.7% | 49.4% | 45.9% | -6.43 |
| 5 | Price Action Expert | Validação 2026-S1 | 108044 | 41.5% | 47.9% | 43.6% | -7.24 |
| 5 | Price Action Expert | Teste 2026-S2 | 95401 | 42.7% | 49.0% | 43.1% | -5.70 |
| 6 | Reversal Hunter | Treino 2025 | 31334 | 6.0% | 51.8% | 48.6% | -3.10 |
| 6 | Reversal Hunter | Validação 2026-S1 | 14939 | 5.7% | 54.6% | 50.7% | -0.97 |
| 6 | Reversal Hunter | Teste 2026-S2 | 13067 | 5.9% | 51.8% | 46.5% | -7.40 |
| 7 | Volatility Expert | Treino 2025 | 188183 | 35.8% | 48.9% | 45.6% | -7.22 |
| 7 | Volatility Expert | Validação 2026-S1 | 90380 | 34.7% | 47.4% | 43.2% | -7.94 |
| 7 | Volatility Expert | Teste 2026-S2 | 79646 | 35.7% | 48.0% | 42.4% | -7.01 |
| 8 | Volume Intelligence | Treino 2025 | 176200 | 33.5% | 48.2% | 45.0% | -8.23 |
| 8 | Volume Intelligence | Validação 2026-S1 | 81576 | 31.3% | 46.7% | 42.7% | -8.60 |
| 8 | Volume Intelligence | Teste 2026-S2 | 71135 | 31.9% | 46.9% | 41.8% | -7.98 |
| 9 | Breakout Specialist | Treino 2025 | 147443 | 28.1% | 48.7% | 44.9% | -8.31 |
| 9 | Breakout Specialist | Validação 2026-S1 | 65798 | 25.2% | 47.3% | 42.6% | -8.45 |
| 9 | Breakout Specialist | Teste 2026-S2 | 62196 | 27.9% | 47.6% | 40.9% | -7.01 |
| 10 | Market Maker Behavior Analyst | Treino 2025 | 0 | 0% | – | – | – |
| 10 | Market Maker Behavior Analyst | Validação 2026-S1 | 0 | 0% | – | – | – |
| 10 | Market Maker Behavior Analyst | Teste 2026-S2 | 0 | 0% | – | – | – |
| 11 | BTC Specialist | Treino 2025 | 198338 | 37.7% | 52.6% | 49.3% | -0.25 |
| 11 | BTC Specialist | Validação 2026-S1 | 96587 | 37.1% | 52.5% | 48.2% | -1.92 |
| 11 | BTC Specialist | Teste 2026-S2 | 83891 | 37.6% | 53.5% | 47.5% | -1.31 |
| 12 | Gold Specialist | Treino 2025 | 0 | 0% | – | – | – |
| 12 | Gold Specialist | Validação 2026-S1 | 0 | 0% | – | – | – |
| 12 | Gold Specialist | Teste 2026-S2 | 0 | 0% | – | – | – |

## Grade de configurações do conselho (escolha feita só com treino e validação)

| Configuração | Treino: ops | FL | Líquido | Validação: ops | FL | Líquido |
|---|---|---|---|---|---|---|
| limiar 40% · mín. 4 · stop 1.5 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 49422 | 0.91 | -239918 | 23084 | 0.87 | -134072 |
| limiar 40% · mín. 4 · stop 1.5 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 32854 | 0.95 | -98759 | 15408 | 0.92 | -68818 |
| limiar 40% · mín. 4 · stop 4.0 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 11268 | 0.91 | -144875 | 5196 | 0.94 | -39844 |
| limiar 40% · mín. 4 · stop 4.0 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 4735 | 0.97 | -29180 | 2293 | 0.89 | -42958 |
| limiar 40% · mín. 4 · stop 8.0 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 1582 | 1.04 | 22279 | 781 | 1.04 | 10724 |
| limiar 40% · mín. 4 · stop 8.0 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 521 | 1.09 | 24757 | 288 | 0.93 | -9336 |
| limiar 40% · mín. 6 · stop 1.5 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 36085 | 0.89 | -204182 | 16613 | 0.87 | -100693 |
| limiar 40% · mín. 6 · stop 1.5 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 26624 | 0.94 | -106201 | 12408 | 0.93 | -50823 |
| limiar 40% · mín. 6 · stop 4.0 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 10611 | 0.95 | -75107 | 4823 | 0.94 | -34699 |
| limiar 40% · mín. 6 · stop 4.0 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 4916 | 1.00 | -3633 | 2386 | 0.93 | -28986 |
| limiar 40% · mín. 6 · stop 8.0 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 1706 | 0.98 | -9494 | 662 | 1.09 | 20018 |
| limiar 40% · mín. 6 · stop 8.0 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 589 | 1.12 | 38771 | 361 | 0.81 | -36755 |
| limiar 40% · mín. 8 · stop 1.5 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 10278 | 0.87 | -70969 | 4688 | 0.82 | -40497 |
| limiar 40% · mín. 8 · stop 1.5 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 9320 | 0.93 | -43431 | 4286 | 0.87 | -31509 |
| limiar 40% · mín. 8 · stop 4.0 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 6401 | 0.94 | -51283 | 2881 | 0.84 | -57469 |
| limiar 40% · mín. 8 · stop 4.0 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 4046 | 0.93 | -51206 | 1819 | 0.83 | -53619 |
| limiar 40% · mín. 8 · stop 8.0 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 1787 | 0.94 | -34492 | 862 | 0.89 | -28970 |
| limiar 40% · mín. 8 · stop 8.0 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 884 | 0.92 | -30937 | 378 | 1.00 | 562 |
| limiar 60% · mín. 4 · stop 1.5 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 21454 | 0.88 | -134813 | 9826 | 0.84 | -73061 |
| limiar 60% · mín. 4 · stop 1.5 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 17759 | 0.94 | -75119 | 8240 | 0.89 | -50163 |
| limiar 60% · mín. 4 · stop 4.0 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 9241 | 0.91 | -119963 | 4108 | 0.92 | -41380 |
| limiar 60% · mín. 4 · stop 4.0 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 4966 | 0.95 | -43794 | 2147 | 0.93 | -25647 |
| limiar 60% · mín. 4 · stop 8.0 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 1880 | 1.03 | 16125 | 763 | 1.00 | 1216 |
| limiar 60% · mín. 4 · stop 8.0 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 674 | 1.06 | 20438 | 327 | 1.22 | 28889 |
| limiar 60% · mín. 6 · stop 1.5 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 21454 | 0.88 | -134813 | 9826 | 0.84 | -73061 |
| limiar 60% · mín. 6 · stop 1.5 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 17759 | 0.94 | -75119 | 8240 | 0.89 | -50163 |
| limiar 60% · mín. 6 · stop 4.0 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 9241 | 0.91 | -119963 | 4108 | 0.92 | -41380 |
| limiar 60% · mín. 6 · stop 4.0 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 4966 | 0.95 | -43794 | 2147 | 0.93 | -25647 |
| limiar 60% · mín. 6 · stop 8.0 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 1880 | 1.03 | 16125 | 763 | 1.00 | 1216 |
| limiar 60% · mín. 6 · stop 8.0 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 674 | 1.06 | 20438 | 327 | 1.22 | 28889 |
| limiar 60% · mín. 8 · stop 1.5 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 10278 | 0.87 | -70969 | 4688 | 0.82 | -40497 |
| limiar 60% · mín. 8 · stop 1.5 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 9320 | 0.93 | -43431 | 4286 | 0.87 | -31509 |
| limiar 60% · mín. 8 · stop 4.0 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 6401 | 0.94 | -51283 | 2881 | 0.84 | -57469 |
| limiar 60% · mín. 8 · stop 4.0 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 4046 | 0.93 | -51206 | 1819 | 0.83 | -53619 |
| limiar 60% · mín. 8 · stop 8.0 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 1787 | 0.94 | -34492 | 862 | 0.89 | -28970 |
| limiar 60% · mín. 8 · stop 8.0 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 884 | 0.92 | -30937 | 378 | 1.00 | 562 |
| limiar 75% · mín. 4 · stop 1.5 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 4787 | 0.85 | -40531 | 2180 | 0.82 | -19297 |
| limiar 75% · mín. 4 · stop 1.5 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 4563 | 0.90 | -29402 | 2094 | 0.87 | -15976 |
| limiar 75% · mín. 4 · stop 4.0 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 3750 | 0.92 | -42502 | 1687 | 0.77 | -50131 |
| limiar 75% · mín. 4 · stop 4.0 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 2738 | 0.91 | -46308 | 1290 | 0.81 | -41505 |
| limiar 75% · mín. 4 · stop 8.0 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 1622 | 0.95 | -23985 | 680 | 1.01 | 2536 |
| limiar 75% · mín. 4 · stop 8.0 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 861 | 1.00 | -1067 | 395 | 1.26 | 33357 |
| limiar 75% · mín. 6 · stop 1.5 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 4787 | 0.85 | -40531 | 2180 | 0.82 | -19297 |
| limiar 75% · mín. 6 · stop 1.5 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 4563 | 0.90 | -29402 | 2094 | 0.87 | -15976 |
| limiar 75% · mín. 6 · stop 4.0 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 3750 | 0.92 | -42502 | 1687 | 0.77 | -50131 |
| limiar 75% · mín. 6 · stop 4.0 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 2738 | 0.91 | -46308 | 1290 | 0.81 | -41505 |
| limiar 75% · mín. 6 · stop 8.0 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 1622 | 0.95 | -23985 | 680 | 1.01 | 2536 |
| limiar 75% · mín. 6 · stop 8.0 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 861 | 1.00 | -1067 | 395 | 1.26 | 33357 |
| limiar 75% · mín. 8 · stop 1.5 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 4787 | 0.85 | -40531 | 2180 | 0.82 | -19297 |
| limiar 75% · mín. 8 · stop 1.5 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 4563 | 0.90 | -29402 | 2094 | 0.87 | -15976 |
| limiar 75% · mín. 8 · stop 4.0 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 3750 | 0.92 | -42502 | 1687 | 0.77 | -50131 |
| limiar 75% · mín. 8 · stop 4.0 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 2738 | 0.91 | -46308 | 1290 | 0.81 | -41505 |
| limiar 75% · mín. 8 · stop 8.0 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 1622 | 0.95 | -23985 | 680 | 1.01 | 2536 |
| limiar 75% · mín. 8 · stop 8.0 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 861 | 1.00 | -1067 | 395 | 1.26 | 33357 |
| limiar 90% · mín. 4 · stop 1.5 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 12 | 0.68 | -286 | 4 | 0.00 | -373 |
| limiar 90% · mín. 4 · stop 1.5 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 12 | 0.39 | -727 | 4 | 0.00 | -373 |
| limiar 90% · mín. 4 · stop 4.0 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 12 | 1.51 | 879 | 4 | 2.58 | 542 |
| limiar 90% · mín. 4 · stop 4.0 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 12 | 1.87 | 1869 | 4 | 0.00 | -953 |
| limiar 90% · mín. 4 · stop 8.0 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 12 | 3.51 | 5160 | 4 | 0.00 | -1880 |
| limiar 90% · mín. 4 · stop 8.0 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 12 | 5.81 | 11269 | 4 | 0.00 | -1880 |
| limiar 90% · mín. 6 · stop 1.5 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 12 | 0.68 | -286 | 4 | 0.00 | -373 |
| limiar 90% · mín. 6 · stop 1.5 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 12 | 0.39 | -727 | 4 | 0.00 | -373 |
| limiar 90% · mín. 6 · stop 4.0 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 12 | 1.51 | 879 | 4 | 2.58 | 542 |
| limiar 90% · mín. 6 · stop 4.0 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 12 | 1.87 | 1869 | 4 | 0.00 | -953 |
| limiar 90% · mín. 6 · stop 8.0 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 12 | 3.51 | 5160 | 4 | 0.00 | -1880 |
| limiar 90% · mín. 6 · stop 8.0 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 12 | 5.81 | 11269 | 4 | 0.00 | -1880 |
| limiar 90% · mín. 8 · stop 1.5 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 12 | 0.68 | -286 | 4 | 0.00 | -373 |
| limiar 90% · mín. 8 · stop 1.5 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 12 | 0.39 | -727 | 4 | 0.00 | -373 |
| limiar 90% · mín. 8 · stop 4.0 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 12 | 1.51 | 879 | 4 | 2.58 | 542 |
| limiar 90% · mín. 8 · stop 4.0 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 12 | 1.87 | 1869 | 4 | 0.00 | -953 |
| limiar 90% · mín. 8 · stop 8.0 ATR · alvo 1.5R · sem confirmação dos 86 · sem saída do Exit Specialist | 12 | 3.51 | 5160 | 4 | 0.00 | -1880 |
| limiar 90% · mín. 8 · stop 8.0 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist | 12 | 5.81 | 11269 | 4 | 0.00 | -1880 |
| limiar 40% · mín. 4 · stop 1.5 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 354 | 0.71 | -8767 | 173 | 0.82 | -1885 |
| limiar 40% · mín. 4 · stop 1.5 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 353 | 0.72 | -10135 | 171 | 0.94 | -765 |
| limiar 40% · mín. 4 · stop 4.0 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 333 | 0.83 | -11802 | 162 | 1.28 | 6015 |
| limiar 40% · mín. 4 · stop 4.0 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 320 | 0.89 | -9136 | 159 | 1.21 | 5920 |
| limiar 40% · mín. 4 · stop 8.0 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 296 | 0.81 | -24166 | 149 | 1.01 | 245 |
| limiar 40% · mín. 4 · stop 8.0 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 268 | 0.92 | -10674 | 123 | 0.65 | -17475 |
| limiar 40% · mín. 6 · stop 1.5 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 189 | 0.72 | -4314 | 88 | 0.95 | -231 |
| limiar 40% · mín. 6 · stop 1.5 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 189 | 0.74 | -4753 | 88 | 1.03 | 189 |
| limiar 40% · mín. 6 · stop 4.0 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 187 | 0.94 | -2108 | 87 | 1.01 | 113 |
| limiar 40% · mín. 6 · stop 4.0 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 183 | 0.96 | -1858 | 87 | 1.04 | 612 |
| limiar 40% · mín. 6 · stop 8.0 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 172 | 0.78 | -15310 | 83 | 0.94 | -1511 |
| limiar 40% · mín. 6 · stop 8.0 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 160 | 0.82 | -14254 | 75 | 0.68 | -9368 |
| limiar 40% · mín. 8 · stop 1.5 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 14 | 0.46 | -569 | 9 | 3.57 | 955 |
| limiar 40% · mín. 8 · stop 1.5 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 14 | 0.43 | -692 | 9 | 1.78 | 627 |
| limiar 40% · mín. 8 · stop 4.0 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 14 | 0.42 | -1610 | 9 | 2.57 | 1929 |
| limiar 40% · mín. 8 · stop 4.0 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 14 | 0.22 | -2633 | 9 | 2.59 | 2875 |
| limiar 40% · mín. 8 · stop 8.0 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 14 | 0.83 | -793 | 9 | 2.30 | 3425 |
| limiar 40% · mín. 8 · stop 8.0 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 14 | 0.33 | -4334 | 8 | 0.48 | -2690 |
| limiar 60% · mín. 4 · stop 1.5 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 46 | 0.50 | -1896 | 33 | 1.52 | 858 |
| limiar 60% · mín. 4 · stop 1.5 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 46 | 0.70 | -1225 | 33 | 1.11 | 282 |
| limiar 60% · mín. 4 · stop 4.0 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 46 | 1.22 | 1573 | 33 | 1.57 | 2396 |
| limiar 60% · mín. 4 · stop 4.0 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 46 | 1.61 | 5224 | 33 | 1.60 | 3433 |
| limiar 60% · mín. 4 · stop 8.0 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 45 | 1.85 | 9771 | 33 | 1.34 | 3128 |
| limiar 60% · mín. 4 · stop 8.0 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 43 | 1.16 | 2764 | 30 | 0.36 | -8878 |
| limiar 60% · mín. 6 · stop 1.5 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 46 | 0.50 | -1896 | 33 | 1.52 | 858 |
| limiar 60% · mín. 6 · stop 1.5 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 46 | 0.70 | -1225 | 33 | 1.11 | 282 |
| limiar 60% · mín. 6 · stop 4.0 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 46 | 1.22 | 1573 | 33 | 1.57 | 2396 |
| limiar 60% · mín. 6 · stop 4.0 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 46 | 1.61 | 5224 | 33 | 1.60 | 3433 |
| limiar 60% · mín. 6 · stop 8.0 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 45 | 1.85 | 9771 | 33 | 1.34 | 3128 |
| limiar 60% · mín. 6 · stop 8.0 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 43 | 1.16 | 2764 | 30 | 0.36 | -8878 |
| limiar 60% · mín. 8 · stop 1.5 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 14 | 0.46 | -569 | 9 | 3.57 | 955 |
| limiar 60% · mín. 8 · stop 1.5 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 14 | 0.43 | -692 | 9 | 1.78 | 627 |
| limiar 60% · mín. 8 · stop 4.0 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 14 | 0.42 | -1610 | 9 | 2.57 | 1929 |
| limiar 60% · mín. 8 · stop 4.0 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 14 | 0.22 | -2633 | 9 | 2.59 | 2875 |
| limiar 60% · mín. 8 · stop 8.0 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 14 | 0.83 | -793 | 9 | 2.30 | 3425 |
| limiar 60% · mín. 8 · stop 8.0 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 14 | 0.33 | -4334 | 8 | 0.48 | -2690 |
| limiar 75% · mín. 4 · stop 1.5 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 1 | 0.00 | -55 | 1 | 0.00 | -71 |
| limiar 75% · mín. 4 · stop 1.5 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 1 | 0.00 | -55 | 1 | 0.00 | -71 |
| limiar 75% · mín. 4 · stop 4.0 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 1 | 0.00 | -136 | 1 | NaN | 250 |
| limiar 75% · mín. 4 · stop 4.0 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 1 | 0.00 | -136 | 1 | NaN | 507 |
| limiar 75% · mín. 4 · stop 8.0 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 1 | 0.00 | -265 | 1 | NaN | 507 |
| limiar 75% · mín. 4 · stop 8.0 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 1 | 0.00 | -265 | 1 | NaN | 1019 |
| limiar 75% · mín. 6 · stop 1.5 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 1 | 0.00 | -55 | 1 | 0.00 | -71 |
| limiar 75% · mín. 6 · stop 1.5 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 1 | 0.00 | -55 | 1 | 0.00 | -71 |
| limiar 75% · mín. 6 · stop 4.0 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 1 | 0.00 | -136 | 1 | NaN | 250 |
| limiar 75% · mín. 6 · stop 4.0 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 1 | 0.00 | -136 | 1 | NaN | 507 |
| limiar 75% · mín. 6 · stop 8.0 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 1 | 0.00 | -265 | 1 | NaN | 507 |
| limiar 75% · mín. 6 · stop 8.0 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 1 | 0.00 | -265 | 1 | NaN | 1019 |
| limiar 75% · mín. 8 · stop 1.5 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 1 | 0.00 | -55 | 1 | 0.00 | -71 |
| limiar 75% · mín. 8 · stop 1.5 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 1 | 0.00 | -55 | 1 | 0.00 | -71 |
| limiar 75% · mín. 8 · stop 4.0 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 1 | 0.00 | -136 | 1 | NaN | 250 |
| limiar 75% · mín. 8 · stop 4.0 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 1 | 0.00 | -136 | 1 | NaN | 507 |
| limiar 75% · mín. 8 · stop 8.0 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 1 | 0.00 | -265 | 1 | NaN | 507 |
| limiar 75% · mín. 8 · stop 8.0 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 1 | 0.00 | -265 | 1 | NaN | 1019 |
| limiar 90% · mín. 4 · stop 1.5 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 0 | NaN | 0 | 0 | NaN | 0 |
| limiar 90% · mín. 4 · stop 1.5 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 0 | NaN | 0 | 0 | NaN | 0 |
| limiar 90% · mín. 4 · stop 4.0 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 0 | NaN | 0 | 0 | NaN | 0 |
| limiar 90% · mín. 4 · stop 4.0 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 0 | NaN | 0 | 0 | NaN | 0 |
| limiar 90% · mín. 4 · stop 8.0 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 0 | NaN | 0 | 0 | NaN | 0 |
| limiar 90% · mín. 4 · stop 8.0 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 0 | NaN | 0 | 0 | NaN | 0 |
| limiar 90% · mín. 6 · stop 1.5 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 0 | NaN | 0 | 0 | NaN | 0 |
| limiar 90% · mín. 6 · stop 1.5 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 0 | NaN | 0 | 0 | NaN | 0 |
| limiar 90% · mín. 6 · stop 4.0 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 0 | NaN | 0 | 0 | NaN | 0 |
| limiar 90% · mín. 6 · stop 4.0 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 0 | NaN | 0 | 0 | NaN | 0 |
| limiar 90% · mín. 6 · stop 8.0 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 0 | NaN | 0 | 0 | NaN | 0 |
| limiar 90% · mín. 6 · stop 8.0 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 0 | NaN | 0 | 0 | NaN | 0 |
| limiar 90% · mín. 8 · stop 1.5 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 0 | NaN | 0 | 0 | NaN | 0 |
| limiar 90% · mín. 8 · stop 1.5 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 0 | NaN | 0 | 0 | NaN | 0 |
| limiar 90% · mín. 8 · stop 4.0 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 0 | NaN | 0 | 0 | NaN | 0 |
| limiar 90% · mín. 8 · stop 4.0 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 0 | NaN | 0 | 0 | NaN | 0 |
| limiar 90% · mín. 8 · stop 8.0 ATR · alvo 1.5R · com confirmação dos 86 · sem saída do Exit Specialist | 0 | NaN | 0 | 0 | NaN | 0 |
| limiar 90% · mín. 8 · stop 8.0 ATR · alvo 3.0R · com confirmação dos 86 · sem saída do Exit Specialist | 0 | NaN | 0 | 0 | NaN | 0 |
| limiar 40% · mín. 4 · stop 4.0 ATR · alvo 1.5R · com confirmação dos 86 · com saída do Exit Specialist | 353 | 0.75 | -8903 | 171 | 1.11 | 1400 |
| limiar 40% · mín. 4 · stop 4.0 ATR · alvo 3.0R · com confirmação dos 86 · com saída do Exit Specialist | 352 | 0.84 | -5928 | 171 | 1.21 | 2669 |
| limiar 40% · mín. 4 · stop 8.0 ATR · alvo 1.5R · com confirmação dos 86 · com saída do Exit Specialist | 352 | 0.84 | -5999 | 171 | 1.21 | 2733 |
| limiar 40% · mín. 4 · stop 8.0 ATR · alvo 3.0R · com confirmação dos 86 · com saída do Exit Specialist | 352 | 0.84 | -5907 | 171 | 1.18 | 2242 |

**Escolhida (melhor fator de lucro mínimo entre treino e validação, com ≥ 100 operações em cada): limiar 60% · mín. 4 · stop 8.0 ATR · alvo 3.0R · sem confirmação dos 86 · sem saída do Exit Specialist.**

## Resultado da configuração escolhida

| Período | Operações | Por dia | Acerto | Fator de lucro | Líquido US$/BTC | Rebaixamento máx. | Duração média (velas) |
|---|---|---|---|---|---|---|---|
| Treino 2025 | 674 | 1.8 | 24.5% | 1.06 | 20438 | 30629 | 760.0 |
| Validação 2026-S1 | 327 | 1.8 | 27.8% | 1.22 | 28889 | 8597 | 777.4 |
| Teste 2026-S2 (fora da amostra) | 280 | 1.8 | 29.6% | 1.14 | 14005 | 13537 | 774.4 |

Saídas no teste: stop 197, alvo 82, fim do período 1.
