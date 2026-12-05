# BTC Signal — Laboratório do conselho do Oráculo (intérpretes e profetas)

Este arquivo é escrito inteiro pelo laboratório (`Backtest oraclecouncil`): nenhum número aqui foi digitado à mão.

O conselho são dois grupos que ajudam o Oráculo. Os **intérpretes** traduzem, cada um sobre um assunto, o que o Oráculo já lê para o que quem faz scalp rápido de BTC precisa saber: uma frase curta, os números por trás dela e uma posição (a favor, contra ou neutro) sobre o lado em questão. Os **profetas** são donos, cada um, de UMA tabela contada aqui sobre candles reais, e só repetem o que a tabela contou: uma frequência do passado, com o número de casos e o período. Nada disso é inteligência artificial: são regras fixas e contas, as frases são montadas por regra a partir de números que o motor tem, e nenhum profeta prevê nada.

Dados reais Binance BTCUSDT M1, 2025-01-01 a 2026-12-02. Custo de US$ 6.4 por operação (ida e volta, por 1 BTC). Tudo é simulação sobre preços históricos em **candles fechados**, nível Agressivo, com o sinal padrão do Oráculo (`OracleSignal()`); o stop é conferido antes do alvo. Nenhuma ordem real foi enviada.

Calendário: **Seleção 2026-S1** (2026-01-01 a 2026-06-30, 181 dias) para montar as tabelas dos profetas e escolher; **Teste 2026-S2** (2026-07-01 a 2026-12-02, 155 dias) para conferir. É o mesmo corte "validação / teste" dos laboratórios anteriores. A tabela de projeção do Oráculo vem de 2025 e não foi refeita.

Nada aqui é promessa de acerto ou de lucro. O resultado líquido medido do Oráculo é negativo em todas as linhas desta página.

## 1. Regra de adoção (escrita antes dos números)

A pergunta é se o conselho, além de informar, deve poder **vetar** uma entrada do Oráculo. Variantes, definidas antes de rodar:

- **V0** — hoje: o Oráculo sem conselho.
- **V1** — veta a entrada quando pelo menos k intérpretes estão contra; k ∈ {1, 2, 3, 4}, escolhido só na seleção (o k de maior líquido por operação entre os que fazem pelo menos 10 operações por dia; se nenhum supera hoje na seleção, V1 não tem candidata).
- **V2** — veta quando a célula do Profeta do Desfecho para aquela entrada tem resultado bruto negativo na seleção. A regra lê só a coluna da seleção; a coluna de teste da tabela nunca é lida por regra nenhuma. Na seleção esta variante melhora por construção (ela foi desenhada sobre esses mesmos dados): só o teste diz alguma coisa.
- **V3** — veta só pelos intérpretes do Custo e da Execução manual.
- **V4** — V1 com o k escolhido e V2 juntos.

Um veto vira padrão somente se, no período de **teste**, TODAS as condições valem (são as do laboratório do sinal, com os mesmos preenchimentos):

1. o líquido por operação melhora em mais de 2 erros-padrão (EP) da diferença pareada por dia (bootstrap de dias inteiros, 2000 reamostragens, os mesmos dias para hoje e para a variante);
2. o sinal da diferença é o mesmo nos quatro preenchimentos (entrada no fechamento da leitura ou na abertura do candle seguinte; stop exato ou pago no fechamento do candle que tocou);
3. o resultado bruto por operação não piora em nenhum dos quatro;
4. o líquido por DIA também melhora. "Só opera menos" não é melhoria;
5. guarda: o ganho sobrevive quando alvo E stop são pagos no fechamento do candle que tocou (mais de 2 EP nas duas entradas).
6. guarda de estabilidade (**acrescentada DEPOIS da primeira execução; dito aqui para não parecer que estava na regra original**). A primeira execução mostrou uma variante passando nas cinco condições acima no teste sem ter mostrado o mesmo ganho na seleção. Os profetas já se marcam "instável" quando seleção e teste diferem em mais de 2 EP; o mesmo critério passa a valer para um veto: ele só é adotado se o ganho de líquido por operação também for positivo na seleção e se o ganho da seleção e o do teste não diferirem em mais de 2 EP da diferença. Esta guarda só pode barrar uma adoção, nunca causar uma, e cada decisão mostra o resultado das cinco condições originais sozinhas, para quem discordar dela.

Diagnóstico que não entra na regra: para toda variante que passa nas quatro primeiras condições, o laboratório repete o teste com TODAS as direções invertidas (compra vira venda). Se o veto "melhora" igual com as direções trocadas, o ganho não vem de o conselho reconhecer entradas ruins do Oráculo, e sim da geometria de alvo e stop das entradas que ele deixa passar.

Comparações múltiplas: são 7 alternativas (4 valores de k, V2, V3 e V4). Ao lado de "2 EP" aparece o limite de Bonferroni para 7 comparações: **2.69 EP**. A regra codificada é 2 EP; quem passa de 2 EP mas não do limite de Bonferroni é marcado como tal.

**Este período de teste já foi usado.** Os laboratórios de scalping, do Oráculo, das salas, das mentes e do sinal já olharam para 2026-S2. As regras dos intérpretes e as chaves das tabelas foram escritas por quem conhecia aqueles relatórios. Por isso mesmo uma aprovação aqui seria evidência mais fraca do que parece, e uma reprovação é o resultado esperado de um filtro que não tem informação.

Se nada passar, o conselho é **só informação**: `OracleCouncilStats.councilVetoes = false`, e o Oráculo decide exatamente como decidia. Se mais de uma variante passar, fica a de maior Δ em EPs. `CouncilVeto.OFF` sempre restaura o comportamento anterior.

Observação sobre a condição do bruto: o custo é fixo por operação, então a diferença de bruto por operação é igual à de líquido por operação. Ela está codificada e conferida, mas não acrescenta informação à primeira.

## 2. O que NÃO foi medido

- **XAUUSD: não medido.** Não há histórico da corretora. No ouro todos os profetas respondem "não medido" e os intérpretes falam só da conta e da leitura do momento, sem nenhum número histórico.
- **Candle em formação.** O aplicativo lê dentro do candle; aqui só candles fechados. As tabelas dos profetas valem para o fechamento do candle; dentro do candle o conselho usa o último candle FECHADO para o impulso e para o nível.
- **Atraso da entrada manual.** O Intérprete da Execução manual é uma regra de preço (0.25 ATR além do preço sinalizado), não uma medição: segundos de reação, digitação e execução na corretora não têm histórico. Em candles fechados o preço da decisão quase sempre é o preço do sinal, então V3 mede, na prática, o Intérprete do Custo.
- **Spread e escorregamento variáveis.** O custo é fixo em US$ 6.4.
- **Os limites dos intérpretes não foram otimizados.** São regras escritas uma vez (seção 3); o laboratório mede o que elas valeram, não procura os melhores limites.

## 3. Os intérpretes e as regras deles

