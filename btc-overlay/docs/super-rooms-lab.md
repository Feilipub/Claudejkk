# Laboratório das Super Salas

Dados reais Binance BTCUSDT M1, 2024-12-31 a 2026-12-02 (1010880 candles). Custo por operação: US$ 6.40 por 1 BTC. Período de escolha (tudo que é ajustado sai daqui): 2024-12-31 a 2026-02-25. Período de teste, nunca usado em nenhum ajuste: 2026-02-25 a 2026-12-02.
Cada candle fechado é uma leitura; a revisão do candle i usa só dados até o candle i. Saídas iguais em todas as variantes, as já escolhidas no laboratório das salas (`RoomStats`): alvo 2.0 ATR, stop 1.0 ATR, não fecha na virada, não reentra no mesmo lado. Só muda o lado chamado. O tempo de cada combinação de salas é escolhido para cada variante pelo mesmo procedimento do laboratório das salas (maior expectativa na escolha, mínimo de 200 casos).

Um "assistente" aqui é uma lista fixa de conferências aritméticas sobre os mesmos candles. Não há modelo de linguagem, rede neural nem aprendizado no aparelho: os pesos e a memória de referência saem deste arquivo e não mudam em produção.

## 1. Contexto de mercado

Seis contextos: volatilidade (ATR(14) em % do preço, tercis do período de escolha: cortes em 0.0336% e 0.0644%) × direcional ou lateral (eficiência de 30 candles a partir de 0.161, a mediana do período de escolha).

| Contexto | Leituras na escolha | Leituras no teste |
|---|---|---|
| volatilidade baixa, lateral | 16.3% | 17.4% |
| volatilidade baixa, direcional | 17.0% | 16.9% |
| volatilidade média, lateral | 17.5% | 18.6% |
| volatilidade média, direcional | 15.8% | 16.4% |
| volatilidade alta, lateral | 16.2% | 14.3% |
| volatilidade alta, direcional | 17.2% | 16.4% |

## 2. Os 30 tipos de assistente

Um tipo por estilo real de `Rooms.kt`. Cada tipo confere o que a regra do seu trader não olha; os cinco assistentes de um estilo usam janelas próprias (coluna "Janelas"), então os 150 são diferentes entre si. Veredito: DISCORDA quando há mais pontos contra do que a favor (um histórico ruim no contexto conta como um ponto contra); ATRASADA quando o preço já andou o limite desde o candle em que o voto apareceu (acompanhado por até 4 candles).

