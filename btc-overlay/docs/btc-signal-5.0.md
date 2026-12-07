# BTC Signal 5.0 — relatório técnico

Data: 2026-12-03. Pedido: revisão geral ("ULTIMATE SCALPING OVERHAUL"). Este relatório segue os dez
pontos pedidos. Os números de desempenho estão em `scalp-lab-report.md`, gerado pelo próprio código.

## 1. Problemas encontrados na versão anterior (auditoria)

| # | Problema | Onde |
|---|---|---|
| 1 | O painel mostrava a posição virtual do motor 3.0, que dura horas (cerca de 13 h a 38 h por operação). Não era um sinal de scalping. | `SignalEngine.kt` (`Decider`) |
| 2 | Havia dois decisores ao mesmo tempo (consenso de 86 indicadores e conselho de 15 robôs), que podiam mostrar direções diferentes na mesma tela. | `OverlayPanel`, `RobotStrip` |
| 3 | Os indicadores eram recalculados duas vezes a cada atualização de preço (uma pelo motor, outra pelo robô). | `OverlayService.compute`, `Robot.update` |
| 4 | A confiança só existia para a nota A+ e não havia nenhuma estimativa de duração. | `EngineConfig.gradeWinRate` |
| 5 | A execução por leitura de tela nunca funcionou no aparelho do usuário (o Android bloqueou a acessibilidade) e o modo autônomo só existia em simulação. | `RobotRunner`, `ScreenBroker` |
| 6 | Avisos: um único par som/vibração, sem escolha por tipo, sem filtro por nota ou ativo. | `OverlayService.alert` |
| 7 | Painel: posição, tamanho e modo não eram salvos; fechou, perdeu. Sem tema, sem escolha de campos. | `OverlayService.DragListener` |
| 8 | XAUUSD só existia dentro do robô; não havia sinal de ouro no painel. | `RobotRunner.tick` |
| 9 | Não havia introdução de abertura. | — |
| 10 | Um detalhamento "por regime" que eu fiz no laboratório classificava a operação pelo regime do candle de saída; isso usa informação futura e inflava o resultado em tendência forte. Corrigido antes de qualquer número ser publicado: o regime agora é o do candle de entrada. | `ScalpLab.kt` |

Verificado e mantido: origem dos dados (Binance, tempo real, com reconexão e bloqueio por dado atrasado),
sincronização dos candles M1 pelo horário de abertura, proteção contra candle duplicado (o mesmo candle
fechado nunca é contabilizado duas vezes — há teste), cálculos dos 86 indicadores (testes de matemática existentes).

## 2. Problemas corrigidos

1–2: um único motor decide o que aparece (Scalping Engine). O conselho de robôs deixou de decidir.
3: os indicadores são calculados uma vez por atualização e reaproveitados. 4: confiança por nota e
duração por condição de mercado, as duas medidas no histórico. 5: execução automática removida;
a execução assistida ficou separada, desligada por padrão. 6–9: ver seções 4 a 7. 10: corrigido.

## 3. Motores de scalping

`ScalpEngine.step` é uma função pura, usada igual pelo aplicativo, pelo paper trading e pelo laboratório.

- Gatilho: consenso ponderado por **famílias** (10 famílias, indicadores correlacionados contam como um voto) + concordância + nota da confirmação de entrada. Só M1.
- Saída: o preço devolve 2,5 ATR desde o melhor fechamento, sinal contrário confirmado, ou 30 candles.
- Sinal antecipado: dentro do candle aberto o painel mostra "SINAL EM FORMAÇÃO"; ele só vira COMPRA/VENDA no fechamento. Um sinal confirmado não é redesenhado.
- SAIA DA OPERAÇÃO é um alerta separado e some depois de 2 candles.
- Dado atrasado ou histórico insuficiente bloqueia o sinal e mostra o motivo (nota INVÁLIDO).

**Resultado medido (BTCUSDT M1 real, custo US$ 6,40 por BTC):** 36 configurações testadas
(3 sensibilidades × 3 recuos × 4 filtros de regime). **Nenhuma deu lucro**, nem no treino nem na
validação; o melhor profit factor mínimo foi 0,85. O prejuízo médio por operação fica perto do próprio
custo: antes do spread o sinal empata. Padrão do aplicativo (só A+, o que menos opera), fora da
amostra: 201 operações, 32,3% com lucro, profit factor 0,86. A nota de qualidade não separou
operações boas de ruins (A+ 34%, A 33%, B 34% de acerto). Famílias sozinhas: todas negativas; a
menos ruim foi Derivativos (basis perpétuo-spot).

Isso contraria o objetivo de "sinais lucrativos de scalping" e eu não tenho como contornar com
código: é o que os dados mostram com o spread dessa corretora.

