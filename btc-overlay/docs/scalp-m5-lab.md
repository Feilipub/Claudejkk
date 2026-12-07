# Scalp de 30 segundos — laboratório da mesa de especialistas

Gerado por `Scalp30LabKt` em dados reais de BTCUSDT da Binance em barras de 1 segundo (2026-10-21 a 2026-12-04, 777600 segundos, 0 faltando). Um sinal no fechamento de cada candle de 1 minuto: 12953 candles.
**Escolha:** 2026-10-21 a 2026-11-12. **Teste (fora da amostra):** 2026-11-12 a 2026-12-04, lido uma única vez. Barras de 5 s; um sinal a cada candle de 5 min. Entrada 5 s depois do sinal, saída 300 s depois da entrada. Custo de ida e volta: 6.40 por unidade.
Cada leitura usa só segundos já fechados; o resultado vem dos segundos seguintes (sem olhar o futuro, sem redesenho).

## 1. Os 33 especialistas, um por um

"Segue" ou "vai contra" e o peso foram decididos na escolha. Peso = vantagem sobre 50% em pontos percentuais, só quando passa de 2 erros-padrão com 500 leituras ou mais; senão o especialista fica no banco (peso 0).

| Especialista | Grupo | Orientação | Acerto (escolha) | Leituras | Peso | Acerto (teste) | ± erro | Movimento a favor (teste) | Leituras |
|---|---|---|---|---|---|---|---|---|---|
| Impulso 1 s | Impulso | segue | 50.54% | 4529 | banco | 49.79% | 0.67% | -0.49 | 5567 |
| Impulso 3 s | Impulso | segue | 50.39% | 5438 | banco | 49.52% | 0.63% | -0.92 | 6222 |
| Impulso 5 s | Impulso | vai contra | 50.02% | 5792 | banco | 50.47% | 0.63% | +0.05 | 6358 |
| Impulso 10 s | Impulso | vai contra | 50.38% | 6128 | banco | 50.63% | 0.62% | -1.48 | 6437 |
| Impulso 15 s | Impulso | vai contra | 50.83% | 6268 | banco | 50.27% | 0.62% | -3.11 | 6447 |
| Impulso 30 s | Impulso | vai contra | 51.41% | 6407 | 1.41 | 50.04% | 0.62% | -2.70 | 6467 |
| Impulso 1 min | Impulso | vai contra | 51.12% | 6442 | banco | 51.53% | 0.62% | -0.75 | 6470 |
| Impulso 2 min | Impulso | vai contra | 51.39% | 6461 | 1.39 | 51.78% | 0.62% | +1.58 | 6472 |
| Impulso 5 min | Impulso | vai contra | 52.08% | 6457 | 2.08 | 52.13% | 0.62% | +0.96 | 6468 |
| Fluxo 5 s | Fluxo | segue | 50.26% | 6463 | banco | 49.30% | 0.62% | -0.73 | 6473 |
| Fluxo 10 s | Fluxo | vai contra | 50.38% | 6463 | banco | 51.61% | 0.62% | +2.05 | 6473 |
| Fluxo 15 s | Fluxo | segue | 50.43% | 6463 | banco | 47.57% | 0.62% | -2.05 | 6473 |
| Fluxo 30 s | Fluxo | segue | 50.21% | 6463 | banco | 47.72% | 0.62% | -4.09 | 6473 |
| Fluxo 1 min | Fluxo | vai contra | 50.49% | 6463 | banco | 51.71% | 0.62% | +2.21 | 6473 |
| Fluxo 2 min | Fluxo | vai contra | 50.95% | 6463 | banco | 51.99% | 0.62% | +3.57 | 6473 |
| Fluxo 5 min | Fluxo | vai contra | 51.06% | 6463 | banco | 52.03% | 0.62% | +3.01 | 6473 |
| Aceleração 5 s | Aceleração | vai contra | 50.24% | 6294 | banco | 49.74% | 0.62% | +1.75 | 6457 |
| Aceleração 15 s | Aceleração | vai contra | 50.34% | 6432 | banco | 50.10% | 0.62% | -0.57 | 6471 |
| Aceleração 30 s | Aceleração | vai contra | 51.31% | 6457 | 1.31 | 50.21% | 0.62% | -0.18 | 6473 |
| Estouro de volume 10 s | Volume | vai contra | 52.00% | 575 | banco | 49.45% | 2.13% | -7.02 | 550 |
| Estouro de volume 30 s | Volume | vai contra | 56.76% | 481 | banco | 49.17% | 2.28% | -5.81 | 482 |
| Absorção 10 s | Volume | segue | 51.22% | 984 | banco | 45.45% | 1.73% | -8.94 | 825 |
| Absorção 30 s | Volume | vai contra | 50.23% | 661 | banco | 58.53% | 1.97% | +14.41 | 627 |
| Posição na faixa 1 min | Faixa | vai contra | 51.43% | 6463 | 1.43 | 50.69% | 0.62% | -2.07 | 6473 |
| Posição na faixa 5 min | Faixa | vai contra | 51.56% | 6463 | 1.56 | 52.14% | 0.62% | +0.86 | 6473 |
| Distância do preço médio 1 min | Faixa | vai contra | 51.34% | 6463 | 1.34 | 50.29% | 0.62% | -2.28 | 6473 |
| Distância do preço médio 5 min | Faixa | vai contra | 51.94% | 6463 | 1.94 | 52.00% | 0.62% | +0.73 | 6473 |
| Corpo do candle | Candle M1 | vai contra | 51.12% | 6442 | banco | 51.53% | 0.62% | -0.75 | 6470 |
| Pavio do candle | Candle M1 | vai contra | 50.58% | 6087 | banco | 51.14% | 0.63% | +2.74 | 6343 |
| Sequência de 3 candles | Candle M1 | vai contra | 52.66% | 1521 | 2.66 | 57.21% | 1.31% | +8.11 | 1428 |
| Engolfo | Candle M1 | vai contra | 51.03% | 1605 | banco | 48.82% | 1.23% | -6.75 | 1653 |
| Fechamento do candle | Candle M1 | segue | 50.07% | 3014 | banco | 50.99% | 0.87% | +1.18 | 3281 |
| Esticão | Faixa | vai contra | 52.00% | 125 | banco | 58.06% | 6.27% | -10.72 | 62 |