| Intérprete | O que lê | Contra quando | A favor quando |
|---|---|---|---|
| Estrutura | posição do preço na faixa dos últimos 20 candles, topos e fundos confirmados, distância ao último pivô | compra em 80% da faixa ou acima (venda em 20% ou abaixo): "comprando no topo da faixa"; ou contra a estrutura de topos e fundos | a favor da estrutura; ou, com estrutura mista, compra até 35% da faixa (venda de 65% para cima) |
| Custo | alvo, stop e custo da mesa: retorno/risco e parcela de alvo antes do stop que empata, `(stop + custo) / (alvo + stop)` | alvo menor que 3 custos ("não paga o custo") ou empate em 62% ou mais | empate em 55% ou menos |
| Tempo | segundo dentro do candle M1, candles da operação contra os candles da projeção, distância da saída por tempo | operação além do limite superior de candles da projeção | operação dentro dessa janela (sem operação é sempre neutro) |
| Consenso | quantas das 11 famílias apoiam o lado, quem diverge, e o fato medido sobre consenso esticado | alguma família a ≤ −0,4 contra o lado, ou tantas famílias contra quanto a favor; ou consenso ≥ 0.5 quando a tabela gerada mostra essas entradas piores por mais de 2 EP | 3 ou mais famílias a favor e nenhuma contra |
| Volatilidade | ATR em custos, percentil do ATR nos últimos 300 candles, folga do filtro de custo do Oráculo | ATR abaixo de 4 custos, ou percentil abaixo de 10 | ATR de 8 custos ou mais e percentil 50 ou mais |
| Saída | com operação aberta: quantas famílias que apoiavam a entrada ainda apoiam, distância ao stop e ao alvo em ATR, risco de virada | menos da metade das famílias da entrada ainda apoia, ou consenso do outro lado, ou leitura rápida a ≤ −0,25 | tese de pé e consenso em pelo menos metade do da entrada (sem operação é neutro) |
| Execução manual | distância do preço ao preço sinalizado, em ATR e em custos | "entrada passou": mais de 0.25 ATR a favor desde o sinal, ou mais de metade do caminho até o stop contra | "entrada ainda válida até <preço>" |

### O que os intérpretes diziam nas entradas de hoje

Cada entrada do Oráculo de hoje (V0), com a leitura do conselho no instante da decisão. Bruto e líquido por operação, EP por blocos de dia. Esta tabela é descritiva: ela mostra se a posição de cada intérprete separou entradas melhores de piores.

| Intérpretes contra na entrada | Seleção: operações | Bruto/op (± EP) | Teste: operações | Bruto/op (± EP) |
|---|---|---|---|---|
| 0 | 10040 | -0.86 ± 0.76 | 6910 | +0.90 ± 0.76 |
| 1 | 22356 | -0.80 ± 0.44 | 15469 | +0.33 ± 0.50 |
| 2 | 15679 | -2.05 ± 0.46 | 11656 | -0.63 ± 0.38 |
| 3 | 5845 | -2.38 ± 0.51 | 4899 | -1.22 ± 0.39 |
| 4 ou mais | 1475 | -1.86 ± 0.59 | 1452 | -0.45 ± 0.61 |

| Intérprete | Posição na entrada | Seleção: operações | Bruto/op (± EP) | Teste: operações | Bruto/op (± EP) |
|---|---|---|---|---|---|
| Estrutura | a favor | 12166 | -1.33 ± 0.49 | 8973 | +1.24 ± 0.61 |
| Estrutura | contra | 32909 | -1.49 ± 0.36 | 23863 | -0.44 ± 0.32 |
| Estrutura | neutro | 10320 | -0.97 ± 0.58 | 7550 | -0.44 ± 0.59 |
| Custo | a favor | 16079 | -0.43 ± 0.75 | 7853 | +0.67 ± 1.11 |
| Custo | contra | 9557 | -1.94 ± 0.33 | 8852 | -1.34 ± 0.33 |
| Custo | neutro | 29759 | -1.68 ± 0.33 | 23681 | +0.17 ± 0.29 |
| Tempo | neutro | 55395 | -1.36 ± 0.29 | 40386 | -0.07 ± 0.29 |
| Consenso | a favor | 30904 | -0.57 ± 0.36 | 22069 | -0.09 ± 0.39 |
| Consenso | contra | 17208 | -3.07 ± 0.46 | 12972 | -0.57 ± 0.45 |
| Consenso | neutro | 7283 | -0.66 ± 0.71 | 5345 | +1.29 ± 0.73 |
| Volatilidade | a favor | 14188 | -3.31 ± 0.82 | 8568 | +0.47 ± 1.05 |
| Volatilidade | contra | 14857 | -0.64 ± 0.26 | 11594 | +0.10 ± 0.27 |
| Volatilidade | neutro | 26350 | -0.71 ± 0.32 | 20224 | -0.39 ± 0.30 |
| Saída | neutro | 55395 | -1.36 ± 0.29 | 40386 | -0.07 ± 0.29 |
| Execução | a favor | 52704 | -1.32 ± 0.29 | 38286 | -0.03 ± 0.30 |
| Execução | contra | 2691 | -2.04 ± 1.12 | 2100 | -0.71 ± 1.14 |

Na decisão de entrada não há operação aberta, então Tempo e Saída são sempre neutros; eles só tomam posição enquanto a operação é acompanhada.

Fato citado pelo Intérprete do Consenso (gravado em `OracleCouncilStats.strong`): na seleção, as 20664 entradas com módulo de consenso ≥ 0.5 tiveram bruto -1.43 ± 0.43 por operação, contra -1.31 ± 0.34 nas 34731 demais; no teste, -0.80 ± 0.41 (14871) contra +0.36 ± 0.34 (25515). Na seleção a diferença não passa de 2 EP: o intérprete cita o número, mas ele sozinho não o põe contra.

## 4. Os profetas e como cada tabela se saiu fora da amostra

Cada tabela é contada na seleção e recontada, igual, no teste. **Instável** = o valor da seleção e o do teste diferem em mais de 2 EP da diferença (EP por blocos de dia, estimador de razão). Um profeta fala só de células com pelo menos 300 casos na seleção; abaixo disso responde "amostra pequena". Com muitas células, cerca de 1 em 20 passa de 2 EP só por acaso: uma célula instável é um aviso, não uma prova.

### Profeta do Alcance

Depois de uma leitura de lado do Oráculo em candle fechado (toda leitura, tenha virado entrada ou não): nos 5 candles seguintes, parcela em que o preço andou ≥ 0.5 ATR a favor ANTES de ≥ 0.5 ATR contra (candle que toca os dois conta como contra). Célula: terço do percentil de ATR × quem detectou a leitura.

