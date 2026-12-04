# Laboratório das mentes dos traders

Dados reais Binance BTCUSDT M1, 2024-12-31 a 2026-12-02 (1010880 candles). Custo por operação: US$ 6.40 por 1 BTC (ida e volta). Período de escolha (tudo que é ajustado sai daqui): 2024-12-31 a 2026-02-25. Período de teste, nunca usado em nenhum ajuste e medido uma única vez: 2026-02-25 a 2026-12-02.
Mesma mesa de alertas do laboratório das salas (`RoomsDesk`), mesmas saídas já escolhidas lá (`RoomStats`: alvo 2.0 ATR, stop 1.0 ATR, não fecha na virada, não reentra no mesmo lado). Só muda quem diz o lado: as salas atuais (A) ou as mentes (M). O tempo de cada combinação de salas é escolhido para cada variante pelo procedimento do laboratório das salas (maior expectativa na escolha, mínimo de 200 casos).

Uma "mente" é uma máquina de estados determinística sobre a regra fixa do trader: tese, convicção, gatilho, invalidação e pausa. Não há sorteio, modelo de linguagem nem aprendizado no aparelho. A "intuição" é uma contagem com média tirada das tabelas deste arquivo, sempre com o número de casos. Nenhum trader tem noção de tamanho de posição e nada aqui envia ordem.

**XAUUSD: não medido.** Não há histórico de XAUUSD neste laboratório; nenhum número deste relatório vale para ele. Somente M1 foi medido.

## 1. Regra de decisão (fixada antes da medição)

As mentes só passam a dirigir os alertas se, no período de teste, as três condições valerem juntas:

1. a expectativa líquida por operação das mentes supera a das salas atuais por mais de 2 erros-padrão da diferença (erro-padrão por bootstrap em blocos de dia UTC, pareado);
2. as mentes têm expectativa maior que as salas atuais em pelo menos 3 dos 4 trechos do walk-forward;
3. as operações por dia das mentes não passam das operações por dia das salas atuais.

Em qualquer outro caso `MindStats.mindsDriveAlerts = false` e as mentes ficam como informação na tela. A regra compara as mentes com as salas atuais; ela não diz que alguma das duas paga o custo — isso está na seção 3.

## 2. O que foi ajustado no período de escolha

Alternativas experimentadas, todas julgadas só no período de escolha: 134 (3 horizontes × 3 salas; 4 deslocamentos de convicção × 30 estilos; 5 vantagens mínimas de sala). Os pesos da evidência, a memória de padrões, o histórico por contexto e os cortes de contexto saem de fórmula fechada (1 alternativa cada). Cada ablação da seção 3 escolhe a própria vantagem mínima e os próprios tempos na escolha (5 alternativas cada). Constantes fixadas sem busca: limiares da percepção (`Perception`), θ base 0.55 + 0.03 por variante, paciência 2/4/8 candles × (1 + v/2), pausa H × (1 + v) com teto de 30, ganho da intuição 0.02 por desvio, tetos ±0.10 por parte e ±0.15 no total, peso máximo 0.10.

Contexto: cortes de volatilidade 0.03357% e 0.06444% (tercis), eficiência direcional a partir de 0.1608 (mediana). Células trader × contexto com histórico ruim (o trader não vota nelas): 199 de 900.

### Horizonte da ideia (H) por sala

Critério: resultado médio das ideias, em ATR, antes do custo, com deslocamento 0. Mínimo de 200 ideias. Em todas as médias em ATR deste relatório cada movimento é limitado a ±3 ATR antes de entrar na média (em minutos mortos o ATR vale centavos e um movimento comum vale cem deles).

| Sala | H=2: ideias | H=2: média (ATR) | H=3: ideias | H=3: média (ATR) | H=5: ideias | H=5: média (ATR) | Escolhido |
|---|---|---|---|---|---|---|---|
| Impulso | 41092 | 0.0628 | 21245 | 0.0322 | 11015 | -0.0145 | 2 |
| Reversão | 219008 | 0.0309 | 262900 | 0.0177 | 313470 | -0.0206 | 2 |
| Tendência | 106272 | 0.0958 | 107355 | 0.0631 | 114787 | -0.0109 | 2 |

