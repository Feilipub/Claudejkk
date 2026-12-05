# Laboratório das mentes dos traders e das máquinas analíticas

Dados reais Binance BTCUSDT M1, 2024-12-31 a 2026-12-02 (1010880 candles). Custo por operação: US$ 6.40 por 1 BTC (ida e volta). Período de escolha (tudo que é ajustado sai daqui): 2024-12-31 a 2026-02-25. Período de teste, nunca usado em nenhum ajuste: 2026-02-25 a 2026-12-02. **Este período de teste já foi medido 3 vezes (seção 13); não é mais uma medição intocada.**
Mesma mesa de alertas do laboratório das salas (`RoomsDesk`), mesmas saídas já escolhidas lá (`RoomStats`: alvo 2.0 ATR, stop 1.0 ATR, não fecha na virada, não reentra no mesmo lado). Só muda quem diz o lado: as salas atuais (A), as mentes sem máquinas (M) ou as mentes que consultam as máquinas (M+10). O tempo de cada combinação de salas é escolhido para cada variante pelo procedimento do laboratório das salas (maior expectativa na escolha, mínimo de 200 casos).

Uma "mente" é uma máquina de estados determinística sobre a regra fixa do trader: tese, convicção, gatilho, invalidação e pausa. Uma "máquina analítica" é um instrumento de medição com nome: uma conta fixa sobre os mesmos candles de M1. **Nenhuma das duas é inteligência artificial**: não há sorteio, modelo de linguagem nem aprendizado no aparelho. Nenhum trader tem noção de tamanho de posição e nada aqui envia ordem.

**A intuição foi retirada.** O termo de intuição das mentes (I = histórico do trader no contexto + memória de padrões) não serviu: na rodada anterior, as mentes sem ele não foram piores que as mentes com ele (seção 13, com os números). Ele saiu da fórmula da convicção, das tabelas, do ajuste, dos pensamentos e das telas. A convicção agora é K = 0.50 + lado × Σ w·evidência (+ o termo das máquinas, quando adotado).

**XAUUSD: não medido.** Não há histórico de XAUUSD neste laboratório; nenhum número deste relatório vale para ele. No ouro as máquinas calculam sobre os candles dele, mas Relógio e Memória de contexto dizem "não medido" e nada das máquinas entra na convicção. Somente M1 foi medido.

## 1. Regras de decisão (escritas antes dos números)

**Regra das máquinas (dentro das mentes).** As mentes são informação na tela nos dois casos. Os termos das máquinas (evidência na convicção, vetos de entrada e invalidação) ficam dentro da convicção se, no período de teste, a expectativa líquida por operação de M+10 não for pior que a de M por mais de 1 erro-padrão da diferença pareada (bootstrap em blocos de dia UTC). Se for pior por mais que isso, as máquinas ficam só como leituras na tela e não entram na convicção (`MindStats.machinesInConviction = false`). Esta regra não diz que as máquinas melhoram o acerto: diz só se elas atrapalham de forma mensurável.

**Regra dos alertas.** As mentes do produto (M+10 se a regra acima valer, senão M) só poderiam dirigir os alertas se, no teste, valessem juntas: (1) expectativa líquida por operação acima da das salas atuais por mais de 2 erros-padrão da diferença pareada; (2) expectativa maior que a das salas em pelo menos 3 dos 4 trechos do walk-forward; (3) operações por dia não acima das das salas. **Mesmo que valham, `MindStats.mindsDriveAlerts = false` nesta rodada**: o período de teste já foi olhado mais de uma vez, e uma chave não é ligada por uma rodada em dados já vistos. As mentes ficam como informação.

Nenhuma das regras diz que alguma variante paga o custo; isso está na seção 4.

## 2. O que foi ajustado no período de escolha

Alternativas experimentadas, todas julgadas só no período de escolha: 134 (3 horizontes × 3 salas; 4 deslocamentos de convicção × 30 estilos; 5 vantagens mínimas de sala). Horizontes e deslocamentos são ajustados uma vez, sem as máquinas, e valem para M e para M+10: as duas variantes só diferem pelos termos das máquinas. Cada variante (e cada ablação) escolhe a própria vantagem mínima e os próprios tempos na escolha (5 alternativas cada). Os pesos da evidência, os pesos das máquinas, o histórico por contexto e os cortes de contexto saem de fórmula fechada (1 alternativa cada). Constantes fixadas sem busca: limiares da percepção (`Perception`) e das máquinas (`Machines`), as máquinas que cada estilo consulta (seção 3), θ base 0.55 + 0.03 por variante, paciência 2/4/8 candles × (1 + v/2), pausa H × (1 + v) com teto de 30, peso máximo 0.10.

Contexto: cortes de volatilidade 0.03357% e 0.06444% (tercis), eficiência direcional a partir de 0.1608 (mediana). Células trader × contexto com histórico ruim (o trader não vota nelas): 199 de 900.

### Horizonte da ideia (H) por sala

Critério: resultado médio das ideias, em ATR, antes do custo, com deslocamento 0 e sem máquinas. Mínimo de 200 ideias. Em todas as médias em ATR deste relatório cada movimento é limitado a ±3 ATR antes de entrar na média (em minutos mortos o ATR vale centavos e um movimento comum vale cem deles).