| Célula | Seleção: casos | Valor (± EP) | Teste: casos | Valor (± EP) | Diferença em EPs | Situação | Contra primeiro (seleção) | Excursão a favor q25 / q50 / q75 (ATR, seleção) | Excursão contra q25 / q50 / q75 (ATR, seleção) | Mediana a favor / contra no teste (ATR) |
|---|---|---|---|---|---|---|---|---|---|---|
| volatilidade baixa, consenso ponderado | 66927 | 46.7% ± 0.24% | 59242 | 49.5% ± 0.30% | +7.2 | **instável** | 52.4% | 0.30 / 1.08 / 2.28 | 0.34 / 1.11 / 2.19 | 1.16 / 1.07 |
| volatilidade baixa, leitura rápida | 886 | 44.5% ± 1.57% | 763 | 48.4% ± 1.90% | +1.6 | estável | 54.2% | 0.25 / 1.03 / 2.12 | 0.34 / 1.08 / 2.29 | 1.13 / 0.94 |
| volatilidade baixa, motor principal | 10 | 40.0% ± 13.89% | 4 | 50.0% ± 25.08% | +0.3 | amostra pequena: não fala | 60.0% | 0.27 / 0.76 / 0.99 | 0.36 / 1.13 / 1.52 | 1.12 / 0.17 |
| volatilidade média, consenso ponderado | 42911 | 46.4% ± 0.29% | 38097 | 48.3% ± 0.31% | +4.5 | **instável** | 52.8% | 0.30 / 0.97 / 2.01 | 0.37 / 1.05 / 1.98 | 1.03 / 1.03 |
| volatilidade média, leitura rápida | 499 | 47.1% ± 2.15% | 471 | 51.4% ± 2.30% | +1.4 | estável | 51.5% | 0.28 / 0.97 / 1.90 | 0.27 / 0.97 / 1.89 | 1.12 / 0.80 |
| volatilidade média, motor principal | 8 | 62.5% ± 17.16% | 5 | 60.0% ± 21.98% | -0.1 | amostra pequena: não fala | 37.5% | 0.14 / 1.13 / 2.55 | 0.12 / 1.53 / 2.59 | 1.69 / 0.62 |
| volatilidade alta, consenso ponderado | 50468 | 44.8% ± 0.26% | 45275 | 46.9% ± 0.30% | +5.5 | **instável** | 54.4% | 0.31 / 0.92 / 1.87 | 0.40 / 1.01 / 1.84 | 0.97 / 1.01 |
| volatilidade alta, leitura rápida | 569 | 46.2% ± 2.16% | 511 | 45.0% ± 2.22% | -0.4 | estável | 52.4% | 0.25 / 0.87 / 1.63 | 0.32 / 0.97 / 1.87 | 0.88 / 1.06 |
| volatilidade alta, motor principal | 4 | 50.0% ± 25.07% | 4 | 75.0% ± 23.46% | +0.7 | amostra pequena: não fala | 50.0% | 0.49 / 0.71 / 1.52 | 0.33 / 0.33 / 0.79 | 0.91 / 0.58 |

Células que falam: 6; instáveis: 3.

### Profeta da Continuação

Depois de um candle de impulso (corpo de pelo menos 1.0 ATR): parcela em que o fechamento 3 candles depois estava além do fechamento do impulso, no sentido dele. Célula: tamanho do corpo × sentido.

| Célula | Seleção: casos | Valor (± EP) | Teste: casos | Valor (± EP) | Diferença em EPs | Situação | Devolveu metade do corpo ou mais (seleção / teste) | Movimento médio no sentido do impulso (ATR, seleção) |
|---|---|---|---|---|---|---|---|---|
| impulso de baixa, corpo de 1,0 a 1,5 ATR | 17151 | 47.9% ± 0.42% | 15077 | 50.1% ± 0.45% | +3.6 | **instável** | 34.3% / 33.4% | +0.00 |
| impulso de alta, corpo de 1,0 a 1,5 ATR | 16958 | 48.1% ± 0.39% | 14902 | 49.0% ± 0.46% | +1.5 | estável | 34.3% / 35.4% | -0.00 |
| impulso de baixa, corpo de 1,5 a 2,5 ATR | 9580 | 47.9% ± 0.53% | 9167 | 48.6% ± 0.52% | +1.0 | estável | 28.9% / 29.6% | +0.06 |
| impulso de alta, corpo de 1,5 a 2,5 ATR | 9159 | 47.7% ± 0.51% | 9315 | 48.4% ± 0.55% | +0.9 | estável | 28.9% / 30.5% | +0.05 |
| impulso de baixa, corpo acima de 2,5 ATR | 2407 | 47.4% ± 0.96% | 2738 | 47.5% ± 1.04% | +0.1 | estável | 21.8% / 23.8% | +0.23 |
| impulso de alta, corpo acima de 2,5 ATR | 2334 | 42.7% ± 0.96% | 2951 | 47.3% ± 1.02% | +3.3 | **instável** | 24.2% / 24.0% | -0.00 |

Células que falam: 6; instáveis: 2.

### Profeta do Nível

Depois do primeiro candle que negocia além do último topo (ou fundo) confirmado: parcela em que o fechamento 5 candles depois continuava além do nível (rompimento sustentado). O complemento é o rompimento que falhou.

| Célula | Seleção: casos | Valor (± EP) | Teste: casos | Valor (± EP) | Diferença em EPs | Situação | Distância média além do nível (ATR, seleção) |
|---|---|---|---|---|---|---|---|
| topo rompido com fechamento acima | 9767 | 60.7% ± 0.52% | 8368 | 59.9% ± 0.54% | -1.1 | estável | +0.63 |
| topo tocado com fechamento abaixo | 4129 | 37.4% ± 0.77% | 2883 | 35.7% ± 0.89% | -1.4 | estável | -0.59 |
| fundo rompido com fechamento abaixo | 9699 | 60.3% ± 0.57% | 8526 | 59.8% ± 0.54% | -0.6 | estável | +0.71 |
| fundo tocado com fechamento acima | 3994 | 38.9% ± 0.80% | 2951 | 38.3% ± 0.98% | -0.5 | estável | -0.46 |

Células que falam: 4; instáveis: 0.

### Profeta da Hora

Operações do Oráculo de hoje pela hora UTC da entrada: resultado BRUTO por operação (o líquido é o bruto menos US$ 6.4) e amplitude média do candle de 1 minuto naquela hora.

