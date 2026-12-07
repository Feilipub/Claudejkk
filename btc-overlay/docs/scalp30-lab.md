# Scalp de 30 segundos — laboratório da mesa de especialistas

Gerado por `Scalp30LabKt` em dados reais de BTCUSDT da Binance em barras de 1 segundo (2026-10-21 a 2026-12-04, 3888000 segundos, 0 faltando). Um sinal no fechamento de cada candle de 1 minuto: 64794 candles.
**Escolha:** 2026-10-21 a 2026-11-12. **Teste (fora da amostra):** 2026-11-12 a 2026-12-04, lido uma única vez. Barras de 1 s; um sinal a cada candle de 1 min. Entrada 2 s depois do sinal, saída 30 s depois da entrada. Custo de ida e volta: 6.40 por unidade.
Cada leitura usa só segundos já fechados; o resultado vem dos segundos seguintes (sem olhar o futuro, sem redesenho).

## 1. Os 33 especialistas, um por um

"Segue" ou "vai contra" e o peso foram decididos na escolha. Peso = vantagem sobre 50% em pontos percentuais, só quando passa de 2 erros-padrão com 500 leituras ou mais; senão o especialista fica no banco (peso 0).

| Especialista | Grupo | Orientação | Acerto (escolha) | Leituras | Peso | Acerto (teste) | ± erro | Movimento a favor (teste) | Leituras |
|---|---|---|---|---|---|---|---|---|---|
| Impulso 1 s | Impulso | segue | 52.44% | 15405 | 2.44 | 50.83% | 0.36% | +0.36 | 19355 |
| Impulso 3 s | Impulso | segue | 53.24% | 19653 | 3.24 | 50.71% | 0.31% | +0.76 | 25887 |
| Impulso 5 s | Impulso | segue | 54.03% | 21431 | 4.03 | 50.77% | 0.30% | +0.77 | 28013 |
| Impulso 10 s | Impulso | segue | 53.46% | 24160 | 3.46 | 50.38% | 0.29% | +0.69 | 30166 |
| Impulso 15 s | Impulso | segue | 53.24% | 25666 | 3.24 | 50.13% | 0.28% | +0.80 | 31002 |
| Impulso 30 s | Impulso | segue | 53.02% | 27625 | 3.02 | 50.05% | 0.28% | +0.36 | 31734 |
| Impulso 1 min | Impulso | segue | 51.76% | 28870 | 1.76 | 50.85% | 0.28% | +1.17 | 31981 |
| Impulso 2 min | Impulso | segue | 50.30% | 29495 | banco | 49.51% | 0.28% | +0.47 | 32043 |
| Impulso 5 min | Impulso | vai contra | 50.16% | 29746 | banco | 51.04% | 0.28% | -0.37 | 32063 |
| Fluxo 5 s | Fluxo | segue | 52.78% | 29771 | 2.78 | 50.89% | 0.28% | +0.49 | 32047 |
| Fluxo 10 s | Fluxo | segue | 52.95% | 29808 | 2.95 | 50.90% | 0.28% | +0.84 | 32076 |
| Fluxo 15 s | Fluxo | segue | 52.66% | 29808 | 2.66 | 50.54% | 0.28% | +0.64 | 32077 |
| Fluxo 30 s | Fluxo | segue | 52.40% | 29808 | 2.40 | 50.01% | 0.28% | +0.16 | 32078 |
| Fluxo 1 min | Fluxo | segue | 51.25% | 29808 | 1.25 | 50.11% | 0.28% | +0.40 | 32078 |
| Fluxo 2 min | Fluxo | segue | 50.97% | 29808 | 0.97 | 49.11% | 0.28% | -0.15 | 32078 |
| Fluxo 5 min | Fluxo | segue | 50.05% | 29808 | banco | 49.13% | 0.28% | -0.26 | 32078 |
| Aceleração 5 s | Aceleração | segue | 51.34% | 26722 | 1.34 | 50.57% | 0.28% | +0.16 | 31006 |
| Aceleração 15 s | Aceleração | segue | 51.26% | 28687 | 1.26 | 50.12% | 0.28% | +0.69 | 31916 |
| Aceleração 30 s | Aceleração | segue | 51.15% | 29347 | 1.15 | 49.52% | 0.28% | -0.05 | 32049 |
| Estouro de volume 10 s | Volume | segue | 53.69% | 3226 | 3.69 | 49.86% | 0.88% | +2.63 | 3255 |
| Estouro de volume 30 s | Volume | segue | 51.59% | 2805 | banco | 48.31% | 0.94% | +2.62 | 2844 |
| Absorção 10 s | Volume | segue | 51.18% | 8040 | 1.18 | 50.58% | 0.66% | -0.05 | 5710 |
| Absorção 30 s | Volume | segue | 50.74% | 5035 | banco | 49.48% | 0.76% | -0.22 | 4361 |
| Posição na faixa 1 min | Faixa | segue | 52.50% | 29786 | 2.50 | 50.92% | 0.28% | +1.13 | 32073 |
| Posição na faixa 5 min | Faixa | segue | 50.26% | 29807 | banco | 49.19% | 0.28% | +0.10 | 32077 |
| Distância do preço médio 1 min | Faixa | segue | 52.92% | 29808 | 2.92 | 50.78% | 0.28% | +0.93 | 32078 |
| Distância do preço médio 5 min | Faixa | segue | 50.45% | 29808 | banco | 49.45% | 0.28% | +0.27 | 32078 |
| Corpo do candle | Candle M1 | segue | 51.76% | 28870 | 1.76 | 50.85% | 0.28% | +1.17 | 31981 |
| Pavio do candle | Candle M1 | segue | 52.88% | 24649 | 2.88 | 50.19% | 0.29% | +0.02 | 29908 |
| Sequência de 3 candles | Candle M1 | segue | 50.10% | 7357 | banco | 49.16% | 0.56% | +1.59 | 8048 |
| Engolfo | Candle M1 | segue | 50.62% | 6486 | banco | 51.48% | 0.57% | +1.54 | 7616 |
| Fechamento do candle | Candle M1 | segue | 53.16% | 11066 | 3.16 | 49.75% | 0.41% | +0.06 | 15037 |
| Esticão | Faixa | segue | 51.57% | 1022 | banco | 48.37% | 1.97% | +6.34 | 645 |