### Pesos da evidência (w) por sala

Medidos nas chamadas das regras da sala: movimento médio em ATR no horizonte da sala quando a evidência concordava com a chamada menos quando discordava (Δ). w = 0.10 × Δ / maior |Δ| da sala; 0 quando um dos lados tem menos de 200 casos. Peso negativo = naquela sala a evidência valeu ao contrário.

| Sala | Evidência | Casos a favor | Casos contra | Δ (ATR) | w |
|---|---|---|---|---|---|
| Impulso | estrutura | 1364079 | 1321330 | -0.0360 | -0.063 |
| Impulso | pullback | 1422552 | 1110388 | -0.0242 | -0.042 |
| Impulso | fechamento do candle | 3558463 | 479846 | 0.0211 | 0.037 |
| Impulso | qualidade do rompimento | 906156 | 343030 | -0.0195 | -0.034 |
| Impulso | distância do nível | 1321309 | 1263499 | -0.0043 | -0.007 |
| Impulso | esforço × resultado | 1667122 | 1116934 | 0.0574 | 0.100 |
| Reversão | estrutura | 531124 | 716306 | -0.0298 | -0.042 |
| Reversão | pullback | 349940 | 795945 | -0.0237 | -0.033 |
| Reversão | fechamento do candle | 494422 | 1313249 | 0.0712 | 0.100 |
| Reversão | qualidade do rompimento | 420417 | 374485 | 0.0083 | 0.012 |
| Reversão | distância do nível | 710245 | 601284 | 0.0010 | 0.001 |
| Reversão | esforço × resultado | 583291 | 748785 | 0.0546 | 0.077 |
| Tendência | estrutura | 927460 | 526038 | -0.0238 | -0.028 |
| Tendência | pullback | 953402 | 427834 | -0.0176 | -0.021 |
| Tendência | fechamento do candle | 1996259 | 214099 | 0.0834 | 0.100 |
| Tendência | qualidade do rompimento | 335928 | 193321 | 0.0080 | 0.010 |
| Tendência | distância do nível | 743688 | 792533 | -0.0063 | -0.008 |
| Tendência | esforço × resultado | 946484 | 573232 | 0.0543 | 0.065 |

### Deslocamento de convicção por estilo

θ do trader = 0.55 + 0.03 × variante + deslocamento do estilo. Critério: resultado médio das ideias do estilo em ATR; mínimo de 200 ideias, senão 0.