| Sala | H=2: ideias | H=2: média (ATR) | H=3: ideias | H=3: média (ATR) | H=5: ideias | H=5: média (ATR) | Escolhido |
|---|---|---|---|---|---|---|---|
| Impulso | 7395 | 0.0983 | 3397 | -0.0030 | 2074 | -0.0542 | 2 |
| Reversão | 131579 | 0.0270 | 181959 | 0.0109 | 256617 | -0.0321 | 2 |
| Tendência | 44074 | 0.0900 | 48768 | 0.0587 | 57823 | -0.0121 | 2 |

### Pesos da evidência (w) por sala

Medidos nas chamadas das regras da sala: movimento médio em ATR no horizonte da sala quando a evidência concordava com a chamada menos quando discordava (Δ). w = 0.10 × Δ / maior |Δ| das seis evidências da sala; 0 quando um dos lados tem menos de 200 casos. Peso negativo = naquela sala a evidência valeu ao contrário.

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

θ do trader = 0.55 + 0.03 × variante + deslocamento do estilo. Critério: resultado médio das ideias do estilo em ATR, sem máquinas; mínimo de 200 ideias, senão 0.

| Sala | Estilo | -0.05: ideias | média | +0.00: ideias | média | +0.05: ideias | média | +0.10: ideias | média | Escolhido |
|---|---|---|---|---|---|---|---|---|---|---|
| Impulso | Rompimento de máxima/mínima | 2221 | 0.0749 | 591 | 0.1372 | 96 | 0.1092 | 0 | – | +0.00 |
| Impulso | Momentum | 4659 | 0.0624 | 1154 | 0.1000 | 124 | 0.1252 | 1 | -0.4900 | +0.00 |
| Impulso | Cruzamento de médias | 6747 | 0.0338 | 1566 | 0.0738 | 224 | 0.0542 | 2 | -0.3474 | +0.00 |
| Impulso | Candle de força | 2575 | 0.0796 | 604 | 0.1983 | 86 | 0.1870 | 0 | – | +0.00 |
| Impulso | Fluxo agressor | 4180 | 0.0609 | 1030 | 0.1256 | 136 | 0.1779 | 1 | -0.4900 | +0.00 |
| Impulso | Surto de volume | 78 | 0.2615 | 6 | 0.3639 | 0 | – | 0 | – | +0.00 |
| Impulso | Sequência de continuação | 1797 | 0.0751 | 578 | 0.1291 | 116 | 0.0700 | 0 | – | +0.00 |
| Impulso | Inclinação curta | 6142 | 0.0072 | 1319 | 0.0232 | 196 | -0.0623 | 2 | -0.3474 | +0.00 |
| Impulso | Saída de compressão | 518 | 0.0454 | 179 | -0.0069 | 47 | -0.0634 | 1 | -0.4900 | -0.05 |
| Impulso | Perpétuo na frente | 1756 | 0.1614 | 368 | 0.1611 | 38 | -0.0575 | 0 | – | -0.05 |
| Reversão | RSI no extremo | 32046 | 0.0251 | 16465 | 0.0371 | 6298 | 0.0383 | 1641 | 0.0397 | +0.10 |
| Reversão | Desvio da média | 7503 | 0.0144 | 4305 | 0.0223 | 1959 | 0.0153 | 703 | -0.0011 | +0.00 |
| Reversão | Estocástico no extremo | 11476 | 0.0434 | 5788 | 0.0365 | 2282 | 0.0252 | 641 | -0.0107 | -0.05 |
| Reversão | Pavio de rejeição | 34709 | 0.0265 | 23568 | 0.0324 | 12641 | 0.0412 | 4587 | 0.0274 | +0.05 |
| Reversão | Varredura de liquidez | 44252 | 0.0224 | 29526 | 0.0091 | 15126 | 0.0039 | 5492 | -0.0014 | -0.05 |
| Reversão | Sequência esgotada | 5625 | 0.0278 | 3520 | 0.0086 | 1875 | 0.0246 | 624 | 0.0242 | -0.05 |
| Reversão | Distância do VWAP | 10851 | 0.0344 | 6119 | 0.0424 | 2738 | 0.0390 | 939 | 0.0467 | +0.10 |
| Reversão | Reentrada na banda | 27251 | 0.0243 | 19047 | 0.0317 | 9859 | 0.0339 | 3788 | 0.0509 | +0.10 |
| Reversão | Divergência de fluxo | 28181 | 0.0339 | 18363 | 0.0317 | 9213 | 0.0288 | 3194 | 0.0028 | -0.05 |
| Reversão | Clímax de volume | 8000 | 0.0143 | 4878 | 0.0245 | 2315 | 0.0163 | 791 | 0.0048 | +0.00 |
| Tendência | Lado da média lenta | 15755 | 0.0695 | 6705 | 0.0709 | 1964 | 0.0510 | 361 | -0.0914 | +0.00 |
| Tendência | Pullback na média | 6140 | 0.0750 | 2802 | 0.1119 | 860 | 0.1733 | 145 | 0.1738 | +0.05 |
| Tendência | Eficiência do movimento | 6338 | 0.0765 | 2898 | 0.0857 | 882 | 0.0678 | 158 | -0.0401 | +0.00 |
| Tendência | Canal de Donchian | 9611 | 0.0787 | 4086 | 0.0958 | 1189 | 0.1206 | 200 | -0.2061 | +0.05 |
| Tendência | Lado do VWAP | 10389 | 0.0880 | 4401 | 0.0843 | 1249 | 0.0808 | 222 | -0.1144 | -0.05 |
| Tendência | Fluxo acumulado | 12187 | 0.0771 | 5314 | 0.0992 | 1588 | 0.0194 | 290 | -0.0704 | +0.00 |
| Tendência | Inclinação longa | 11560 | 0.0742 | 5085 | 0.1040 | 1497 | 0.1151 | 257 | -0.0690 | +0.05 |
| Tendência | Diferença de médias crescendo | 11262 | 0.0820 | 4881 | 0.0771 | 1518 | 0.0529 | 304 | -0.1195 | -0.05 |
| Tendência | Continuação a favor | 7768 | 0.1127 | 3379 | 0.0959 | 999 | 0.1172 | 168 | -0.1023 | +0.05 |
| Tendência | Momentum longo | 10604 | 0.0815 | 4523 | 0.0907 | 1298 | 0.0719 | 232 | -0.0795 | +0.00 |