| Sala | Estilo do trader | Assistente | O que a regra não vê | Conferências (primeira variante) | Janelas |
|---|---|---|---|---|---|
| Impulso | Rompimento de máxima/mínima | Caça-armadilha | só vê o preço passar do extremo: não vê volume, pavio, fluxo nem o nível seguinte | pavio, volume, fluxo3, armadilha9, espaço, atraso | 3/5/8/12/20 |
| Impulso | Momentum | Fiscal do esticão | só vê o tamanho do movimento: não vê se já esticou nem o que há na frente | esticão-EMA20, RSI7, espaço, atraso | 1/2/3/5/8 |
| Impulso | Cruzamento de médias | Detector de lateral | médias cruzam também em mercado sem direção, e sempre depois do movimento | lateral20, fluxo5, esticão-EMA5, atraso | 5/8/13/21/34 |
| Impulso | Candle de força | Leitor de contexto | olha um candle só: não vê a tendência maior, o nível à frente nem o futuro perpétuo | tendência10, espaço, sequência, perpétuo1 | 10/15/20/25/30 |
| Impulso | Fluxo agressor | Conferente do perpétuo | vê a agressão no spot: não vê o perpétuo, o nível à frente nem a distância do VWAP | perpétuo1, espaço, esticão-VWAP30, tendência12 | 1/2/3/5/8 |
| Impulso | Surto de volume | Leitor de clímax | volume alto também é fim de movimento: não vê pavio, fluxo contrário nem tendência | pavio, fluxo1, tendência10, esticão-EMA20 | 10/15/20/25/30 |
| Impulso | Sequência de continuação | Fiscal de fôlego | conta fechamentos: não vê extremo de RSI, volume minguando nem o esticão | RSI7, volume, esticão-EMA10, espaço | 2/3/4/5/6 |
| Impulso | Inclinação curta | Leitor do último candle | a regressão é lenta: não vê o último candle contra, o fluxo nem o atraso | candle, fluxo2, espaço, atraso | 5/8/12/20/30 |
| Impulso | Saída de compressão | Caça-rompimento falso | faixa estreita é ATR pequeno: não vê volume, pavio, tendência maior nem se o movimento paga o custo | volume, pavio, tendência15, custo | 5/8/12/16/24 |
| Impulso | Perpétuo na frente | Conferente do spot | vê o perpétuo: não vê o fluxo do spot, a tendência do spot nem o custo | fluxo2, tendência15, custo, atraso | 1/2/3/5/8 |
| Reversão | RSI no extremo | Vigia da tendência forte | RSI fica no extremo durante toda tendência forte: não vê a tendência que está enfrentando | tendência21, inclinação20, fluxo2, rejeição | 2/3/5/7/9 |
| Reversão | Desvio da média | Vigia da banda andando | o preço anda colado na banda em tendência: não vê inclinação, candle contra nem perpétuo | inclinação10, candle, perpétuo3, tendência20 | 10/15/20/30/45 |
| Reversão | Estocástico no extremo | Vigia da faca caindo | o extremo do canal se repete em tendência: não vê tendência, fluxo nem rejeição | tendência10, fluxo5, rejeição | 5/8/14/21/34 |
| Reversão | Pavio de rejeição | Conferente da rejeição | vê o desenho do candle: não vê se houve volume, tendência contrária nem fluxo | volume, tendência10, fluxo1, espaço | 10/15/20/25/30 |
| Reversão | Varredura de liquidez | Conferente da varredura | vê furar e voltar: não vê quem agrediu, o volume, a tendência nem o atraso | fluxo1, volume, tendência10, atraso | 5/10/15/20/30 |
| Reversão | Sequência esgotada | Vigia do motor ligado | conta candles: não vê se a sequência é uma tendência eficiente com fluxo ainda a favor dela | tendência20, fluxo3, perpétuo2, rejeição | 4/5/6/7/8 |
| Reversão | Distância do VWAP | Vigia da tendência longa | longe do VWAP é normal em tendência: não vê tendência, inclinação, perpétuo nem fluxo | tendência15, inclinação5, perpétuo5, fluxo5 | 15/30/45/60/90 |
| Reversão | Reentrada na banda | Fiscal do repique | volta para dentro da banda por qualquer repique: não vê fluxo, tendência, custo nem atraso | fluxo2, tendência10, custo, atraso | 10/14/20/30/40 |
| Reversão | Divergência de fluxo | Conferente do fluxo longo | olha a agressão de um candle: não vê o fluxo dos candles anteriores, a tendência nem o perpétuo | fluxo5, tendência16, perpétuo3 | 3/5/8/12/20 |
| Reversão | Clímax de volume | Fiscal da rejeição | volume alto depois de esticão também é continuação: não vê rejeição, tendência nem perpétuo | rejeição, tendência10, perpétuo1, candle | 10/15/20/25/30 |
| Tendência | Lado da média lenta | Fiscal da distância | média lenta acusa lado muito depois: não vê esticão, lateral, fluxo recente nem atraso | esticão-EMA20, lateral20, fluxo5, atraso | 20/30/50/80/120 |
| Tendência | Pullback na média | Conferente do pullback | vê o toque na média: não vê fluxo do toque, se há tendência de fato, volume nem nível à frente | fluxo3, lateral20, espaço, volume | 8/13/21/34/55 |
| Tendência | Eficiência do movimento | Fiscal de exaustão | movimento eficiente é movimento já feito: não vê esticão, RSI no extremo, nível nem atraso | esticão-EMA10, RSI7, espaço, atraso | 10/15/20/30/45 |
| Tendência | Canal de Donchian | Detector de topo de faixa | o terço de cima do canal é o topo da faixa em mercado lateral: não vê lateral, fluxo, pavio nem nível | lateral20, fluxo5, pavio, espaço | 20/30/45/60/90 |
| Tendência | Lado do VWAP | Fiscal do VWAP esticado | vê o lado do VWAP: não vê a distância dele, o perpétuo, a lateral nem o atraso | esticão-VWAP30, perpétuo5, lateral30, atraso | 30/45/60/90/120 |
| Tendência | Fluxo acumulado | Conferente do fluxo recente | soma a agressão de muitos candles: não vê o fluxo dos dois últimos, esticão, perpétuo nem nível | fluxo2, esticão-EMA10, perpétuo3, espaço | 10/15/20/30/45 |
| Tendência | Inclinação longa | Vigia da virada curta | regressão longa demora a virar: não vê a inclinação curta contra, esticão, fluxo nem atraso | inclinação5, esticão-EMA20, fluxo5, atraso | 20/30/45/60/90 |
| Tendência | Diferença de médias crescendo | Detector de ruído | a diferença cresce por um candle qualquer: não vê lateral, volume, RSI nem atraso | lateral20, volume, RSI9, atraso | 13/21/26/35/50 |
| Tendência | Continuação a favor | Caça-armadilha de continuação | vê romper o candle anterior: não vê volume, pavio, nível à frente nem esticão | volume, pavio, espaço, esticão-EMA13 | 13/21/34/55/89 |
| Tendência | Momentum longo | Fiscal do fim do movimento | vê o tamanho do movimento longo: não vê RSI no extremo, esticão, último candle contra nem nível | RSI7, esticão-EMA10, candle, espaço | 10/15/20/30/45 |

