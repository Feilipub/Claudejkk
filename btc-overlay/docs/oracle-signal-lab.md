# BTC Signal — Laboratório do sinal do Oráculo

Revisão do comitê sobre o SINAL do Oráculo (alvo, stop, filtros e saídas). Este arquivo é escrito inteiro pelo laboratório (`Backtest signal`): nenhum número aqui foi digitado à mão.

Dados reais Binance BTCUSDT M1, 2025-01-01 a 2026-12-02. Custo de US$ 6.4 por operação (ida e volta, por 1 BTC). Tudo é simulação sobre preços históricos em **candles fechados**: cada candle fechado é uma leitura, com máxima e mínima reais, e o stop é conferido antes do alvo. Nenhuma ordem real foi enviada. Nível medido nos experimentos: Agressivo (o padrão do aplicativo).

Calendário, o mesmo do laboratório de scalping: treino 2025 (tabela de projeção), **Validação 2026-S1** (2026-01-01 a 2026-06-30, 181 dias) para escolher, **Teste 2026-S2** (2026-07-01 a 2026-12-02, 155 dias) para confirmar.

Nada aqui é promessa de acerto ou de lucro. O resultado líquido medido do Oráculo é negativo em todas as configurações desta página.

## 1. Regra de decisão (escrita antes dos números)

1. **Escolha só na validação.** Em cada experimento, a candidata é a alternativa de maior resultado líquido por operação na validação (entrada no fechamento, stop exato), entre as que fazem pelo menos 10 operações por dia. Se nenhuma alternativa supera a configuração de hoje na validação, o experimento não tem candidata.
2. **Confirmação só no teste.** A candidata vira padrão em `Oracle.kt` somente se, no período de teste, TODAS as condições valem:
   - o líquido por operação melhora em mais de 2 erros-padrão (EP) da diferença pareada por dia;
   - o sinal da diferença é o mesmo nos quatro preenchimentos (entrada no fechamento da leitura ou na abertura do candle seguinte; stop exato ou pago no fechamento do candle que tocou);
   - o resultado bruto por operação não piora em nenhum dos quatro preenchimentos;
   - o líquido por dia também melhora. "Só opera menos" não é melhoria.
3. **Erro-padrão por blocos de dia.** Reamostragem (bootstrap) de dias inteiros, 2000 vezes, os mesmos dias sorteados para hoje e para a alternativa: a diferença é pareada por dia e o EP respeita a dependência entre operações do mesmo dia.
4. **Comparações múltiplas.** Foram tentadas 38 alternativas no total (E1 a E6). Ao lado de "2 EP" aparece o limite de Bonferroni: 3.21 EP para 38 comparações (2.64 EP se contadas só as 6 confirmações no teste). Uma candidata que passa de 2 EP mas não do limite de Bonferroni é marcada como tal; a regra de adoção pedida é 2 EP e é ela que está codificada.
5. **Mais de uma aprovada.** Se duas ou mais passarem, a combinação delas é rodada no teste e precisa passar na mesma regra; se não passar, fica só a de maior Δ em EPs.
6. **O que é adotado é um valor de configuração** (`OracleSignal`, com os padrões no arquivo gerado `OracleSignalStats.kt`); `OracleSignal.LEGACY` restaura o comportamento anterior. Se nada passar, nenhum padrão muda.
7. **Guarda de preenchimento simétrico (acrescentada DEPOIS da primeira execução; dito aqui para não parecer que estava na regra original).** A primeira execução mostrou que a grade E1 dependia de como alvo e stop são pagos. A regra acima paga o alvo sempre no preço exato; quem sai à mão quando o aplicativo diz SAIA recebe o preço de depois do toque, para o bem e para o mal. Por isso uma candidata aprovada na regra só é adotada se o líquido por operação também melhorar em mais de 2 EP quando alvo E stop são pagos no fechamento do candle que tocou (nas duas entradas). A guarda só pode barrar uma adoção, nunca causar uma. O limite de 2 EP da guarda foi fixado depois de ver que a diferença de E1 nesse preenchimento era zero dentro do erro: uma diferença de zero não é melhoria. Quem discordar da guarda encontra, em cada decisão, o resultado da regra original sozinha.

Observação sobre a condição do bruto: o custo é fixo por operação, então a diferença de bruto por operação é igual à diferença de líquido por operação. A condição está codificada e conferida, mas não acrescenta informação à primeira; por isso o líquido por dia e o bruto por operação de cada alternativa aparecem em todas as tabelas.

## 2. O que NÃO foi medido

- **XAUUSD: não medido.** Não há histórico da corretora; nenhum número desta página vale para o ouro, e o aplicativo não mostra contagem medida para ele.
- **Candle em formação.** O aplicativo decide dentro do candle; aqui só candles fechados. A única medição intravela continua sendo o laboratório rápido de 5 dias (`docs/oracle-rapid-lab.md`), que não foi refeito nem ampliado.
- **Atraso da entrada manual.** A entrada "na abertura do candle seguinte" é o pior caso modelado; segundos de reação, digitação e execução na corretora não estão medidos.
- **Spread e escorregamento variáveis.** O custo é fixo em US$ 6.4; livro de ofertas, open interest e liquidações não têm histórico de 1 minuto e não participam.
- **Stop no fechamento do candle** é um segundo modelo de preenchimento, não uma medição de execução real.

## 3. Conferência do que a revisão afirmou

| Afirmação | Medido aqui | Confere? |
|---|---|---|
| Agressivo: cerca de US$ -6,44 por operação depois do custo e -0,04 antes | Teste: -6.47 ± 0.29 líquido, -0.07 bruto (40386 operações). Validação: -7.76 ± 0.29 líquido, -1.36 bruto | sim |
| O alvo é a mediana da excursão passada, então "chance histórica 50%" é verdadeira por construção | Coluna de chance da tabela embarcada: de 50.0% a 50.1% em todas as 19 condições. O q50 recalculado aqui no treino difere da tabela embarcada em no máximo 0.0005 ATR. No teste, 45.8% das operações saíram no alvo e 36.8% no stop | sim |
| O stop é de 1 ATR | `Oracle.INVALID_ATR` = 1.0; distância média do stop no teste: 1.00 ATR (US$ 45.7); alvo médio: 1.01 ATR (US$ 45.4) | sim |
| Saídas por virada de leitura são 17% a 41% das operações | Em candles fechados, no teste: Referência 5.2 5%, Agressivo 17%, Muito agressivo 24%, Ultra agressivo 30%. A faixa até 41% vem do laboratório rápido intravela, não refeito aqui | sim (Agressivo, candle fechado) |
| O filtro de custo quase nunca atua | No teste, o bloqueio por custo (stop dentro do custo ou alvo abaixo de 3 × custo) barrou 13728 leituras contra 40386 entradas (25.4% das tentativas) | não |
| Consenso mais forte mediu pior | Ver a tabela por faixa de consenso no experimento E4 | ver E4 |

## 4. E7 — Excursão das operações (MFE, MAE e candles até o MFE)

Configuração de hoje, nível Agressivo. MFE = quanto o preço andou a favor; MAE = quanto andou contra; ambos em ATR do candle de entrada, pelas máximas e mínimas. "Na operação" conta do candle seguinte à entrada até o candle da saída (inteiro). "Em 10 candles" ignora stop, alvo e saídas: é o que o preço fez nos 10 candles depois da entrada.

### Validação 2026-S1