### Vantagem mínima de sala

Uma sala de mentes toma lado quando um lado lidera por L mentes em ideia e tem pelo menos o dobro do outro. Critério: maior expectativa da mesa na escolha entre as que operam pelo menos 1 vez por dia.

| L | M: operações por dia | M: expectativa | M+10: operações por dia | M+10: expectativa |
|---|---|---|---|---|
| 1 | 108.9 | -1.94 | 106.9 | -1.88 |
| 2 | 72.3 | -1.72 (escolhida) | 70.4 | -1.49 (escolhida) |
| 3 | 49.7 | -2.61 | 51.2 | -1.89 |
| 4 | 36.6 | -2.87 | 37.2 | -2.07 |
| 6 | 20.2 | -2.40 | 20.7 | -2.03 |

## 3. As dez máquinas analíticas

Dez instrumentos de medição, calculados de uma vez (`Machines.read`) sobre os mesmos 140 candles de M1 que as salas leem. Não são inteligência artificial e não preveem nada: cada um devolve números com nome, um lado sugerido (▲, ▼ ou nenhum), uma qualidade de 0 a 1 definida pela própria conta e uma frase montada dos próprios números. Só Relógio e Memória de contexto mostram contagens medidas (seção 8); as outras oito leem apenas abertura, máxima, mínima, fechamento e volume. O campo de agressão compradora da máquina Volume vem do próprio candle da Binance (`takerBuy`); quando o candle não traz esse campo ela diz "sem dado" e nada é inferido.

| # | Máquina | O que mede | Tem lado? | No teste: candles com lado |
|---|---|---|---|---|
| 1 | Estrutura | pivôs confirmados, topos e fundos, último rompimento | sim | 89.0% |
| 2 | Níveis | suporte e resistência mais próximos, toques e idade | sim | 44.7% |
| 3 | Volatilidade | ATR contra a própria janela, expansão ou contração | não | – |
| 4 | Custo | quantos custos cabem no movimento esperado | não | – |
| 5 | Impulso | corpo, sequência e velocidade dos últimos candles | sim | 74.6% |
| 6 | Rejeição | pavios, rompimentos falhos e varreduras | sim | 33.2% |
| 7 | Compressão | caixa estreita, inside bars e lado do rompimento | sim | 6.2% |
| 8 | Volume | volume contra a mediana, esforço × resultado | sim | 20.3% |
| 9 | Relógio | hora UTC, sessão e faixa média medida por hora | não | – |
| 10 | Memória de contexto | contagens medidas do contexto atual | não | – |

Condições de veto no teste (404352 candles): Custo "sem espaço" (alvo de 2 ATR não paga o custo) em 1.44% dos candles; nível a menos de 0.2 ATR de um dos lados em 33.7%; volatilidade parada (ATR entre os 10% menores da janela) em 17.0%; clímax esgotado em 12.23%.

### Como as mentes usam as máquinas

Cada estilo consulta só as máquinas da lista abaixo (fixada à mão pelo que a regra do estilo olha; nada aqui é ajustado). Em M+10, para um trader com tese:

- **evidência:** cada máquina consultada que tem lado soma peso × lado da máquina × lado da tese à convicção (pesos na tabela seguinte);
- **veto de entrada:** com convicção e gatilho, o trader não entra se uma máquina consultada disser: Custo "sem espaço"; Níveis com nível a menos de 0.2 ATR à frente da entrada; Volatilidade parada; ou (fora da sala Reversão) Impulso com clímax já esgotado no lado da entrada. Ele continua pronto e a paciência segue correndo;
- **invalidação:** quem consulta Estrutura sai da ideia se o candle fechar além de um pivô confirmado contra ela;
- Relógio, Memória de contexto, Volatilidade e Custo não têm lado: nunca somam evidência. Memória de contexto é só leitura, de propósito: é uma contagem do passado, e a memória de padrões que entrava na convicção foi justamente o que se retirou.