**Duração em candles** (`DurationModel`): 12 condições de mercado (força da tendência × volatilidade ×
volume relativo). Para cada uma, o histograma de quantos candles os sinais passados duraram. O painel
mostra a faixa de 25–75% ("mais provável"), a de 10–90% ("intervalo esperado") e o risco de inversão,
e recalcula a cada candle descontando os que já passaram. Conferência fora da amostra: 52,2% das
durações caíram na faixa provável e 89,2% no intervalo esperado. As faixas são largas (tipicamente
6–20 candles) e pouco diferentes entre as condições: a duração é pouco previsível.

## 4. Funcionalidades novas

Scalping Engine e ScalpDesk por ativo; modelo de duração; painel de 15 especialistas com linha do
tempo; 14 tipos de aviso; painel personalizável; segundo ícone; janela de especialistas; introdução;
tela de configurações; laboratório (`gradle :engine:run --args="scalp <csv> <relatório> <ScalpStats.kt>"`);
XAUUSD com mesa própria (lê bid/ask da corretora na tela do MetaTrader).

## 5. Os dois ícones flutuantes

- **Painel principal**: três formatos (compacto `ATIVO | DIREÇÃO | FORÇA | DURAÇÃO`, detalhado, profissional). Arrastar move, dois dedos redimensionam, tocar faz a ação escolhida, segurar 1,5 s fecha.
- **Ícone dos especialistas**: disco com a contagem compra/venda e a cor da opinião geral. Posição, tamanho e opacidade próprios. Tocar abre a janela dos especialistas (arrastável pelo cabeçalho, cada especialista expande).
- Se o ícone for solto em cima do painel, ele é afastado. Tudo fica salvo; há 3 layouts nomeados.

Especialistas: 12 usam as regras já testadas da versão 4.0; 3 são novos (estrutura de mercado,
indicadores, padrões de candles). Quem não tem dado diz que não tem (por exemplo, fluxo sem dados de
negócios, o especialista de BTC no ouro). Acerto medido de cada um: entre 34% e 38% — nenhum é
lucrativo sozinho.

## 6. Avisos

14 tipos, cada um liga/desliga; filtro A+/A; BTC, XAUUSD ou os dois; intervalo sem repetição; três
estilos de som, volume, intensidade da vibração; padrões diferentes para entrada, saída e sistema.
O aviso nasce de mudança de fato, não de atualização de preço (há teste com 50 atualizações em silêncio).

## 7. Introdução

`IntroActivity`: tela escura, grade, partículas, candles surgindo, varredura de luz, logo BTC SIGNAL e
o crédito exato "PROJETO CRIADO E IDEALIZADO POR / FELIPE RODRIGUES CAMPOS". Cerca de 5 s, toque pula,
aparece na primeira abertura e pode ser desligada nas configurações.

## 8. Testes

132 testes automatizados passando (`gradle :engine:test`), 13 novos: estados do motor, saída por
recuo, ausência de dado futuro, duração, mesa ao vivo (candle aberto não altera o estado, candle
fechado não é contado duas vezes, dado atrasado bloqueia), ativos independentes, especialistas,
linha do tempo, avisos (um gatilho por tipo, sem repetição, filtros). O código Android foi verificado
por compilação. Velocidade no servidor de teste: 5 ms para recalcular os indicadores, 20 µs para a decisão.

**Não testado:** nada foi executado em um aparelho ou emulador. Painel, ícone, janela, sons,
vibração, introdução, persistência, consumo de bateria e memória não foram observados funcionando.
A especificação pede esses testes; eu não tenho como fazê-los daqui.

## 9. Limitações

- Nenhuma configuração é lucrativa no histórico (seção 3).
- XAUUSD: sem histórico, logo sem confiança calibrada e sem duração; precisa da leitura de tela e de 90 minutos de coleta; sem volume.
- Livro de ofertas, open interest e liquidações votam ao vivo mas nunca foram testados em histórico.
- Latência foi aproximada por custo extra no laboratório, não simulada tick a tick.
- "Posição aberta/encerrada" só funciona com a leitura de tela do MetaTrader ligada.

## 10. Implementado × depende de integração

| Item | Situação |
|---|---|
| Scalping Engine, duração, especialistas, avisos, laboratório | Implementado e testado no motor |
| Painel, segundo ícone, janela, configurações, introdução | Implementado, compilado, **não visto em aparelho** |
| Paper trading | Implementado: os sinais são seguidos sobre preços reais e gravados no histórico |
| XAUUSD | Depende da leitura de tela do MetaTrader (permissão manual do Android) |
| Execução assistida | Preservada, separada, desligada por padrão, sem modo automático; nunca confirmada em aparelho |
| Calibração para ouro | Depende de histórico da corretora, que não existe aqui |