| Medida | q10 | q25 | q50 | q75 | q90 | Média |
|---|---|---|---|---|---|---|
| MFE na operação (ATR) | 0.00 | 0.16 | 0.82 | 1.37 | 1.96 | 0.92 |
| MAE na operação (ATR) | 0.00 | 0.20 | 0.74 | 1.21 | 1.68 | 0.82 |
| Candles até o MFE | 0.00 | 1.00 | 1.00 | 2.00 | 4.00 | 1.78 |
| MFE em 10 candles (ATR) | 0.08 | 0.57 | 1.47 | 2.81 | 4.62 | 2.08 |
| MAE em 10 candles (ATR) | 0.12 | 0.64 | 1.53 | 2.81 | 4.37 | 2.02 |
| Alvo da operação (ATR) | 0.88 | 0.96 | 1.02 | 1.09 | 1.14 | 1.01 |
| ATR na entrada (US$) | 23.26 | 30.16 | 43.15 | 64.97 | 96.12 | 53.49 |

| Distância (ATR) | 0,5 | 0,75 | 1,0 | 1,5 | 2,0 | 3,0 |
|---|---|---|---|---|---|---|
| A favor: operações que chegaram lá em 10 candles | 77.1% | 69.7% | 62.4% | 49.3% | 38.2% | 22.5% |
| Contra: operações que chegaram lá em 10 candles | 79.0% | 71.6% | 64.1% | 50.9% | 39.2% | 22.3% |

### Teste 2026-S2 (fora da amostra)

| Medida | q10 | q25 | q50 | q75 | q90 | Média |
|---|---|---|---|---|---|---|
| MFE na operação (ATR) | 0.00 | 0.18 | 0.87 | 1.37 | 1.94 | 0.93 |
| MAE na operação (ATR) | 0.00 | 0.14 | 0.70 | 1.20 | 1.66 | 0.78 |
| Candles até o MFE | 1.00 | 1.00 | 1.00 | 2.00 | 4.00 | 1.79 |
| MFE em 10 candles (ATR) | 0.10 | 0.60 | 1.51 | 2.91 | 4.73 | 2.13 |
| MAE em 10 candles (ATR) | 0.06 | 0.60 | 1.53 | 2.82 | 4.40 | 2.02 |
| Alvo da operação (ATR) | 0.88 | 0.96 | 1.02 | 1.09 | 1.14 | 1.01 |
| ATR na entrada (US$) | 22.11 | 27.49 | 37.60 | 53.99 | 78.93 | 45.68 |

| Distância (ATR) | 0,5 | 0,75 | 1,0 | 1,5 | 2,0 | 3,0 |
|---|---|---|---|---|---|---|
| A favor: operações que chegaram lá em 10 candles | 78.0% | 70.6% | 63.3% | 50.2% | 39.5% | 23.9% |
| Contra: operações que chegaram lá em 10 candles | 77.9% | 70.9% | 63.7% | 50.9% | 39.4% | 22.5% |

Leitura: se as duas linhas de "chegaram lá" são quase iguais, o preço anda tanto a favor quanto contra depois da entrada: o lado escolhido não carrega vantagem, e nenhum par alvo/stop cria uma. É isso que os experimentos abaixo conferem.

## 5. E1 — Grade de alvo e stop

Alvo: quantil q50, q60 ou q75 da excursão passada da condição (tabela do treino), ou fixo em 0,75 / 1 / 1,5 / 2 / 3 ATR. Stop em 0,75 / 1,0 / 1,5 ATR. Os filtros de custo existentes continuam valendo (stop de pelo menos 2 × custo, alvo de pelo menos 3 × custo).

### Validação 2026-S1

| Alternativa | Operações | Por dia | Líquido por operação (± EP) | Bruto por operação | Acerto líquido | Profit factor | Líquido por dia | Δ líquido/op contra hoje (± EP) | Δ em EPs | Δ líquido/dia contra hoje (± EP) | Saídas: alvo / stop / virada / tempo |
|---|---|---|---|---|---|---|---|---|---|---|---|
| **Hoje (alvo q50, stop 1,0 ATR)** | 55395 | 306.0 | -7.76 ± 0.29 | -1.36 | 45.1% | 0.73 | -2375 | — | — | — | 45% / 38% / 17% / 0% |
| alvo q50, stop 0,75 ATR | 56310 | 311.1 | -6.58 ± 0.26 | -0.18 | 41.2% | 0.74 | -2047 | +1.18 ± 0.11 | +10.9 | +328 ± 34 | 41% / 50% / 10% / 0% |
| alvo q50, stop 1,50 ATR | 54185 | 299.4 | -9.72 ± 0.32 | -3.32 | 48.5% | 0.70 | -2911 | -1.96 ± 0.11 | -17.6 | -536 ± 36 | 48% / 20% / 32% / 1% |
| alvo q60, stop 0,75 ATR | 54390 | 300.5 | -4.95 ± 0.32 | +1.45 | 33.0% | 0.82 | -1487 | +2.81 ± 0.17 | +16.7 | +888 ± 56 | 30% / 54% / 15% / 1% |
| alvo q60, stop 1,00 ATR | 56367 | 311.4 | -6.30 ± 0.33 | +0.10 | 36.1% | 0.79 | -1963 | +1.45 ± 0.15 | +9.6 | +411 ± 57 | 33% / 42% / 24% / 1% |
| alvo q60, stop 1,50 ATR | 55531 | 306.8 | -8.31 ± 0.36 | -1.91 | 39.0% | 0.75 | -2548 | -0.55 ± 0.19 | -2.8 | -174 ± 68 | 36% / 22% / 41% / 1% |
| alvo q75, stop 0,75 ATR | 49939 | 275.9 | -3.51 ± 0.40 | +2.89 | 27.4% | 0.88 | -969 | +4.25 ± 0.25 | +16.9 | +1405 ± 76 | 17% / 56% / 24% / 3% |
| alvo q75, stop 1,00 ATR | 51554 | 284.8 | -4.78 ± 0.43 | +1.62 | 29.9% | 0.85 | -1360 | +2.98 ± 0.26 | +11.6 | +1014 ± 82 | 19% / 43% / 34% / 4% |
| alvo q75, stop 1,50 ATR | 52034 | 287.5 | -6.76 ± 0.46 | -0.36 | 32.3% | 0.81 | -1945 | +0.99 ± 0.29 | +3.4 | +430 ± 94 | 20% / 23% / 52% / 4% |
| alvo 0,75 ATR, stop 0,75 ATR | 49863 | 275.5 | -7.94 ± 0.28 | -1.54 | 47.0% | 0.69 | -2186 | -0.18 ± 0.14 | -1.2 | +188 ± 51 | 47% / 46% / 7% / 0% |
| alvo 0,75 ATR, stop 1,00 ATR | 49221 | 271.9 | -9.06 ± 0.32 | -2.66 | 51.4% | 0.68 | -2464 | -1.30 ± 0.12 | -10.8 | -89 ± 46 | 51% / 35% / 14% / 0% |
| alvo 0,75 ATR, stop 1,50 ATR | 48364 | 267.2 | -10.92 ± 0.35 | -4.52 | 55.1% | 0.65 | -2918 | -3.16 ± 0.18 | -17.6 | -543 ± 65 | 55% / 18% / 27% / 0% |
| alvo 1,0 ATR, stop 0,75 ATR | 55804 | 308.3 | -6.54 ± 0.27 | -0.14 | 41.4% | 0.75 | -2018 | +1.21 ± 0.12 | +10.5 | +357 ± 37 | 41% / 50% / 9% / 0% |
| alvo 1,0 ATR, stop 1,00 ATR | 54783 | 302.7 | -7.76 ± 0.30 | -1.36 | 45.3% | 0.73 | -2350 | -0.01 ± 0.06 | -0.1 | +25 ± 20 | 45% / 38% / 17% / 0% |
| alvo 1,0 ATR, stop 1,50 ATR | 53572 | 296.0 | -9.74 ± 0.34 | -3.34 | 48.7% | 0.70 | -2883 | -1.98 ± 0.15 | -13.7 | -508 ± 45 | 48% / 20% / 32% / 1% |
| alvo 1,5 ATR, stop 0,75 ATR | 54797 | 302.7 | -4.94 ± 0.33 | +1.46 | 33.8% | 0.82 | -1495 | +2.82 ± 0.17 | +16.5 | +880 ± 57 | 32% / 53% / 15% / 1% |
| alvo 1,5 ATR, stop 1,00 ATR | 56973 | 314.8 | -6.36 ± 0.34 | +0.04 | 37.0% | 0.79 | -2003 | +1.40 ± 0.16 | +8.8 | +372 ± 59 | 35% / 41% / 23% / 1% |
| alvo 1,5 ATR, stop 1,50 ATR | 55312 | 305.6 | -8.35 ± 0.36 | -1.95 | 39.9% | 0.75 | -2551 | -0.59 ± 0.19 | -3.1 | -176 ± 65 | 37% / 22% / 40% / 1% |
| alvo 2,0 ATR, stop 0,75 ATR | 52319 | 289.1 | -4.35 ± 0.36 | +2.05 | 29.8% | 0.85 | -1257 | +3.41 ± 0.23 | +15.1 | +1117 ± 71 | 24% / 55% / 19% / 1% |
| alvo 2,0 ATR, stop 1,00 ATR | 54180 | 299.3 | -5.61 ± 0.39 | +0.79 | 32.7% | 0.82 | -1680 | +2.15 ± 0.23 | +9.3 | +695 ± 78 | 27% / 42% / 29% / 2% |
| alvo 2,0 ATR, stop 1,50 ATR | 54333 | 300.2 | -7.58 ± 0.43 | -1.18 | 35.4% | 0.78 | -2275 | +0.18 ± 0.27 | +0.7 | +100 ± 91 | 29% / 23% / 46% / 2% |
| alvo 3,0 ATR, stop 0,75 ATR | 49149 | 271.5 | -3.20 ± 0.42 | +3.20 | 27.0% | 0.89 | -868 | +4.56 ± 0.27 | +16.8 | +1506 ± 80 | 15% / 56% / 26% / 4% |
| alvo 3,0 ATR, stop 1,00 ATR | 50742 | 280.3 | -4.45 ± 0.45 | +1.95 | 29.5% | 0.86 | -1248 | +3.31 ± 0.28 | +11.7 | +1127 ± 88 | 16% / 43% / 36% / 4% |
| alvo 3,0 ATR, stop 1,50 ATR | 51246 | 283.1 | -6.48 ± 0.48 | -0.08 | 31.8% | 0.81 | -1836 | +1.27 ± 0.31 | +4.1 | +539 ± 98 | 18% / 23% / 54% / 5% |

