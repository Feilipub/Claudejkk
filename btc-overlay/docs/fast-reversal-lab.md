# Alerta de reversão rápida — laboratório

BTCUSDT, velas de 1 segundo da Binance. Escolha da regra: 2026-10-21 a 2026-11-12. Teste (lido uma vez): 2026-11-12 a 2026-12-04.

O alerta é **detecção**, não previsão: ele dispara quando o preço já devolveu, em poucos segundos, um múltiplo do movimento normal contra a corrida anterior. A pergunta medida é o que acontece depois, e quanto antes do fechamento do candle ele chega.

## Regra escolhida

Regra escolhida: depois de 2 min andando para um lado, o preço devolve em 10 s pelo menos 5× o movimento normal desse tempo. No teste foram 144 alertas (6.4 por dia). 60 s depois do alerta o preço estava mais longe na direção da reversão em 59.0% das vezes, com movimento médio de +7.69 (± 6.82). Em média a reversão NÃO continuou de forma mensurável depois do alerta: ele avisa que o preço está voltando rápido agora, não prevê o que vem depois. O alerta chega em média 32 s antes do fechamento do candle de 1 minuto; nesse fechamento o preço estava em média +3.70 (± 4.95) na direção da reversão em relação ao preço do alerta.

| Depois do alerta | Seguiu na direção da reversão | Movimento médio | ± |
|---|---|---|---|
| 15 s | 62.0% | +3.26 | 3.80 |
| 30 s | 60.4% | +5.70 | 3.84 |
| 60 s | 59.0% | +7.69 | 6.82 |
| 120 s | 54.9% | +7.81 | 8.42 |

No período de escolha a mesma regra teve 321 alertas, 58.7% e +7.96 em 60 s.

## Todas as regras testadas (período de escolha → teste, 60 s depois)

