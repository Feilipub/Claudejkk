# Trader Tony — laboratório e relatório técnico

Este arquivo é escrito inteiro pelo laboratório (`Backtest tony`): nenhum número aqui foi digitado à mão. Dados reais Binance BTCUSDT M1, 2024-12-31 a 2026-12-02 (1010880 candles). Custo de US$ 6.40 por operação (ida e volta, por 1 BTC). Tudo é simulação sobre preços históricos em candles fechados: Tony recomenda e acompanha preços, nunca envia ordem, e nenhuma ordem real foi enviada.

**Período de escolha** (tudo que é ajustado sai daqui): 2024-12-31 a 2026-02-25. **Período de teste** (medido uma vez por perfil com o que foi escolhido antes): 2026-02-25 a 2026-12-02, 281 dias. **Este período de teste já foi usado pelos laboratórios anteriores** (salas, Super Salas, mentes; o do sinal do Oráculo usou o segundo semestre de 2026, que está dentro dele): o desenho de Tony foi feito por quem já conhecia aqueles resultados, então ele não é um período virgem.

**XAUUSD: não medido.** Não há histórico de XAUUSD aqui. Para o ouro o motor roda com o modelo neutro: pesos iguais, alvos pelos níveis reais seguintes e todas as frequências como "probabilidade indisponível". Nenhum número deste relatório vale para ele.

Nada aqui é promessa de acerto ou de lucro.

## 1. Veredito

| | Tony Moderado | Tony Agressivo |
|---|---|---|
| Líquido por operação no teste (± EP) | 0.22 ± 2.55 | -3.19 ± 1.19 |
| Com o stop pago no fechamento do candle que tocou | -6.50 | -9.11 |
| Paga o custo (regra da seção 3) | **não** | **não** |
| Melhor que o Oráculo Agressivo por dia, nos dois preenchimentos, por mais de 2 EP | sim | sim |
| Melhor que a mesa das salas por dia, nos dois preenchimentos, por mais de 2 EP | sim | sim |

**Tony não paga o custo.** Nenhum dos dois perfis termina acima de zero depois do custo no teste pela regra da seção 3; `TonyStats.paysCost = false` e o aplicativo deve mostrar esse aviso ao lado dele. Onde Tony aparece "melhor" que as referências por dia, a leitura correta é que ele perde menos, em boa parte porque opera menos; não que ganha. Não há evidência mensurável de que Tony seja mais assertivo: não se pode afirmar isso.

## 2. Arquitetura

Tony é um motor de regras determinístico: não há modelo de linguagem, rede aprendida nem sorteio. A cada tick um **quadro** (`TonyFrame`) é calculado UMA vez a partir dos candles reais e lido por todos os módulos; os outros motores do aplicativo entram como **entradas** (`TonyInputs`), nunca recalculados aqui.

| # | Módulo | Onde | Entrada | Saída mensurável |
|---|---|---|---|---|
| 1 | Market Intelligence | `TonyFrame.build` (mercado, estrutura) | candles M1 | ATR, razão de volatilidade, eficiência, inclinações, EMAs, pivôs confirmados, estrutura, extremos de 20, níveis reais (extremos, números redondos, pivôs, VWAP da sessão), corpo e pavios |
| 2 | Market Regime Detector | `TonyFrame.build` (regime) | o quadro | um de nove regimes e o lado dele; ocupação na seção 9 |
| 3 | Price Action Intelligence | `TonyFrame.build` (estrutura, padrões) | o quadro | rompimento sustentado, falso rompimento, pullback, rejeição |
| 4 | Momentum & Acceleration | `TonyFrame.build` (momentum) | o quadro | velocidade, aceleração, sequência, distância já andada; estados EARLY, STRONG, EXHAUSTION, REVERSAL |
| 5 | Liquidity & Volume Analyzer | `TonyFrame.build` (volume e liquidez) | volume, agressão e perpétuo do candle, quando existem | volume relativo, parcela compradora de 1 e 5 candles, perpétuo contra spot, VWAP; NaN quando o campo não existe (nunca estimado) |
| 6 | Pattern Recognition | `TonyPlaybook` + `TonyFrame.build` (padrões) | o quadro | seis padrões com definição exata; tabela medida de cada um na seção 5 |
| 7 | Opportunity Discovery | `TonyBrain.discover` | gatilhos + consenso | ranking com classe (antecipada, confirmada, em observação, descartada) e nota de dez partes |
| 8 | Entry Precision | `TonyBrain.assess` + `TraderTony.decide` | gatilho, quadro, tabelas | região, referência, stop, invalidação, R, atraso, risco de recuo; proibições; classes EARLY / PRECISION / CONFIRMED |
| 9 | Price Target Prediction | `TonyBrain.targets` | tabela do playbook, níveis, momentum | três alvos com preço, distância, R, frequência medida ou "probabilidade indisponível", condição e invalidação; precisão na seção 8 |
| 10 | Trade Management | `TraderTony.manage` | operação, quadro, consenso | estado da operação, alvo estendido, reduzido ou restaurado, stop protegido |
| 11 | Exit Intelligence | `TraderTony.priceExit` + `manage` | preços e tese | TARGET, PROTECTIVE, MOMENTUM, INVALIDATION, TIME e COST EXIT; resultado por saída na seção 9 |
| 12 | Multi-Specialist Consensus | `TonyBrain.consensus` | 30 famílias das salas depois dos assistentes + Oráculo | grupos e pesos a favor e contra, discordância do Oráculo e das salas |
| 13 | Risk & Execution Quality | `TraderTony.riskBlock`, `TonyGuard`, saúde dos dados | sequência de operações, spread, dados | bloqueio com motivo; pausa e restrição medidas na seção 5 |
| 14 | Continuous Scalping Engine | `TraderTony.advance` | tudo acima | uma operação por vez, scanner sempre ligado, próxima entrada avaliada no mesmo tick do fechamento |

Explicador de decisão: cada entrada grava no diário (`TonyTrade.trace`) a oportunidade, os dados usados, as fontes consultadas, a evidência a favor e contra, o playbook, a entrada, os alvos, as saídas previstas e depois o resultado. Voz (`TonyVoice`): frases fixas escolhidas por regra; a personalidade não entra em nenhum cálculo.

### Os seis playbooks (definição exata)

- **Continuação em pullback** (PRECISION ENTRY): regime de tendência; a mínima (máxima) dos últimos 3 candles tocou a EMA 9 sem perder a EMA 50 por mais de 0,5 ATR; o candle fecha a favor, além da EMA 9 e além do extremo do candle anterior.
- **Rompimento confirmado** (CONFIRMED ENTRY): fechamento mais de 0,1 ATR além do extremo dos 20 candles anteriores, volume de pelo menos 1,3× a média de 20 (quando há volume), pavio contra de no máximo 40% do candle; nunca em regime instável.
- **Rejeição no extremo** (PRECISION ENTRY): regime lateral, de consolidação ou de compressão; o candle toca ou fura o extremo dos 20 candles anteriores (até 0,15 ATR de distância), fecha de volta e deixa pavio de pelo menos 50% de um candle de 0,5 ATR ou mais.
- **Aceleração inicial** (EARLY ENTRY): momentum no estado EARLY; regime de expansão, rompimento ou tendência do mesmo lado; corpo de pelo menos 0,4 ATR fechando no terço da ponta; volume de pelo menos 1,2× a média (quando há volume).
- **Reversão estrutural** (CONFIRMED ENTRY): regime de reversão; fechamento além do último pivô confirmado contra a tendência anterior, com momentum do lado novo e, quando há fluxo medido, agressão de 5 candles não contrária.
- **Falso rompimento** (PRECISION ENTRY): fora dos regimes laterais; o candle fura o extremo dos 20 candles anteriores, fecha de volta e deixa pavio de pelo menos 40% de um candle de 0,6 ATR ou mais; nunca contra tendência com momentum forte.
- **Convergência (Tony básico)** (CONFIRMED ENTRY): só a convergência dos grupos aparece para um lado; alvo fixo de 2 ATR e stop de 1 ATR; existe para medir o que cada módulo acrescenta.

### Os nove regimes (em ordem de prioridade)