### Teste 2026-S2 (fora da amostra)

| Alternativa | Operações | Por dia | Líquido por operação (± EP) | Bruto por operação | Acerto líquido | Profit factor | Líquido por dia | Δ líquido/op contra hoje (± EP) | Δ em EPs | Δ líquido/dia contra hoje (± EP) | Saídas: alvo / stop / virada / tempo |
|---|---|---|---|---|---|---|---|---|---|---|---|
| **Hoje (alvo q50, stop 1,0 ATR)** | 40386 | 260.6 | -6.47 ± 0.29 | -0.07 | 46.2% | 0.73 | -1685 | — | — | — | 46% / 37% / 17% / 0% |
| alvo q50, stop 0,75 ATR | 40998 | 264.5 | -5.37 ± 0.26 | +1.03 | 42.6% | 0.75 | -1421 | +1.09 ± 0.11 | +10.3 | +263 ± 29 | 42% / 48% / 10% / 0% |
| alvo q50, stop 1,50 ATR | 39573 | 255.3 | -7.93 ± 0.32 | -1.53 | 49.7% | 0.71 | -2025 | -1.47 ± 0.10 | -14.1 | -340 ± 29 | 49% / 19% / 32% / 0% |
| alvo q60, stop 0,75 ATR | 40404 | 260.7 | -3.71 ± 0.30 | +2.69 | 34.3% | 0.84 | -968 | +2.75 ± 0.15 | +18.0 | +717 ± 53 | 32% / 52% / 16% / 1% |
| alvo q60, stop 1,00 ATR | 43514 | 280.7 | -4.97 ± 0.31 | +1.43 | 37.4% | 0.80 | -1395 | +1.50 ± 0.12 | +12.0 | +289 ± 50 | 35% / 40% / 24% / 1% |
| alvo q60, stop 1,50 ATR | 43341 | 279.6 | -6.60 ± 0.31 | -0.20 | 40.2% | 0.76 | -1844 | -0.13 ± 0.15 | -0.9 | -160 ± 53 | 37% / 21% / 40% / 1% |
| alvo q75, stop 0,75 ATR | 37157 | 239.7 | -1.95 ± 0.35 | +4.45 | 28.6% | 0.92 | -467 | +4.52 ± 0.19 | +24.1 | +1217 ± 70 | 18% / 54% / 26% / 3% |
| alvo q75, stop 1,00 ATR | 39986 | 258.0 | -3.10 ± 0.37 | +3.30 | 31.2% | 0.88 | -800 | +3.36 ± 0.18 | +18.4 | +884 ± 71 | 20% / 42% / 35% / 3% |
| alvo q75, stop 1,50 ATR | 42108 | 271.7 | -4.65 ± 0.36 | +1.75 | 33.5% | 0.83 | -1264 | +1.81 ± 0.19 | +9.8 | +421 ± 78 | 22% / 23% / 51% / 4% |
| alvo 0,75 ATR, stop 0,75 ATR | 34334 | 221.5 | -6.39 ± 0.25 | +0.01 | 48.7% | 0.71 | -1415 | +0.08 ± 0.15 | +0.5 | +270 ± 46 | 49% / 45% / 7% / 0% |
| alvo 0,75 ATR, stop 1,00 ATR | 33910 | 218.8 | -7.36 ± 0.28 | -0.96 | 52.9% | 0.70 | -1611 | -0.90 ± 0.12 | -7.6 | +74 ± 40 | 53% / 34% / 13% / 0% |
| alvo 0,75 ATR, stop 1,50 ATR | 33369 | 215.3 | -8.78 ± 0.33 | -2.38 | 56.6% | 0.67 | -1890 | -2.31 ± 0.17 | -13.2 | -205 ± 52 | 56% / 17% / 26% / 0% |
| alvo 1,0 ATR, stop 0,75 ATR | 40440 | 260.9 | -5.34 ± 0.27 | +1.06 | 42.7% | 0.76 | -1392 | +1.13 ± 0.11 | +10.2 | +292 ± 31 | 42% / 48% / 10% / 0% |
| alvo 1,0 ATR, stop 1,00 ATR | 39765 | 256.5 | -6.47 ± 0.31 | -0.07 | 46.3% | 0.74 | -1659 | -0.00 ± 0.06 | -0.0 | +25 ± 16 | 46% / 37% / 17% / 0% |
| alvo 1,0 ATR, stop 1,50 ATR | 38960 | 251.4 | -7.97 ± 0.34 | -1.57 | 49.7% | 0.71 | -2002 | -1.50 ± 0.12 | -12.6 | -318 ± 31 | 49% / 19% / 31% / 1% |
| alvo 1,5 ATR, stop 0,75 ATR | 40657 | 262.3 | -3.75 ± 0.30 | +2.65 | 35.1% | 0.84 | -983 | +2.72 ± 0.16 | +17.2 | +701 ± 53 | 33% / 51% / 15% / 1% |
| alvo 1,5 ATR, stop 1,00 ATR | 44028 | 284.1 | -4.99 ± 0.30 | +1.41 | 38.3% | 0.80 | -1417 | +1.48 ± 0.12 | +11.9 | +267 ± 50 | 36% / 40% / 23% / 1% |
| alvo 1,5 ATR, stop 1,50 ATR | 42879 | 276.6 | -6.65 ± 0.32 | -0.25 | 41.1% | 0.76 | -1841 | -0.19 ± 0.15 | -1.2 | -156 ± 52 | 39% / 21% / 39% / 1% |
| alvo 2,0 ATR, stop 0,75 ATR | 38924 | 251.1 | -2.80 ± 0.30 | +3.60 | 31.1% | 0.89 | -704 | +3.66 ± 0.17 | +21.8 | +981 ± 62 | 26% / 53% / 20% / 1% |
| alvo 2,0 ATR, stop 1,00 ATR | 42011 | 271.0 | -3.97 ± 0.32 | +2.43 | 34.0% | 0.85 | -1076 | +2.49 ± 0.14 | +17.7 | +608 ± 60 | 28% / 41% / 29% / 2% |
| alvo 2,0 ATR, stop 1,50 ATR | 43476 | 280.5 | -5.56 ± 0.33 | +0.84 | 36.7% | 0.80 | -1559 | +0.91 ± 0.16 | +5.7 | +126 ± 68 | 31% / 22% / 45% / 2% |
| alvo 3,0 ATR, stop 0,75 ATR | 36561 | 235.9 | -1.69 ± 0.37 | +4.71 | 28.2% | 0.93 | -400 | +4.77 ± 0.21 | +22.8 | +1285 ± 75 | 16% / 54% / 27% / 3% |
| alvo 3,0 ATR, stop 1,00 ATR | 39363 | 254.0 | -2.84 ± 0.39 | +3.56 | 30.7% | 0.89 | -722 | +3.62 ± 0.20 | +17.7 | +962 ± 76 | 18% / 42% / 37% / 4% |
| alvo 3,0 ATR, stop 1,50 ATR | 41511 | 267.8 | -4.49 ± 0.38 | +1.91 | 33.0% | 0.84 | -1204 | +1.97 ± 0.20 | +9.7 | +481 ± 81 | 19% / 23% / 53% / 5% |