| Sala | Estilo | Máquinas consultadas |
|---|---|---|
| Impulso | Rompimento de máxima/mínima | Estrutura, Níveis, Compressão, Custo |
| Impulso | Momentum | Impulso, Volatilidade, Custo, Relógio |
| Impulso | Cruzamento de médias | Estrutura, Impulso, Custo |
| Impulso | Candle de força | Impulso, Níveis, Volume, Custo |
| Impulso | Fluxo agressor | Volume, Impulso, Custo |
| Impulso | Surto de volume | Volume, Volatilidade, Relógio, Custo |
| Impulso | Sequência de continuação | Impulso, Estrutura, Custo |
| Impulso | Inclinação curta | Estrutura, Impulso, Volatilidade |
| Impulso | Saída de compressão | Compressão, Níveis, Volatilidade, Custo |
| Impulso | Perpétuo na frente | Impulso, Níveis, Custo, Relógio |
| Reversão | RSI no extremo | Rejeição, Níveis, Impulso |
| Reversão | Desvio da média | Rejeição, Volatilidade, Níveis |
| Reversão | Estocástico no extremo | Rejeição, Níveis, Memória de contexto |
| Reversão | Pavio de rejeição | Rejeição, Níveis, Volume |
| Reversão | Varredura de liquidez | Rejeição, Níveis, Estrutura |
| Reversão | Sequência esgotada | Impulso, Rejeição, Memória de contexto |
| Reversão | Distância do VWAP | Impulso, Níveis, Volatilidade |
| Reversão | Reentrada na banda | Rejeição, Compressão, Volatilidade |
| Reversão | Divergência de fluxo | Volume, Rejeição, Níveis |
| Reversão | Clímax de volume | Volume, Impulso, Rejeição |
| Tendência | Lado da média lenta | Estrutura, Impulso, Volatilidade |
| Tendência | Pullback na média | Estrutura, Níveis, Rejeição |
| Tendência | Eficiência do movimento | Estrutura, Volatilidade, Custo |
| Tendência | Canal de Donchian | Estrutura, Níveis, Compressão |
| Tendência | Lado do VWAP | Estrutura, Volume, Relógio |
| Tendência | Fluxo acumulado | Volume, Estrutura, Impulso |
| Tendência | Inclinação longa | Estrutura, Volatilidade, Memória de contexto |
| Tendência | Diferença de médias crescendo | Impulso, Estrutura, Custo |
| Tendência | Continuação a favor | Estrutura, Impulso, Níveis |
| Tendência | Momentum longo | Impulso, Volatilidade, Custo |

### Pesos das máquinas por sala

Mesma medida dos pesos da evidência (Δ nas chamadas das regras da sala, período de escolha), na mesma escala: peso = 0.10 × Δ / maior |Δ| das seis evidências da sala, limitado a ±0.10.

| Sala | Máquina | Casos a favor | Casos contra | Δ (ATR) | Peso |
|---|---|---|---|---|---|
| Impulso | Estrutura | 2214221 | 1869498 | -0.0308 | -0.054 |
| Impulso | Níveis | 1028757 | 1017221 | -0.0079 | -0.014 |
| Impulso | Impulso | 2960562 | 705988 | -0.0428 | -0.075 |
| Impulso | Rejeição | 695939 | 487026 | 0.0776 | 0.100 |
| Impulso | Compressão | 552244 | 21808 | -0.0608 | -0.100 |
| Impulso | Volume | 1361416 | 91354 | -0.1010 | -0.100 |
| Reversão | Estrutura | 682626 | 1252222 | -0.0266 | -0.037 |
| Reversão | Níveis | 475002 | 472426 | -0.0064 | -0.009 |
| Reversão | Impulso | 261578 | 1490402 | 0.0112 | 0.016 |
| Reversão | Rejeição | 646084 | 208605 | 0.0489 | 0.069 |
| Reversão | Compressão | 3506 | 225315 | 0.0144 | 0.020 |
| Reversão | Volume | 103795 | 568285 | 0.0090 | 0.013 |
| Tendência | Estrutura | 1527895 | 726974 | -0.0221 | -0.027 |
| Tendência | Níveis | 584302 | 597850 | -0.0086 | -0.010 |
| Tendência | Impulso | 1522981 | 384930 | -0.0037 | -0.004 |
| Tendência | Rejeição | 420122 | 332408 | 0.0638 | 0.077 |
| Tendência | Compressão | 255602 | 5140 | 0.0756 | 0.091 |
| Tendência | Volume | 701461 | 22851 | 0.0240 | 0.029 |

## 4. Resultado no período de teste (stop exato no nível)

US$ por 1 BTC. ± = erro-padrão por bootstrap em blocos de dia UTC (2000 reamostragens de 281 dias inteiros com reposição; gerador de semente fixa 20261204, usado só nesta estatística do laboratório). As diferenças são pareadas: as duas séries são reamostradas nos mesmos dias.