INSTÁVEL (3 ou mais corpos de 0.7 ATR alternando lado em 6 candles, ou ATR 3.0× a média de 100) → ROMPIMENTO (fechamento além do extremo de 20 candles nos últimos 3, ainda sustentado, saindo de faixa de até 5.0 ATR) → REVERSÃO (momentum invertido contra inclinação de 30 candles, ou fechamento além do último pivô contra ela) → EXPANSÃO (ATR ≥ 1.5× a média) → COMPRESSÃO (ATR ≤ 0.65× a média e faixa de 12 candles ≤ 3.0 ATR) → TENDÊNCIA DE ALTA / DE BAIXA (eficiência de 30 candles ≥ 0.3, inclinação ≥ 0.04 ATR por candle, preço do lado da EMA 50) → CONSOLIDAÇÃO (sem tendência, mas a EMA 50 andou 0.5 ATR em 10 candles) → LATERAL. Constantes fixadas sem busca.

## 3. Regras de decisão (escritas antes dos números)

1. **Tudo é escolhido no período de escolha.** Pesos do consenso, tabelas de excursão, playbooks habilitados, nota mínima, vantagem mínima, horizonte da saída por tempo, quatro chaves de saída e as duas guardas adaptativas.
2. **Playbook habilitado** para um perfil: sozinho, com os parâmetros de desenho do perfil, teve resultado médio ANTES do custo acima de zero em pelo menos 200 operações na escolha. Se nenhum passar, fica só o de maior bruto entre os que têm 200 operações (ou, se nenhum tiver, o que mais operou), para o operador existir; a tabela da seção 5 mostra quando isso aconteceu.
3. **Grade** nota mínima × vantagem mínima × horizonte (27 combinações por perfil): vence o maior líquido por operação entre as que fazem pelo menos 2 operações por dia (Moderado) ou 8 (Agressivo). Se nenhuma atinge a frequência, a que mais opera.
4. **Chaves** (stop protegido depois do alvo 1, saída por custo de espera, confirmação de 1 candle, candles de enfraquecimento): cada uma é invertida sozinha e fica só se melhorar o líquido por operação sem cair abaixo da frequência mínima.
5. **Guardas adaptativas**: pausa depois de perda no mesmo lado e restrição depois de 3 perdas seguidas só são ligadas se, na escolha, essas entradas forem piores que as outras por mais de 2 erros-padrão. Caso contrário não há pausa: nenhuma espera artificial entre operações.
6. **Teste medido uma vez por perfil.** Entrada na ABERTURA do candle seguinte ao da leitura (alvo e stop ficam onde foram anunciados). Três preenchimentos: stop e alvo no preço exato; stop pago no fechamento do candle que tocou; stop E alvo pagos nesse fechamento. O stop é conferido antes do alvo no mesmo candle.
7. **Paga o custo** = líquido por operação no teste acima de zero por mais de 2 erros-padrão (bootstrap em blocos de dia UTC, 1000 reamostragens) no preço exato E acima de zero com o stop no fechamento. Fora disso `paysCost = false`.
8. **Melhor que uma referência** = líquido por dia maior por mais de 2 erros-padrão da diferença pareada por dia, nos dois primeiros preenchimentos. Tony não substitui nada: é um operador a mais, e nenhuma estratégia existente muda por causa deste relatório.
9. **Entrada dentro do candle** só é ligada com validação em pelo menos 30 dias de dados de 1 segundo, melhorando o líquido por operação por mais de 2 erros-padrão. Há 5 dias: fica desligada, e o que foi medido neles está na seção 11.

**O que foi visto antes desta medição.** Durante o desenvolvimento o laboratório foi rodado uma vez, para conferir que funcionava, sobre os últimos 90 dias do arquivo, que ficam DENTRO do período de teste. Depois disso duas coisas mudaram: os valores da grade de nota mínima (eram 0,55–0,65 e 0,45–0,55; não mudavam nenhum resultado) e a regra de reserva do item 2 (escolhia um playbook sem nenhuma operação). Depois da primeira execução completa só mudou uma regra de fala (quando dizer que a entrada passou), que não entra em nenhuma decisão: os números ficaram idênticos. Nenhuma regra de decisão foi mudada depois de ver o resultado do teste completo.

Alternativas de parâmetro experimentadas na escolha: **77** (por perfil: playbooks sozinhos, 27 da grade, 4 chaves, 2 guardas). Pesos e tabelas saem de fórmula fechada. Constantes de desenho fixadas sem busca: limiares do quadro, do regime e dos padrões, limites de stop, R mínimo, parcela de atraso, partes da nota (média simples).

## 4. O que NÃO foi medido

- **XAUUSD**: nada.
- **Mentes dos traders e fontes extras** (`TonyInputs.minds`, `TonyInputs.evidence`: máquinas das salas, intérpretes do Oráculo): Tony recebe, lista no explicador e respeita vetos, mas o peso delas no consenso é 0 (`mindsWeight`, `evidenceWeight`), porque não foram medidas aqui. Ligar esse peso sem medir seria inventar.
- **Candle em formação** no histórico longo: só os 5 dias da seção 11.
- **Atraso da entrada manual** além da abertura do candle seguinte; spread e escorregamento variáveis (o custo é fixo; a linha "custo + US$ 2" é um cenário); livro de ofertas, open interest e liquidações (sem histórico de 1 minuto).
- **Ordem dentro do candle**: quando o mesmo candle toca o alvo 1 e depois recua até o stop recém-protegido, ou toca o alvo 2 estendido e o alvo 3, a ordem é desconhecida; o motor decide no tick seguinte. Stop inicial e alvo no mesmo candle contam como stop.
- **Retomada depois de fechar o aplicativo**: testada por testes unitários, não por histórico. As saídas por tese não são refeitas para os candles perdidos; só stop, alvo e tempo.
- **O aparelho**: os tempos da seção 12 são da JVM do laboratório.

## 5. O que foi ajustado no período de escolha

### Pesos do consenso por regime

Para cada grupo (30 estilos das salas depois dos assistentes, e o Oráculo como UM grupo) e cada regime: movimento médio em ATR nos 5 candles depois de o grupo TOMAR um lado, limitado a ±3 ATR. Peso = 1 + média / 0.05 ATR, limitado a 0..2; 1 com menos de 300 casos. Estilos medidos como quase-cópias de outro pelo laboratório das Super Salas ainda são multiplicados pela parcela `SuperRoomStats.corr`. Peso 0 = naquele regime o lado do grupo não valeu nada (ou valeu ao contrário) e ele não é contado.