| Célula | Seleção: casos | Valor (± EP) | Teste: casos | Valor (± EP) | Diferença em EPs | Situação | Líquido/op (seleção / teste) | Amplitude média do candle M1 em US$ (seleção / teste) |
|---|---|---|---|---|---|---|---|---|
| 0 h UTC | 2493 | -1.47 ± 1.10 | 1854 | -2.29 ± 1.17 | -0.5 | estável | -7.87 / -8.69 | 48.9 / 36.7 |
| 1 h UTC | 2379 | -1.79 ± 1.08 | 1823 | +1.60 ± 1.11 | +2.2 | **instável** | -8.19 / -4.80 | 50.4 / 40.5 |
| 2 h UTC | 2372 | -2.40 ± 0.91 | 1701 | +1.66 ± 1.21 | +2.7 | **instável** | -8.80 / -4.74 | 43.8 / 38.0 |
| 3 h UTC | 2238 | -1.89 ± 1.02 | 1618 | +1.43 ± 1.12 | +2.2 | **instável** | -8.29 / -4.97 | 39.1 / 32.4 |
| 4 h UTC | 2201 | -0.12 ± 0.85 | 1521 | +0.39 ± 1.27 | +0.3 | estável | -6.52 / -6.01 | 35.4 / 27.7 |
| 5 h UTC | 2150 | +0.01 ± 1.15 | 1511 | -0.01 ± 0.90 | -0.0 | estável | -6.39 / -6.41 | 36.3 / 29.7 |
| 6 h UTC | 2209 | -1.26 ± 0.85 | 1555 | -0.25 ± 0.93 | +0.8 | estável | -7.66 / -6.65 | 37.1 / 28.0 |
| 7 h UTC | 2159 | +0.14 ± 1.03 | 1580 | -1.34 ± 1.02 | -1.0 | estável | -6.26 / -7.74 | 37.7 / 29.3 |
| 8 h UTC | 2248 | -1.02 ± 0.98 | 1617 | -0.67 ± 0.98 | +0.2 | estável | -7.42 / -7.07 | 40.7 / 34.7 |
| 9 h UTC | 2198 | -3.16 ± 0.81 | 1593 | +0.42 ± 1.35 | +2.3 | **instável** | -9.56 / -5.98 | 37.5 / 31.9 |
| 10 h UTC | 2151 | -1.56 ± 0.85 | 1498 | -0.97 ± 0.91 | +0.5 | estável | -7.96 / -7.37 | 35.3 / 26.8 |
| 11 h UTC | 2207 | -0.37 ± 0.98 | 1521 | -0.55 ± 0.87 | -0.1 | estável | -6.77 / -6.95 | 37.1 / 28.1 |
| 12 h UTC | 2246 | -0.84 ± 0.98 | 1725 | -0.12 ± 1.16 | +0.5 | estável | -7.24 / -6.52 | 44.1 / 39.6 |
| 13 h UTC | 2367 | -1.73 ± 1.31 | 1889 | -0.08 ± 1.43 | +0.8 | estável | -8.13 / -6.48 | 60.2 / 55.8 |
| 14 h UTC | 2486 | -1.20 ± 1.75 | 1881 | -0.89 ± 1.74 | +0.1 | estável | -7.60 / -7.29 | 80.8 / 67.8 |
| 15 h UTC | 2508 | -3.32 ± 1.75 | 1900 | +0.39 ± 1.88 | +1.4 | estável | -9.72 / -6.01 | 78.2 / 61.0 |
| 16 h UTC | 2429 | +1.78 ± 1.44 | 1962 | -0.82 ± 1.25 | -1.4 | estável | -4.62 / -7.22 | 66.8 / 47.4 |
| 17 h UTC | 2398 | -0.30 ± 1.42 | 1895 | +0.34 ± 1.06 | +0.4 | estável | -6.70 / -6.06 | 61.0 / 40.2 |
| 18 h UTC | 2342 | -3.05 ± 1.39 | 1831 | +0.75 ± 1.37 | +1.9 | estável | -9.45 / -5.65 | 56.0 / 35.7 |
| 19 h UTC | 2345 | -1.83 ± 1.25 | 1789 | -1.47 ± 1.09 | +0.2 | estável | -8.23 / -7.87 | 51.2 / 31.0 |
| 20 h UTC | 2245 | -1.69 ± 1.27 | 1519 | -1.24 ± 0.92 | +0.3 | estável | -8.09 / -7.64 | 45.7 / 28.3 |
| 21 h UTC | 2204 | -1.35 ± 1.02 | 1381 | +1.77 ± 1.06 | +2.1 | **instável** | -7.75 / -4.63 | 40.4 / 29.7 |
| 22 h UTC | 2481 | -1.18 ± 1.13 | 1700 | -0.11 ± 0.92 | +0.7 | estável | -7.58 / -6.51 | 48.1 / 31.4 |
| 23 h UTC | 2339 | -2.78 ± 1.03 | 1522 | +0.85 ± 1.11 | +2.4 | **instável** | -9.18 / -5.55 | 43.5 / 30.2 |

Células que falam: 24; instáveis: 6.

### Profeta do Desfecho

O placar das entradas do Oráculo de hoje por contexto: resultado BRUTO por operação e como terminaram. Célula: tendência × ATR acima ou abaixo da mediana × quem detectou a entrada.

| Célula | Seleção: casos | Valor (± EP) | Teste: casos | Valor (± EP) | Diferença em EPs | Situação | Alvo / stop / virada / tempo (seleção) | Alvo / stop / virada / tempo (teste) | Líquido/op (seleção / teste) |
|---|---|---|---|---|---|---|---|---|---|
| tendência fraca, volatilidade baixa, consenso ponderado | 12963 | +0.24 ± 0.42 | 9248 | +0.48 ± 0.35 | +0.4 | estável | 43% / 40% / 16% / 0% | 44% / 38% / 17% / 0% | -6.16 / -5.92 |
| tendência fraca, volatilidade baixa, leitura rápida | 294 | -1.97 ± 2.48 | 198 | +2.50 ± 2.45 | +1.3 | amostra pequena: não fala | 38% / 36% / 25% / 0% | 42% / 27% / 30% / 0% | -8.37 / -3.90 |
| tendência fraca, volatilidade alta, consenso ponderado | 6790 | -1.96 ± 0.79 | 5812 | -0.13 ± 0.63 | +1.8 | estável | 45% / 38% / 17% / 0% | 46% / 36% / 18% / 0% | -8.36 / -6.53 |
| tendência fraca, volatilidade alta, leitura rápida | 104 | -8.05 ± 5.95 | 100 | -1.50 ± 4.42 | +0.9 | amostra pequena: não fala | 38% / 38% / 24% / 0% | 40% / 31% / 29% / 0% | -14.45 / -7.90 |
| tendência moderada, volatilidade baixa, consenso ponderado | 10934 | -0.82 ± 0.43 | 7386 | -0.24 ± 0.45 | +0.9 | estável | 44% / 40% / 16% / 0% | 45% / 38% / 17% / 0% | -7.22 / -6.64 |
| tendência moderada, volatilidade baixa, leitura rápida | 248 | -0.67 ± 2.37 | 188 | +0.23 ± 2.39 | +0.3 | amostra pequena: não fala | 44% / 29% / 27% / 0% | 45% / 28% / 27% / 0% | -7.07 / -6.17 |
| tendência moderada, volatilidade alta, consenso ponderado | 9469 | -2.60 ± 0.76 | 7137 | -1.27 ± 0.67 | +1.3 | estável | 46% / 36% / 18% / 0% | 47% / 37% / 16% / 0% | -9.00 / -7.67 |
| tendência moderada, volatilidade alta, leitura rápida | 181 | -0.13 ± 4.76 | 126 | +0.35 ± 4.53 | +0.1 | amostra pequena: não fala | 44% / 28% / 28% / 0% | 44% / 33% / 22% / 0% | -6.53 / -6.05 |
| tendência moderada, volatilidade alta, motor principal | 1 | -53.50 ± 0.00 | 1 | +36.02 ± 0.00 | — | amostra pequena: não fala | 0% / 100% / 0% / 0% | 100% / 0% / 0% / 0% | -59.90 / +29.62 |
| tendência forte, volatilidade baixa, consenso ponderado | 4560 | -1.75 ± 0.66 | 3121 | -0.43 ± 0.77 | +1.3 | estável | 43% / 39% / 17% / 0% | 45% / 37% / 17% / 0% | -8.15 / -6.83 |
| tendência forte, volatilidade baixa, leitura rápida | 90 | +5.74 ± 4.71 | 59 | +13.18 ± 4.21 | +1.2 | amostra pequena: não fala | 49% / 28% / 23% / 0% | 58% / 24% / 19% / 0% | -0.66 / +6.78 |
| tendência forte, volatilidade baixa, motor principal | 0 | — ± — | 1 | +25.93 ± 0.00 | — | amostra pequena: não fala | — / — / — / — | 100% / 0% / 0% / 0% | — / +19.53 |
| tendência forte, volatilidade alta, consenso ponderado | 9562 | -2.20 ± 0.77 | 6852 | +0.71 ± 0.81 | +2.6 | **instável** | 46% / 36% / 18% / 0% | 48% / 35% / 17% / 0% | -8.60 / -5.69 |
| tendência forte, volatilidade alta, leitura rápida | 199 | -6.66 ± 4.91 | 156 | -2.38 ± 4.63 | +0.6 | amostra pequena: não fala | 39% / 35% / 26% / 1% | 49% / 31% / 20% / 0% | -13.06 / -8.78 |
| tendência forte, volatilidade alta, motor principal | 0 | — ± — | 1 | +59.72 ± 0.00 | — | amostra pequena: não fala | — / — / — / — | 100% / 0% / 0% / 0% | — / +53.32 |

