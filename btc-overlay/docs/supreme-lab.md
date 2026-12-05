# Trader Tony SUPREME 3.0 — Performance Lab

Gerado por `SupremeLabKt` em dados reais de BTCUSDT M1 (Binance, com volume, agressão e perpétuo). Período: 2026-06-06 a 2026-12-02 (180 dias). **Escolha:** 2026-06-06 a 2026-09-04. **Teste (fora da amostra):** 2026-09-04 a 2026-12-02, lido uma única vez.
Custo de ida e volta: US$ 6.40 por 1 BTC (spread e comissão). A coluna "com slippage" troca o preço de referência da entrada pela abertura do candle seguinte.
O replay usa o pipeline real do aplicativo (`TonyCore.onCandles`) candle fechado por candle fechado; nada lê o futuro e nada é redesenhado depois (sem repainting): cada resultado é calculado dos candles que vieram depois da decisão.
XAUUSD não foi medido: não há histórico M1 do ouro neste ambiente.

## 1. Tony antes × depois

"Antes" = decisões da versão 2 (Exit Master só avisa). "Depois" = Exit Master pode encerrar a operação para proteger lucro aberto. As demais novidades da 3.0 (núcleos, detectores, debate, Target Master) informam e não mudam entradas: o peso do debate no consenso é 0 porque nunca foi medido.

| Perfil | Versão | Período | Ops | Ops/dia | Líquido/op | ± erro | Com slippage | Acerto | Fator de lucro | Ganho/perda médio | Drawdown máx. |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Moderado | antes (2.x) | escolha | 87 | 0.97 | +4.60 | 4.76 | +4.62 | 52.9% | 1.31 | 1.17 | 174.78 |
| Moderado | antes (2.x) | teste | 111 | 1.23 | +1.25 | 4.78 | +1.26 | 36.9% | 1.07 | 1.82 | 341.32 |
| Moderado | depois (3.0) | escolha | 87 | 0.97 | +4.88 | 4.76 | +4.89 | 52.9% | 1.33 | 1.18 | 174.78 |
| Moderado | depois (3.0) | teste | 111 | 1.23 | +0.91 | 4.60 | +0.91 | 40.5% | 1.05 | 1.54 | 407.95 |
| Agressivo | antes (2.x) | escolha | 1171 | 13.01 | -0.67 | 1.74 | -0.67 | 46.2% | 0.97 | 1.13 | 2786.18 |
| Agressivo | antes (2.x) | teste | 1162 | 12.91 | -5.83 | 2.03 | -5.82 | 33.6% | 0.79 | 1.56 | 7534.93 |
| Agressivo | depois (3.0) | escolha | 1171 | 13.01 | -0.66 | 1.72 | -0.66 | 47.2% | 0.97 | 1.08 | 2451.82 |
| Agressivo | depois (3.0) | teste | 1163 | 12.92 | -5.71 | 1.98 | -5.70 | 36.0% | 0.79 | 1.41 | 7373.14 |

**Decisão do laboratório (só com o período de escolha):** Exit Master LIGADO. No período de escolha a soma do resultado mudou em +10.59 no Agressivo e +23.60 no Moderado.
Saídas feitas pelo Exit Master no período todo: 6 no Moderado, 123 no Agressivo.

### Por regime (versão enviada, período de teste)

| Perfil | Regime | Ops | Líquido/op | Acerto |
|---|---|---|---|---|
| Moderado | LATERAL | 30 | -0.13 | 43.3% |
| Moderado | CONSOLIDAÇÃO | 80 | +0.82 | 38.8% |
| Agressivo | TENDÊNCIA DE ALTA | 113 | -10.61 | 31.9% |
| Agressivo | TENDÊNCIA DE BAIXA | 137 | -3.28 | 38.7% |
| Agressivo | LATERAL | 112 | -3.55 | 38.4% |
| Agressivo | CONSOLIDAÇÃO | 296 | -6.28 | 35.5% |
| Agressivo | ROMPIMENTO | 404 | -10.05 | 34.4% |
| Agressivo | REVERSÃO | 39 | -6.71 | 41.0% |
| Agressivo | EXPANSÃO DE VOLATILIDADE | 61 | +25.41 | 42.6% |

### Por tipo de saída (versão enviada, período de teste)

| Perfil | Saída | Ops | Líquido/op |
|---|---|---|---|
| Moderado | TARGET EXIT | 31 | +63.58 |
| Moderado | PROTECTIVE EXIT | 55 | -29.33 |
| Moderado | MOMENTUM EXIT | 3 | -19.64 |
| Moderado | INVALIDATION EXIT | 12 | -23.93 |
| Moderado | TIME EXIT | 1 | +41.08 |
| Moderado | COST EXIT | 4 | -5.08 |
| Moderado | EXIT MASTER | 5 | +13.68 |
| Agressivo | TARGET EXIT | 294 | +79.58 |
| Agressivo | PROTECTIVE EXIT | 623 | -40.87 |
| Agressivo | MOMENTUM EXIT | 19 | +0.46 |
| Agressivo | INVALIDATION EXIT | 166 | -35.75 |
| Agressivo | EXIT MASTER | 61 | +22.09 |