| Variante | O que é | L | Operações | Por dia | Líquido por operação | Bruto por operação | Acerto após custo | Líquido por dia | Diferença para A por operação | Diferença para A por dia | Diferença para M por operação |
|---|---|---|---|---|---|---|---|---|---|---|---|
| A | salas atuais (150 regras, um voto por trader) | 6 | 66762 | 237.8 ± 1.0 | -4.10 ± 0.19 | 2.30 ± 0.19 | 37.9% ± 0.3 | -976 ± 46 | – | – | – |
| M | mentes sem as máquinas (tese, convicção, gatilho, invalidação e pausa) | 2 | 20837 | 74.2 ± 0.6 | -2.72 ± 0.37 | 3.68 ± 0.37 | 40.8% ± 0.3 | -202 ± 27 | +1.38 ± 0.40 | +773 ± 52 | – |
| M+10 | mentes que consultam as dez máquinas (evidência na convicção e vetos) | 2 | 20257 | 72.1 ± 0.6 | -2.08 ± 0.42 | 4.32 ± 0.42 | 41.1% ± 0.4 | -150 ± 30 | +2.02 ± 0.45 | +825 ± 54 | +0.64 ± 0.32 |
| M+e | só a evidência das máquinas na convicção, sem vetos (só ablação) | 4 | 12335 | 43.9 ± 0.5 | -2.21 ± 0.56 | 4.19 ± 0.56 | 41.0% ± 0.5 | -97 ± 25 | +1.89 ± 0.58 | +878 ± 51 | +0.51 ± 0.42 |
| M+v | só os vetos e a invalidação das máquinas, sem evidência (só ablação) | 1 | 28411 | 101.2 ± 0.7 | -3.29 ± 0.33 | 3.11 ± 0.33 | 40.3% ± 0.3 | -333 ± 34 | +0.82 ± 0.37 | +642 ± 55 | -0.57 ± 0.25 |
| M/30 | uma mente por família, sem máquinas (30 votantes em vez de 150; só ablação) | 3 | 1031 | 3.7 ± 0.1 | -4.80 ± 1.75 | 1.60 ± 1.75 | 40.3% ± 1.6 | -18 ± 6 | -0.70 ± 1.72 | +957 ± 45 | -2.08 ± 1.67 |

Na escolha, a mesma mesa: A -2.57 por operação, 231.5 por dia; M -1.72 por operação, 72.3 por dia; M+10 -1.49 por operação, 70.4 por dia; M+e -1.35 por operação, 42.8 por dia; M+v -2.09 por operação, 99.6 por dia; M/30 2.36 por operação, 3.7 por dia.

**Nenhuma variante paga o custo no teste: todas têm expectativa líquida negativa.** Uma diferença a favor das mentes ou das máquinas, quando existe, é perder menos por operação, não ganhar.
O líquido por dia mistura duas coisas: quanto se perde por operação e quantas operações se faz. Uma variante que opera menos perde menos por dia mesmo sem acertar mais; por isso as regras de decisão usam a expectativa por operação.

## 5. Stop no fechamento do candle

Mesmos alertas, com todo stop preenchido no fechamento do candle que o tocou (melhor ou pior), como no laboratório das salas. Não é um limite: a saída real pode ser pior.

| Variante | Operações | Líquido por operação | Bruto por operação | Acerto após custo | Líquido por dia | Diferença para A por operação | Diferença para A por dia | Diferença para M por operação |
|---|---|---|---|---|---|---|---|---|
| A | 66762 | -7.00 ± 0.21 | -0.60 ± 0.21 | 38.6% ± 0.3 | -1664 ± 53 | – | – | – |
| M | 20837 | -6.52 ± 0.43 | -0.12 ± 0.43 | 42.0% ± 0.3 | -484 ± 32 | +0.48 ± 0.48 | +1179 ± 62 | – |
| M+10 | 20257 | -6.06 ± 0.46 | 0.34 ± 0.46 | 42.2% ± 0.4 | -437 ± 33 | +0.94 ± 0.51 | +1226 ± 63 | +0.46 ± 0.36 |
| M+e | 12335 | -6.04 ± 0.61 | 0.36 ± 0.61 | 42.2% ± 0.5 | -265 ± 27 | +0.96 ± 0.64 | +1398 ± 59 | +0.48 ± 0.46 |
| M+v | 28411 | -7.31 ± 0.37 | -0.91 ± 0.37 | 41.4% ± 0.3 | -740 ± 38 | -0.31 ± 0.42 | +924 ± 65 | -0.79 ± 0.29 |
| M/30 | 1031 | -8.21 ± 1.94 | -1.81 ± 1.94 | 41.0% ± 1.6 | -30 ± 7 | -1.21 ± 1.91 | +1633 ± 52 | -1.69 ± 1.85 |

Neste cenário a diferença das mentes do produto (M+10) para A é +0.94 ± 0.51 por operação: não passa de 2 erros-padrão. M+10 − M é +0.46 ± 0.36. As decisões usam o stop exato (seção 4), que é o que a mesa registra; este cenário é informado ao lado.

## 6. Walk-forward

O arquivo foi cortado em 5 trechos seguidos de mesmo tamanho. Em cada linha tudo (cortes de contexto, histórico, pesos da evidência e das máquinas, horizontes, deslocamentos, vantagem mínima e tempos) é ajustado no trecho k e medido no trecho k+1, com as mentes começando do zero no início do trecho k.