## 3. O que os assistentes disseram

Votos revisados = cada candle em que o trader tinha um lado. Rigor base. Memória de referência: 199 das 900 células trader × contexto têm histórico claramente ruim (pelo menos 200 chamadas e mais de US$ 1.00 por chamada abaixo da média do próprio trader, na escolha).

| Sala | Estilo | Escolha: votos revisados | concorda | discorda | atrasada | Teste: votos revisados | concorda | discorda | atrasada |
|---|---|---|---|---|---|---|---|---|---|
| Impulso | Rompimento de máxima/mínima | 807083 | 61.9% | 20.7% | 17.4% | 521690 | 59.4% | 23.0% | 17.6% |
| Impulso | Momentum | 1700460 | 53.0% | 21.1% | 25.8% | 1118223 | 53.5% | 21.1% | 25.4% |
| Impulso | Cruzamento de médias | 2199767 | 50.8% | 29.3% | 19.9% | 1456068 | 50.4% | 29.9% | 19.6% |
| Impulso | Candle de força | 705737 | 77.1% | 22.9% | 0.0% | 462578 | 75.4% | 24.6% | 0.0% |
| Impulso | Fluxo agressor | 1626232 | 71.5% | 28.5% | 0.0% | 1073311 | 70.2% | 29.8% | 0.0% |
| Impulso | Surto de volume | 266913 | 73.0% | 27.0% | 0.0% | 184365 | 72.5% | 27.5% | 0.0% |
| Impulso | Sequência de continuação | 414962 | 51.4% | 48.6% | 0.0% | 278393 | 48.5% | 51.5% | 0.0% |
| Impulso | Inclinação curta | 2341373 | 59.5% | 21.5% | 19.0% | 1541838 | 59.4% | 22.0% | 18.6% |
| Impulso | Saída de compressão | 78433 | 51.4% | 48.6% | 0.0% | 52277 | 46.0% | 54.0% | 0.0% |
| Impulso | Perpétuo na frente | 1075094 | 48.3% | 43.8% | 7.9% | 761881 | 44.0% | 48.5% | 7.5% |
| Reversão | RSI no extremo | 1305042 | 18.2% | 81.8% | 0.0% | 860793 | 19.0% | 81.0% | 0.0% |
| Reversão | Desvio da média | 342716 | 12.4% | 87.6% | 0.0% | 232979 | 13.1% | 86.9% | 0.0% |
| Reversão | Estocástico no extremo | 993700 | 10.9% | 89.1% | 0.0% | 622827 | 12.0% | 88.0% | 0.0% |
| Reversão | Pavio de rejeição | 145727 | 62.6% | 37.4% | 0.0% | 100101 | 61.4% | 38.6% | 0.0% |
| Reversão | Varredura de liquidez | 254025 | 43.9% | 56.0% | 0.1% | 168916 | 45.6% | 54.3% | 0.1% |
| Reversão | Sequência esgotada | 126560 | 7.9% | 92.1% | 0.0% | 85488 | 9.1% | 90.9% | 0.0% |
| Reversão | Distância do VWAP | 1888872 | 22.6% | 77.4% | 0.0% | 1246942 | 23.9% | 76.1% | 0.0% |
| Reversão | Reentrada na banda | 103788 | 36.5% | 63.5% | 0.0% | 70115 | 36.6% | 63.4% | 0.0% |
| Reversão | Divergência de fluxo | 198072 | 57.6% | 42.4% | 0.0% | 143611 | 60.8% | 39.2% | 0.0% |
| Reversão | Clímax de volume | 81688 | 10.8% | 89.2% | 0.0% | 55997 | 11.6% | 88.4% | 0.0% |
| Tendência | Lado da média lenta | 2729845 | 49.2% | 41.0% | 9.9% | 1818851 | 48.7% | 41.4% | 9.9% |
| Tendência | Pullback na média | 269146 | 45.3% | 54.7% | 0.0% | 182185 | 45.7% | 54.3% | 0.0% |
| Tendência | Eficiência do movimento | 693906 | 37.1% | 46.0% | 16.9% | 457033 | 37.3% | 45.7% | 17.0% |
| Tendência | Canal de Donchian | 1955853 | 57.5% | 42.5% | 0.0% | 1268833 | 56.9% | 43.1% | 0.0% |
| Tendência | Lado do VWAP | 2296408 | 29.2% | 61.8% | 9.1% | 1533990 | 29.9% | 61.1% | 9.0% |
| Tendência | Fluxo acumulado | 1800681 | 68.9% | 31.1% | 0.0% | 1160618 | 68.7% | 31.3% | 0.0% |
| Tendência | Inclinação longa | 2397848 | 48.9% | 41.7% | 9.4% | 1588910 | 49.1% | 41.7% | 9.2% |
| Tendência | Diferença de médias crescendo | 1563915 | 34.8% | 52.8% | 12.4% | 1024954 | 33.0% | 54.3% | 12.7% |
| Tendência | Continuação a favor | 977912 | 42.7% | 57.3% | 0.0% | 646006 | 40.0% | 60.0% | 0.0% |
| Tendência | Momentum longo | 1782629 | 63.7% | 36.3% | 0.0% | 1176720 | 64.0% | 36.0% | 0.0% |
| Todas | – | 33124387 | 47.7% | 44.6% | 7.7% | 21896493 | 47.4% | 45.0% | 7.7% |