### Decisão

Candidata escolhida na validação: **alvo 3,0 ATR, stop 0,75 ATR** (Δ líquido/op na validação: +4.56 ± 0.27).

Confirmação no teste de **alvo 3,0 ATR, stop 0,75 ATR**, nos quatro preenchimentos da regra e nos dois da guarda:

| Preenchimento | Líquido/op hoje | Líquido/op alternativa | Δ líquido/op (± EP) | Δ em EPs | Δ bruto/op | Δ líquido/dia (± EP) |
|---|---|---|---|---|---|---|
| Entrada no fechamento da leitura, stop exato (modelo de hoje) | -6.47 | -1.69 | +4.77 ± 0.21 | +22.8 | +4.77 | +1285 ± 75 |
| Entrada na abertura do candle seguinte, stop exato | -6.47 | -1.70 | +4.77 ± 0.21 | +22.8 | +4.77 | +1285 ± 75 |
| Entrada no fechamento da leitura, stop pago no fechamento do candle que tocou | -9.69 | -6.45 | +3.24 ± 0.23 | +13.9 | +3.24 | +1003 ± 76 |
| Entrada na abertura do candle seguinte, stop pago no fechamento do candle que tocou | -9.69 | -6.45 | +3.24 ± 0.23 | +13.9 | +3.24 | +1003 ± 75 |
| Guarda: entrada no fechamento, alvo E stop pagos no fechamento do candle que tocou | -4.83 | -4.83 | +0.00 ± 0.24 | +0.0 | +0.00 | +120 ± 62 |
| Guarda: entrada na abertura seguinte, alvo E stop pagos no fechamento do candle que tocou | -4.83 | -4.83 | +0.00 ± 0.24 | +0.0 | +0.00 | +120 ± 62 |

- Melhora de mais de 2 EP no teste: **sim** (Δ = +4.77, EP = 0.21, +22.8 EP). Passaria no limite de Bonferroni de 3.21 EP: sim.
- Mesmo sinal (melhora) nos quatro preenchimentos: **sim**.
- Bruto por operação não piora: **sim**.
- Líquido por dia melhora: **sim** (+1285 ± 75 por dia; operações por dia: 260.6 → 235.9).
- Guarda (alvo e stop pagos no fechamento do candle que tocou): melhora de mais de 2 EP nas duas entradas: **não** (Δ = +0.00 ± 0.24).

Placebo (diagnóstico, não entra na regra): com TODAS as direções invertidas (compra vira venda), a configuração de hoje mede -0.69 bruto por operação e a candidata +3.29; a diferença é +3.98 ± 0.20. Com as direções certas a diferença é +4.77. Se as duas diferenças são parecidas, o ganho vem da geometria de saída e do modelo de preenchimento, não do lado escolhido pelo Oráculo.

**Resultado: passou na regra original dos quatro preenchimentos, mas foi BARRADA pela guarda.** O padrão não muda. Para ligar à mão: `OracleSignal(stopAtr = 0.75, targetAtr = 3.0, timeByProjection = false)`.

## 6. E2 — Piso de volatilidade

Só entra quando o ATR do candle é pelo menos k vezes o custo (k × US$ 6.4).

### Validação 2026-S1

| Alternativa | Operações | Por dia | Líquido por operação (± EP) | Bruto por operação | Acerto líquido | Profit factor | Líquido por dia | Δ líquido/op contra hoje (± EP) | Δ em EPs | Δ líquido/dia contra hoje (± EP) | Saídas: alvo / stop / virada / tempo |
|---|---|---|---|---|---|---|---|---|---|---|---|
| **Hoje (alvo q50, stop 1,0 ATR)** | 55395 | 306.0 | -7.76 ± 0.29 | -1.36 | 45.1% | 0.73 | -2375 | — | — | — | 45% / 38% / 17% / 0% |
| ATR ≥ 3 × custo | 54216 | 299.5 | -7.79 ± 0.30 | -1.39 | 45.1% | 0.73 | -2332 | -0.03 ± 0.01 | -2.0 | +42 ± 6 | 45% / 38% / 17% / 0% |
| ATR ≥ 4 × custo | 47438 | 262.1 | -7.93 ± 0.34 | -1.53 | 45.2% | 0.75 | -2079 | -0.17 ± 0.06 | -2.7 | +295 ± 24 | 45% / 38% / 17% / 0% |
| ATR ≥ 5 × custo | 39765 | 219.7 | -8.05 ± 0.39 | -1.65 | 45.3% | 0.76 | -1770 | -0.30 ± 0.12 | -2.4 | +605 ± 38 | 45% / 37% / 18% / 0% |
| ATR ≥ 6 × custo | 32705 | 180.7 | -8.21 ± 0.46 | -1.81 | 45.3% | 0.78 | -1483 | -0.45 ± 0.20 | -2.2 | +891 ± 49 | 45% / 37% / 18% / 0% |
| ATR ≥ 8 × custo | 21823 | 120.6 | -8.25 ± 0.63 | -1.85 | 45.8% | 0.81 | -995 | -0.49 ± 0.39 | -1.3 | +1380 ± 59 | 45% / 36% / 18% / 0% |

### Teste 2026-S2 (fora da amostra)