Células que falam: 6; instáveis: 1.

### Resumo dos profetas

| Profeta | Células que falam | Instáveis fora da amostra |
|---|---|---|
| Profeta do Alcance | 6 | 3 |
| Profeta da Continuação | 6 | 2 |
| Profeta do Nível | 4 | 0 |
| Profeta da Hora | 24 | 6 |
| Profeta do Desfecho | 6 | 1 |

Das 6 células do Desfecho que falam, 5 têm bruto negativo na seleção; dessas, 4 continuaram negativas no teste. É sobre essas células que V2 veta.

## 5. O conselho vetando entradas: as variantes

### Seleção 2026-S1

| Variante | Operações | Por dia | Entradas vetadas | Líquido por operação (± EP) | Bruto por operação | Acerto líquido | Líquido por dia | Δ líquido/op contra hoje (± EP) | Δ em EPs | Δ líquido/dia contra hoje (± EP) | Saídas: alvo / stop / virada / tempo |
|---|---|---|---|---|---|---|---|---|---|---|---|
| **V0 — hoje** | 55395 | 306.0 | 0 | -7.76 ± 0.29 | -1.36 | 45.1% | -2375 | — | — | — | 45% / 38% / 17% / 0% |
| V1 — veto com ≥ 1 intérprete contra | 11642 | 64.3 | 45187 | -6.97 ± 0.74 | -0.57 | 45.3% | -448 | +0.79 ± 0.58 | +1.4 | +1926 ± 77 | 44% / 34% / 22% / 0% |
| V1 — veto com ≥ 2 intérpretes contra | 34820 | 192.4 | 22639 | -7.17 ± 0.39 | -0.77 | 45.5% | -1380 | +0.59 ± 0.19 | +3.1 | +995 ± 46 | 45% / 36% / 19% / 0% |
| V1 — veto com ≥ 3 intérpretes contra | 49077 | 271.1 | 7222 | -7.64 ± 0.31 | -1.24 | 45.3% | -2071 | +0.12 ± 0.06 | +2.1 | +303 ± 20 | 45% / 37% / 18% / 0% |
| V1 — veto com ≥ 4 intérpretes contra | 54200 | 299.4 | 1460 | -7.75 ± 0.30 | -1.35 | 45.1% | -2319 | +0.01 ± 0.02 | +0.7 | +55 ± 7 | 45% / 38% / 17% / 0% |
| V2 — veto quando o Profeta do Desfecho mostra bruto negativo na seleção | 15228 | 84.1 | 42224 | -6.49 ± 0.38 | -0.09 | 43.7% | -546 | +1.27 ± 0.34 | +3.7 | +1829 ± 85 | 43% / 39% / 17% / 0% |
| V3 — veto só pelos intérpretes do Custo e da Execução manual | 45307 | 250.3 | 11135 | -7.71 ± 0.34 | -1.31 | 44.8% | -1930 | +0.05 ± 0.09 | +0.5 | +445 ± 31 | 44% / 37% / 18% / 0% |
| V4 — V1 (k = 1) e V2 juntos | 2411 | 13.3 | 52911 | -6.18 ± 1.15 | +0.22 | 43.6% | -82 | +1.57 ± 1.08 | +1.5 | +2292 ± 97 | 43% / 36% / 21% / 0% |

### Teste 2026-S2 (fora da amostra)

| Variante | Operações | Por dia | Entradas vetadas | Líquido por operação (± EP) | Bruto por operação | Acerto líquido | Líquido por dia | Δ líquido/op contra hoje (± EP) | Δ em EPs | Δ líquido/dia contra hoje (± EP) | Saídas: alvo / stop / virada / tempo |
|---|---|---|---|---|---|---|---|---|---|---|---|
| **V0 — hoje** | 40386 | 260.6 | 0 | -6.47 ± 0.29 | -0.07 | 46.2% | -1685 | — | — | — | 46% / 37% / 17% / 0% |
| V1 — veto com ≥ 1 intérprete contra | 8077 | 52.1 | 33191 | -5.63 ± 0.77 | +0.77 | 46.1% | -293 | +0.83 ± 0.60 | +1.4 | +1391 ± 73 | 46% / 33% / 21% / 0% |
| V1 — veto com ≥ 2 intérpretes contra | 24034 | 155.1 | 17617 | -5.99 ± 0.44 | +0.41 | 46.5% | -929 | +0.48 ± 0.21 | +2.2 | +756 ± 42 | 46% / 35% / 19% / 0% |
| V1 — veto com ≥ 3 intérpretes contra | 34789 | 224.4 | 6226 | -6.31 ± 0.34 | +0.09 | 46.4% | -1415 | +0.16 ± 0.07 | +2.2 | +269 ± 19 | 46% / 36% / 18% / 0% |
| V1 — veto com ≥ 4 intérpretes contra | 39179 | 252.8 | 1435 | -6.43 ± 0.30 | -0.03 | 46.3% | -1626 | +0.03 ± 0.02 | +1.4 | +59 ± 7 | 46% / 37% / 17% / 0% |
| V2 — veto quando o Profeta do Desfecho mostra bruto negativo na seleção | 10791 | 69.6 | 30923 | -5.85 ± 0.36 | +0.55 | 45.0% | -407 | +0.61 ± 0.33 | +1.8 | +1277 ± 78 | 45% / 37% / 18% / 0% |
| V3 — veto só pelos intérpretes do Custo e da Execução manual | 31186 | 201.2 | 9841 | -6.05 ± 0.37 | +0.35 | 46.1% | -1218 | +0.41 ± 0.12 | +3.4 | +467 ± 30 | 46% / 36% / 18% / 0% |
| V4 — V1 (k = 1) e V2 juntos | 1649 | 10.6 | 38388 | -4.98 ± 1.14 | +1.42 | 45.4% | -53 | +1.48 ± 1.07 | +1.4 | +1632 ± 92 | 45% / 34% / 21% / 0% |