## 4. Descorrelação

As cinco variantes de um estilo contam como UMA opinião (lado da família = pelo menos 2 variantes de vantagem). Uma sala passa a ter no máximo 10 opiniões. Além disso, famílias da mesma sala com correlação de votos acima de 0.8 na escolha dividem a voz: peso 1/(1 + número de parceiras).

5 par(es) acima de 0.8 na escolha. As maiores correlações medidas:

| Sala | Família | Família | Correlação dos votos (escolha) |
|---|---|---|---|
| Tendência | Lado da média lenta | Lado do VWAP | 0.89 |
| Tendência | Canal de Donchian | Momentum longo | 0.86 |
| Tendência | Lado do VWAP | Inclinação longa | 0.84 |
| Tendência | Lado da média lenta | Canal de Donchian | 0.84 |
| Tendência | Lado da média lenta | Momentum longo | 0.81 |
| Impulso | Momentum | Cruzamento de médias | 0.79 |
| Tendência | Lado da média lenta | Inclinação longa | 0.78 |
| Tendência | Canal de Donchian | Diferença de médias crescendo | 0.78 |

Vantagem mínima entre as opiniões para a sala tomar lado, escolhida na escolha (variante C):

| Vantagem mínima (famílias) | Escolha: operações por dia | Escolha: expectativa | Teste: operações por dia | Teste: expectativa |
|---|---|---|---|---|
| 1.5 | 251.6 | -2.77 | 259.8 | -4.04 |
| 2.0 (usada) | 256.6 | -2.61 | 263.5 | -4.02 |
| 3.0 | 316.4 | -3.22 | 320.4 | -4.31 |