| Ajuste | Medição | A: por dia | A: líquido | M: por dia | M: líquido | M: bruto | M+10: por dia | M+10: líquido | M+10: bruto | M − A | M+10 − A | M+10 − M | H por sala | L (M / M+10) |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 2024-12-31 a 2025-05-20 | 2025-05-20 a 2025-10-07 | 234.2 | -2.13 | 27.6 | -1.57 | 4.83 | 30.0 | -0.97 | 5.43 | +0.57 | +1.17 | +0.60 | 5/2/2 | 4 / 4 |
| 2025-05-20 a 2025-10-07 | 2025-10-07 a 2026-02-25 | 229.9 | -4.07 | 68.7 | -3.18 | 3.22 | 35.0 | -4.44 | 1.96 | +0.89 | -0.38 | -1.27 | 5/2/2 | 1 / 2 |
| 2025-10-07 a 2026-02-25 | 2026-02-25 a 2026-07-15 | 238.5 | -4.13 | 92.8 | -4.38 | 2.02 | 111.7 | -2.71 | 3.69 | -0.25 | +1.43 | +1.67 | 5/2/3 | 1 / 1 |
| 2026-02-25 a 2026-07-15 | 2026-07-15 a 2026-12-02 | 257.4 | -4.24 | 32.4 | -2.43 | 3.97 | 17.1 | -0.11 | 6.29 | +1.81 | +4.13 | +2.31 | 2/2/2 | 4 / 6 |

M teve expectativa maior que as salas atuais em 3 de 4 trechos e M+10 em 3; M+10 não foi pior que M em 3 de 4. Acima de zero depois do custo: M em 0 de 4, M+10 em 0. Erro-padrão por trecho não calculado: só a contagem.

## 7. Ocupação dos estados e vetos no teste

Parcela do tempo (trader × candle) em cada estado, por sala, nas mentes do produto (M+10). "Contexto ruim" e "sem dados" são contados à parte do estado: o trader não vota nesses candles.

| Sala | observando | armando | pronto | na ideia | invalidado | parado | contexto ruim (não vota) | sem dados (não vota) |
|---|---|---|---|---|---|---|---|---|
| Impulso | 81.04% | 2.46% | 0.98% | 0.02% | 0.00% | 0.02% | 15.49% | 0.00% |
| Reversão | 63.23% | 1.90% | 1.67% | 0.80% | 0.12% | 1.21% | 31.07% | 0.00% |
| Tendência | 66.68% | 7.88% | 5.97% | 0.22% | 0.03% | 0.26% | 18.95% | 0.00% |

Em M+10, no teste, entradas vetadas (trader × candle com convicção e gatilho, e a entrada recusada): Custo 368; Níveis 20449; Volatilidade 3125; Impulso 1704. Ideias encerradas pela máquina Estrutura (rompimento de pivô contra): 3086.

Percepção no teste (404352 candles): estrutura de alta em 28.6%, de baixa em 30.4%, indefinida em 41.0%; compressão em 2.02%; rompimento sustentado em 14.2% e armadilha em 17.4% dos candles.

## 8. Contagens medidas que as máquinas mostram

Só do período de escolha. São contagens do passado, mostradas com o número de casos; não são chance nem previsão, e nenhuma delas entra na convicção.

### Relógio: faixa média de um candle de M1 por hora UTC

| Hora UTC | Candles | Faixa média (máxima − mínima, % do preço) | Contra a média das 24 horas |
|---|---|---|---|
| 0h | 25260 | 0.0642% | 1.03× |
| 1h | 25260 | 0.0644% | 1.04× |
| 2h | 25301 | 0.0577% | 0.93× |
| 3h | 25320 | 0.0494% | 0.80× |
| 4h | 25308 | 0.0454% | 0.73× |
| 5h | 25260 | 0.0430% | 0.69× |
| 6h | 25260 | 0.0441% | 0.71× |
| 7h | 25260 | 0.0472% | 0.76× |
| 8h | 25260 | 0.0495% | 0.80× |
| 9h | 25260 | 0.0466% | 0.75× |
| 10h | 25260 | 0.0442% | 0.71× |
| 11h | 25260 | 0.0445% | 0.72× |
| 12h | 25260 | 0.0550% | 0.89× |
| 13h | 25260 | 0.0777% | 1.25× |
| 14h | 25260 | 0.1046% | 1.68× |
| 15h | 25260 | 0.1013% | 1.63× |
| 16h | 25260 | 0.0873% | 1.41× |
| 17h | 25260 | 0.0812% | 1.31× |
| 18h | 25260 | 0.0749% | 1.21× |
| 19h | 25260 | 0.0703% | 1.13× |
| 20h | 25260 | 0.0669% | 1.08× |
| 21h | 25260 | 0.0601% | 0.97× |
| 22h | 25260 | 0.0575% | 0.93× |
| 23h | 25260 | 0.0530% | 0.85× |

### Memória de contexto: o que veio 3 candles depois

Contexto = faixa de volatilidade (tercis do ATR em % do preço) × estado da estrutura (máquina Estrutura). "Acima" = o fechamento 3 candles depois estava mais de US$ 6.40 (o custo) acima do fechamento do candle; "abaixo", o espelho. Abaixo de 200 casos a máquina diz "amostra pequena". Janelas sobrepostas: os casos não são independentes.

| Volatilidade | Estrutura | Casos | Acima do custo | Abaixo do custo | Dentro do custo |
|---|---|---|---|---|---|
| baixa | de baixa | 55516 | 42.8% | 41.4% | 15.8% |
| baixa | mista | 90354 | 41.5% | 41.3% | 17.2% |
| baixa | de alta | 56259 | 41.6% | 43.2% | 15.2% |
| média | de baixa | 59232 | 46.6% | 45.3% | 8.1% |
| média | mista | 82584 | 46.0% | 45.9% | 8.1% |
| média | de alta | 60310 | 45.2% | 46.7% | 8.2% |
| alta | de baixa | 64476 | 48.9% | 46.7% | 4.4% |
| alta | mista | 77455 | 47.3% | 48.0% | 4.7% |
| alta | de alta | 60200 | 46.9% | 48.4% | 4.8% |