| Grupo | tendência de alta | tendência de baixa | lateral | consolidação | rompimento | reversão | expansão de volatilidade | compressão de volatilidade | instável |
|---|---|---|---|---|---|---|---|---|---|
| Impulso · Rompimento de máxima/mínima | 0.00 (-0.116; 6113) | 0.00 (-0.142; 5884) | 1.99 (+0.049; 14196) | 0.95 (-0.003; 23203) | 0.51 (-0.025; 17118) | 1.16 (+0.008; 17320) | 0.00 (-0.089; 4090) | 2.00 (+0.242; 403) | 0.45 (-0.027; 1001) |
| Impulso · Momentum | 0.00 (-0.082; 6463) | 0.17 (-0.041; 5790) | 1.88 (+0.044; 27652) | 1.32 (+0.016; 43018) | 0.07 (-0.047; 12188) | 1.16 (+0.008; 28369) | 1.00 (-0.000; 7143) | 2.00 (+0.160; 1089) | 0.98 (-0.001; 2284) |
| Impulso · Cruzamento de médias | 0.10 (-0.045; 7105) | 0.00 (-0.074; 6424) | 1.47 (+0.023; 23601) | 0.77 (-0.011; 39539) | 0.00 (-0.054; 8757) | 0.62 (-0.019; 16339) | 0.41 (-0.029; 7622) | 1.62 (+0.031; 1119) | 1.81 (+0.041; 1781) |
| Impulso · Candle de força | 0.44 (-0.028; 7935) | 0.00 (-0.066; 7427) | 2.00 (+0.070; 23505) | 1.84 (+0.042; 38465) | 0.73 (-0.013; 14397) | 1.77 (+0.038; 22425) | 1.05 (+0.002; 6518) | 2.00 (+0.148; 778) | 1.72 (+0.036; 2603) |
| Impulso · Fluxo agressor | 0.04 (-0.048; 8659) | 0.00 (-0.050; 8058) | 2.00 (+0.070; 27993) | 1.60 (+0.030; 45802) | 0.48 (-0.026; 13608) | 1.36 (+0.018; 23029) | 0.95 (-0.002; 8477) | 2.00 (+0.140; 1021) | 0.92 (-0.004; 2029) |
| Impulso · Surto de volume | 0.00 (-0.112; 3459) | 0.00 (-0.170; 3433) | 0.76 (-0.012; 6344) | 0.00 (-0.081; 11122) | 0.00 (-0.052; 8899) | 0.94 (-0.003; 5464) | 0.00 (-0.148; 2443) | 1.00 (-0.038; 153) | 0.00 (-0.079; 555) |
| Impulso · Sequência de continuação | 0.00 (-0.113; 1975) | 0.00 (-0.145; 1966) | 1.70 (+0.035; 7036) | 0.13 (-0.043; 9810) | 0.00 (-0.054; 6333) | 0.91 (-0.004; 11684) | 0.00 (-0.103; 1690) | 1.00 (-0.017; 189) | 1.00 (-0.067; 296) |
| Impulso · Inclinação curta | 0.00 (-0.059; 7221) | 0.00 (-0.097; 6379) | 1.64 (+0.032; 23967) | 0.92 (-0.004; 37546) | 0.42 (-0.029; 11289) | 0.00 (-0.050; 16654) | 0.08 (-0.046; 7372) | 2.00 (+0.067; 960) | 0.78 (-0.011; 1827) |
| Impulso · Saída de compressão | 0.00 (-0.163; 465) | 0.00 (-0.119; 413) | 0.77 (-0.011; 670) | 0.00 (-0.082; 1343) | 0.00 (-0.105; 1615) | 1.36 (+0.018; 975) | 1.00 (+0.020; 293) | 1.00 (+0.096; 56) | 1.00 (-0.058; 58) |
| Impulso · Perpétuo na frente | 2.00 (+0.052; 7091) | 1.81 (+0.040; 6132) | 2.00 (+0.124; 19896) | 2.00 (+0.120; 36150) | 2.00 (+0.072; 6758) | 2.00 (+0.128; 16137) | 1.59 (+0.029; 4370) | 2.00 (+0.191; 859) | 2.00 (+0.100; 1481) |
| Reversão · RSI no extremo | 0.18 (-0.041; 1385) | 0.74 (-0.013; 1155) | 1.38 (+0.019; 6716) | 1.25 (+0.012; 11257) | 1.12 (+0.006; 957) | 0.66 (-0.017; 13696) | 1.07 (+0.003; 1960) | 1.00 (-0.006; 216) | 1.00 (+0.056; 239) |
| Reversão · Desvio da média | 2.00 (+0.257; 942) | 2.00 (+0.178; 947) | 2.00 (+0.161; 803) | 2.00 (+0.105; 1628) | 2.00 (+0.137; 2653) | 1.00 (+0.311; 250) | 2.00 (+0.057; 633) | 1.00 (-0.880; 1) | 1.00 (-0.139; 91) |
| Reversão · Estocástico no extremo | 2.00 (+0.052; 2223) | 2.00 (+0.133; 1436) | 0.47 (-0.026; 2955) | 1.99 (+0.050; 6484) | 2.00 (+0.087; 2026) | 1.22 (+0.011; 3157) | 2.00 (+0.063; 970) | 1.00 (+0.175; 181) | 1.00 (-0.014; 200) |
| Reversão · Pavio de rejeição | 2.00 (+0.079; 1645) | 2.00 (+0.200; 1618) | 1.32 (+0.016; 4281) | 1.63 (+0.031; 7322) | 1.90 (+0.045; 2467) | 1.87 (+0.044; 2930) | 2.00 (+0.175; 1335) | 1.00 (+0.075; 171) | 1.00 (+0.301; 193) |
| Reversão · Varredura de liquidez | 2.00 (+0.114; 1714) | 2.00 (+0.096; 1573) | 1.44 (+0.022; 5114) | 1.70 (+0.035; 8650) | 1.74 (+0.037; 3190) | 2.00 (+0.075; 2946) | 1.18 (+0.009; 1531) | 1.00 (+0.282; 175) | 2.00 (+0.177; 386) |
| Reversão · Sequência esgotada | 1.00 (+0.276; 146) | 1.00 (+0.378; 113) | 1.14 (+0.007; 398) | 2.00 (+0.071; 605) | 1.00 (-0.011; 295) | 1.00 (+0.135; 282) | 1.00 (+0.108; 119) | 1.00 (+1.448; 9) | 1.00 (-0.052; 8) |
| Reversão · Distância do VWAP | 2.00 (+0.101; 3767) | 2.00 (+0.156; 2779) | 1.07 (+0.004; 9482) | 2.00 (+0.085; 21412) | 2.00 (+0.090; 2645) | 2.00 (+0.051; 9504) | 1.72 (+0.036; 2481) | 1.46 (+0.023; 489) | 1.75 (+0.037; 693) |
| Reversão · Reentrada na banda | 2.00 (+0.087; 410) | 2.00 (+0.170; 322) | 2.00 (+0.136; 1872) | 2.00 (+0.067; 2978) | 2.00 (+0.084; 1472) | 2.00 (+0.069; 1798) | 2.00 (+0.143; 588) | 1.00 (-0.662; 17) | 1.00 (+0.088; 242) |
| Reversão · Divergência de fluxo | 1.39 (+0.020; 1675) | 2.00 (+0.094; 1320) | 1.50 (+0.025; 6102) | 1.61 (+0.030; 9918) | 2.00 (+0.060; 2188) | 2.00 (+0.080; 5182) | 1.69 (+0.035; 1377) | 1.00 (+0.056; 229) | 2.00 (+0.110; 333) |
| Reversão · Clímax de volume | 1.00 (+0.077; 185) | 1.00 (+0.482; 161) | 1.00 (+0.191; 281) | 2.00 (+0.091; 494) | 1.34 (+0.017; 731) | 1.00 (+0.132; 279) | 1.00 (+0.040; 145) | 1.00 (-0.587; 1) | 1.00 (+0.308; 34) |
| Tendência · Lado da média lenta | 0.00 (-0.074; 5531) | 0.00 (-0.108; 4838) | 1.43 (+0.022; 20040) | 0.21 (-0.040; 26385) | 0.17 (-0.041; 9925) | 0.43 (-0.029; 11042) | 0.00 (-0.073; 5138) | 0.00 (-0.072; 616) | 1.21 (+0.010; 1276) |
| Tendência · Pullback na média | 0.00 (-0.102; 951) | 0.25 (-0.038; 1059) | 1.81 (+0.040; 6845) | 1.14 (+0.007; 8979) | 0.21 (-0.039; 3436) | 0.45 (-0.027; 3440) | 1.36 (+0.018; 1383) | 2.00 (+0.163; 340) | 0.85 (-0.008; 506) |
| Tendência · Eficiência do movimento | 0.00 (-0.122; 4682) | 0.00 (-0.147; 4432) | 1.13 (+0.006; 3874) | 0.16 (-0.042; 9844) | 0.00 (-0.091; 4162) | 0.54 (-0.023; 4634) | 0.00 (-0.065; 2822) | 1.00 (-0.013; 135) | 0.00 (-0.052; 495) |
| Tendência · Canal de Donchian | 0.00 (-0.066; 5031) | 0.00 (-0.057; 4414) | 1.56 (+0.028; 17327) | 0.30 (-0.035; 27839) | 0.52 (-0.024; 12911) | 1.16 (+0.008; 9735) | 1.48 (+0.024; 4711) | 0.67 (-0.017; 618) | 0.49 (-0.026; 1025) |
| Tendência · Lado do VWAP | 0.42 (-0.029; 5252) | 0.00 (-0.059; 4932) | 2.00 (+0.115; 13238) | 1.41 (+0.021; 30520) | 1.71 (+0.036; 6025) | 2.00 (+0.070; 13564) | 0.17 (-0.042; 4994) | 2.00 (+0.051; 613) | 0.31 (-0.034; 1289) |
| Tendência · Fluxo acumulado | 0.00 (-0.078; 6177) | 0.00 (-0.075; 5851) | 1.62 (+0.031; 19910) | 0.72 (-0.014; 30621) | 0.14 (-0.043; 7905) | 0.90 (-0.005; 17391) | 0.37 (-0.031; 5997) | 1.35 (+0.017; 694) | 2.00 (+0.051; 1377) |
| Tendência · Inclinação longa | 0.00 (-0.086; 6317) | 0.00 (-0.108; 5660) | 1.30 (+0.015; 21796) | 0.21 (-0.039; 29714) | 0.17 (-0.041; 7624) | 0.84 (-0.008; 8369) | 0.17 (-0.042; 5707) | 0.55 (-0.023; 693) | 1.22 (+0.011; 1407) |
| Tendência · Diferença de médias crescendo | 0.00 (-0.104; 6903) | 0.00 (-0.114; 6667) | 1.46 (+0.023; 17551) | 0.10 (-0.045; 25676) | 0.12 (-0.044; 13482) | 0.48 (-0.026; 4926) | 0.00 (-0.058; 5084) | 0.49 (-0.025; 558) | 0.00 (-0.067; 1173) |
| Tendência · Continuação a favor | 0.00 (-0.097; 4706) | 0.00 (-0.149; 4670) | 1.84 (+0.042; 17375) | 0.92 (-0.004; 22400) | 0.00 (-0.054; 14608) | 1.50 (+0.025; 7731) | 0.00 (-0.072; 3557) | 2.00 (+0.135; 519) | 0.11 (-0.044; 849) |
| Tendência · Momentum longo | 0.00 (-0.098; 6731) | 0.00 (-0.094; 6472) | 1.82 (+0.041; 21132) | 0.51 (-0.024; 34573) | 0.04 (-0.048; 14343) | 0.86 (-0.007; 17492) | 0.14 (-0.043; 5845) | 1.10 (+0.005; 755) | 0.00 (-0.063; 1620) |
| Oráculo (consenso ponderado) | 0.37 (-0.032; 9591) | 0.36 (-0.032; 8712) | 1.85 (+0.043; 35677) | 1.42 (+0.021; 57035) | 0.59 (-0.021; 9694) | 1.52 (+0.026; 30362) | 0.87 (-0.006; 10669) | 2.00 (+0.091; 1539) | 1.04 (+0.002; 2727) |