## 5. Pesos por família e contexto

Peso = 1 + (resultado médio da família antes do custo, segurando 2 candles, neste contexto, na escolha) ÷ 2.77 (percentil 90 do tamanho desse resultado entre as células medidas), limitado a 0.25–2.0. Célula com menos de 200 chamadas: peso 1. Entre parênteses, o resultado médio antes do custo em US$.

| Sala | Família | volatilidade baixa, lateral | volatilidade baixa, direcional | volatilidade média, lateral | volatilidade média, direcional | volatilidade alta, lateral | volatilidade alta, direcional |
|---|---|---|---|---|---|---|---|
| Impulso | Rompimento de máxima/mínima | 2.00 (2.77) | 1.53 (1.47) | 1.47 (1.30) | 0.94 (-0.18) | 0.94 (-0.17) | 0.63 (-1.04) |
| Impulso | Momentum | 1.84 (2.32) | 1.58 (1.60) | 1.53 (1.46) | 1.11 (0.30) | 1.34 (0.95) | 1.44 (1.23) |
| Impulso | Cruzamento de médias | 1.68 (1.88) | 1.54 (1.49) | 1.46 (1.27) | 1.11 (0.31) | 1.67 (1.85) | 1.25 (0.70) |
| Impulso | Candle de força | 1.97 (2.69) | 1.76 (2.10) | 1.64 (1.78) | 1.03 (0.08) | 1.48 (1.33) | 1.22 (0.62) |
| Impulso | Fluxo agressor | 1.79 (2.18) | 1.45 (1.25) | 1.41 (1.13) | 1.28 (0.77) | 1.08 (0.22) | 1.22 (0.61) |
| Impulso | Surto de volume | 1.28 (0.77) | 1.26 (0.72) | 1.25 (0.68) | 0.33 (-1.87) | 1.05 (0.13) | 0.25 (-3.71) |
| Impulso | Sequência de continuação | 1.44 (1.22) | 1.28 (0.78) | 1.32 (0.89) | 0.46 (-1.49) | 1.03 (0.09) | 0.53 (-1.30) |
| Impulso | Inclinação curta | 1.62 (1.72) | 1.37 (1.01) | 1.38 (1.05) | 1.43 (1.19) | 1.28 (0.78) | 0.95 (-0.13) |
| Impulso | Saída de compressão | 1.56 (1.55) | 1.47 (1.31) | 0.32 (-1.88) | 1.01 (0.01) | 0.25 (-2.61) | 1.27 (0.75) |
| Impulso | Perpétuo na frente | 2.00 (4.24) | 2.00 (4.82) | 2.00 (5.56) | 2.00 (5.25) | 2.00 (5.26) | 2.00 (4.98) |
| Reversão | RSI no extremo | 0.40 (-1.66) | 0.45 (-1.52) | 0.56 (-1.21) | 1.09 (0.25) | 0.67 (-0.92) | 1.04 (0.11) |
| Reversão | Desvio da média | 0.25 (-2.58) | 0.58 (-1.18) | 1.13 (0.35) | 1.21 (0.59) | 0.53 (-1.30) | 1.79 (2.19) |
| Reversão | Estocástico no extremo | 0.25 (-2.77) | 0.44 (-1.55) | 0.25 (-2.15) | 1.10 (0.28) | 0.65 (-0.97) | 0.96 (-0.12) |
| Reversão | Pavio de rejeição | 1.64 (1.77) | 2.00 (3.35) | 1.30 (0.83) | 1.46 (1.28) | 1.81 (2.24) | 2.00 (2.79) |
| Reversão | Varredura de liquidez | 1.78 (2.17) | 1.94 (2.60) | 1.18 (0.50) | 1.91 (2.53) | 0.46 (-1.50) | 1.76 (2.11) |
| Reversão | Sequência esgotada | 1.00 (-0.01) | 0.80 (-0.54) | 0.71 (-0.80) | 1.29 (0.81) | 1.80 (2.21) | 1.92 (2.56) |
| Reversão | Distância do VWAP | 0.25 (-2.35) | 0.25 (-2.22) | 0.47 (-1.46) | 0.92 (-0.23) | 0.86 (-0.40) | 0.47 (-1.46) |
| Reversão | Reentrada na banda | 1.46 (1.28) | 1.57 (1.57) | 1.18 (0.49) | 1.53 (1.48) | 1.13 (0.37) | 1.12 (0.32) |
| Reversão | Divergência de fluxo | 1.26 (0.71) | 1.35 (0.96) | 0.93 (-0.19) | 1.62 (1.71) | 0.64 (-0.99) | 1.36 (1.01) |
| Reversão | Clímax de volume | 0.93 (-0.20) | 1.18 (0.50) | 1.22 (0.62) | 1.69 (1.91) | 0.32 (-1.88) | 2.00 (3.87) |
| Tendência | Lado da média lenta | 2.00 (2.86) | 1.75 (2.08) | 1.48 (1.33) | 2.00 (4.09) | 1.39 (1.09) | 2.00 (3.60) |
| Tendência | Pullback na média | 1.86 (2.40) | 1.43 (1.18) | 1.52 (1.45) | 1.28 (0.78) | 1.57 (1.59) | 1.39 (1.07) |
| Tendência | Eficiência do movimento | 1.81 (2.24) | 1.24 (0.66) | 1.71 (1.96) | 0.82 (-0.51) | 0.25 (-2.72) | 1.01 (0.02) |
| Tendência | Canal de Donchian | 1.71 (1.96) | 1.57 (1.57) | 1.72 (2.00) | 1.36 (0.99) | 1.66 (1.84) | 1.75 (2.08) |
| Tendência | Lado do VWAP | 1.79 (2.20) | 1.76 (2.12) | 1.46 (1.28) | 1.36 (1.00) | 0.71 (-0.81) | 2.00 (4.68) |
| Tendência | Fluxo acumulado | 1.56 (1.54) | 1.18 (0.49) | 1.24 (0.65) | 1.24 (0.65) | 1.20 (0.56) | 0.25 (-2.89) |
| Tendência | Inclinação longa | 1.54 (1.50) | 1.49 (1.37) | 1.56 (1.56) | 1.80 (2.23) | 0.25 (-2.97) | 0.25 (-3.57) |
| Tendência | Diferença de médias crescendo | 1.82 (2.28) | 1.38 (1.05) | 1.47 (1.30) | 1.32 (0.88) | 1.48 (1.34) | 1.33 (0.91) |
| Tendência | Continuação a favor | 1.91 (2.53) | 1.50 (1.39) | 1.57 (1.58) | 0.82 (-0.50) | 1.29 (0.80) | 0.87 (-0.35) |
| Tendência | Momentum longo | 1.76 (2.12) | 1.31 (0.85) | 1.50 (1.39) | 1.45 (1.25) | 1.01 (0.02) | 0.79 (-0.57) |