## 9. Estado ao ligar o aplicativo

O laboratório mede as mentes como uma sequência contínua desde o início do período. O aplicativo, ao ligar, reconstrói o estado repassando os últimos 240 candles fechados (`TraderMinds.replay`, N = 240, o mesmo valor usado aqui) e depois segue candle a candle como o laboratório. Conferência em 300 pontos espalhados pelo teste, nas mentes do produto (M+10), comparando o estado reconstruído com o da sequência contínua:

| Estados de trader iguais | Contagem de votos das três salas igual | Lado geral igual |
|---|---|---|
| 100.00% | 100.0% | 100.0% |

Nos pontos conferidos a reconstrução chegou ao mesmo estado da sequência contínua. É uma amostra, não uma prova: uma tese já usada ou uma sequência de perdas de antes da janela pode, em princípio, fazer os primeiros candles depois de ligar diferirem do que foi medido aqui.

## 10. Tempo de avaliação

20000 avaliações em candles fechados consecutivos do teste, uma por vez, depois de 3000 de aquecimento. Medido nesta máquina de laboratório (JVM, 4 núcleos), não no celular: no aparelho o tempo não está medido.

| O que | Média (µs) | p99 (µs) |
|---|---|---|
| Hoje: Super Salas (`SuperRooms.evaluate`) | 84 | 168 |
| As dez máquinas sozinhas (`Machines.read` sobre a janela já montada) | 2.4 | 2.9 |
| As dez máquinas + as dez frases | 30.6 | 57.7 |
| Mentes sozinhas (`TraderMinds.step(candles)`: 150 votos, percepção, dez máquinas, 150 mentes, leitura) | 30 | 77 |
| Mentes sobre a leitura já feita pelas Super Salas (`TraderMinds.step(scan, time)`, com as dez máquinas) | 11 | 32 |
| Mentes sozinhas + os 150 pensamentos, ações e consultas | 233 | 437 |

Acréscimo das dez máquinas por candle fechado: 2.4 µs em média (meta: no máximo 40 µs) — dentro da meta. Reconstrução ao ligar (`replay` de 240 candles): 6.8 ms em média.

## 11. Decisão

### Máquinas dentro da convicção

| Condição | Medido | Vale? |
|---|---|---|
| M+10 não é pior que M por mais de 1 erro-padrão (stop exato) | M+10 − M = +0.64 contra −1 × 0.32 | sim |

**Os termos das máquinas ficam dentro da convicção: `machinesInConviction = true`.** Isso quer dizer só que, no teste, as mentes com as máquinas não foram mensuravelmente piores que sem elas (+0.64 ± 0.32 por operação, 2.0 erros-padrão). Com o stop no fechamento do candle a diferença é +0.46 ± 0.36 (1.3 erros-padrão); no walk-forward M+10 não foi pior que M em 3 de 4 trechos. Uma diferença desse tamanho, na 3ª medição do mesmo teste e com as listas de consulta e os vetos escolhidos à mão, não demonstra que as máquinas ajudam. **Não é uma afirmação de que as máquinas deixam o aplicativo mais certeiro: nada aqui paga o custo.**

### Alertas

Mentes do produto: M+10.

| Condição | Medido | Vale? |
|---|---|---|
| M+10 − A por operação > 2 erros-padrão | +2.02 contra 2 × 0.45 = 0.91 | sim |
| M+10 melhor que A em 3 de 4 trechos | 3 de 4 | sim |
| Operações por dia de M+10 não passam das de A | 72.1 contra 237.8 | sim |

**`mindsDriveAlerts = false`: as mentes ficam só como informação na tela e os alertas continuam vindo das salas como hoje.** As três condições valeram nesta rodada, mas esta é a 3ª medição no mesmo período de teste (seção 13): não é uma medição intocada e não liga a chave. Para ligar é preciso confirmar em dados que ninguém viu (novos meses de candles), sem mudar nada.

Dois motivos a mais para a cautela, medidos nesta rodada: com o stop preenchido no fechamento do candle a diferença para as salas é +0.94 ± 0.51 (seção 5); e a expectativa líquida das mentes continua negativa (-2.08 por operação): perdem menos que as salas, não ganham.

O que este relatório não mede: o candle em formação (`peek`), o aparelho, XAUUSD, um custo diferente de US$ 6.40 (no aplicativo a máquina Custo usa o custo informado pelo usuário, e o veto "sem espaço" muda com ele) e qualquer execução real (derrapagem além do cenário da seção 5). Nada aqui é promessa de acerto ou de lucro.

## 12. O que foi simplificado em relação ao desenho