Cada célula: peso (média em ATR; casos).

### Tabelas de excursão por playbook (a base dos três alvos)

Todos os gatilhos de cada playbook na escolha, aceitos ou não: entrada no fechamento do gatilho, stop das regras de entrada, 30 candles. "Chegou a k R" = parcela que andou k vezes a distância do stop a favor ANTES de tocar o stop. Os alvos saem daqui: alvo próximo onde a parcela cai a 50%, principal a 33%, estendido a 20% (só com momentum forte e sem nível no caminho); um nível real entre metade do caminho e o alvo puxa o alvo para antes dele. Com menos de 300 casos não há tabela nem frequência.

| Playbook | Volatilidade | Casos | Chegou a 0,5 R | 1 R | 1,5 R | 2 R | 3 R | 4 R | Alvo próximo (R) | Principal (R) | Estendido (R) | Candles até 1 R / 2 R (mediana) |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Continuação em pullback | baixa | 1463 | 61.8% | 51.4% | 43.8% | 37.0% | 27.9% | 20.8% | 1.10 | 2.40 | 4.15 | 3 / 4 |
| Continuação em pullback | média | 2351 | 62.7% | 49.4% | 40.1% | 34.2% | 23.3% | 16.5% | 0.98 | 2.11 | 3.42 | 3 / 6 |
| Continuação em pullback | alta | 2817 | 63.9% | 47.0% | 37.0% | 30.0% | 18.7% | 11.2% | 0.90 | 1.78 | 2.88 | 4 / 8 |
| Continuação em pullback | todas | 6631 | 63.0% | 48.8% | 39.6% | 33.0% | 22.4% | 15.2% | 0.95 | 2.00 | 3.30 | 3 / 6 |
| Rompimento confirmado | baixa | 8205 | 57.1% | 49.8% | 43.9% | 39.0% | 31.6% | 25.9% | 0.98 | 2.77 | 5.48 | 1 / 2 |
| Rompimento confirmado | média | 9549 | 56.9% | 47.1% | 39.9% | 33.9% | 25.8% | 20.2% | 0.84 | 2.09 | 4.05 | 2 / 3 |
| Rompimento confirmado | alta | 10536 | 57.8% | 46.5% | 38.4% | 31.8% | 24.0% | 17.9% | 0.82 | 1.90 | 3.57 | 2 / 3 |
| Rompimento confirmado | todas | 28290 | 57.3% | 47.7% | 40.5% | 34.6% | 26.8% | 21.0% | 0.86 | 2.17 | 4.20 | 2 / 3 |
| Rejeição no extremo | baixa | 1779 | 63.2% | 53.6% | 46.6% | 40.9% | 32.2% | 25.8% | 1.24 | 2.90 | 5.17 | 2 / 3 |
| Rejeição no extremo | média | 3278 | 63.1% | 51.1% | 42.5% | 35.4% | 27.1% | 20.9% | 1.06 | 2.20 | 4.17 | 2 / 4 |
| Rejeição no extremo | alta | 3369 | 64.0% | 50.7% | 40.6% | 33.6% | 23.6% | 16.7% | 1.03 | 2.05 | 3.49 | 2 / 5 |
| Rejeição no extremo | todas | 8426 | 63.5% | 51.5% | 42.6% | 35.8% | 26.8% | 20.3% | 1.08 | 2.25 | 4.05 | 2 / 4 |
| Reversão estrutural | baixa | 1614 | 61.0% | 51.1% | 44.5% | 40.1% | 30.0% | 23.0% | 1.08 | 2.72 | 4.53 | 2 / 5 |
| Reversão estrutural | média | 2550 | 59.8% | 47.1% | 38.9% | 32.6% | 23.2% | 16.1% | 0.87 | 1.97 | 3.42 | 3 / 7 |
| Reversão estrutural | alta | 3656 | 63.9% | 47.8% | 37.6% | 28.5% | 17.0% | 9.5% | 0.92 | 1.74 | 2.68 | 4 / 9 |
| Reversão estrutural | todas | 7820 | 62.0% | 48.2% | 39.5% | 32.3% | 21.7% | 14.5% | 0.93 | 1.94 | 3.20 | 3 / 7 |
| Falso rompimento | baixa | 958 | 62.8% | 54.3% | 46.7% | 40.5% | 32.3% | 26.4% | 1.29 | 2.89 | 4.95 | 2 / 4 |
| Falso rompimento | média | 2270 | 61.4% | 49.7% | 41.6% | 35.6% | 24.9% | 18.5% | 0.99 | 2.25 | 3.72 | 2 / 4 |
| Falso rompimento | alta | 3743 | 63.5% | 50.0% | 40.9% | 33.7% | 22.4% | 15.0% | 1.00 | 2.06 | 3.35 | 2 / 5 |
| Falso rompimento | todas | 6971 | 62.7% | 50.5% | 41.9% | 35.3% | 24.6% | 17.7% | 1.03 | 2.20 | 3.63 | 2 / 4 |

Num passeio sem vantagem a parcela que chega a k R antes de −1 R é 1 / (1 + k): 50% a 1 R, 33% a 2 R, 20% a 4 R. Compare com as colunas acima: onde os números são esses, o playbook não muda a chance de o preço andar a favor.

### Perfil Moderado

Playbooks sozinhos, parâmetros de desenho:

| Playbook | Operações | Por dia | Bruto/op | Líquido/op | Habilitado |
|---|---|---|---|---|---|
| Continuação em pullback | 12 | 0.0 | +18.98 | 12.58 | não |
| Rompimento confirmado | 0 | 0.0 | – | – | não |
| Rejeição no extremo | 418 | 1.0 | +5.52 | -0.88 | sim |
| Reversão estrutural | 186 | 0.4 | +4.30 | -2.10 | não |
| Falso rompimento | 144 | 0.3 | +8.01 | 1.61 | não |

Grade:

| Nota mínima | Vantagem mínima | Horizonte | Operações/dia | Líquido/op | Bruto/op |
|---|---|---|---|---|---|
| 0.60 | 2.0 | 10 | 1.2 | -0.24 | +6.16 | ← escolhida
| 0.60 | 2.0 | 20 | 1.2 | 0.10 | +6.50 |
| 0.60 | 2.0 | 30 | 1.2 | 0.10 | +6.50 |
| 0.60 | 3.0 | 10 | 1.0 | -1.14 | +5.26 |
| 0.60 | 3.0 | 20 | 1.0 | -0.88 | +5.52 |
| 0.60 | 3.0 | 30 | 1.0 | -0.88 | +5.52 |
| 0.60 | 4.0 | 10 | 0.8 | -0.24 | +6.16 |
| 0.60 | 4.0 | 20 | 0.8 | 0.17 | +6.57 |
| 0.60 | 4.0 | 30 | 0.8 | 0.17 | +6.57 |
| 0.67 | 2.0 | 10 | 1.2 | -0.08 | +6.32 |
| 0.67 | 2.0 | 20 | 1.2 | 0.26 | +6.66 |
| 0.67 | 2.0 | 30 | 1.2 | 0.26 | +6.66 |
| 0.67 | 3.0 | 10 | 1.0 | -0.96 | +5.44 |
| 0.67 | 3.0 | 20 | 1.0 | -0.70 | +5.70 |
| 0.67 | 3.0 | 30 | 1.0 | -0.70 | +5.70 |
| 0.67 | 4.0 | 10 | 0.8 | -0.20 | +6.20 |
| 0.67 | 4.0 | 20 | 0.8 | 0.22 | +6.62 |
| 0.67 | 4.0 | 30 | 0.8 | 0.22 | +6.62 |
| 0.75 | 2.0 | 10 | 1.0 | 0.66 | +7.06 |
| 0.75 | 2.0 | 20 | 1.0 | 1.06 | +7.46 |
| 0.75 | 2.0 | 30 | 1.0 | 1.06 | +7.46 |
| 0.75 | 3.0 | 10 | 0.9 | -0.09 | +6.31 |
| 0.75 | 3.0 | 20 | 0.9 | 0.21 | +6.61 |
| 0.75 | 3.0 | 30 | 0.9 | 0.21 | +6.61 |
| 0.75 | 4.0 | 10 | 0.7 | 0.93 | +7.33 |
| 0.75 | 4.0 | 20 | 0.7 | 1.40 | +7.80 |
| 0.75 | 4.0 | 30 | 0.7 | 1.40 | +7.80 |

Chaves:

| Alternativa | Operações/dia | Líquido/op | Adotada |
|---|---|---|---|
| (configuração escolhida na grade) | 1.2 | -0.24 | — |
| stop protegido depois do alvo 1: desligar | 1.2 | -1.85 | não |
| saída por custo de espera: desligar | 1.2 | 0.08 | não |
| confirmação de 1 candle antes da entrada: ligar | 0.1 | -24.90 | não |
| candles de enfraquecimento para sair: 2 → 1 | 1.2 | -0.51 | não |

Guardas adaptativas:

| Guarda | Casos | Diferença de líquido/op contra o resto (± EP) | Necessária (pior por mais de 2 EP) |
|---|---|---|---|
| Reentrada no mesmo lado até 3 candles depois de uma perda | 3 | – ± – | não: sem pausa |
| Entrada depois de 3 ou mais perdas seguidas | 116 | +0.78 ± 6.86 | não: sem restrição |

**Configuração resultante (Moderado):** playbooks Rejeição no extremo; nota mínima 0.60; vantagem mínima 2.0 grupos; contradição máxima 30%; R mínimo 1.0 no alvo próximo e 1.8 no principal; alvo próximo de pelo menos 3 × custo; atraso máximo 50% do caminho; stop entre 0.6 e 1.5 ATR; horizonte 10 candles; stop protegido depois do alvo 1: sim; saída por custo de espera: sim; confirmação: 0 candle(s); enfraquecimento para sair: 2 candle(s); pausa depois de perda: 0; limite de perdas seguidas: 0; entrada antecipada: não; entrada dentro do candle: não (não validada); opera em regime instável: não.

### Perfil Agressivo

Playbooks sozinhos, parâmetros de desenho:

| Playbook | Operações | Por dia | Bruto/op | Líquido/op | Habilitado |
|---|---|---|---|---|---|
| Continuação em pullback | 514 | 1.2 | +11.59 | 5.19 | sim |
| Rompimento confirmado | 4320 | 10.3 | +2.35 | -4.05 | sim |
| Rejeição no extremo | 1083 | 2.6 | +3.59 | -2.81 | sim |
| Aceleração inicial | 32 | 0.1 | +60.53 | 54.13 | não |
| Reversão estrutural | 1840 | 4.4 | -2.83 | -9.23 | não |
| Falso rompimento | 1572 | 3.7 | +4.42 | -1.98 | sim |

Grade:

| Nota mínima | Vantagem mínima | Horizonte | Operações/dia | Líquido/op | Bruto/op |
|---|---|---|---|---|---|
| 0.50 | 1.0 | 10 | 18.5 | -2.87 | +3.53 |
| 0.50 | 1.0 | 20 | 18.5 | -2.89 | +3.51 |
| 0.50 | 1.0 | 30 | 18.5 | -2.86 | +3.54 |
| 0.50 | 1.5 | 10 | 17.5 | -2.87 | +3.53 |
| 0.50 | 1.5 | 20 | 17.4 | -2.77 | +3.63 |
| 0.50 | 1.5 | 30 | 17.4 | -2.76 | +3.64 |
| 0.50 | 2.5 | 10 | 13.9 | -3.57 | +2.83 |
| 0.50 | 2.5 | 20 | 13.9 | -3.53 | +2.87 |
| 0.50 | 2.5 | 30 | 13.9 | -3.52 | +2.88 |
| 0.60 | 1.0 | 10 | 18.5 | -2.88 | +3.52 |
| 0.60 | 1.0 | 20 | 18.5 | -2.89 | +3.51 |
| 0.60 | 1.0 | 30 | 18.5 | -2.86 | +3.54 |
| 0.60 | 1.5 | 10 | 17.5 | -2.87 | +3.53 |
| 0.60 | 1.5 | 20 | 17.4 | -2.78 | +3.62 |
| 0.60 | 1.5 | 30 | 17.4 | -2.76 | +3.64 |
| 0.60 | 2.5 | 10 | 13.9 | -3.57 | +2.83 |
| 0.60 | 2.5 | 20 | 13.9 | -3.53 | +2.87 |
| 0.60 | 2.5 | 30 | 13.9 | -3.52 | +2.88 |
| 0.70 | 1.0 | 10 | 17.6 | -2.79 | +3.61 |
| 0.70 | 1.0 | 20 | 17.6 | -2.84 | +3.56 |
| 0.70 | 1.0 | 30 | 17.6 | -2.81 | +3.59 |
| 0.70 | 1.5 | 10 | 16.8 | -2.74 | +3.66 |
| 0.70 | 1.5 | 20 | 16.8 | -2.68 | +3.72 |
| 0.70 | 1.5 | 30 | 16.8 | -2.66 | +3.74 | ← escolhida
| 0.70 | 2.5 | 10 | 13.5 | -3.47 | +2.93 |
| 0.70 | 2.5 | 20 | 13.5 | -3.45 | +2.95 |
| 0.70 | 2.5 | 30 | 13.5 | -3.44 | +2.96 |

Chaves:

| Alternativa | Operações/dia | Líquido/op | Adotada |
|---|---|---|---|
| (configuração escolhida na grade) | 16.8 | -2.66 | — |
| stop protegido depois do alvo 1: desligar | 16.7 | -5.02 | não |
| saída por custo de espera: desligar | 16.8 | -2.66 | não |
| confirmação de 1 candle antes da entrada: ligar | 2.5 | -2.10 | não |
| candles de enfraquecimento para sair: 1 → 2 | 16.7 | -2.57 | sim |

Guardas adaptativas:

| Guarda | Casos | Diferença de líquido/op contra o resto (± EP) | Necessária (pior por mais de 2 EP) |
|---|---|---|---|
| Reentrada no mesmo lado até 3 candles depois de uma perda | 96 | +7.57 ± 10.26 | não: sem pausa |
| Entrada depois de 3 ou mais perdas seguidas | 2031 | -0.90 ± 2.53 | não: sem restrição |

**Configuração resultante (Agressivo):** playbooks Continuação em pullback, Rompimento confirmado, Rejeição no extremo, Falso rompimento; nota mínima 0.70; vantagem mínima 1.5 grupos; contradição máxima 45%; R mínimo 0.8 no alvo próximo e 1.5 no principal; alvo próximo de pelo menos 2 × custo; atraso máximo 60% do caminho; stop entre 0.6 e 1.8 ATR; horizonte 30 candles; stop protegido depois do alvo 1: sim; saída por custo de espera: sim; confirmação: 0 candle(s); enfraquecimento para sair: 2 candle(s); pausa depois de perda: 0; limite de perdas seguidas: 0; entrada antecipada: não; entrada dentro do candle: não (não validada); opera em regime instável: sim, com nota +0,10.

## 6. Resultado no período de teste