## 2. A mesa: soma dos lados com peso

| Força do placar | Acerto (escolha) | Sinais | Acerto (teste) | ± erro | A favor antes do custo | ± erro | Depois do custo | Sinais |
|---|---|---|---|---|---|---|---|---|
| fraco | 50.61% | 2130 | 51.13% | 1.07% | +1.70 | 2.68 | -4.70 | 2173 |
| médio | 53.69% | 1624 | 52.10% | 1.21% | +4.71 | 3.14 | -1.69 | 1714 |
| forte | 52.16% | 2709 | 52.44% | 0.98% | -2.98 | 3.15 | -9.38 | 2586 |
| **todos** | 52.03% | 6463 | 51.91% | 0.62% | +0.63 | 1.76 | -5.77 | 6473 |

Comparação no teste: maioria simples dos especialistas (sem peso, sem orientação) 47.85% e -2.03; comprar sempre 47.74% e -4.26.

## 3. Atraso entre o sinal e a entrada (teste)

| Atraso | Acerto | A favor antes do custo |
|---|---|---|
| 0 s | 51.98% | +1.14 |
| 1 s | 51.91% | +0.63 |
| 2 s | 51.70% | +1.03 |
| 3 s | 51.24% | +1.08 |
| 4 s | 51.50% | +1.42 |
| 5 s | 51.87% | +1.73 |
| 6 s | 51.52% | +2.06 |

## 4. Existe algum recorte que pague o custo? Volatilidade × força

Volatilidade = desvio dos movimentos de 5 s nos 25 minutos anteriores, em quintos definidos na escolha. A favor antes do custo (± erro), escolha → teste.

| Volatilidade | Força | Escolha | Sinais | Teste | ± | Depois do custo (teste) | Sinais |
|---|---|---|---|---|---|---|---|
| 1º quinto (mais parado) | todas | -0.50 | 1295 | -7.10 | 3.91 | -13.50 | 109 |
| 1º quinto (mais parado) | forte | -2.56 | 564 | +0.80 | 4.96 | -5.60 | 53 |
| 2º quinto | todas | -0.12 | 1295 | -2.83 | 3.42 | -9.23 | 399 |
| 2º quinto | forte | +0.42 | 564 | -3.58 | 5.91 | -9.98 | 145 |
| 3º quinto | todas | +1.79 | 1295 | +1.92 | 2.25 | -4.48 | 971 |
| 3º quinto | forte | +2.95 | 546 | -0.39 | 3.77 | -6.79 | 373 |
| 4º quinto | todas | +0.46 | 1295 | -0.87 | 2.01 | -7.27 | 1968 |
| 4º quinto | forte | -0.15 | 528 | -0.79 | 3.33 | -7.19 | 807 |
| 5º quinto (mais agitado) | todas | +5.26 | 1296 | +1.92 | 3.41 | -4.48 | 3030 |
| 5º quinto (mais agitado) | forte | +2.41 | 511 | -5.34 | 6.22 | -11.74 | 1209 |

## Veredito

9 de 33 especialistas mostraram vantagem no período de escolha e pesam na decisão. No teste, entrando 5 s depois do sinal e saindo 300 s depois, a mesa acertou 51.91% (± 0.62%) de 6473 sinais e ganhou em média +0.63 (± 1.76) por unidade antes do custo. O custo de ida e volta considerado é 6.40: depois dele o resultado médio é -5.77 por operação. O acerto fica um pouco acima da metade, mas o ganho médio não se distingue de zero e NÃO paga o custo: operar todo candle perde dinheiro. O preço anda em média 87.49 em 300 segundos.

Limites: um único período; preço da Binance, não o da sua corretora; o custo real depende do spread no momento; saída sempre em 300 s, sem stop.