## 2. Os onze detectores como entrada isolada

Cada detecção em candle fechado vira uma entrada de teste: abertura do candle seguinte, stop além do nível de invalidação (0,25 ATR de folga, entre 0,6 e 1,8 ATR), alvo de 1,5 × o risco, 20 candles de tempo, stop conferido antes do alvo, custo de US$ 6.40. Detecções sobrepostas não são filtradas: isto mede o detector, não uma carteira.

| Detector | Classe | Casos (teste) | Direção em 5 candles (ATR) | A favor | Líquido/op (escolha) | Líquido/op (teste) | ± erro |
|---|---|---|---|---|---|---|---|
| Entrada antecipada | EARLY OPPORTUNITY | 95 | -0.04 | 55.8% | -8.16 | +4.89 | 7.34 |
| Entrada antecipada | CONFIRMED OPPORTUNITY | 188 | +1.77 | 55.3% | -2.69 | +3.37 | 4.31 |
| Aceleração de momentum | EARLY OPPORTUNITY | 2983 | +0.01 | 49.2% | -5.21 | -5.21 | 1.92 |
| Aceleração de momentum | STRONG OPPORTUNITY | 1712 | +0.11 | 49.4% | -7.46 | -9.11 | 2.80 |
| Aceleração de momentum | CONFIRMED OPPORTUNITY | 14398 | +0.03 | 49.4% | -5.03 | -3.78 | 0.84 |
| Aceleração de momentum | INVALID OPPORTUNITY | 11290 | +0.03 | 47.5% | -6.22 | -5.48 | 0.82 |
| Rompimento | STRONG OPPORTUNITY | 1917 | -0.12 | 44.3% | -6.97 | -10.20 | 1.69 |
| Rompimento | CONFIRMED OPPORTUNITY | 3438 | -0.04 | 45.2% | -5.24 | -5.88 | 1.37 |
| Rompimento | INVALID OPPORTUNITY | 1662 | -0.80 | 46.0% | -10.17 | -5.20 | 1.88 |
| Pullback | EARLY OPPORTUNITY | 2025 | -0.06 | 46.2% | -2.95 | -5.72 | 2.18 |
| Pullback | STRONG OPPORTUNITY | 1424 | -0.03 | 47.4% | -6.95 | -12.41 | 3.37 |
| Pullback | CONFIRMED OPPORTUNITY | 8234 | -0.04 | 46.3% | -5.95 | -5.10 | 1.15 |
| Pullback | INVALID OPPORTUNITY | 6194 | -0.13 | 46.2% | -7.65 | -5.32 | 1.30 |
| Reversão | EARLY OPPORTUNITY | 3818 | -0.06 | 49.2% | -4.36 | -5.59 | 1.60 |
| Reversão | STRONG OPPORTUNITY | 1373 | +0.13 | 49.4% | -5.92 | -7.60 | 2.64 |
| Reversão | CONFIRMED OPPORTUNITY | 17428 | +0.11 | 50.1% | -4.94 | -4.48 | 0.72 |
| Reversão | INVALID OPPORTUNITY | 10966 | -0.02 | 47.4% | -6.17 | -6.83 | 0.77 |
| Micro tendência | EARLY OPPORTUNITY | 1610 | +0.03 | 49.6% | -7.12 | -5.61 | 1.62 |
| Micro tendência | STRONG OPPORTUNITY | 1025 | -0.15 | 46.0% | -1.08 | -9.62 | 3.86 |
| Micro tendência | CONFIRMED OPPORTUNITY | 7522 | -0.05 | 47.2% | -6.51 | -6.01 | 1.06 |
| Micro tendência | INVALID OPPORTUNITY | 4410 | -0.03 | 46.6% | -8.00 | -7.22 | 1.42 |
| Expansão de volatilidade | EARLY OPPORTUNITY | 513 | +0.01 | 47.6% | -9.18 | -8.02 | 2.81 |
| Expansão de volatilidade | STRONG OPPORTUNITY | 762 | -0.03 | 45.7% | -9.16 | -5.99 | 2.68 |
| Expansão de volatilidade | CONFIRMED OPPORTUNITY | 2780 | -0.35 | 49.0% | -7.16 | -6.10 | 1.30 |
| Expansão de volatilidade | INVALID OPPORTUNITY | 278 | -0.57 | 45.0% | -8.91 | -6.65 | 3.46 |
| Anomalia de volume | EARLY OPPORTUNITY | 90 | +0.51 | 53.3% | -27.02 | +0.67 | 9.50 |
| Anomalia de volume | STRONG OPPORTUNITY | 608 | -0.30 | 42.6% | -4.27 | -13.34 | 4.56 |
| Anomalia de volume | CONFIRMED OPPORTUNITY | 1706 | -0.26 | 43.7% | -7.61 | -6.96 | 2.40 |
| Anomalia de volume | INVALID OPPORTUNITY | 1235 | -1.36 | 45.0% | -9.73 | -5.07 | 2.84 |
| Exaustão de preço | EARLY OPPORTUNITY | 532 | +0.14 | 55.5% | -0.17 | -6.86 | 3.49 |
| Exaustão de preço | CONFIRMED OPPORTUNITY | 916 | -0.08 | 51.4% | -3.49 | -2.28 | 2.01 |
| Exaustão de preço | INVALID OPPORTUNITY | 321 | +0.16 | 52.0% | -6.23 | -5.12 | 1.94 |
| Rompimento falho | EARLY OPPORTUNITY | 397 | +0.01 | 53.7% | +1.12 | -0.17 | 5.58 |
| Rompimento falho | STRONG OPPORTUNITY | 264 | -0.10 | 53.0% | +0.97 | -7.11 | 4.02 |
| Rompimento falho | CONFIRMED OPPORTUNITY | 1775 | -0.02 | 51.3% | -3.90 | -7.20 | 2.05 |
| Rompimento falho | INVALID OPPORTUNITY | 1506 | +0.12 | 54.2% | -3.19 | -3.71 | 2.15 |
| Varredura de liquidez | STRONG OPPORTUNITY | 191 | +0.02 | 54.5% | -4.09 | -5.30 | 4.89 |
| Varredura de liquidez | CONFIRMED OPPORTUNITY | 333 | +0.24 | 52.9% | -8.04 | -3.06 | 4.05 |
| Varredura de liquidez | INVALID OPPORTUNITY | 111 | -0.55 | 54.1% | -10.59 | -1.25 | 7.91 |