US$ por 1 BTC. ± = erro-padrão por bootstrap em blocos de dia UTC. Entrada na abertura do candle seguinte para TODAS as linhas, inclusive as referências (por isso os números do Oráculo e das salas diferem um pouco dos relatórios deles, que entram no fechamento da leitura).

### 6.1 Stop e alvo no preço exato

| Operador | Operações | Por dia | Líquido/op (± EP) | Bruto/op | Acerto após custo | Profit factor | Drawdown máx. | Duração média (min) | Líquido/dia | Δ líquido/dia contra o Oráculo (± EP) | Δ líquido/dia contra as salas (± EP) |
|---|---|---|---|---|---|---|---|---|---|---|---|
| **Tony Moderado** | 310 | 1.1 | 0.22 ± 2.55 | +6.62 | 39.7% | 1.01 | 578 | 3.1 | 0 | +1980 ± 73 | +976 ± 46 |
| **Tony Agressivo** | 3795 | 13.5 | -3.19 ± 1.19 | +3.21 | 37.4% | 0.88 | 12900 | 3.5 | -43 | +1936 ± 73 | +933 ± 46 |
| **Tony básico** | 55600 | 198.0 | -3.25 ± 0.29 | +3.15 | 36.7% | 0.90 | 184340 | 4.6 | -643 | +1336 ± 83 | +332 ± 70 |
| Oráculo (nível Agressivo) | 79066 | 281.6 | -7.03 ± 0.20 | -0.63 | 45.7% | 0.72 | 555959 | 2.5 | -1979 | — | -1004 ± 84 |
| Mesa das salas (`RoomsDesk`) | 66761 | 237.8 | -4.10 ± 0.19 | +2.30 | 37.9% | 0.78 | 274995 | 2.1 | -976 | +1004 ± 84 | — |

### 6.2 Stop pago no fechamento do candle que tocou

| Operador | Operações | Por dia | Líquido/op (± EP) | Bruto/op | Acerto após custo | Profit factor | Drawdown máx. | Duração média (min) | Líquido/dia | Δ líquido/dia contra o Oráculo (± EP) | Δ líquido/dia contra as salas (± EP) |
|---|---|---|---|---|---|---|---|---|---|---|---|
| **Tony Moderado** | 310 | 1.1 | -6.50 ± 3.13 | -0.10 | 35.8% | 0.75 | 2437 | 3.1 | -7 | +2920 ± 95 | +1657 ± 53 |
| **Tony Agressivo** | 3795 | 13.5 | -9.11 ± 1.31 | -2.71 | 36.2% | 0.73 | 35358 | 3.5 | -123 | +2804 ± 94 | +1541 ± 53 |
| **Tony básico** | 55600 | 198.0 | -9.33 ± 0.35 | -2.93 | 38.1% | 0.75 | 521764 | 4.6 | -1848 | +1079 ± 100 | -184 ± 85 |
| Oráculo (nível Agressivo) | 79066 | 281.6 | -10.39 ± 0.23 | -3.99 | 46.4% | 0.64 | 822243 | 2.5 | -2927 | — | -1263 ± 105 |
| Mesa das salas (`RoomsDesk`) | 66761 | 237.8 | -7.00 ± 0.21 | -0.60 | 38.6% | 0.68 | 467645 | 2.1 | -1664 | +1263 ± 105 | — |

### 6.3 Stop E alvo pagos no fechamento do candle que tocou

| Operador | Operações | Por dia | Líquido/op (± EP) | Bruto/op | Acerto após custo | Profit factor | Drawdown máx. | Duração média (min) | Líquido/dia | Δ líquido/dia contra o Oráculo (± EP) | Δ líquido/dia contra as salas (± EP) |
|---|---|---|---|---|---|---|---|---|---|---|---|
| **Tony Moderado** | 310 | 1.1 | -4.77 ± 3.24 | +1.63 | 35.8% | 0.82 | 1911 | 3.1 | -5 | +1565 ± 82 | +1289 ± 58 |
| **Tony Agressivo** | 3795 | 13.5 | -6.32 ± 1.41 | +0.08 | 36.1% | 0.81 | 24609 | 3.5 | -85 | +1484 ± 82 | +1209 ± 59 |
| **Tony básico** | 55600 | 198.0 | -5.71 ± 0.39 | +0.69 | 37.7% | 0.85 | 322236 | 4.6 | -1130 | +440 ± 100 | +165 ± 89 |
| Oráculo (nível Agressivo) | 79066 | 281.6 | -5.58 ± 0.26 | +0.82 | 44.0% | 0.81 | 442378 | 2.5 | -1570 | — | -275 ± 94 |
| Mesa das salas (`RoomsDesk`) | 66761 | 237.8 | -5.45 ± 0.24 | +0.95 | 38.6% | 0.75 | 363909 | 2.1 | -1295 | +275 ± 94 | — |

Diferença pareada por OPERAÇÃO (líquido/op de Tony menos o da referência, ± EP), nos três preenchimentos:

| Perfil | Contra | Preço exato | Stop no fechamento | Stop e alvo no fechamento |
|---|---|---|---|---|
| Moderado | Oráculo | +7.25 ± 2.54 | +3.90 ± 3.12 | +0.81 ± 3.25 |
| Moderado | salas | +4.32 ± 2.56 | +0.50 ± 3.13 | +0.68 ± 3.24 |
| Moderado | Tony básico | +3.47 ± 2.56 | +2.84 ± 3.14 | +0.94 ± 3.27 |
| Agressivo | Oráculo | +3.84 ± 1.17 | +1.28 ± 1.30 | -0.75 ± 1.41 |
| Agressivo | salas | +0.91 ± 1.16 | -2.11 ± 1.28 | -0.88 ± 1.39 |
| Agressivo | Tony básico | +0.06 ± 1.17 | +0.22 ± 1.27 | -0.62 ± 1.38 |

Cenário de custo maior (custo + US$ 2 por operação, preço exato): Moderado -1.78 por operação, Agressivo -5.19, básico -5.25.

O líquido por dia mistura quanto se perde por operação com quantas operações se faz: quem opera menos perde menos por dia sem acertar mais. Por isso as duas diferenças aparecem, por dia e por operação.

### 6.4 Os mesmos operadores no período de ESCOLHA (para ver o quanto do resultado é ajuste)

| Operador | Operações | Por dia | Líquido/op | Bruto/op | Acerto após custo | Profit factor | Drawdown máx. | Duração média (min) | Líquido/dia |
|---|---|---|---|---|---|---|---|---|---|
| **Tony Moderado** | 492 | 1.2 | -0.24 | +6.16 | 37.8% | 0.99 | 1380 | 3.0 | -0 |
| **Tony Agressivo** | 7013 | 16.7 | -2.57 | +3.83 | 34.1% | 0.92 | 18834 | 3.5 | -43 |
| **Tony básico** | 89577 | 212.7 | -2.97 | +3.43 | 36.9% | 0.93 | 268869 | 4.5 | -631 |
| Oráculo (nível Agressivo) | 133833 | 317.8 | -6.83 | -0.43 | 46.5% | 0.79 | 913811 | 2.4 | -2170 |
| Mesa das salas (`RoomsDesk`) | 97487 | 231.5 | -2.58 | +3.82 | 41.3% | 0.90 | 251928 | 2.1 | -596 |

## 7. Contribuição de cada módulo (contra o Tony básico)

Tony básico = entrada só quando a convergência aparece para um lado, alvo fixo de 2 ATR, stop de 1 ATR, 30 candles; sem playbooks, sem precisão de entrada, sem gestão. Cada linha desliga UM módulo do perfil. Preço exato; teste e escolha lado a lado. Estas linhas são descritivas: nada foi escolhido por elas.