- Níveis para a qualidade do rompimento (percepção): só o extremo de 20 candles (rompimento nos últimos 3 candles, ou furo e volta no próprio candle); os pivôs e números redondos entram na distância e nos toques, não no rompimento.
- Terço do fechamento no candle: cortes fixos em 1/3 e 2/3, não tercis medidos.
- Fatos do candle (corpo, pavios, inside/outside, NR7, engolfo) são calculados e mostrados, mas a convicção usa só as seis evidências do desenho (estrutura, pullback, fechamento, rompimento, nível, esforço × resultado) e, quando adotadas, as máquinas consultadas.
- Pesos w e pesos das máquinas: medidos nas chamadas das regras (não nas entradas das mentes) e normalizados para a maior das seis evidências valer 0.10.
- Histórico do trader no contexto: média antes do custo das chamadas do trader (segurando 2 candles); serve só para marcar os contextos em que ele não vota.
- Ideia perdida = terminou com o preço contra a entrada (antes do custo) ou foi invalidada. Com o custo quase toda ideia de poucos candles perde e todos ficariam parados sempre.
- Queda de convicção: abaixo de θ o trader volta de pronto para armando; abaixo de 0.50 larga a tese. Uma tese largada, vencida ou já operada só volta quando muda (novo pivô confirmado ou a regra dispara de novo).
- O gatilho exige que o trader já estivesse pronto no candle anterior; tese, convicção e entrada nunca acontecem no mesmo candle.
- Invalidação: um único nível, o mais próximo entre o pivô atrás da entrada e 1 ATR contra; em M+10, também o rompimento de pivô marcado pela máquina Estrutura.
- Sequência de perdas esquecida depois de 120 candles sem nova perda, para o estado depender de um passado limitado.
- Contagem ponderada: cada voto pesa a convicção do trader na entrada; o lado da sala usa a contagem simples.
- Sala Tendência: a regra é o viés, mas o viés fica de pé pela paciência do trader mesmo se a regra se calar (como a tese da Reversão); sem isso os estilos cuja regra vale um candle só nunca chegariam ao gatilho.
- Médias em ATR (ideias, pesos) com cada movimento limitado a ±3 ATR.
- Máquinas: pivôs com 2 candles de cada lado (confirmados 2 candles depois), no máximo 6 de cada tipo na janela de 140 candles; um pivô acima do preço é resistência e abaixo é suporte; números redondos no mesmo passo das salas. Percentil do ATR contra a própria janela, não contra o histórico inteiro. As sessões do Relógio são nomes por hora UTC (00–06 Ásia, 07–12 Europa, 13–20 América, 21–23 fim do dia), uma convenção.
- M e M+10 dividem horizontes e deslocamentos (ajustados sem máquinas); só a vantagem mínima e os tempos são escolhidos por variante.
- Erro-padrão do walk-forward não calculado: só a contagem de trechos, como pedem as regras.

## 13. Histórico: rodadas anteriores no mesmo teste e a retirada da intuição

O período de teste já foi medido 3 vezes. Os números das rodadas anteriores ficam aqui como registro; não são desta rodada.

- **Primeira rodada** (a única intocada), teste: A −4.10 por operação (237.8 por dia); M −3.97 ± 0.35 (95.4 por dia); M − A = +0.13 ± 0.37; walk-forward 4 de 4; `mindsDriveAlerts = false`.
- **Segunda rodada**, depois de corrigir dois defeitos vistos nas tabelas da escolha (médias em ATR sem limite, corrigidas com o limite de ±3 ATR; e a tese da sala Tendência que sumia no candle seguinte, corrigida com o viés que fica de pé pela paciência). Teste, stop exato: A −4.10; M com intuição −2.91 ± 0.34 (86.7 por dia), M − A = +1.20 ± 0.38; walk-forward 3 de 4. Com o stop no fechamento: M − A = +0.17 ± 0.42. A regra dos alertas valeu, mas numa rodada repetida: `mindsDriveAlerts = false`.
- **Ablação da intuição, na segunda rodada** (stop exato, diferença para A por operação): mentes com a intuição inteira +1.20 ± 0.38 (líquido −2.91); sem intuição +1.41 ± 0.43 (líquido −2.69); só a parte a (histórico do trader no contexto) +1.25 ± 0.41 (líquido −2.86); só a parte b (memória de padrões) +0.97 ± 0.45 (líquido −3.13). Com o stop no fechamento: com intuição +0.17 ± 0.42, sem intuição +0.17 ± 0.48. Sem a intuição o resultado foi pelo menos tão bom: **ela não ajudou e foi retirada por isso.**
- **Esta rodada** (terceira): intuição retirada do código, dez máquinas analíticas acrescentadas. M desta rodada é a mente sem intuição, com horizontes e deslocamentos reajustados sem ela na escolha; M+10 soma as máquinas. Resultado: A -4.10; M -2.72 ± 0.37 (M − A = +1.38 ± 0.40); M+10 -2.08 ± 0.42 (M+10 − A = +2.02 ± 0.45; M+10 − M = +0.64 ± 0.32).
- O laboratório desta rodada foi executado duas vezes. Entre uma execução e outra mudaram só uma tolerância numérica de empate no percentil da máquina Volatilidade e frases deste relatório; nenhuma escolha, lista ou limiar foi refeito. Primeira execução, teste: M −2.72 ± 0.37; M+10 −2.08 ± 0.42; M+10 − M = +0.64 ± 0.32.

Cada mudança depois de ver um teste gasta esse teste. Por isso a chave gravada é `mindsDriveAlerts = false`, e o arquivo gerado guarda à parte `ruleMetOnThisRun = true` e `testRuns = 3`.