Pesos no piso (0.25): 11 de 180. No teto (2.0): 14. Sem casos suficientes (peso 1): 0.

## 6. As variantes, na escolha e no teste

Máquina de alertas (`RoomsDesk`) com as mesmas saídas. Valores em US$ por operação a 1 BTC. "Entradas atrasadas" = o candle seguinte à entrada fechou contra. "±" = erro-padrão da expectativa. Drawdown = maior queda do resultado acumulado, em US$ por 1 BTC.

### Escolha (2024-12-31 a 2026-02-25)

| Variante | O que é | Operações | Por dia | Acerto líquido | Expectativa | ± | Antes do custo | Profit factor | Drawdown máx. | Entradas atrasadas | Fechou no stop | Resultado por dia |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| A | salas atuais (150 votos, um por trader) | 97488 | 231.5 | 41.3% | -2.57 | 0.23 | 3.83 | 0.90 | 251851 | 46.8% | 32.0% | -596 |
| B | A + filtro dos assistentes | 125630 | 298.3 | 41.9% | -2.86 | 0.19 | 3.54 | 0.88 | 359904 | 46.8% | 28.6% | -854 |
| C | A + descorrelação (uma opinião por estilo) | 108075 | 256.6 | 41.0% | -2.61 | 0.24 | 3.79 | 0.91 | 282444 | 47.1% | 37.9% | -669 |
| D | A + pesos por contexto | 91925 | 218.3 | 41.7% | -2.09 | 0.27 | 4.31 | 0.93 | 193733 | 47.0% | 45.8% | -457 |
| E | B + C + D | 130508 | 309.9 | 41.4% | -2.83 | 0.22 | 3.57 | 0.90 | 370594 | 47.1% | 36.6% | -878 |
| E- | E com assistentes mais tolerantes (limiares ×1.33) | 133705 | 317.5 | 42.2% | -2.71 | 0.18 | 3.69 | 0.89 | 363364 | 46.8% | 27.1% | -860 |
| E+ | E com assistentes mais rigorosos (limiares ×0.75) | 159059 | 377.7 | 42.6% | -2.93 | 0.17 | 3.47 | 0.88 | 466172 | 46.8% | 28.0% | -1107 |