| Corrida | Devolução | Múltiplo | Fluxo | Alertas/dia (escolha) | Média 60 s (escolha) | Alertas (teste) | Seguiu (teste) | Média 60 s (teste) | ± |
|---|---|---|---|---|---|---|---|---|---|
| 120 s | 5 s | 2.0 | não | 363.0 | +5.24 | 9160 | 53.0% | +1.34 | 0.67 |
| 120 s | 5 s | 2.0 | sim | 352.8 | +5.05 | 8674 | 53.2% | +1.70 | 0.64 |
| 120 s | 5 s | 3.0 | não | 174.4 | +5.50 | 3445 | 52.9% | +1.60 | 1.12 |
| 120 s | 5 s | 3.0 | sim | 170.0 | +5.42 | 3249 | 53.1% | +2.15 | 1.02 |
| 120 s | 5 s | 4.0 | não | 76.5 | +5.88 | 1187 | 49.7% | +0.06 | 1.89 |
| 120 s | 5 s | 4.0 | sim | 74.7 | +5.95 | 1127 | 49.8% | -0.74 | 1.72 |
| 120 s | 5 s | 5.0 | não | 31.9 | +7.23 | 402 | 48.0% | -1.51 | 3.12 |
| 120 s | 5 s | 5.0 | sim | 31.2 | +7.61 | 385 | 48.3% | -1.37 | 3.20 |
| 120 s | 10 s | 2.0 | não | 302.6 | +4.91 | 7371 | 51.9% | +0.16 | 0.74 |
| 120 s | 10 s | 2.0 | sim | 288.6 | +5.02 | 6800 | 52.2% | +0.27 | 0.72 |
| 120 s | 10 s | 3.0 | não | 122.4 | +5.11 | 2352 | 51.5% | +1.45 | 1.24 |
| 120 s | 10 s | 3.0 | sim | 117.9 | +5.76 | 2183 | 51.7% | +1.36 | 1.17 |
| 120 s | 10 s | 4.0 | não | 43.3 | +6.18 | 623 | 48.7% | -1.36 | 2.92 |
| 120 s | 10 s | 4.0 | sim | 41.8 | +5.95 | 581 | 49.0% | -1.67 | 2.50 |
| 120 s | 10 s | 5.0 | não | 14.3 | +7.96 | 144 | 59.0% | +7.69 | 6.82 |
| 120 s | 10 s | 5.0 | sim | 13.8 | +7.76 | 137 | 58.4% | +4.20 | 6.96 |
| 120 s | 15 s | 2.0 | não | 263.7 | +4.54 | 6425 | 52.1% | +0.29 | 0.78 |
| 120 s | 15 s | 2.0 | sim | 248.2 | +4.76 | 5780 | 51.9% | +0.23 | 0.73 |
| 120 s | 15 s | 3.0 | não | 96.7 | +5.09 | 1787 | 50.0% | +0.07 | 1.51 |
| 120 s | 15 s | 3.0 | sim | 92.3 | +5.35 | 1623 | 49.8% | +0.81 | 1.31 |
| 120 s | 15 s | 4.0 | não | 30.8 | +6.32 | 410 | 53.2% | +3.50 | 2.94 |
| 120 s | 15 s | 4.0 | sim | 29.4 | +7.03 | 375 | 52.3% | +2.86 | 2.46 |
| 120 s | 15 s | 5.0 | não | 8.5 | +7.21 | 89 | 65.2% | +18.44 | 7.33 |
| 120 s | 15 s | 5.0 | sim | 8.0 | +7.00 | 82 | 64.6% | +12.07 | 6.26 |
| 120 s | 20 s | 2.0 | não | 239.8 | +4.68 | 5622 | 51.8% | +0.69 | 0.82 |
| 120 s | 20 s | 2.0 | sim | 223.5 | +4.82 | 4981 | 51.4% | +0.38 | 0.80 |
| 120 s | 20 s | 3.0 | não | 82.7 | +4.57 | 1469 | 50.1% | -1.50 | 1.48 |
| 120 s | 20 s | 3.0 | sim | 78.0 | +4.71 | 1318 | 50.3% | -0.61 | 1.34 |
| 120 s | 20 s | 4.0 | não | 23.4 | +6.57 | 328 | 53.4% | +4.33 | 3.13 |
| 120 s | 20 s | 4.0 | sim | 22.3 | +5.93 | 296 | 53.4% | +4.21 | 2.57 |
| 120 s | 20 s | 5.0 | não | 6.6 | +7.52 | 60 | 58.3% | +13.55 | 8.76 |
| 120 s | 20 s | 5.0 | sim | 6.3 | +7.07 | 54 | 57.4% | +8.17 | 8.47 |
| 300 s | 5 s | 2.0 | não | 350.4 | +5.10 | 8275 | 53.5% | +2.20 | 0.74 |
| 300 s | 5 s | 2.0 | sim | 340.4 | +4.86 | 7845 | 53.7% | +2.31 | 0.71 |
| 300 s | 5 s | 3.0 | não | 173.0 | +4.85 | 3214 | 53.9% | +2.94 | 1.25 |
| 300 s | 5 s | 3.0 | sim | 168.3 | +4.61 | 3038 | 54.3% | +4.14 | 1.14 |
| 300 s | 5 s | 4.0 | não | 81.9 | +4.50 | 1122 | 52.1% | +4.17 | 2.19 |
| 300 s | 5 s | 4.0 | sim | 79.6 | +4.77 | 1069 | 52.2% | +3.56 | 2.06 |
| 300 s | 5 s | 5.0 | não | 34.7 | +4.51 | 421 | 49.8% | +1.16 | 3.23 |
| 300 s | 5 s | 5.0 | sim | 33.6 | +5.58 | 403 | 50.7% | +1.92 | 3.29 |
| 300 s | 10 s | 2.0 | não | 285.3 | +4.73 | 6571 | 52.5% | +1.63 | 0.82 |
| 300 s | 10 s | 2.0 | sim | 272.3 | +4.68 | 6082 | 52.7% | +1.69 | 0.79 |
| 300 s | 10 s | 3.0 | não | 121.8 | +4.76 | 2166 | 53.3% | +4.60 | 1.45 |
| 300 s | 10 s | 3.0 | sim | 117.1 | +5.00 | 2004 | 53.5% | +4.27 | 1.29 |
| 300 s | 10 s | 4.0 | não | 44.6 | +4.69 | 625 | 50.9% | +0.59 | 2.98 |
| 300 s | 10 s | 4.0 | sim | 43.1 | +4.57 | 579 | 51.3% | +0.84 | 2.63 |
| 300 s | 10 s | 5.0 | não | 15.5 | +7.57 | 167 | 55.7% | +2.09 | 5.70 |
| 300 s | 10 s | 5.0 | sim | 15.0 | +7.69 | 163 | 55.8% | +1.52 | 5.91 |
| 300 s | 15 s | 2.0 | não | 249.2 | +4.61 | 5598 | 53.5% | +1.80 | 0.89 |
| 300 s | 15 s | 2.0 | sim | 233.6 | +4.75 | 5040 | 53.5% | +1.60 | 0.83 |
| 300 s | 15 s | 3.0 | não | 97.7 | +4.11 | 1692 | 52.4% | +1.59 | 1.67 |
| 300 s | 15 s | 3.0 | sim | 92.6 | +4.15 | 1535 | 52.0% | +1.42 | 1.38 |
| 300 s | 15 s | 4.0 | não | 31.1 | +5.37 | 435 | 53.2% | +1.93 | 2.74 |
| 300 s | 15 s | 4.0 | sim | 29.5 | +5.84 | 405 | 52.5% | +1.78 | 2.29 |
| 300 s | 15 s | 5.0 | não | 8.8 | +7.16 | 104 | 58.7% | +6.00 | 5.53 |
| 300 s | 15 s | 5.0 | sim | 8.3 | +6.89 | 96 | 60.4% | +3.58 | 4.64 |
| 300 s | 20 s | 2.0 | não | 223.6 | +4.59 | 4969 | 53.0% | +2.05 | 0.93 |
| 300 s | 20 s | 2.0 | sim | 207.9 | +4.68 | 4406 | 52.7% | +1.66 | 0.93 |
| 300 s | 20 s | 3.0 | não | 82.6 | +3.90 | 1383 | 51.8% | +0.11 | 1.70 |
| 300 s | 20 s | 3.0 | sim | 77.4 | +3.75 | 1240 | 51.9% | +0.96 | 1.64 |
| 300 s | 20 s | 4.0 | não | 23.6 | +5.67 | 338 | 51.2% | +1.02 | 3.13 |
| 300 s | 20 s | 4.0 | sim | 22.3 | +5.04 | 307 | 51.5% | +1.41 | 2.66 |
| 300 s | 20 s | 5.0 | não | 6.4 | +7.23 | 66 | 49.2% | -2.97 | 7.25 |
| 300 s | 20 s | 5.0 | sim | 6.0 | +7.21 | 58 | 50.9% | -4.75 | 7.49 |

A tabela inteira do teste está aqui por transparência; a regra do aplicativo foi escolhida só pela coluna de escolha.

Limites: preço e fluxo da Binance, não da corretora; nenhum custo entra nesta conta porque o alerta não é uma entrada; nada foi validado em aparelho.