## 2. A mesa: soma dos lados com peso

| Força do placar | Acerto (escolha) | Sinais | Acerto (teste) | ± erro | A favor antes do custo | ± erro | Depois do custo | Sinais |
|---|---|---|---|---|---|---|---|---|
| fraco | 51.42% | 9874 | 50.09% | 0.48% | -0.43 | 0.43 | -6.83 | 10693 |
| médio | 53.51% | 9850 | 50.62% | 0.49% | +1.15 | 0.43 | -5.25 | 10303 |
| forte | 56.29% | 10084 | 51.35% | 0.47% | +1.56 | 0.43 | -4.84 | 11082 |
| **todos** | 53.76% | 29808 | 50.70% | 0.28% | +0.77 | 0.25 | -5.63 | 32078 |

Comparação no teste: maioria simples dos especialistas (sem peso, sem orientação) 50.26% e +0.81; comprar sempre 50.12% e -0.26.

## 3. Atraso entre o sinal e a entrada (teste)

| Atraso | Acerto | A favor antes do custo |
|---|---|---|
| 0 s | 51.62% | +1.40 |
| 1 s | 50.90% | +0.90 |
| 2 s | 50.70% | +0.77 |
| 3 s | 50.51% | +0.71 |
| 4 s | 50.51% | +0.80 |
| 5 s | 50.66% | +0.83 |
| 6 s | 50.53% | +0.77 |

## 4. Existe algum recorte que pague o custo? Volatilidade × força

Volatilidade = desvio dos movimentos de 1 s nos 5 minutos anteriores, em quintos definidos na escolha. A favor antes do custo (± erro), escolha → teste.

| Volatilidade | Força | Escolha | Sinais | Teste | ± | Depois do custo (teste) | Sinais |
|---|---|---|---|---|---|---|---|
| 1º quinto (mais parado) | todas | +1.17 | 6479 | +1.41 | 0.61 | -4.99 | 652 |
| 1º quinto (mais parado) | forte | +2.08 | 1840 | +3.04 | 1.14 | -3.36 | 222 |
| 2º quinto | todas | +1.85 | 6479 | +2.08 | 0.42 | -4.32 | 2419 |
| 2º quinto | forte | +3.18 | 2164 | +2.61 | 0.66 | -3.79 | 861 |
| 3º quinto | todas | +1.31 | 6480 | +1.09 | 0.32 | -5.31 | 5060 |
| 3º quinto | forte | +2.57 | 2234 | +2.42 | 0.58 | -3.98 | 1792 |
| 4º quinto | todas | +0.97 | 6479 | +0.80 | 0.28 | -5.60 | 9147 |
| 4º quinto | forte | +1.77 | 2285 | +1.14 | 0.47 | -5.26 | 3288 |
| 5º quinto (mais agitado) | todas | +0.76 | 6480 | +0.40 | 0.49 | -6.00 | 15119 |
| 5º quinto (mais agitado) | forte | +2.07 | 2276 | +1.29 | 0.89 | -5.11 | 5003 |

## Veredito

23 de 33 especialistas mostraram vantagem no período de escolha e pesam na decisão. No teste, entrando 2 s depois do sinal e saindo 30 s depois, a mesa acertou 50.70% (± 0.28%) de 32078 sinais e ganhou em média +0.77 (± 0.25) por unidade antes do custo. O custo de ida e volta considerado é 6.40: depois dele o resultado médio é -5.63 por operação. A direção tem uma vantagem pequena e real, mas ela NÃO paga o custo: operar todo candle perde dinheiro. O preço anda em média 27.68 em 30 segundos.

Limites: um único período; preço da Binance, não o da sua corretora; o custo real depende do spread no momento; saída sempre em 30 s, sem stop.