### Teste (2026-02-25 a 2026-12-02)

| Variante | O que é | Operações | Por dia | Acerto líquido | Expectativa | ± | Antes do custo | Profit factor | Drawdown máx. | Entradas atrasadas | Fechou no stop | Resultado por dia |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| A | salas atuais (150 votos, um por trader) | 66762 | 237.8 | 37.9% | -4.10 | 0.18 | 2.30 | 0.78 | 274978 | 47.5% | 32.6% | -976 |
| B | A + filtro dos assistentes | 85468 | 304.4 | 38.8% | -4.32 | 0.15 | 2.08 | 0.76 | 369253 | 47.2% | 29.0% | -1315 |
| C | A + descorrelação (uma opinião por estilo) | 74001 | 263.5 | 38.4% | -4.02 | 0.18 | 2.38 | 0.80 | 297772 | 47.5% | 38.5% | -1058 |
| D | A + pesos por contexto | 63003 | 224.4 | 39.3% | -3.78 | 0.21 | 2.62 | 0.83 | 241335 | 47.3% | 46.2% | -848 |
| E | B + C + D | 89123 | 317.4 | 38.7% | -4.02 | 0.17 | 2.38 | 0.80 | 361052 | 47.5% | 36.6% | -1275 |
| E- | E com assistentes mais tolerantes (limiares ×1.33) | 91420 | 325.6 | 39.3% | -4.02 | 0.14 | 2.38 | 0.77 | 367165 | 47.0% | 27.4% | -1308 |
| E+ | E com assistentes mais rigorosos (limiares ×0.75) | 107212 | 381.8 | 39.7% | -4.20 | 0.13 | 2.20 | 0.76 | 450545 | 47.1% | 28.0% | -1603 |

Variante gravada em `SuperRoomStats.use`: **D** (A + pesos por contexto), a de maior expectativa na escolha entre as que fizeram pelo menos 1 operação por dia.

### Entradas iniciais e confirmadas (variante D, teste)

"Inicial" = lado formado com menos de 4 famílias a favor, somando as três salas. O candle em formação, que o aplicativo também marca como inicial, não está medido.

| Entrada | Operações | Acerto líquido | Expectativa | Antes do custo |
|---|---|---|---|---|
| inicial | 1930 | 38.4% | -5.63 | 0.77 |
| confirmada | 61073 | 39.3% | -3.72 | 2.68 |

## 7. Walk-forward

O arquivo foi cortado em 5 trechos seguidos de mesmo tamanho. Em cada linha, cortes de contexto, memória, pesos, correlações, tempos e (onde há descorrelação) a vantagem mínima são ajustados no trecho k e medidos no trecho k+1, que não participou de nada. A = salas atuais; E = filtro + descorrelação + pesos, rigor base; D = a variante gravada.

| Ajuste | Medição | A: operações | A: expectativa | A: antes do custo | E: operações | E: expectativa | E: antes do custo | E − A | D: operações | D: expectativa | D: antes do custo | D − A |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 2024-12-31 a 2025-05-20 | 2025-05-20 a 2025-10-07 | 32879 | -2.13 | 4.27 | 49358 | -2.65 | 3.75 | -0.52 | 33546 | -2.36 | 4.04 | -0.22 |
| 2025-05-20 a 2025-10-07 | 2025-10-07 a 2026-02-25 | 32268 | -4.07 | 2.33 | 42575 | -3.60 | 2.80 | 0.47 | 32344 | -3.98 | 2.42 | 0.09 |
| 2025-10-07 a 2026-02-25 | 2026-02-25 a 2026-07-15 | 33478 | -4.13 | 2.27 | 42835 | -4.45 | 1.95 | -0.31 | 34945 | -4.05 | 2.35 | 0.09 |
| 2026-02-25 a 2026-07-15 | 2026-07-15 a 2026-12-02 | 36130 | -4.24 | 2.16 | 54920 | -4.02 | 2.38 | 0.22 | 41148 | -4.26 | 2.14 | -0.02 |

