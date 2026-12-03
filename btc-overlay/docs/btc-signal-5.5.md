# BTC Signal 5.5.0 — Salas de operação

## O que entrou

- **3 salas × 50 traders** (`engine/.../Rooms.kt`): Impulso (rompimento, momentum, fluxo), Reversão (exaustão, retorno à média) e Tendência (direção dominante, pullbacks). Cada sala tem 10 estilos × 5 conjuntos de parâmetros. Cada trader é uma regra fixa e publicada; o voto vem dos candles reais do momento. São agentes de regras, não pessoas nem modelos de linguagem; sem dados para a regra, o trader se abstém.
- **Lado da sala:** uma sala toma um lado quando um lado lidera por 6 traders ou mais e tem pelo menos o dobro do outro. O lado geral é a maioria das três salas.
- **Instruções com relógio** (`RoomsDesk`): uma instrução por mudança de lado — `COMPRA/VENDA — SCALP RÁPIDO (1 MIN)`, `FAÇA 2 MINUTOS DE SCALP`, `SCALP LONGO — 5 MINUTOS` — e `FECHE A OPERAÇÃO` quando o tempo acaba ou as salas viram para o lado oposto. Ao vivo o lado precisa durar 3 s para valer (evita piscar com o candle em formação).
- **Duração medida, não inventada:** para cada combinação de salas (a favor, neutra, contra), o laboratório testou segurar 1, 2 e 5 candles e ficou com a de maior expectativa no período de escolha. Combinação com menos de 200 casos não gera instrução.
- **Captação:** as salas são recalculadas a cada publicação do feed (preço negócio a negócio, no máximo a cada 0,4 s).
- **Oráculo:** recebe a leitura das salas em cada atualização e a inclui na mensagem de entrada ("Salas: Impulso compra (31×4), …"). As salas não bloqueiam nem liberam entradas do Oráculo: esse efeito não foi medido.
- **App:** faixa flutuante "SALA DE OPERAÇÃO" (instrução grande, contagem regressiva, placar de cada sala, histórico da combinação; toque abre a tela) e a tela **Salas de operação** (menu principal) com os 150 traders, regra, voto ao vivo e acerto medido de cada um. Vibração e som próprios: 1, 2 ou 3 pulsos para 1, 2 ou 5 minutos; três pulsos longos para FECHE.

## O que foi medido (`docs/rooms-lab.md`)

BTCUSDT M1 real da Binance, 1.010.880 candles; durações escolhidas em 2025-01 a 2026-02 e testadas em 2026-02-25 a 2026-12-02, custo de US$ 6,40 por operação a 1 BTC.

| Grupo | Operações/dia | Acerto líquido | Profit factor | Expectativa | Antes do custo |
|---|---|---|---|---|---|
| Todos os alertas | 253,1 | 36,2% | 0,76 | −5,16 | +1,24 |
| Scalp rápido (1 min) | 117,8 | 37,0% | 0,66 | −5,33 | +1,07 |
| 2 minutos | 6,7 | 38,9% | 0,83 | −3,02 | +3,38 |
| Scalp longo (5 min) | 128,6 | 35,3% | 0,81 | −5,12 | +1,28 |

- **As salas perdem depois do custo.** Há um pequeno resultado positivo antes do custo (+US$ 1,24 por operação), bem menor que o spread de US$ 6,40. No lote 0,01 a perda média é de cerca de 5 centavos de dólar por alerta.
- Nenhum dos 150 traders sozinho passou de 50% de acerto líquido; os melhores são os de reversão por pavio/varredura e clímax de volume (45–50%).
- Operações fechadas pela virada das salas são quase todas perdedoras (a virada acontece depois do movimento contrário); as fechadas pelo tempo são positivas. Isso é efeito de seleção, não uma regra aproveitável.

## Não verificado

- A leitura do candle em formação (o que o app faz entre fechamentos) não foi medida; o laboratório usa candles fechados.
- A faixa flutuante e a tela das salas não foram vistas rodando (sem emulador, a pedido): o código compila e os testes do motor passam.
- XAUUSD mostra a leitura das salas, sem instruções: não há calibração para ouro.