| Sala | Estilo | -0.05: ideias | média | +0.00: ideias | média | +0.05: ideias | média | +0.10: ideias | média | Escolhido |
|---|---|---|---|---|---|---|---|---|---|---|
| Impulso | Rompimento de máxima/mínima | 7164 | 0.0137 | 3874 | 0.0470 | 1900 | 0.0662 | 751 | 0.1017 | +0.10 |
| Impulso | Momentum | 11326 | 0.0447 | 5896 | 0.0649 | 2708 | 0.0650 | 1065 | 0.0933 | +0.10 |
| Impulso | Cruzamento de médias | 18369 | 0.0140 | 8853 | 0.0319 | 3741 | 0.0416 | 1277 | 0.0884 | +0.10 |
| Impulso | Candle de força | 8563 | 0.0328 | 4770 | 0.0423 | 2384 | 0.0464 | 889 | 0.1415 | +0.10 |
| Impulso | Fluxo agressor | 10638 | 0.0403 | 5368 | 0.0581 | 2528 | 0.0575 | 958 | 0.1075 | +0.10 |
| Impulso | Surto de volume | 306 | 0.0325 | 91 | 0.2791 | 21 | 0.6435 | 3 | 1.5198 | -0.05 |
| Impulso | Sequência de continuação | 3741 | 0.0444 | 1926 | 0.0685 | 887 | 0.0992 | 347 | 0.1848 | +0.10 |
| Impulso | Inclinação curta | 11507 | 0.0179 | 4894 | 0.0399 | 1801 | 0.0329 | 551 | 0.0825 | +0.10 |
| Impulso | Saída de compressão | 885 | 0.0617 | 473 | 0.1332 | 234 | 0.0942 | 92 | 0.1967 | +0.00 |
| Impulso | Perpétuo na frente | 9848 | 0.1458 | 4947 | 0.1627 | 2002 | 0.1509 | 639 | 0.1382 | +0.00 |
| Reversão | RSI no extremo | 38217 | 0.0260 | 24212 | 0.0267 | 12524 | 0.0235 | 5070 | 0.0344 | +0.10 |
| Reversão | Desvio da média | 17266 | 0.0085 | 12548 | 0.0198 | 7830 | 0.0190 | 4018 | 0.0456 | +0.10 |
| Reversão | Estocástico no extremo | 17519 | 0.0313 | 11120 | 0.0324 | 5722 | 0.0069 | 2200 | 0.0049 | +0.00 |
| Reversão | Pavio de rejeição | 45811 | 0.0302 | 38236 | 0.0313 | 28486 | 0.0399 | 18612 | 0.0517 | +0.10 |
| Reversão | Varredura de liquidez | 62021 | 0.0315 | 52091 | 0.0298 | 39617 | 0.0314 | 26594 | 0.0267 | -0.05 |
| Reversão | Sequência esgotada | 9806 | 0.0226 | 7628 | 0.0200 | 5203 | 0.0110 | 2852 | 0.0207 | -0.05 |
| Reversão | Distância do VWAP | 10442 | 0.0490 | 6598 | 0.0491 | 3309 | 0.0607 | 1312 | 0.0304 | +0.05 |
| Reversão | Reentrada na banda | 33524 | 0.0241 | 27481 | 0.0316 | 20307 | 0.0415 | 13256 | 0.0336 | +0.05 |
| Reversão | Divergência de fluxo | 37304 | 0.0315 | 30038 | 0.0412 | 21483 | 0.0472 | 13102 | 0.0575 | +0.10 |
| Reversão | Clímax de volume | 11736 | 0.0193 | 9056 | 0.0187 | 5840 | 0.0244 | 3292 | 0.0001 | +0.05 |
| Tendência | Lado da média lenta | 24471 | 0.0636 | 15702 | 0.0857 | 9365 | 0.1036 | 4943 | 0.0995 | +0.05 |
| Tendência | Pullback na média | 10690 | 0.0882 | 7199 | 0.0996 | 4438 | 0.1102 | 2527 | 0.1264 | +0.10 |
| Tendência | Eficiência do movimento | 7793 | 0.0710 | 5238 | 0.1076 | 3412 | 0.1346 | 2076 | 0.1562 | +0.10 |
| Tendência | Canal de Donchian | 17267 | 0.0668 | 11543 | 0.0820 | 7114 | 0.1104 | 3858 | 0.1245 | +0.10 |
| Tendência | Lado do VWAP | 16453 | 0.0653 | 10858 | 0.0853 | 6359 | 0.0837 | 3301 | 0.0827 | +0.00 |
| Tendência | Fluxo acumulado | 16427 | 0.0726 | 10432 | 0.1074 | 6147 | 0.1342 | 3283 | 0.1432 | +0.10 |
| Tendência | Inclinação longa | 13167 | 0.0781 | 7909 | 0.1005 | 4237 | 0.1433 | 2050 | 0.1447 | +0.10 |
| Tendência | Diferença de médias crescendo | 19845 | 0.0822 | 13430 | 0.0964 | 8614 | 0.1143 | 4973 | 0.1034 | +0.05 |
| Tendência | Continuação a favor | 17016 | 0.1033 | 12596 | 0.1126 | 8637 | 0.1205 | 5078 | 0.1031 | +0.05 |
| Tendência | Momentum longo | 16824 | 0.0794 | 11365 | 0.0930 | 7107 | 0.1035 | 4168 | 0.1045 | +0.10 |

### Vantagem mínima de sala

Uma sala de mentes toma lado quando um lado lidera por L mentes em ideia e tem pelo menos o dobro do outro. Critério: maior expectativa da mesa na escolha entre as que operam pelo menos 1 vez por dia.