| Alternativa | Operações | Por dia | Líquido por operação (± EP) | Bruto por operação | Acerto líquido | Profit factor | Líquido por dia | Δ líquido/op contra hoje (± EP) | Δ em EPs | Δ líquido/dia contra hoje (± EP) | Saídas: alvo / stop / virada / tempo |
|---|---|---|---|---|---|---|---|---|---|---|---|
| **Hoje (alvo q50, stop 1,0 ATR)** | 40386 | 260.6 | -6.47 ± 0.29 | -0.07 | 46.2% | 0.73 | -1685 | — | — | — | 46% / 37% / 17% / 0% |
| ATR ≥ 3 × custo | 39145 | 252.5 | -6.48 ± 0.30 | -0.08 | 46.3% | 0.74 | -1638 | -0.02 ± 0.02 | -0.9 | +47 ± 7 | 46% / 37% / 17% / 0% |
| ATR ≥ 4 × custo | 32730 | 211.2 | -6.51 ± 0.36 | -0.11 | 46.4% | 0.76 | -1374 | -0.04 ± 0.09 | -0.4 | +311 ± 26 | 46% / 36% / 17% / 0% |
| ATR ≥ 5 × custo | 25696 | 165.8 | -6.61 ± 0.44 | -0.21 | 46.4% | 0.78 | -1096 | -0.14 ± 0.18 | -0.8 | +589 ± 37 | 46% / 36% / 18% / 0% |
| ATR ≥ 6 × custo | 19806 | 127.8 | -6.72 ± 0.57 | -0.32 | 46.3% | 0.79 | -858 | -0.25 ± 0.31 | -0.8 | +826 ± 44 | 46% / 36% / 18% / 0% |
| ATR ≥ 8 × custo | 11510 | 74.3 | -6.55 ± 0.93 | -0.15 | 46.6% | 0.83 | -486 | -0.09 ± 0.69 | -0.1 | +1198 ± 58 | 46% / 35% / 19% / 0% |

### Decisão

Nenhuma alternativa de E2 superou a configuração de hoje na validação (com pelo menos 10 operações por dia). **Sem candidata: nada muda.**

## 7. E3 — Tratamento da virada de leitura

Hoje uma virada de leitura fecha a operação e pode abrir o lado oposto na mesma leitura. Alternativas: fechar e não abrir o lado novo por N candles; ou não sair por virada. Como a entrada só é chamada até 1 candle depois de a leitura aparecer, com N = 2 ou 3 a leitura que virou nunca vira entrada: só uma leitura nova entra.

### Validação 2026-S1

| Alternativa | Operações | Por dia | Líquido por operação (± EP) | Bruto por operação | Acerto líquido | Profit factor | Líquido por dia | Δ líquido/op contra hoje (± EP) | Δ em EPs | Δ líquido/dia contra hoje (± EP) | Saídas: alvo / stop / virada / tempo |
|---|---|---|---|---|---|---|---|---|---|---|---|
| **Hoje (alvo q50, stop 1,0 ATR)** | 55395 | 306.0 | -7.76 ± 0.29 | -1.36 | 45.1% | 0.73 | -2375 | — | — | — | 45% / 38% / 17% / 0% |
| virada fecha e espera 1 candle para o outro lado | 51733 | 285.8 | -8.00 ± 0.30 | -1.60 | 45.1% | 0.72 | -2286 | -0.24 ± 0.10 | -2.4 | +89 ± 30 | 45% / 39% / 16% / 0% |
| virada fecha e espera 2 candles para o outro lado | 48664 | 268.9 | -7.97 ± 0.30 | -1.57 | 45.1% | 0.72 | -2144 | -0.21 ± 0.09 | -2.3 | +231 ± 29 | 45% / 39% / 16% / 0% |
| virada fecha e espera 3 candles para o outro lado | 48325 | 267.0 | -7.93 ± 0.30 | -1.53 | 45.2% | 0.73 | -2117 | -0.17 ± 0.09 | -1.8 | +258 ± 29 | 45% / 39% / 16% / 0% |
| sem saída por virada | 48505 | 268.0 | -7.41 ± 0.29 | -1.01 | 48.8% | 0.75 | -1985 | +0.35 ± 0.19 | +1.9 | +390 ± 56 | 48% / 50% / 0% / 2% |

### Teste 2026-S2 (fora da amostra)

| Alternativa | Operações | Por dia | Líquido por operação (± EP) | Bruto por operação | Acerto líquido | Profit factor | Líquido por dia | Δ líquido/op contra hoje (± EP) | Δ em EPs | Δ líquido/dia contra hoje (± EP) | Saídas: alvo / stop / virada / tempo |
|---|---|---|---|---|---|---|---|---|---|---|---|
| **Hoje (alvo q50, stop 1,0 ATR)** | 40386 | 260.6 | -6.47 ± 0.29 | -0.07 | 46.2% | 0.73 | -1685 | — | — | — | 46% / 37% / 17% / 0% |
| virada fecha e espera 1 candle para o outro lado | 37837 | 244.1 | -6.64 ± 0.29 | -0.24 | 46.3% | 0.73 | -1620 | -0.17 ± 0.10 | -1.8 | +64 ± 26 | 46% / 37% / 16% / 0% |
| virada fecha e espera 2 candles para o outro lado | 35482 | 228.9 | -6.71 ± 0.29 | -0.31 | 46.2% | 0.73 | -1536 | -0.24 ± 0.09 | -2.7 | +149 ± 25 | 46% / 38% / 16% / 0% |
| virada fecha e espera 3 candles para o outro lado | 35285 | 227.6 | -6.75 ± 0.28 | -0.35 | 46.2% | 0.72 | -1537 | -0.29 ± 0.09 | -3.2 | +147 ± 25 | 46% / 38% / 16% / 0% |
| sem saída por virada | 35643 | 230.0 | -6.39 ± 0.29 | +0.01 | 49.9% | 0.75 | -1469 | +0.08 ± 0.17 | +0.5 | +216 ± 44 | 49% / 49% / 0% / 2% |

### Decisão

Candidata escolhida na validação: **sem saída por virada** (Δ líquido/op na validação: +0.35 ± 0.19).

Confirmação no teste de **sem saída por virada**, nos quatro preenchimentos da regra e nos dois da guarda:

| Preenchimento | Líquido/op hoje | Líquido/op alternativa | Δ líquido/op (± EP) | Δ em EPs | Δ bruto/op | Δ líquido/dia (± EP) |
|---|---|---|---|---|---|---|
| Entrada no fechamento da leitura, stop exato (modelo de hoje) | -6.47 | -6.39 | +0.08 ± 0.17 | +0.5 | +0.08 | +216 ± 44 |
| Entrada na abertura do candle seguinte, stop exato | -6.47 | -6.39 | +0.08 ± 0.17 | +0.5 | +0.08 | +216 ± 44 |
| Entrada no fechamento da leitura, stop pago no fechamento do candle que tocou | -9.69 | -10.75 | -1.06 ± 0.20 | -5.2 | -1.06 | +54 ± 52 |
| Entrada na abertura do candle seguinte, stop pago no fechamento do candle que tocou | -9.69 | -10.75 | -1.06 ± 0.20 | -5.2 | -1.06 | +54 ± 52 |
| Guarda: entrada no fechamento, alvo E stop pagos no fechamento do candle que tocou | -4.83 | -5.61 | -0.78 ± 0.23 | -3.4 | -0.78 | -31 ± 57 |
| Guarda: entrada na abertura seguinte, alvo E stop pagos no fechamento do candle que tocou | -4.83 | -5.61 | -0.78 ± 0.23 | -3.4 | -0.78 | -31 ± 57 |

- Melhora de mais de 2 EP no teste: **não** (Δ = +0.08, EP = 0.17, +0.5 EP). Passaria no limite de Bonferroni de 3.21 EP: não.
- Mesmo sinal (melhora) nos quatro preenchimentos: **não**.
- Bruto por operação não piora: **não**.
- Líquido por dia melhora: **sim** (+216 ± 44 por dia; operações por dia: 260.6 → 230.0).
- Guarda (alvo e stop pagos no fechamento do candle que tocou): melhora de mais de 2 EP nas duas entradas: **não** (Δ = -0.78 ± 0.23).