Escolha de k (só na seleção): **k = 1**.

A tabela do teste mostra todas as linhas para quem quiser conferir; a decisão abaixo usa, em V1, só o k escolhido na seleção.

### Decisão, variante por variante (período de teste)

**V1 — veto com ≥ 1 intérprete contra.** Na seleção: Δ líquido/op +0.79 ± 0.58, operações por dia 306.0 → 64.3.

| Preenchimento | Líquido/op hoje | Líquido/op variante | Δ líquido/op (± EP) | Δ em EPs | Δ bruto/op | Δ líquido/dia (± EP) |
|---|---|---|---|---|---|---|
| Entrada no fechamento da leitura, stop exato (modelo de hoje) | -6.47 | -5.63 | +0.83 ± 0.60 | +1.4 | +0.83 | +1391 ± 73 |
| Entrada na abertura do candle seguinte, stop exato | -6.47 | -5.64 | +0.83 ± 0.60 | +1.4 | +0.83 | +1391 ± 73 |
| Entrada no fechamento da leitura, stop pago no fechamento do candle que tocou | -9.69 | -8.65 | +1.04 ± 0.65 | +1.6 | +1.04 | +2074 ± 97 |
| Entrada na abertura do candle seguinte, stop pago no fechamento do candle que tocou | -9.69 | -8.65 | +1.04 ± 0.65 | +1.6 | +1.04 | +2074 ± 97 |
| Guarda: entrada no fechamento, alvo E stop pagos no fechamento do candle que tocou | -4.83 | -4.13 | +0.70 ± 0.77 | +0.9 | +0.70 | +1043 ± 85 |
| Guarda: entrada na abertura seguinte, alvo E stop pagos no fechamento do candle que tocou | -4.83 | -4.13 | +0.70 ± 0.77 | +0.9 | +0.70 | +1044 ± 85 |

- Melhora de mais de 2 EP no líquido por operação: **não** (Δ = +0.83, EP = 0.60, +1.4 EP). Passaria no limite de Bonferroni de 2.69 EP: não.
- Mesmo sinal (melhora) nos quatro preenchimentos: **sim**.
- Bruto por operação não piora: **sim**.
- Líquido por dia melhora: **sim** (+1391 ± 73 por dia; operações por dia: 260.6 → 52.1). O líquido por dia melhora quando se opera menos uma operação que perde em média o custo; por isso esta condição sozinha não aprova nada.
- Guarda (alvo e stop pagos no fechamento do candle que tocou), mais de 2 EP nas duas entradas: **não** (Δ = +0.70 ± 0.77).
- Guarda de estabilidade (ganho positivo na seleção e a no máximo 2 EP do ganho do teste): **sim** (seleção +0.79 ± 0.58, teste +0.83 ± 0.60; diferença de +0.1 EP).

**Resultado: REJEITADA.**

**V2 — veto quando o Profeta do Desfecho mostra bruto negativo na seleção.** Na seleção: Δ líquido/op +1.27 ± 0.34, operações por dia 306.0 → 84.1.

| Preenchimento | Líquido/op hoje | Líquido/op variante | Δ líquido/op (± EP) | Δ em EPs | Δ bruto/op | Δ líquido/dia (± EP) |
|---|---|---|---|---|---|---|
| Entrada no fechamento da leitura, stop exato (modelo de hoje) | -6.47 | -5.85 | +0.61 ± 0.33 | +1.8 | +0.61 | +1277 ± 78 |
| Entrada na abertura do candle seguinte, stop exato | -6.47 | -5.85 | +0.61 ± 0.33 | +1.8 | +0.61 | +1277 ± 78 |
| Entrada no fechamento da leitura, stop pago no fechamento do candle que tocou | -9.69 | -9.24 | +0.45 ± 0.40 | +1.1 | +0.45 | +1881 ± 99 |
| Entrada na abertura do candle seguinte, stop pago no fechamento do candle que tocou | -9.69 | -9.24 | +0.45 ± 0.40 | +1.1 | +0.45 | +1882 ± 99 |
| Guarda: entrada no fechamento, alvo E stop pagos no fechamento do candle que tocou | -4.83 | -4.31 | +0.52 ± 0.46 | +1.1 | +0.52 | +958 ± 89 |
| Guarda: entrada na abertura seguinte, alvo E stop pagos no fechamento do candle que tocou | -4.83 | -4.32 | +0.52 ± 0.46 | +1.1 | +0.52 | +958 ± 89 |

- Melhora de mais de 2 EP no líquido por operação: **não** (Δ = +0.61, EP = 0.33, +1.8 EP). Passaria no limite de Bonferroni de 2.69 EP: não.
- Mesmo sinal (melhora) nos quatro preenchimentos: **sim**.
- Bruto por operação não piora: **sim**.
- Líquido por dia melhora: **sim** (+1277 ± 78 por dia; operações por dia: 260.6 → 69.6). O líquido por dia melhora quando se opera menos uma operação que perde em média o custo; por isso esta condição sozinha não aprova nada.
- Guarda (alvo e stop pagos no fechamento do candle que tocou), mais de 2 EP nas duas entradas: **não** (Δ = +0.52 ± 0.46).
- Guarda de estabilidade (ganho positivo na seleção e a no máximo 2 EP do ganho do teste): **sim** (seleção +1.27 ± 0.34, teste +0.61 ± 0.33; diferença de -1.4 EP).

**Resultado: REJEITADA.**

**V3 — veto só pelos intérpretes do Custo e da Execução manual.** Na seleção: Δ líquido/op +0.05 ± 0.09, operações por dia 306.0 → 250.3.

| Preenchimento | Líquido/op hoje | Líquido/op variante | Δ líquido/op (± EP) | Δ em EPs | Δ bruto/op | Δ líquido/dia (± EP) |
|---|---|---|---|---|---|---|
| Entrada no fechamento da leitura, stop exato (modelo de hoje) | -6.47 | -6.05 | +0.41 ± 0.12 | +3.4 | +0.41 | +467 ± 30 |
| Entrada na abertura do candle seguinte, stop exato | -6.47 | -6.06 | +0.41 ± 0.12 | +3.4 | +0.41 | +467 ± 30 |
| Entrada no fechamento da leitura, stop pago no fechamento do candle que tocou | -9.69 | -9.30 | +0.39 ± 0.14 | +2.8 | +0.39 | +653 ± 40 |
| Entrada na abertura do candle seguinte, stop pago no fechamento do candle que tocou | -9.69 | -9.30 | +0.39 ± 0.14 | +2.8 | +0.39 | +653 ± 40 |
| Guarda: entrada no fechamento, alvo E stop pagos no fechamento do candle que tocou | -4.83 | -4.47 | +0.36 ± 0.16 | +2.3 | +0.36 | +359 ± 35 |
| Guarda: entrada na abertura seguinte, alvo E stop pagos no fechamento do candle que tocou | -4.83 | -4.47 | +0.36 ± 0.16 | +2.3 | +0.36 | +359 ± 35 |

