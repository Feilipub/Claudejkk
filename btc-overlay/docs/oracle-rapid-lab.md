# BTC Signal 5.3 — Laboratório de decisão rápida (dentro da vela)

Dados reais BTCUSDT da Binance em candles de 1 segundo, de 2026-11-23 00:00 a 2026-11-27 23:59 UTC (5.0 dias, dentro do período de teste: as tabelas de calibração não viram esses dias). A cada 10 segundos o candle M1 em formação é remontado, os indicadores e os 40 especialistas são recalculados sobre ele e o Oráculo decide, como no aplicativo. Custo de US$ 6.4 por operação.

Limites desta medição: leituras a cada 10 s (o aplicativo recebe cerca de uma a cada 2 s); sem livro de ofertas nem futuros intravela (não há histórico); o veto de risco por spread não é simulado; a entrada é pelo preço da leitura, sem atraso de execução manual.

| Nível | Operações | Por dia | Acerto líquido | Profit factor | Expectativa | Lucro líquido | Drawdown máx. | Maior sequência de perdas | Saiu no alvo | Saiu no stop | Saiu por reversão | Saiu por tempo | Candles médios |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Referência 5.2 | 1346 | 269.2 | 46.9% | 0.77 | -7.82 | -10522 | 10651 | 11 | 47% | 50% | 2% | 1% | 2.7 |
| Referência 5.2 · custo +US$ 2 | 1346 | 269.2 | 46.9% | 0.72 | -9.82 | -13214 | 13236 | 11 | 47% | 50% | 2% | 1% | 2.7 |
| Referência 5.2 · antes do custo | 1346 | 269.2 | 47.0% | 0.95 | -1.42 | -1908 | 3857 | 11 | 47% | 50% | 2% | 1% | 2.7 |
| Agressivo | 2202 | 440.4 | 45.4% | 0.76 | -7.91 | -17412 | 17480 | 10 | 45% | 39% | 15% | 0% | 2.3 |
| Agressivo · custo +US$ 2 | 2202 | 440.4 | 45.4% | 0.70 | -9.91 | -21816 | 21840 | 10 | 45% | 39% | 15% | 0% | 2.3 |
| Agressivo · antes do custo | 2202 | 440.4 | 45.6% | 0.95 | -1.51 | -3319 | 4690 | 10 | 45% | 39% | 15% | 0% | 2.3 |
| Muito agressivo | 2784 | 556.8 | 42.6% | 0.76 | -6.97 | -19401 | 19445 | 12 | 42% | 27% | 32% | 0% | 1.9 |
| Muito agressivo · custo +US$ 2 | 2784 | 556.8 | 42.3% | 0.71 | -8.97 | -24969 | 24976 | 12 | 42% | 27% | 32% | 0% | 1.9 |
| Muito agressivo · antes do custo | 2784 | 556.8 | 43.5% | 0.98 | -0.57 | -1584 | 3747 | 12 | 42% | 27% | 32% | 0% | 1.9 |
| Ultra agressivo | 3027 | 605.4 | 40.0% | 0.74 | -7.23 | -21877 | 21897 | 15 | 39% | 20% | 41% | 0% | 1.7 |
| Ultra agressivo · custo +US$ 2 | 3027 | 605.4 | 39.8% | 0.68 | -9.23 | -27931 | 27939 | 15 | 39% | 20% | 41% | 0% | 1.7 |
| Ultra agressivo · antes do custo | 3027 | 605.4 | 41.3% | 0.97 | -0.83 | -2504 | 4365 | 15 | 39% | 20% | 41% | 0% | 1.7 |

## Velocidade de emissão

Segundo do candle em que o comando de entrada saiu (60 = só no fechamento). "Antecipação" compara com a Referência 5.2: para cada entrada do nível, procura-se a entrada da Referência para o mesmo lado nos 3 minutos seguintes e mede-se quantos segundos antes o nível falou e a diferença de preço a favor (positivo = entrou melhor que a Referência).

| Nível | Entradas | Segundo médio da entrada | Entradas antes do fechamento | Com par na Referência | Antecipação média (s) | Preço a favor (US$, média) | Sem par (só o nível viu) | Acerto líquido das sem par |
|---|---|---|---|---|---|---|---|---|
| Referência 5.2 | 1346 | 60 | 0% | 1346 | 0 | 0.00 | 0 | 0.0% |
| Agressivo | 2202 | 46 | 57% | 1361 | 45 | 23.56 | 841 | 23.4% |
| Muito agressivo | 2784 | 38 | 73% | 1384 | 64 | 37.04 | 1400 | 21.4% |
| Ultra agressivo | 3027 | 39 | 73% | 1350 | 71 | 42.32 | 1677 | 19.2% |

## Entradas intravela contra entradas no fechamento, dentro de cada nível

| Nível · momento da entrada | Operações | Por dia | Acerto líquido | Profit factor | Expectativa | Lucro líquido | Drawdown máx. | Maior sequência de perdas | Saiu no alvo | Saiu no stop | Saiu por reversão | Saiu por tempo | Candles médios |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Agressivo · antes do fechamento | 1250 | 250.0 | 45.6% | 0.75 | -7.98 | -9975 | 10389 | 13 | 45% | 40% | 14% | 0% | 2.1 |
| Agressivo · no fechamento | 952 | 190.4 | 45.2% | 0.76 | -7.81 | -7437 | 7638 | 11 | 45% | 38% | 17% | 0% | 2.5 |
| Muito agressivo · antes do fechamento | 2045 | 409.0 | 43.2% | 0.78 | -6.37 | -13029 | 13054 | 15 | 42% | 28% | 30% | 0% | 1.8 |
| Muito agressivo · no fechamento | 739 | 147.8 | 41.0% | 0.70 | -8.62 | -6372 | 7415 | 10 | 40% | 23% | 37% | 0% | 2.1 |
| Ultra agressivo · antes do fechamento | 2197 | 439.4 | 40.4% | 0.77 | -6.35 | -13952 | 13964 | 14 | 39% | 21% | 39% | 0% | 1.6 |
| Ultra agressivo · no fechamento | 830 | 166.0 | 38.9% | 0.66 | -9.55 | -7925 | 8535 | 11 | 38% | 15% | 47% | 0% | 2.0 |

Leitura: mais operações por dia não é melhoria. O que importa é a expectativa e o profit factor depois do custo; a antecipação só vale se o "preço a favor" for maior que o que se perde nas entradas que a Referência nunca confirmou.