**Resultado: REJEITADA.** O padrão não muda.

## 8. E4 — Teto de consenso

Sem entrada quando o módulo do consenso ponderado é 0,5 ou mais.

### Validação 2026-S1

| Alternativa | Operações | Por dia | Líquido por operação (± EP) | Bruto por operação | Acerto líquido | Profit factor | Líquido por dia | Δ líquido/op contra hoje (± EP) | Δ em EPs | Δ líquido/dia contra hoje (± EP) | Saídas: alvo / stop / virada / tempo |
|---|---|---|---|---|---|---|---|---|---|---|---|
| **Hoje (alvo q50, stop 1,0 ATR)** | 55395 | 306.0 | -7.76 ± 0.29 | -1.36 | 45.1% | 0.73 | -2375 | — | — | — | 45% / 38% / 17% / 0% |
| sem entrada com |consenso| ≥ 0,5 | 42209 | 233.2 | -7.95 ± 0.34 | -1.55 | 43.9% | 0.72 | -1855 | -0.20 ± 0.17 | -1.1 | +520 ± 46 | 43% / 36% / 21% / 0% |

### Teste 2026-S2 (fora da amostra)

| Alternativa | Operações | Por dia | Líquido por operação (± EP) | Bruto por operação | Acerto líquido | Profit factor | Líquido por dia | Δ líquido/op contra hoje (± EP) | Δ em EPs | Δ líquido/dia contra hoje (± EP) | Saídas: alvo / stop / virada / tempo |
|---|---|---|---|---|---|---|---|---|---|---|---|
| **Hoje (alvo q50, stop 1,0 ATR)** | 40386 | 260.6 | -6.47 ± 0.29 | -0.07 | 46.2% | 0.73 | -1685 | — | — | — | 46% / 37% / 17% / 0% |
| sem entrada com |consenso| ≥ 0,5 | 30877 | 199.2 | -6.06 ± 0.33 | +0.34 | 45.8% | 0.75 | -1207 | +0.41 ± 0.15 | +2.8 | +478 ± 38 | 45% / 34% / 20% / 0% |

### Resultado por faixa de |consenso| na entrada (configuração de hoje)

| Faixa de módulo do consenso | Validação: operações | Líquido/op (± EP) | Bruto/op | Teste: operações | Líquido/op (± EP) | Bruto/op |
|---|---|---|---|---|---|---|
| 0.00 a 0.12 | 51 | -12.91 ± 6.02 | -6.51 | 47 | -3.79 ± 4.81 | +2.61 |
| 0.12 a 0.25 | 1066 | -8.40 ± 1.71 | -2.00 | 783 | -5.33 ± 1.67 | +1.07 |
| 0.25 a 0.35 | 14879 | -6.96 ± 0.47 | -0.56 | 10926 | -5.78 ± 0.50 | +0.62 |
| 0.35 a 0.50 | 18735 | -8.26 ± 0.45 | -1.86 | 13759 | -6.29 ± 0.45 | +0.11 |
| 0.50 a 0.65 | 13153 | -7.29 ± 0.55 | -0.89 | 9742 | -6.51 ± 0.46 | -0.11 |
| 0.65 a 1,00 | 7511 | -8.78 ± 0.66 | -2.38 | 5129 | -8.51 ± 0.71 | -2.11 |

Operações com módulo de consenso abaixo de 0.25 entraram pela leitura rápida ou pelo motor principal.

### Decisão

Nenhuma alternativa de E4 superou a configuração de hoje na validação (com pelo menos 10 operações por dia). **Sem candidata: nada muda.**

## 9. E5 — Só famílias de reversão e liquidez

Só as famílias Reversão e Liquidez votam. O gancho `weightOf` existente não consegue expressar isso: ele pesa cada especialista DENTRO da família, e a nota da família é uma média normalizada, então multiplicar todos os pesos de uma família não muda nada, e peso zero divide por zero. O laboratório, sem tocar no motor, marca os especialistas das outras famílias como "sem dados", que é o caminho que o consenso já trata. Com o motor principal desligado, o gatilho do motor de sinais também não abre operação. A família Liquidez é medida só pelas varreduras (não há histórico do livro de ofertas).

### Validação 2026-S1

| Alternativa | Operações | Por dia | Líquido por operação (± EP) | Bruto por operação | Acerto líquido | Profit factor | Líquido por dia | Δ líquido/op contra hoje (± EP) | Δ em EPs | Δ líquido/dia contra hoje (± EP) | Saídas: alvo / stop / virada / tempo |
|---|---|---|---|---|---|---|---|---|---|---|---|
| **Hoje (alvo q50, stop 1,0 ATR)** | 55395 | 306.0 | -7.76 ± 0.29 | -1.36 | 45.1% | 0.73 | -2375 | — | — | — | 45% / 38% / 17% / 0% |
| só Reversão + Liquidez (motor principal desligado) | 37180 | 205.4 | -6.61 ± 0.37 | -0.21 | 48.5% | 0.78 | -1358 | +1.15 ± 0.43 | +2.7 | +1016 ± 111 | 47% / 43% / 10% / 1% |
| só Reversão (motor principal desligado) | 19028 | 105.1 | -5.86 ± 0.47 | +0.54 | 50.4% | 0.80 | -617 | +1.89 ± 0.49 | +3.9 | +1758 ± 98 | 50% / 47% / 2% / 1% |
| só Liquidez (motor principal desligado) | 31829 | 175.9 | -6.96 ± 0.40 | -0.56 | 48.7% | 0.77 | -1224 | +0.80 ± 0.44 | +1.8 | +1151 ± 107 | 47% / 44% / 9% / 1% |
| só Reversão + Liquidez (motor principal ligado) | 37398 | 206.6 | -6.65 ± 0.37 | -0.25 | 48.5% | 0.78 | -1375 | +1.11 ± 0.42 | +2.6 | +1000 ± 109 | 47% / 43% / 10% / 1% |

### Teste 2026-S2 (fora da amostra)

| Alternativa | Operações | Por dia | Líquido por operação (± EP) | Bruto por operação | Acerto líquido | Profit factor | Líquido por dia | Δ líquido/op contra hoje (± EP) | Δ em EPs | Δ líquido/dia contra hoje (± EP) | Saídas: alvo / stop / virada / tempo |
|---|---|---|---|---|---|---|---|---|---|---|---|
| **Hoje (alvo q50, stop 1,0 ATR)** | 40386 | 260.6 | -6.47 ± 0.29 | -0.07 | 46.2% | 0.73 | -1685 | — | — | — | 46% / 37% / 17% / 0% |
| só Reversão + Liquidez (motor principal desligado) | 26654 | 172.0 | -6.35 ± 0.35 | +0.05 | 49.1% | 0.75 | -1092 | +0.12 ± 0.41 | +0.3 | +593 ± 90 | 48% / 43% / 9% / 1% |
| só Reversão (motor principal desligado) | 14343 | 92.5 | -5.45 ± 0.50 | +0.95 | 51.2% | 0.78 | -505 | +1.01 ± 0.58 | +1.8 | +1180 ± 97 | 50% / 47% / 2% / 1% |
| só Liquidez (motor principal desligado) | 22590 | 145.7 | -6.49 ± 0.37 | -0.09 | 49.3% | 0.75 | -946 | -0.02 ± 0.42 | -0.1 | +739 ± 88 | 48% / 43% / 8% / 1% |
| só Reversão + Liquidez (motor principal ligado) | 26803 | 172.9 | -6.31 ± 0.35 | +0.09 | 49.1% | 0.75 | -1092 | +0.15 ± 0.41 | +0.4 | +593 ± 90 | 47% / 43% / 9% / 1% |

### Decisão