| L | Escolha: operações por dia | Escolha: expectativa |
|---|---|---|
| 1 | 127.9 | -1.49 |
| 2 (escolhida) | 84.5 | -1.34 |
| 3 | 58.9 | -1.47 |
| 4 | 44.1 | -1.73 |
| 6 | 26.1 | -2.37 |

## 3. Resultado no período de teste (stop exato no nível)

US$ por 1 BTC. ± = erro-padrão por bootstrap em blocos de dia UTC (2000 reamostragens de 281 dias inteiros com reposição; gerador de semente fixa 20261204, usado só nesta estatística do laboratório). "Diferença para A" é pareada: as duas séries são reamostradas nos mesmos dias.

| Variante | O que é | L | Operações | Por dia | Líquido por operação | Bruto por operação | Acerto após custo | Líquido por dia | Diferença para A por operação | Diferença para A por dia |
|---|---|---|---|---|---|---|---|---|---|---|
| A | salas atuais (150 regras, um voto por trader) | 6 | 66762 | 237.8 ± 1.0 | -4.10 ± 0.19 | 2.30 ± 0.19 | 37.9% ± 0.3 | -976 ± 46 | – | – |
| M | mentes (150 traders com tese, convicção, gatilho, invalidação e pausa) | 2 | 24345 | 86.7 ± 0.8 | -2.91 ± 0.34 | 3.49 ± 0.34 | 40.4% ± 0.3 | -252 ± 30 | +1.20 ± 0.38 | +723 ± 53 |
| M−I | mentes sem intuição (I = 0) | 1 | 23618 | 84.1 ± 0.7 | -2.69 ± 0.40 | 3.71 ± 0.40 | 40.4% ± 0.3 | -227 ± 33 | +1.41 ± 0.43 | +748 ± 56 |
| M·a | mentes só com a parte a da intuição (histórico do trader no contexto) | 2 | 21769 | 77.5 ± 0.8 | -2.86 ± 0.36 | 3.54 ± 0.36 | 40.4% ± 0.4 | -221 ± 28 | +1.25 ± 0.41 | +754 ± 53 |
| M·b | mentes só com a parte b da intuição (memória de padrões) | 2 | 18062 | 64.3 ± 0.6 | -3.13 ± 0.42 | 3.27 ± 0.42 | 40.5% ± 0.4 | -202 ± 27 | +0.97 ± 0.45 | +773 ± 52 |
| M/30 | uma mente por família (30 votantes em vez de 150; só ablação) | 1 | 14746 | 52.5 ± 0.6 | -2.70 ± 0.47 | 3.70 ± 0.47 | 40.4% ± 0.4 | -142 ± 25 | +1.40 ± 0.50 | +833 ± 52 |

Na escolha, a mesma mesa: A -2.57 por operação, 231.5 por dia; M -1.34 por operação, 84.5 por dia; M−I -1.30 por operação, 81.4 por dia; M·a -1.33 por operação, 74.8 por dia; M·b -1.26 por operação, 62.9 por dia; M/30 -1.27 por operação, 52.1 por dia.

**Nenhuma variante paga o custo no teste: todas têm expectativa líquida negativa.** Uma diferença a favor das mentes, quando existe, é perder menos por operação, não ganhar.
O líquido por dia mistura duas coisas: quanto se perde por operação e quantas operações se faz. Uma variante que opera menos perde menos por dia mesmo sem acertar mais; por isso a regra de decisão usa a expectativa por operação.

## 4. Stop no fechamento do candle

Mesmos alertas, com todo stop preenchido no fechamento do candle que o tocou (melhor ou pior), como no laboratório das salas. Não é um limite: a saída real pode ser pior.