| Variante | Teste: operações/dia | Teste: líquido/op (± EP) | Teste: bruto/op | Teste: stop no fechamento | Teste: Δ contra o básico (± EP) | Escolha: líquido/op | Escolha: operações/dia |
|---|---|---|---|---|---|---|---|
| Tony Moderado | 1.1 | 0.22 ± 2.55 | +6.62 | -6.50 | +3.47 ± 2.56 | -0.24 | 1.2 |
| Tony Agressivo | 13.5 | -3.19 ± 1.19 | +3.21 | -9.11 | +0.06 ± 1.17 | -2.57 | 16.7 |
| Tony básico | 198.0 | -3.25 ± 0.29 | +3.15 | -9.33 | — | -2.97 | 212.7 |
| Moderado sem consenso | 5.4 | -2.59 ± 1.26 | +3.81 | -6.69 | +0.66 ± 1.30 | -1.76 | 6.3 |
| Moderado sem precisão de entrada | 2.9 | 0.01 ± 1.72 | +6.41 | -5.21 | +3.26 ± 1.71 | -0.96 | 2.8 |
| Moderado sem gestão (só alvo, stop e tempo) | 1.1 | -1.90 ± 2.85 | +4.50 | -9.32 | +1.35 ± 2.87 | -1.57 | 1.2 |
| Moderado com alvo fixo 2 ATR / stop 1 ATR | 3.9 | -2.43 ± 1.58 | +3.97 | -7.51 | +0.82 ± 1.56 | -0.01 | 3.8 |
| Agressivo sem consenso | 21.9 | -4.71 ± 0.94 | +1.69 | -9.96 | -1.46 ± 0.96 | -3.15 | 26.8 |
| Agressivo sem precisão de entrada | 41.5 | -4.63 ± 0.61 | +1.77 | -10.70 | -1.38 ± 0.61 | -3.68 | 50.5 |
| Agressivo sem gestão (só alvo, stop e tempo) | 13.3 | -4.74 ± 1.40 | +1.66 | -10.94 | -1.49 ± 1.36 | -3.67 | 16.4 |
| Agressivo com alvo fixo 2 ATR / stop 1 ATR | 27.1 | -5.66 ± 0.83 | +0.74 | -10.39 | -2.41 ± 0.81 | -5.73 | 30.5 |

## 8. Precisão dos alvos

Para cada operação do teste: o preço chegou ao alvo antes do stop inicial, em até 30 candles, independentemente de como a operação foi gerida? "Tabela dizia" é a média da frequência medida na escolha que cada alvo carregava. Se as duas colunas são parecidas, a frequência mostrada ao usuário é honesta; isso não quer dizer que o alvo paga o custo.

| Perfil | Alvo | Operações com esse alvo | Tabela dizia | Aconteceu no teste | Diferença |
|---|---|---|---|---|---|
| Moderado | alvo próximo | 310 | 50.0% | 54.2% | +4.2 p.p. |
| Moderado | alvo principal | 310 | 34.2% | 36.1% | +2.0 p.p. |
| Agressivo | alvo próximo | 3795 | 50.2% | 52.0% | +1.8 p.p. |
| Agressivo | alvo principal | 3768 | 34.4% | 34.5% | +0.2 p.p. |
| Agressivo | alvo estendido | 612 | 20.0% | 19.4% | -0.6 p.p. |

## 9. Qualidade da entrada, saídas e regimes (teste, preço exato)

### Tony Moderado

Oportunidades analisadas: 69593; viraram entrada válida 314 (0.5%), ficaram em observação 1307, descartadas 67972; **descartadas por atraso (o ponto já tinha passado): 0 (0.0%)**. Entradas emitidas: 310.
Oportunidades falsas (operações que tocaram o stop inicial sem antes chegar ao alvo próximo): 31.6%. Distância média andada a favor: 1.29 ATR (US$ 45.0); contra: 0.84 ATR (US$ 31.7). Stop médio: US$ 37.2; alvo principal médio: US$ 80.5.

| Playbook | Operações | Líquido/op | Bruto/op | Acerto após custo | Stop no fechamento: líquido/op | Duração média (min) |
|---|---|---|---|---|---|---|
| Rejeição no extremo | 310 | 0.22 | +6.62 | 39.7% | -6.50 | 3.1 |

| Classe de entrada | Operações | Líquido/op | Bruto/op | Acerto após custo | Stop no fechamento: líquido/op | Duração média (min) |
|---|---|---|---|---|---|---|
| PRECISION ENTRY | 310 | 0.22 | +6.62 | 39.7% | -6.50 | 3.1 |

| Saída | Operações | Líquido/op | Bruto/op | Acerto após custo | Stop no fechamento: líquido/op | Duração média (min) |
|---|---|---|---|---|---|---|
| PROTECTIVE EXIT — stop atingido | 150 | -27.71 | -21.31 | 14.0% | -41.59 | 2.7 |
| TARGET EXIT — alvo alcançado | 91 | 61.85 | +68.25 | 100.0% | 61.85 | 3.3 |
| INVALIDATION EXIT — tese invalidada | 47 | -27.87 | -21.47 | 12.8% | -27.87 | 2.6 |
| COST EXIT — operação parada: o que resta não paga o custo de esperar | 11 | -5.67 | +0.73 | 0.0% | -5.67 | 5.3 |
| MOMENTUM EXIT — momentum acabou antes do alvo | 6 | -32.61 | -26.21 | 0.0% | -32.61 | 3.0 |
| TIME EXIT — tempo da ideia encerrado | 5 | 32.72 | +39.12 | 100.0% | 32.72 | 10.0 |

| Regime na entrada | Operações | Líquido/op | Bruto/op | Acerto após custo | Stop no fechamento: líquido/op | Duração média (min) |
|---|---|---|---|---|---|---|
| CONSOLIDAÇÃO | 230 | -0.80 | +5.60 | 39.1% | -7.00 | 3.0 |
| LATERAL | 77 | 0.59 | +6.99 | 39.0% | -7.94 | 3.3 |
| COMPRESSÃO DE VOLATILIDADE | 3 | 68.93 | +75.33 | 100.0% | 68.93 | 4.0 |

### Tony Agressivo

Oportunidades analisadas: 69593; viraram entrada válida 3969 (5.7%), ficaram em observação 5955, descartadas 59669; **descartadas por atraso (o ponto já tinha passado): 7323 (10.5%)**. Entradas emitidas: 3795.
Oportunidades falsas (operações que tocaram o stop inicial sem antes chegar ao alvo próximo): 36.1%. Distância média andada a favor: 1.43 ATR (US$ 55.6); contra: 1.00 ATR (US$ 41.4). Stop médio: US$ 48.7; alvo principal médio: US$ 99.4.

| Playbook | Operações | Líquido/op | Bruto/op | Acerto após custo | Stop no fechamento: líquido/op | Duração média (min) |
|---|---|---|---|---|---|---|
| Rompimento confirmado | 2028 | -3.40 | +3.00 | 36.2% | -10.47 | 3.4 |
| Falso rompimento | 829 | -4.19 | +2.21 | 39.1% | -7.67 | 3.6 |
| Rejeição no extremo | 649 | -1.06 | +5.34 | 39.8% | -6.76 | 3.4 |
| Continuação em pullback | 289 | -3.69 | +2.71 | 35.6% | -9.02 | 4.2 |

| Classe de entrada | Operações | Líquido/op | Bruto/op | Acerto após custo | Stop no fechamento: líquido/op | Duração média (min) |
|---|---|---|---|---|---|---|
| CONFIRMED ENTRY | 2028 | -3.40 | +3.00 | 36.2% | -10.47 | 3.4 |
| PRECISION ENTRY | 1767 | -2.96 | +3.44 | 38.8% | -7.56 | 3.6 |

| Saída | Operações | Líquido/op | Bruto/op | Acerto após custo | Stop no fechamento: líquido/op | Duração média (min) |
|---|---|---|---|---|---|---|
| PROTECTIVE EXIT — stop atingido | 2117 | -35.89 | -29.49 | 14.2% | -46.50 | 3.0 |
| TARGET EXIT — alvo alcançado | 1019 | 81.75 | +88.15 | 100.0% | 81.75 | 4.2 |
| INVALIDATION EXIT — tese invalidada | 602 | -32.39 | -25.99 | 12.0% | -32.39 | 3.9 |
| MOMENTUM EXIT — momentum acabou antes do alvo | 56 | 0.89 | +7.29 | 50.0% | 0.89 | 5.3 |
| COST EXIT — operação parada: o que resta não paga o custo de esperar | 1 | -2.87 | +3.53 | 0.0% | -2.87 | 16.0 |