Candidata escolhida na validação: **só Reversão (motor principal desligado)** (Δ líquido/op na validação: +1.89 ± 0.49).

Confirmação no teste de **só Reversão (motor principal desligado)**, nos quatro preenchimentos da regra e nos dois da guarda:

| Preenchimento | Líquido/op hoje | Líquido/op alternativa | Δ líquido/op (± EP) | Δ em EPs | Δ bruto/op | Δ líquido/dia (± EP) |
|---|---|---|---|---|---|---|
| Entrada no fechamento da leitura, stop exato (modelo de hoje) | -6.47 | -5.45 | +1.01 ± 0.58 | +1.8 | +1.01 | +1180 ± 97 |
| Entrada na abertura do candle seguinte, stop exato | -6.47 | -5.46 | +1.01 ± 0.58 | +1.8 | +1.01 | +1180 ± 97 |
| Entrada no fechamento da leitura, stop pago no fechamento do candle que tocou | -9.69 | -10.08 | -0.39 ± 0.64 | -0.6 | -0.39 | +1592 ± 112 |
| Entrada na abertura do candle seguinte, stop pago no fechamento do candle que tocou | -9.69 | -10.08 | -0.39 ± 0.64 | -0.6 | -0.39 | +1593 ± 112 |
| Guarda: entrada no fechamento, alvo E stop pagos no fechamento do candle que tocou | -4.83 | -4.80 | +0.03 ± 0.71 | +0.0 | +0.03 | +814 ± 113 |
| Guarda: entrada na abertura seguinte, alvo E stop pagos no fechamento do candle que tocou | -4.83 | -4.80 | +0.03 ± 0.71 | +0.0 | +0.03 | +814 ± 113 |

- Melhora de mais de 2 EP no teste: **não** (Δ = +1.01, EP = 0.58, +1.8 EP). Passaria no limite de Bonferroni de 3.21 EP: não.
- Mesmo sinal (melhora) nos quatro preenchimentos: **não**.
- Bruto por operação não piora: **não**.
- Líquido por dia melhora: **sim** (+1180 ± 97 por dia; operações por dia: 260.6 → 92.5).
- Guarda (alvo e stop pagos no fechamento do candle que tocou): melhora de mais de 2 EP nas duas entradas: **não** (Δ = +0.03 ± 0.71).

**Resultado: REJEITADA.** O padrão não muda.

## 10. E6 — Saída por tempo pela projeção

Hoje a operação é encerrada por tempo em 10 candles. Alternativa: encerrar no limite superior de candles da projeção (barsHigh) + 1.

### Validação 2026-S1

| Alternativa | Operações | Por dia | Líquido por operação (± EP) | Bruto por operação | Acerto líquido | Profit factor | Líquido por dia | Δ líquido/op contra hoje (± EP) | Δ em EPs | Δ líquido/dia contra hoje (± EP) | Saídas: alvo / stop / virada / tempo |
|---|---|---|---|---|---|---|---|---|---|---|---|
| **Hoje (alvo q50, stop 1,0 ATR)** | 55395 | 306.0 | -7.76 ± 0.29 | -1.36 | 45.1% | 0.73 | -2375 | — | — | — | 45% / 38% / 17% / 0% |
| saída por tempo em barsHigh + 1 candles | 55665 | 307.5 | -7.50 ± 0.28 | -1.10 | 45.4% | 0.72 | -2308 | +0.26 ± 0.08 | +3.4 | +67 ± 23 | 40% / 36% / 14% / 10% |

### Teste 2026-S2 (fora da amostra)

| Alternativa | Operações | Por dia | Líquido por operação (± EP) | Bruto por operação | Acerto líquido | Profit factor | Líquido por dia | Δ líquido/op contra hoje (± EP) | Δ em EPs | Δ líquido/dia contra hoje (± EP) | Saídas: alvo / stop / virada / tempo |
|---|---|---|---|---|---|---|---|---|---|---|---|
| **Hoje (alvo q50, stop 1,0 ATR)** | 40386 | 260.6 | -6.47 ± 0.29 | -0.07 | 46.2% | 0.73 | -1685 | — | — | — | 46% / 37% / 17% / 0% |
| saída por tempo em barsHigh + 1 candles | 40539 | 261.5 | -6.21 ± 0.30 | +0.19 | 46.7% | 0.73 | -1624 | +0.26 ± 0.07 | +3.8 | +61 ± 18 | 42% / 35% / 14% / 9% |

### Decisão

Candidata escolhida na validação: **saída por tempo em barsHigh + 1 candles** (Δ líquido/op na validação: +0.26 ± 0.08).

Confirmação no teste de **saída por tempo em barsHigh + 1 candles**, nos quatro preenchimentos da regra e nos dois da guarda:

| Preenchimento | Líquido/op hoje | Líquido/op alternativa | Δ líquido/op (± EP) | Δ em EPs | Δ bruto/op | Δ líquido/dia (± EP) |
|---|---|---|---|---|---|---|
| Entrada no fechamento da leitura, stop exato (modelo de hoje) | -6.47 | -6.21 | +0.26 ± 0.07 | +3.8 | +0.26 | +61 ± 18 |
| Entrada na abertura do candle seguinte, stop exato | -6.47 | -6.21 | +0.26 ± 0.07 | +3.8 | +0.26 | +61 ± 18 |
| Entrada no fechamento da leitura, stop pago no fechamento do candle que tocou | -9.69 | -9.31 | +0.38 ± 0.07 | +5.1 | +0.38 | +89 ± 20 |
| Entrada na abertura do candle seguinte, stop pago no fechamento do candle que tocou | -9.69 | -9.31 | +0.38 ± 0.07 | +5.1 | +0.38 | +89 ± 20 |
| Guarda: entrada no fechamento, alvo E stop pagos no fechamento do candle que tocou | -4.83 | -4.93 | -0.10 ± 0.08 | -1.2 | -0.10 | -31 ± 22 |
| Guarda: entrada na abertura seguinte, alvo E stop pagos no fechamento do candle que tocou | -4.83 | -4.93 | -0.10 ± 0.08 | -1.2 | -0.10 | -31 ± 22 |

- Melhora de mais de 2 EP no teste: **sim** (Δ = +0.26, EP = 0.07, +3.8 EP). Passaria no limite de Bonferroni de 3.21 EP: sim.
- Mesmo sinal (melhora) nos quatro preenchimentos: **sim**.
- Bruto por operação não piora: **sim**.
- Líquido por dia melhora: **sim** (+61 ± 18 por dia; operações por dia: 260.6 → 261.5).
- Guarda (alvo e stop pagos no fechamento do candle que tocou): melhora de mais de 2 EP nas duas entradas: **não** (Δ = -0.10 ± 0.08).

Placebo (diagnóstico, não entra na regra): com TODAS as direções invertidas (compra vira venda), a configuração de hoje mede -0.69 bruto por operação e a candidata -0.76; a diferença é -0.07 ± 0.07. Com as direções certas a diferença é +0.26. Se as duas diferenças são parecidas, o ganho vem da geometria de saída e do modelo de preenchimento, não do lado escolhido pelo Oráculo.

**Resultado: passou na regra original dos quatro preenchimentos, mas foi BARRADA pela guarda.** O padrão não muda. Para ligar à mão: `OracleSignal(stopAtr = 1.0, targetAtr = 0.0, timeByProjection = true)`.

## 11. Resultado: o que foi adotado e o que foi rejeitado

Período de teste, entrada no fechamento da leitura, stop exato. Hoje: -6.47 ± 0.29 líquido por operação, -0.07 bruto, 260.6 operações por dia, -1685 por dia.