| Variante | Operações | Líquido por operação | Bruto por operação | Acerto após custo | Líquido por dia | Diferença para A por operação | Diferença para A por dia |
|---|---|---|---|---|---|---|---|
| A | 66762 | -7.00 ± 0.21 | -0.60 ± 0.21 | 38.6% ± 0.3 | -1664 ± 53 | – | – |
| M | 24345 | -6.83 ± 0.37 | -0.43 ± 0.37 | 41.6% ± 0.3 | -592 ± 32 | +0.17 ± 0.42 | +1071 ± 61 |
| M−I | 23618 | -6.82 ± 0.43 | -0.42 ± 0.43 | 41.5% ± 0.3 | -574 ± 37 | +0.17 ± 0.48 | +1089 ± 64 |
| M·a | 21769 | -6.77 ± 0.39 | -0.37 ± 0.39 | 41.5% ± 0.4 | -525 ± 31 | +0.23 ± 0.45 | +1138 ± 61 |
| M·b | 18062 | -7.15 ± 0.45 | -0.75 ± 0.45 | 41.6% ± 0.4 | -460 ± 29 | -0.15 ± 0.49 | +1203 ± 59 |
| M/30 | 14746 | -6.92 ± 0.50 | -0.52 ± 0.50 | 41.5% ± 0.4 | -363 ± 26 | +0.08 ± 0.54 | +1300 ± 58 |

Neste cenário a diferença M − A é +0.17 ± 0.42 por operação: não passa de 2 erros-padrão. A decisão usa o stop exato (seção 3), que é o que a mesa registra; este cenário é informado ao lado.

## 5. Walk-forward

O arquivo foi cortado em 5 trechos seguidos de mesmo tamanho. Em cada linha tudo (cortes de contexto, histórico, memória de padrões, pesos, horizontes, deslocamentos, vantagem mínima e tempos) é ajustado no trecho k e medido no trecho k+1, com as mentes começando do zero no início do trecho k.

| Ajuste | Medição | A: operações | A: por dia | A: líquido | M: operações | M: por dia | M: líquido | M: bruto | M − A | H por sala | L |
|---|---|---|---|---|---|---|---|---|---|---|---|
| 2024-12-31 a 2025-05-20 | 2025-05-20 a 2025-10-07 | 32879 | 234.2 | -2.13 | 16010 | 114.0 | -0.95 | 5.45 | +1.18 | 2/2/2 | 1 |
| 2025-05-20 a 2025-10-07 | 2025-10-07 a 2026-02-25 | 32268 | 229.9 | -4.07 | 9696 | 69.1 | -4.11 | 2.29 | -0.04 | 2/2/2 | 2 |
| 2025-10-07 a 2026-02-25 | 2026-02-25 a 2026-07-15 | 33478 | 238.5 | -4.13 | 15710 | 111.9 | -3.93 | 2.47 | +0.21 | 3/2/3 | 1 |
| 2026-02-25 a 2026-07-15 | 2026-07-15 a 2026-12-02 | 36130 | 257.4 | -4.24 | 4846 | 34.5 | -2.45 | 3.95 | +1.79 | 2/2/2 | 4 |

As mentes tiveram expectativa maior que as salas atuais em 3 de 4 trechos; ficaram acima de zero depois do custo em 0 de 4.

## 6. Ocupação dos estados no teste

Parcela do tempo (trader × candle) em cada estado, por sala. "Contexto ruim" e "sem dados" são contados à parte do estado: o trader não vota nesses candles.

| Sala | observando | armando | pronto | na ideia | invalidado | parado | contexto ruim (não vota) | sem dados (não vota) |
|---|---|---|---|---|---|---|---|---|
| Impulso | 78.22% | 5.00% | 1.09% | 0.09% | 0.01% | 0.09% | 15.49% | 0.00% |
| Reversão | 62.00% | 2.78% | 1.58% | 0.95% | 0.14% | 1.47% | 31.07% | 0.00% |
| Tendência | 63.80% | 9.31% | 7.20% | 0.30% | 0.05% | 0.38% | 18.95% | 0.00% |

Percepção no teste (404352 candles): estrutura de alta em 28.6%, de baixa em 30.4%, indefinida em 41.0%; compressão em 2.02%; rompimento sustentado em 14.2% e armadilha em 17.4% dos candles.

## 7. Memória de padrões

Assinatura = estrutura (3) × terço do fechamento no candle (3) × compressão (2) × nível perto/longe (2) × contexto (6) = 216 células por sala. Valor = movimento médio em ATR no horizonte da sala, todos os candles da escolha. Janelas sobrepostas: o desvio usado para encolher a média é otimista, por isso o termo b é limitado a ±0.10 e vale 0 abaixo de 200 casos.