| Regime na entrada | Operações | Líquido/op | Bruto/op | Acerto após custo | Stop no fechamento: líquido/op | Duração média (min) |
|---|---|---|---|---|---|---|
| ROMPIMENTO | 1353 | -4.76 | +1.64 | 36.5% | -10.77 | 3.5 |
| CONSOLIDAÇÃO | 917 | -3.96 | +2.44 | 37.3% | -9.87 | 3.1 |
| TENDÊNCIA DE BAIXA | 431 | 0.45 | +6.85 | 39.7% | -4.84 | 3.7 |
| LATERAL | 378 | 3.86 | +10.26 | 40.5% | -2.27 | 3.6 |
| TENDÊNCIA DE ALTA | 370 | -6.90 | -0.50 | 34.6% | -13.21 | 3.6 |
| EXPANSÃO DE VOLATILIDADE | 219 | -4.61 | +1.79 | 36.1% | -12.31 | 4.0 |
| REVERSÃO | 120 | -2.29 | +4.11 | 40.8% | -4.53 | 4.0 |
| COMPRESSÃO DE VOLATILIDADE | 7 | 19.76 | +26.16 | 57.1% | 16.03 | 2.9 |

Ocupação dos regimes no teste (404352 candles): tendência de alta 6.2%; tendência de baixa 6.4%; lateral 21.3%; consolidação 33.0%; rompimento 8.3%; reversão 15.8%; expansão de volatilidade 6.8%; compressão de volatilidade 0.9%; instável 1.3%. Estados de momentum: SEM MOMENTUM 42.7%; EARLY MOMENTUM 3.4%; STRONG MOMENTUM 28.6%; MOMENTUM EXHAUSTION 5.5%; MOMENTUM REVERSAL 19.8%. Gatilhos de playbook vistos: 69593 (248 por dia).

## 10. Walk-forward

O arquivo foi cortado em 5 trechos seguidos de mesmo tamanho. Em cada linha TUDO (pesos, tabelas, playbooks, grade, chaves, guardas) é ajustado no trecho k e medido no trecho k+1. Preço exato, entrada na abertura do candle seguinte.

| Ajuste | Medição | Moderado: op/dia | Moderado: líquido/op | Moderado: bruto/op | Agressivo: op/dia | Agressivo: líquido/op | Agressivo: bruto/op | Oráculo: líquido/op | Salas: líquido/op |
|---|---|---|---|---|---|---|---|---|---|
| 2024-12-31 a 2025-05-20 | 2025-05-20 a 2025-10-07 | 1.5 | 6.39 | +12.79 | 16.7 | -5.29 | +1.11 | -6.89 | -2.20 |
| 2025-05-20 a 2025-10-07 | 2025-10-07 a 2026-02-25 | 0.5 | 0.77 | +7.17 | 25.9 | -6.58 | -0.18 | -7.41 | -3.62 |
| 2025-10-07 a 2026-02-25 | 2026-02-25 a 2026-07-15 | 1.7 | -0.03 | +6.37 | 7.7 | -3.17 | +3.23 | -7.50 | -4.30 |
| 2026-02-25 a 2026-07-15 | 2026-07-15 a 2026-12-02 | 2.2 | -4.03 | +2.37 | 12.4 | -3.90 | +2.50 | -6.48 | -3.91 |

Trechos com líquido por operação acima de zero: Moderado 2 de 4, Agressivo 0 de 4. Erro-padrão por trecho não calculado: a tabela mostra estabilidade, não significância.

## 11. Entrada dentro do candle (perfil Agressivo)

Candles reais de 1 segundo, 2026-11-23T00:00 a 2026-11-27T23:59 UTC (5.0 dias, dentro do período de teste). A cada 10 segundos o candle em formação é remontado, as Super Salas e o quadro de Tony são recalculados sobre ele e `advance` roda como o `peek` do aplicativo; no segundo 60 roda o candle fechado. Nas duas linhas as saídas por stop e alvo são conferidas a cada 10 segundos; a segunda linha também permite a entrada antecipada (Aceleração inicial) dentro do candle, depois de o gatilho se manter por 10 segundos. Entrada pelo preço da leitura (sem atraso).

| Variante | Operações | Por dia | Líquido/op | Bruto/op | Acerto após custo | Entradas antes do fechamento |
|---|---|---|---|---|---|---|
| Agressivo, entradas só no fechamento | 63 | 12.6 | -3.66 | +2.74 | 50.8% | 0.0% |
| Agressivo, com entrada antecipada dentro do candle | 63 | 12.6 | -2.77 | +3.63 | 50.8% | 0.0% |

**Nenhuma entrada aconteceu antes do fechamento do candle nesses dias**: o gatilho de entrada antecipada não se manteve por 10 segundos nenhuma vez. A diferença entre as duas linhas vem só de o playbook Aceleração inicial estar habilitado na segunda (no fechamento do candle). A entrada dentro do candle, portanto, não foi exercitada por dados reais nem tem teste unitário próprio; só as saídas por toque dentro do candle têm.

O que isto mede: o caminho intravela funcionando sobre dados reais, em 5 dias. O que NÃO mede: significância (5 dias não sustentam um erro-padrão por blocos de dia), o lado do Oráculo dentro do candle (usado o do último candle fechado), leituras mais frequentes que 10 s, e o histórico longo. Pela regra 9 a entrada dentro do candle **não está validada**: `TonyStats.intrabarValidated = false`, `intrabarEntries = false` nos dois perfis. As saídas por toque dentro do candle valem para os dois perfis.

## 12. Velocidade

20000 candles consecutivos do teste, um por vez, depois de 3000 de aquecimento, na JVM do laboratório (4 núcleos, dividida com outros processos); no celular não foi medido. O motor carrega os mesmos tempos por estágio em `TonyView.timing` (recebido, quadro, módulos, total), para o aplicativo mostrar a latência real.

| Estágio | Média (µs) | p99 (µs) |
|---|---|---|
| Entrada, não é de Tony: Super Salas (`SuperRooms.evaluate`) | 76 | 129 |
| Quadro: fontes + `TonyFrame.build` (módulos 1 a 6) | 8 | 19 |
| Núcleo em candle fechado: `advance` (consenso, gestão, saídas, ranking, entrada, voz) | 2.5 | 40.5 |
| Candle em formação: quadro + `advance` (`peek`) | 6 | 15 |

Cada módulo roda sob guarda (`TonyGuard`): uma exceção marca o módulo como "indisponível" naquele tick e o núcleo decide com o resto; um módulo que estoura o orçamento de 20000 µs 3 vezes seguidas é pulado por 30 ticks. No laboratório o orçamento de tempo fica desligado, para o resultado não depender da máquina.

## 13. Limitações e o que ficou mais fino que a especificação

- A nota de qualidade é a média simples de dez partes mensuráveis; os pesos das partes não foram ajustados e ela não é probabilidade.
- "Probabilidade calibrada" é sempre a contagem da tabela da seção 5 (todos os gatilhos do playbook na escolha, não só as entradas aceitas), mostrada com o número de casos; a seção 8 confere essa contagem no teste.
- Pressão compradora/vendedora: só a agressão (taker) e o perpétuo dos candles. Livro de ofertas e liquidações não entram nas decisões de Tony (não há histórico para medir).
- VWAP da sessão: acumulado desde 00:00 UTC com o volume dos candles; ao ligar o aplicativo ele começa dos candles do dia que o aplicativo tiver, então no primeiro dia pode diferir do laboratório. Entra só como nível.
- Reconhecimento de padrões: seis padrões de candle e estrutura; não há figuras maiores (ombro-cabeça-ombro, triângulos).
- Consenso: o Oráculo entra como UM grupo (o lado do consenso ponderado dele), não especialista por especialista; os 150 traders entram como 30 famílias depois dos assistentes.
- Pausa adaptativa: medida com erro-padrão simples (não por blocos de dia) e um único par de limites (3 candles, 3 perdas).
- Detecção de mudança de regime: o regime é recalculado a cada candle a partir do zero; não há histerese nem aviso próprio de mudança além do regime novo aparecer.
- Saída por tempo: horizonte escolhido na grade da escolha (10, 20 ou 30 candles); Tony básico usa 30 fixos.
- Orçamento de tempo por módulo: mede e pula o módulo nos ticks seguintes; não interrompe um módulo no meio (o motor é de uma thread só).
- Ablações e quebras por playbook, saída e regime no teste são descritivas e multiplicam olhares sobre o mesmo período: não servem para escolher nada.

## 14. Como reproduzir

```
gradle :engine:run --offline -q --args="tony <BTCUSDT_M1.csv> docs/tony-lab.md engine/src/main/kotlin/btc/engine/TonyStats.kt [segundos.csv ou -] [cache.bin]"
```

O cache (opcional) guarda só a leitura por candle dos especialistas do Oráculo. Sementes fixas: o resultado é o mesmo a cada execução, exceto a seção 12. Tempo desta execução: 85 s.