| Experimento · candidata | Líquido/op | Bruto/op | Operações/dia | Δ líquido/op contra hoje (± EP) | Δ em EPs | Δ líquido/dia (± EP) | Δ líquido/op com alvo e stop no fechamento do candle (± EP) | Passou na regra original | Adotada |
|---|---|---|---|---|---|---|---|---|---|
| E1 · alvo 3,0 ATR, stop 0,75 ATR | -1.69 | +4.71 | 235.9 | +4.77 ± 0.21 | +22.8 | +1285 ± 75 | +0.00 ± 0.24 | sim | não |
| E2 · Piso de volatilidade | sem candidata na validação | — | — | — | — | — | — | não | não |
| E3 · sem saída por virada | -6.39 | +0.01 | 230.0 | +0.08 ± 0.17 | +0.5 | +216 ± 44 | -0.78 ± 0.23 | não | não |
| E4 · Teto de consenso | sem candidata na validação | — | — | — | — | — | — | não | não |
| E5 · só Reversão (motor principal desligado) | -5.45 | +0.95 | 92.5 | +1.01 ± 0.58 | +1.8 | +1180 ± 97 | +0.03 ± 0.71 | não | não |
| E6 · saída por tempo em barsHigh + 1 candles | -6.21 | +0.19 | 261.5 | +0.26 ± 0.07 | +3.8 | +61 ± 18 | -0.10 ± 0.08 | sim | não |

**Nada foi adotado. Nenhum padrão do Oráculo mudou.** Nenhuma das 38 alternativas passou na regra e na guarda no período de teste; o sinal continua como estava (`OracleSignal()` é igual a `OracleSignal.LEGACY`).

Rejeitadas e por quê:

- E1 (alvo 3,0 ATR, stop 0,75 ATR): passou na regra original dos quatro preenchimentos, mas com alvo e stop pagos no fechamento do candle a melhora não passa de 2 EP (guarda).
- E2: nenhuma alternativa superou hoje na validação.
- E3 (sem saída por virada): não passou de 2 EP; o sinal muda entre preenchimentos; o bruto piora.
- E4: nenhuma alternativa superou hoje na validação.
- E5 (só Reversão (motor principal desligado)): não passou de 2 EP; o sinal muda entre preenchimentos; o bruto piora.
- E6 (saída por tempo em barsHigh + 1 candles): passou na regra original dos quatro preenchimentos, mas com alvo e stop pagos no fechamento do candle a melhora não passa de 2 EP (guarda).

Como ler isso. O resultado bruto de hoje é -0.07 por operação no teste: o lado escolhido não tem vantagem mensurável antes do custo, e cada operação custa em média o próprio custo de US$ 6.4. Na grade E1 aparece um padrão regular (stop mais curto e alvo mais longe medem melhor, e o melhor ponto fica no canto da grade), mas ele não vem da direção: com todas as direções invertidas o ganho é quase o mesmo (placebo), e com alvo e stop pagos no fechamento do candle que tocou ele desaparece. O que os dados mostram é que o candle que toca um nível fecha, em média, além dele. Pagar o stop no preço exato fica com essa diferença a favor; pagar o alvo no preço exato abre mão dela. Um alvo de 1 ATR é tocado em quase metade das operações e um de 3 ATR em menos de uma em dez: a diferença entre as configurações é essa contabilidade, não previsão. Para quem deixa stop e alvo como ordens na corretora e é executado no preço da ordem, o stop curto com alvo longo perdeu menos nesta medição; para quem sai à mão quando o aplicativo avisa, não há diferença medida. Como o laboratório não sabe como cada pessoa executa e não mediu a execução real, o padrão não muda.

Piso de volatilidade (E2) e teto de consenso (E4) só reduzem o número de operações: a perda por dia cai porque se opera menos, e o líquido por operação não melhora. Isso não é melhoria do sinal.

## 12. Números para a tela (configuração padrão resultante)

Contagem medida de alvo antes do stop e acerto de equilíbrio implicado por alvo, stop e custo, por nível, no período de teste, em candles fechados. O acerto de equilíbrio de uma operação é (stop + custo) / (alvo + stop): a parcela de operações que precisa chegar ao alvo antes do stop para empatar depois do custo. As saídas por virada e por tempo não entram nessa conta, por isso a comparação é indicativa. Estes são os números gravados em `OracleSignalStats.kt` e os únicos que o aplicativo pode mostrar como "medido"; sempre com as palavras "candle fechado, período de teste".

| Nível | Operações | Por dia | Saiu no alvo | Saiu no stop | Alvo antes do stop (alvo / (alvo + stop)) | Acerto de equilíbrio médio | Retorno/risco médio | Líquido/op (± EP) | Bruto/op |
|---|---|---|---|---|---|---|---|---|---|
| Referência 5.2 | 30612 | 197.5 | 48.8% | 45.2% | 51.9% | 59.0% | 1.00 | -6.33 ± 0.34 | +0.07 |
| Agressivo | 40386 | 260.6 | 45.8% | 36.8% | 55.5% | 58.7% | 1.01 | -6.47 ± 0.29 | -0.07 |
| Muito agressivo | 43523 | 280.8 | 43.9% | 31.9% | 57.9% | 58.6% | 1.01 | -6.51 ± 0.24 | -0.11 |
| Ultra agressivo | 46006 | 296.8 | 42.1% | 28.0% | 60.0% | 58.6% | 1.01 | -6.46 ± 0.22 | -0.06 |

Leitura para o nível Agressivo: 55.5% das operações que terminaram em alvo ou stop chegaram ao alvo; para empatar depois do custo seriam necessários 58.7% em média. A contagem medida fica abaixo do equilíbrio.

Conferência com a tabela já embarcada (`ScalpStats.oracleLevels`, laboratório de scalping), líquido por operação no teste com a configuração anterior (as pequenas diferenças vêm de aquela tabela ter sido gravada por uma execução mais antiga; o laboratório de scalping rodado de novo sobre o código atual dá exatamente os números daqui; a tabela embarcada não foi regravada nesta tarefa): Referência 5.2 -6.33 aqui contra -6.34 lá; Agressivo -6.47 aqui contra -6.44 lá; Muito agressivo -6.51 aqui contra -6.49 lá; Ultra agressivo -6.46 aqui contra -6.45 lá.

## 13. Campos de exibição acrescentados ao motor

Funções puras, sem mudança de comportamento, para o aplicativo mostrar a conta junto com o sinal:

- `OracleOp.rr`: distância do alvo dividida pela distância do stop.
- `OracleOp.breakEven`: parcela de alvo antes do stop necessária para empatar depois do custo, para aquele alvo e aquele stop (`Oracle.breakEven`).
- `OracleOp.targetBelowCost`: verdadeiro quando a distância inteira até o alvo não paga o custo.
- `OracleOp.measuredHit` e `OracleView.measuredHit`: a contagem medida do nível em uso (`MeasuredHit`: parcela, número de operações, parcelas de alvo e de stop, equilíbrio médio e o rótulo "candle fechado, período de teste"). É nulo para XAUUSD: não medido.
- `Projection.rr`, `Projection.breakEven(custo)`, `Projection.targetBelowCost(custo)` e `OracleView.cost`: a mesma conta para a projeção indicativa, antes de existir operação.
- `OracleDesk.cost`: custo usado pelos filtros, pelo resultado virtual e por esses campos; começa em `inst.defaultCost` e o aplicativo pode gravar o custo do usuário. Sem gravar, nada muda.

## 14. Como reproduzir

```
gradle :engine:run --offline -q --args="signal <BTCUSDT_M1.csv> docs/oracle-signal-lab.md engine/src/main/kotlin/btc/engine/OracleSignalStats.kt [custo] [cache.bin]"
```

O arquivo de cache (opcional) guarda só a passagem por candle (o que cada especialista disse), para repetir o laboratório mais rápido. Sementes fixas: o resultado é o mesmo a cada execução.