| Sala | H | Células com casos | Células com 200+ casos | Menor | Mediana | Maior | Média mínima (ATR) | Média máxima (ATR) | Células com \|b\| ≥ 0.02 |
|---|---|---|---|---|---|---|---|---|---|
| Impulso | 2 | 216 | 121 | 6 | 823 | 12851 | -0.1425 | 0.2584 | 70 |
| Reversão | 2 | 216 | 121 | 6 | 823 | 12851 | -0.1425 | 0.2584 | 70 |
| Tendência | 2 | 216 | 121 | 6 | 823 | 12851 | -0.1425 | 0.2584 | 70 |

Parte a (histórico do trader no contexto): 875 de 900 células com 200+ chamadas; termo a entre -0.100 e 0.100.

## 8. Estado ao ligar o aplicativo

O laboratório mede as mentes como uma sequência contínua desde o início do período. O aplicativo, ao ligar, reconstrói o estado repassando os últimos 240 candles fechados (`TraderMinds.replay`, N = 240, o mesmo valor usado aqui) e depois segue candle a candle como o laboratório. Conferência em 300 pontos espalhados pelo teste, comparando o estado reconstruído com o da sequência contínua:

| Estados de trader iguais | Contagem de votos das três salas igual | Lado geral igual |
|---|---|---|
| 100.00% | 100.0% | 100.0% |

Nos pontos conferidos a reconstrução chegou ao mesmo estado da sequência contínua. É uma amostra, não uma prova: uma tese já usada ou uma sequência de perdas de antes da janela pode, em princípio, fazer os primeiros candles depois de ligar diferirem do que foi medido aqui.

## 9. Tempo de avaliação

20000 avaliações em candles fechados consecutivos do teste, uma por vez, depois de 3000 de aquecimento. Medido nesta máquina de laboratório (JVM, 4 núcleos), não no celular: no aparelho o tempo não está medido.

| O que | Média (µs) | p99 (µs) |
|---|---|---|
| Hoje: Super Salas (`SuperRooms.evaluate`) | 75 | 127 |
| Mentes sozinhas (`TraderMinds.step(candles)`: 150 votos, percepção, 150 máquinas, leitura) | 24 | 50 |
| Mentes sobre a leitura já feita pelas Super Salas (`TraderMinds.step(scan, time)`) | 7 | 10 |
| Mentes sozinhas + os 150 pensamentos e ações | 175 | 296 |

Acréscimo médio sobre hoje: +24 µs chamando as mentes à parte, +7 µs reaproveitando a leitura das Super Salas (meta: no máximo +30 µs). Reconstrução ao ligar (`replay` de 240 candles): 5.5 ms em média.

## 10. Decisão

| Condição | Medido | Vale? |
|---|---|---|
| M − A por operação > 2 erros-padrão | +1.20 contra 2 × 0.38 = 0.75 | sim |
| M melhor que A em 3 de 4 trechos | 3 de 4 | sim |
| Operações por dia de M não passam das de A | 86.7 contra 237.8 | sim |

**As três condições valeram nesta rodada, mas `mindsDriveAlerts = false`: as mentes ficam só como informação na tela e os alertas continuam vindo das salas como hoje.** Motivo: esta é a segunda rodada, feita depois de corrigir dois defeitos com os números do teste da primeira já vistos (seção 12). Na primeira rodada, a única intocada, a condição 1 não valeu (+0.13 ± 0.37). Uma chave que passa de `false` para `true` numa rodada repetida não é aceita sozinha; para ligar é preciso confirmar em dados que ninguém viu (novos meses de candles), sem mudar nada.

Outros dois motivos para a cautela, medidos nesta rodada: com o stop preenchido no fechamento do candle a vantagem some (+0.17 ± 0.42, seção 4), ou seja, ela depende de sair exatamente no nível do stop; e a expectativa líquida das mentes continua negativa (-2.91 por operação): perdem menos que as salas, não ganham.