- Melhora de mais de 2 EP no líquido por operação: **sim** (Δ = +0.41, EP = 0.12, +3.4 EP). Passaria no limite de Bonferroni de 2.69 EP: sim.
- Mesmo sinal (melhora) nos quatro preenchimentos: **sim**.
- Bruto por operação não piora: **sim**.
- Líquido por dia melhora: **sim** (+467 ± 30 por dia; operações por dia: 260.6 → 201.2). O líquido por dia melhora quando se opera menos uma operação que perde em média o custo; por isso esta condição sozinha não aprova nada.
- Guarda (alvo e stop pagos no fechamento do candle que tocou), mais de 2 EP nas duas entradas: **sim** (Δ = +0.36 ± 0.16).
- Guarda de estabilidade (ganho positivo na seleção e a no máximo 2 EP do ganho do teste): **não** (seleção +0.05 ± 0.09, teste +0.41 ± 0.12; diferença de +2.3 EP).

Placebo (diagnóstico, não entra na regra): com todas as direções invertidas, o Oráculo mede -0.69 bruto por operação no teste (37738 operações) e a variante -0.78 (30587); a diferença é -0.08 ± 0.10 (-0.8 EP). Com as direções certas a diferença é +0.41 ± 0.12. Com as direções trocadas o veto não mostra o mesmo ganho.

**Resultado: passou nas cinco condições originais, mas foi BARRADA pela guarda de estabilidade.** O padrão não muda. Para ligar à mão: `OracleCouncil(instrumento, veto = CouncilVeto(contraK = 0, desfecho = false, cost = true))`.

**V4 — V1 (k = 1) e V2 juntos.** Na seleção: Δ líquido/op +1.57 ± 1.08, operações por dia 306.0 → 13.3.

| Preenchimento | Líquido/op hoje | Líquido/op variante | Δ líquido/op (± EP) | Δ em EPs | Δ bruto/op | Δ líquido/dia (± EP) |
|---|---|---|---|---|---|---|
| Entrada no fechamento da leitura, stop exato (modelo de hoje) | -6.47 | -4.98 | +1.48 ± 1.07 | +1.4 | +1.48 | +1632 ± 92 |
| Entrada na abertura do candle seguinte, stop exato | -6.47 | -4.99 | +1.48 ± 1.07 | +1.4 | +1.48 | +1632 ± 92 |
| Entrada no fechamento da leitura, stop pago no fechamento do candle que tocou | -9.69 | -7.95 | +1.74 ± 1.16 | +1.5 | +1.74 | +2440 ± 120 |
| Entrada na abertura do candle seguinte, stop pago no fechamento do candle que tocou | -9.69 | -7.95 | +1.74 ± 1.16 | +1.5 | +1.74 | +2441 ± 120 |
| Guarda: entrada no fechamento, alvo E stop pagos no fechamento do candle que tocou | -4.83 | -3.34 | +1.49 ± 1.38 | +1.1 | +1.49 | +1223 ± 101 |
| Guarda: entrada na abertura seguinte, alvo E stop pagos no fechamento do candle que tocou | -4.83 | -3.34 | +1.49 ± 1.38 | +1.1 | +1.49 | +1223 ± 101 |

- Melhora de mais de 2 EP no líquido por operação: **não** (Δ = +1.48, EP = 1.07, +1.4 EP). Passaria no limite de Bonferroni de 2.69 EP: não.
- Mesmo sinal (melhora) nos quatro preenchimentos: **sim**.
- Bruto por operação não piora: **sim**.
- Líquido por dia melhora: **sim** (+1632 ± 92 por dia; operações por dia: 260.6 → 10.6). O líquido por dia melhora quando se opera menos uma operação que perde em média o custo; por isso esta condição sozinha não aprova nada.
- Guarda (alvo e stop pagos no fechamento do candle que tocou), mais de 2 EP nas duas entradas: **não** (Δ = +1.49 ± 1.38).
- Guarda de estabilidade (ganho positivo na seleção e a no máximo 2 EP do ganho do teste): **sim** (seleção +1.57 ± 1.08, teste +1.48 ± 1.07; diferença de -0.1 EP).

**Resultado: REJEITADA.**

## 6. Resultado

Período de teste, entrada no fechamento da leitura, stop exato. Hoje (V0): -6.47 ± 0.29 líquido por operação, -0.07 bruto, 260.6 operações por dia, -1685 por dia.

| Variante | Líquido/op | Bruto/op | Operações/dia | Δ líquido/op contra hoje (± EP) | Δ em EPs | Δ líquido/dia (± EP) | Δ líquido/op com alvo e stop no fechamento do candle (± EP) | Δ líquido/op na seleção (± EP) | Passou nas cinco condições originais | Adotada |
|---|---|---|---|---|---|---|---|---|---|---|
| V1 — veto com ≥ 1 intérprete contra | -5.63 | +0.77 | 52.1 | +0.83 ± 0.60 | +1.4 | +1391 ± 73 | +0.70 ± 0.77 | +0.79 ± 0.58 | não | não |
| V2 — veto quando o Profeta do Desfecho mostra bruto negativo na seleção | -5.85 | +0.55 | 69.6 | +0.61 ± 0.33 | +1.8 | +1277 ± 78 | +0.52 ± 0.46 | +1.27 ± 0.34 | não | não |
| V3 — veto só pelos intérpretes do Custo e da Execução manual | -6.05 | +0.35 | 201.2 | +0.41 ± 0.12 | +3.4 | +467 ± 30 | +0.36 ± 0.16 | +0.05 ± 0.09 | sim | não |
| V4 — V1 (k = 1) e V2 juntos | -4.98 | +1.42 | 10.6 | +1.48 ± 1.07 | +1.4 | +1632 ± 92 | +1.49 ± 1.38 | +1.57 ± 1.08 | não | não |

**Nenhum veto foi adotado. O conselho é SÓ INFORMAÇÃO** (`OracleCouncilStats.councilVetoes = false`): intérpretes e profetas aparecem ao lado do Oráculo, e o Oráculo decide exatamente como decidia. Conferido neste laboratório: com o conselho ligado e todos os vetos desligados, as 95781 operações dos dois períodos são idênticas, uma a uma, às do Oráculo sem conselho.

Rejeitadas e por quê:

- V1 (veto com ≥ 1 intérprete contra): o líquido por operação não melhora em mais de 2 EP.
- V2 (veto quando o Profeta do Desfecho mostra bruto negativo na seleção): o líquido por operação não melhora em mais de 2 EP.
- V3 (veto só pelos intérpretes do Custo e da Execução manual): passou nas cinco condições originais no teste, mas o ganho não apareceu igual na seleção (guarda de estabilidade).
- V4 (V1 (k = 1) e V2 juntos): o líquido por operação não melhora em mais de 2 EP.