Classes juntas (teste): EARLY OPPORTUNITY: 12084 casos, direção -0.01 ATR, líquido -5.37; STRONG OPPORTUNITY: 9317 casos, direção -0.03 ATR, líquido -9.54; CONFIRMED OPPORTUNITY: 58718 casos, direção +0.01 ATR, líquido -4.84; INVALID OPPORTUNITY: 37982 casos, direção -0.10 ATR, líquido -5.94.

### Walk-forward dos detectores

Seis dobras em sequência; em cada uma só entram os pares detector/classe que estavam positivos depois do custo em TODOS os dados anteriores (mínimo de 50 casos). Escolhidos — dobra 2: Micro tendência/STRONG, Rompimento falho/INVALID, Anomalia de volume/STRONG, Varredura de liquidez/STRONG, Rompimento falho/STRONG, Entrada antecipada/CONFIRMED; dobra 3: Rompimento falho/EARLY, Entrada antecipada/CONFIRMED; dobra 4: Rompimento falho/EARLY, Rompimento falho/STRONG; dobra 5: Rompimento falho/STRONG, Entrada antecipada/CONFIRMED; dobra 6: Entrada antecipada/CONFIRMED.
Resultado fora da amostra das dobras 2 a 6: 1789 entradas, líquido -5.97 ± 1.61 por operação, acerto 41.0%.

## 3. O debate dos 50 especialistas tem valor direcional?

Período de teste. Conclusão do debate (por histórico no regime): 98759 candles, 49.3% a favor em 3 candles, média de +0.55 ± 0.24 em preço (antes de custo). Contagem de cabeças (maioria simples dos mesmos especialistas): 126578 candles, 48.9% a favor em 3 candles, média de +0.19 ± 0.21 em preço (antes de custo).
Candles com divergência relevante (3 ou mais de cada lado): 56533 de 129600; debate conclusivo em 98761.
O peso do debate no consenso do Tony continua 0: ele é listado no rastro de cada decisão, e só passa a pesar se um laboratório futuro mostrar valor depois do custo.

## 4. Latência da decisão completa

JVM do laboratório, candle fechado, pipeline inteiro (salas, revisores, mentes, Oráculo, 50 especialistas, debate, Tony, 12 núcleos): média 2.62 ms, p50 2.06 ms, p95 6.24 ms, p99 10.38 ms, máximo 528.51 ms em 1036800 decisões. **Não medido em celular.**
Alertas "oportunidade em formação" por dia: 348.73 no Moderado, 327.00 no Agressivo.
Módulos que falharam em algum candle do replay: nenhum.

## Veredito

Nenhum perfil pagou o custo no período de teste. O Exit Master foi ligado pelo período de escolha, mas no teste a melhora não se repetiu nos dois perfis. Nenhum dos onze detectores pagou o custo como entrada isolada na escolha e no teste ao mesmo tempo.

Limites: um único período de 180 dias; resultado simulado por preço de referência, não execução; o custo do seu broker pode ser outro; overfitting foi evitado fazendo UMA escolha (ligar ou não o Exit Master) só com a primeira metade, e nenhum limiar dos detectores foi ajustado aos dados.