O que este relatório não mede: o candle em formação (`peek`), o aparelho, XAUUSD, e qualquer execução real (derrapagem além do cenário da seção 4). Nada aqui é promessa de acerto ou de lucro.

## 11. O que foi simplificado em relação ao desenho

- Níveis para a qualidade do rompimento: só o extremo de 20 candles (rompimento nos últimos 3 candles, ou furo e volta no próprio candle); os pivôs e números redondos entram na distância e nos toques, não no rompimento.
- Terço do fechamento no candle: cortes fixos em 1/3 e 2/3, não tercis medidos.
- Fatos do candle (corpo, pavios, inside/outside, NR7, engolfo) são calculados e mostrados, mas a convicção usa só as seis evidências do desenho (estrutura, pullback, fechamento, rompimento, nível, esforço × resultado).
- Pesos w: medidos nas chamadas das regras (não nas entradas das mentes) e normalizados para o maior valer 0.10.
- Parte a da intuição: z da média antes do custo das chamadas do trader no contexto (segurando 2 candles), encolhido por n / (n + 200); recalculada aqui com a mesma definição do histórico das Super Salas.
- Ideia perdida = terminou com o preço contra a entrada (antes do custo) ou foi invalidada. Com o custo quase toda ideia de poucos candles perde e todos ficariam parados sempre.
- Queda de convicção: abaixo de θ o trader volta de pronto para armando; abaixo de 0.50 larga a tese. Uma tese largada, vencida ou já operada só volta quando muda (novo pivô confirmado ou a regra dispara de novo).
- O gatilho exige que o trader já estivesse pronto no candle anterior; tese, convicção e entrada nunca acontecem no mesmo candle.
- Invalidação: um único nível, o mais próximo entre o pivô atrás da entrada e 1 ATR contra.
- Sequência de perdas esquecida depois de 120 candles sem nova perda, para o estado depender de um passado limitado.
- Contagem ponderada: cada voto pesa a convicção do trader na entrada; o lado da sala usa a contagem simples.
- Sala Tendência: a regra é o viés, mas o viés fica de pé pela paciência do trader mesmo se a regra se calar (como a tese da Reversão); sem isso os estilos cuja regra vale um candle só nunca chegariam ao gatilho.
- Médias em ATR (ideias, pesos, memória de padrões) com cada movimento limitado a ±3 ATR. O palpite citado pelo trader é essa média limitada.
- Erro-padrão do walk-forward não calculado: só a contagem de trechos, como pede a regra.

## 12. Correções feitas depois de ver números do teste

Este laboratório foi rodado duas vezes. A primeira rodada mostrou, nas tabelas do período de ESCOLHA (seção 2), dois defeitos do código; os dois foram corrigidos e o laboratório foi rodado de novo, uma vez. Os números do teste da primeira rodada já tinham sido vistos, por isso ficam registrados aqui:

- Primeira rodada, teste: A −4.10 por operação (237.8 por dia); M −3.97 ± 0.35 (95.4 por dia); M − A = +0.13 ± 0.37; walk-forward 4 de 4; `mindsDriveAlerts = false`.
- Defeito 1: médias em ATR sem limite. Em minutos com ATR de centavos um movimento comum valia mais de 100 ATR e dominava as médias usadas para escolher horizonte e deslocamento (apareciam "médias" de 11 e de 331 ATR por ideia) e as da memória de padrões. Correção: limite de ±3 ATR por movimento, valor fixado sem busca.
- Defeito 2: na sala Tendência a tese sumia no candle seguinte quando a regra do trader vale um candle só. O estilo "Continuação a favor" teve 0 ideias em toda a escolha e "Pullback na média" teve 30: dez traders nunca agiam. Correção: o viés fica de pé pela paciência do trader.

As correções foram motivadas pelas tabelas da escolha, não pelo resultado do teste, e nenhuma outra escolha foi refeita. Mesmo assim esta segunda rodada não é uma medição intocada. Nesta rodada a regra da seção 1 valeu (M − A = +1.20 ± 0.38; walk-forward 3 de 4); na primeira não valeu. Por isso a chave gravada é `mindsDriveAlerts = false` e o arquivo gerado guarda à parte `ruleMetOnCorrectedRun = true`.