E teve expectativa maior que A em 2 de 4 trechos; ficou acima de zero depois do custo em 0 de 4. D teve expectativa maior que A em 2 de 4 trechos; ficou acima de zero em 0 de 4.

## 8. Auditoria de inteligência no período de teste

Contas feitas sobre 404352 leituras, com o rigor da variante D (1.00). São as mesmas contas que o aplicativo faz sobre as últimas 240 leituras.

- Famílias redundantes (mesmo voto em mais de 95% das leituras em que pelo menos uma tinha lado): **0** de 435 pares.
- Assistentes-carimbo (concordaram em mais de 95% dos votos revisados): **0** de 150.
- Concordância por assistente: mínima 2.4%, mediana 46.7%, máxima 88.6%.
- Traders abaixo do histórico no aparelho e dados atrasados: só existem em uso real; não há o que medir aqui.

## 9. Tempo de avaliação

20.000 avaliações completas (`SuperRooms.evaluate`: 150 votos, idade dos votos, 150 revisões, contagem das três salas), uma por vez, em leituras espalhadas pelo período de teste, depois de 3.000 de aquecimento. Medido nesta máquina de laboratório (JVM, 4 núcleos), não no celular: no aparelho o tempo não está medido.

| O que | Média (µs) | p99 (µs) |
|---|---|---|
| Avaliação (lado, relatórios, vereditos) | 87 | 157 |
| Avaliação + todos os textos (150 revisões, evidências, objeções) | 372 | 604 |

## 10. Conclusão

- Versão atual (A) no teste: -4.10 por operação depois do custo (2.30 antes), 237.8 operações por dia.
- Variante escolhida na escolha: D. Na escolha: -2.09 contra -2.57 de A.
- No teste, D: -3.78 por operação depois do custo (2.62 antes), 224.4 operações por dia. Diferença para A: +0.32 por operação (erro-padrão de cada uma: A ±0.18, D ±0.21). **D ficou acima de A fora da amostra por 0.32 por operação.**
- Tamanho dessa diferença: 1.2 vez(es) o erro-padrão combinado (0.28; aproximação, as duas séries operam os mesmos candles). **Não passa de 2 erros-padrão: não dá para separar do acaso.** A vantagem existe no número, não está demonstrada.
- Resultado por dia no teste (expectativa × operações por dia): A -976, D -848. D opera menos; perder menos por dia por operar menos não é ser mais preciso — a medida de precisão é a expectativa por operação.
- Variantes com expectativa maior que A no teste: C (-4.02), D (-3.78), E (-4.02), E- (-4.02).
- Variantes que pagam o custo no teste (expectativa acima de zero): **nenhuma**. Todas perdem depois do custo de US$ 6.40.
- Walk-forward: E acima de A em 2 de 4 trechos; E acima de zero em 0 de 4. D acima de A em 2 de 4; acima de zero em 0 de 4.
- O que o aplicativo deve fazer com isto: nenhuma variante paga o custo e a diferença para a versão atual não se separa do acaso. As Super Salas entram como informação e revisão, não como sinal melhor que o anterior.

### O que não está medido

- O candle em formação: o aplicativo lê as Super Salas também nele (marcado como leitura inicial); aqui só há candles fechados.
- XAUUSD e qualquer outro ativo: não há histórico deles neste laboratório. Cortes, pesos, memória e custo são do BTCUSDT.
- O tempo de avaliação no celular.
- Derrapagem no stop e no alvo (ver `rooms-lab.md`, seção 6: o resultado antes do custo depende de sair exatamente no stop).
- A camada de memória do aparelho: ela é só exibida e auditada; não altera votos nem pesos, então não há efeito dela a medir.