Como ler isso. O resultado bruto do Oráculo de hoje é -1.36 por operação na seleção e -0.07 no teste, contra um custo de 6.4. Todas as 4 variantes conferidas reduzem a perda por DIA no teste (coluna Δ líquido/dia) fazendo menos operações (V1: 52.1 por dia, V2: 69.6 por dia, V3: 201.2 por dia, V4: 10.6 por dia, contra 260.6 de hoje): deixar de fazer operações que perdem, em média, o custo é operar menos, não é o conselho acertando, e por isso a regra pede melhora por OPERAÇÃO que se repita nos dois períodos. Nenhuma variante entregou isso. O conselho fica como leitura: ele diz, sem prometer nada, onde a entrada está na faixa, se a conta paga o custo, se a tese da operação continua de pé e o que foi contado em situações parecidas.

## 7. Custo de cálculo

Uma leitura completa do conselho (7 intérpretes, 5 profetas, a linha de resumo) levou em média **6.4 µs** nesta JVM (60000 leituras montadas com candles reais do período de teste, metade em decisão de entrada e metade com operação aberta; terceira passada, depois de duas de aquecimento). O orçamento era de 60 µs: dentro do orçamento. A medição é de uma máquina de laboratório, não de um telefone.

## 8. Exemplo real de leitura

O que o conselho montou na decisão da entrada de venda do candle de 2026-12-02T23:54:00Z (preço 58950.0). São as frases que o aplicativo recebe, sem edição:

> Conselho sobre a VENDA: 2 a favor, 0 contra, 5 neutros. Profetas com tabela agora: 3 de 5 (2 instáveis).

- **Intérprete da Estrutura** (neutro): Venda no meio da faixa de 20 candles (34%); topos e fundos mistos. Último topo confirmado em 59.050, a 2,0 ATR.
- **Intérprete do Custo** (neutro): Conta no limite: alvo US$ 43, stop US$ 50, custo 6,40; retorno/risco 0,86; empata com 60,7% de alvo antes do stop (regra: contra a partir de 62%, a favor até 55%). Contagem medida no nível (candle fechado, período de teste): 55,5% em 40.386 operações.
- **Intérprete do Tempo** (neutro): Candle fechado: leitura completa do minuto. Movimentos parecidos levaram 1 a 2 candles.
- **Intérprete do Consenso** (a favor): Consenso −0,65 (100% do peso): 7 de 11 famílias a favor da venda, 0 contra. Consenso acima de 0,5: medido (2026-01-01 a 2026-06-30), essas entradas tiveram bruto −1,43 por operação (n=20.664) contra −1,31 nas demais (n=34.731): diferença dentro de 2 erros-padrão. No teste (2026-07-01 a 2026-12-02): −0,80 (n=14.871) contra +0,36 (n=25.515).
- **Intérprete da Volatilidade** (neutro): Volatilidade comum: candle médio de US$ 50 = 7,8 custos, percentil 77. Folga do filtro de custo: 2,2×.
- **Intérprete da Saída** (neutro): Sem operação aberta: nada a acompanhar.
- **Intérprete da Execução manual** (a favor): Entrada ainda válida até 58.937 (regra: até 0,25 ATR além do preço sinalizado, 58.950); agora a 0,00 ATR (0,0 custos).
- **Profeta do Alcance** (instável): Em 50.468 leituras parecidas (volatilidade alta, consenso ponderado; 2026-01-01 a 2026-06-30), nos 5 candles seguintes o preço andou ≥ 0,5 ATR a favor antes de ≥ 0,5 ATR contra em 44,8% delas e o contrário em 54,4% (candle que toca os dois conta como contra). Mediana a favor 0,92 ATR (US$ 46), contra 1,01 ATR (US$ 51). No teste (2026-07-01 a 2026-12-02, n=45.275): 46,9%. INSTÁVEL: seleção e teste diferem em mais de 2 erros-padrão; esta tabela não se repetiu fora da amostra.
- **Profeta da Continuação** (não se aplica agora): Profeta da Continuação: o último candle fechado não foi de impulso (corpo de 0,9 ATR; a tabela começa em 1,0 ATR).
- **Profeta do Nível** (não se aplica agora): Profeta do Nível: o último candle fechado não tocou pela primeira vez um topo ou fundo confirmado.
- **Profeta da Hora** (instável): Entradas do Oráculo às 23 h UTC (2.339 operações, nível Agressivo, candle fechado; 2026-01-01 a 2026-06-30): bruto −2,78 e líquido −9,18 por operação, com custo de 6,40; amplitude média do candle de 1 minuto nessa hora: US$ 43. No teste (2026-07-01 a 2026-12-02, n=1.522): +0,85. INSTÁVEL: seleção e teste diferem em mais de 2 erros-padrão; esta tabela não se repetiu fora da amostra.
- **Profeta do Desfecho**: Em 9.469 entradas do Oráculo como esta (tendência moderada, volatilidade alta, consenso ponderado; nível Agressivo, candle fechado; 2026-01-01 a 2026-06-30): 46% terminaram no alvo, 36% no stop, 18% por virada e 0% por tempo; bruto −2,60 e líquido −9,00 por operação, com custo de 6,40. No teste (2026-07-01 a 2026-12-02, n=7.137): −1,27.

## 9. O que o aplicativo lê

- `OracleDesk(..., council = OracleCouncil(instrumento))` liga o conselho; sem isso `OracleView.council` é nulo e nada muda.
- `OracleView.council: CouncilView?` — `side`, `interpreters`, `prophets`, `favor`, `contra`, `neutral`, `summary`, `veto`.
- `InterpreterNote` — `who` (`Interpreter`), `name`, `stance` (`CouncilStance`: a favor, contra, neutro), `text`, `fields` (os números da frase, por nome).
- `ProphetNote` — `who` (`Prophet`), `name`, `available`, `why` ("não medido", "amostra pequena", "não se aplica agora"), `text`, `n`, `period`, `value`, `nTest`, `valueTest`, `testPeriod`, `unstable`, `fields`.
- `OracleDesk.entryCouncil` — a leitura do conselho na decisão da última entrada chamada.
- `CouncilVeto` — os vetos em uso; os padrões vêm de `OracleCouncilStats` (este laboratório) e `CouncilVeto.OFF` desliga todos.

## 10. Como reproduzir

```
gradle :engine:run --offline -q --args="oraclecouncil <BTCUSDT_M1.csv> docs/oracle-council-lab.md engine/src/main/kotlin/btc/engine/OracleCouncilStats.kt [custo] [cache.bin]"
```

O arquivo de cache (opcional) guarda só a passagem por candle (o que cada especialista disse), no mesmo formato do laboratório do sinal. Sementes fixas: as tabelas e as decisões são as mesmas a cada execução; só o tempo da seção 7 varia com a máquina.
