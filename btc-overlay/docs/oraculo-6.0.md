# Oráculo Binary Intelligence 6.0 e 6.1

O aplicativo `:oraculo` (`oraculo.app`) deixou de ser uma mesa de scalping. A partir da 6.0.0 ele faz uma coisa: prever a
próxima vela M1 para opções binárias, com 100 especialistas em quatro departamentos, para BTCUSDT e XAUUSD.

Tudo o que está escrito aqui foi medido ou está marcado como não medido. Desempenho passado não garante resultado futuro.

## 0. Versão 6.1.0 — o Oráculo sempre conclui um lado

**O que mudou na regra.** Até a 6.0.0 o aplicativo dizia AGUARDAR quando a chance calibrada não cobria o payout. A partir
da 6.1.0 ele **sempre conclui COMPRA ou VENDA** (o lado para o qual a chance calibrada pende) e classifica a conclusão
por **força**: FRACA, MÉDIA, FORTE, MUITO FORTE, EXTREMA — a faixa em que a distância de 50% cai entre as vistas no
período C (abaixo da mediana, até o percentil 85, 95, 99 e acima dele). A tela mostra o acerto que cada força teve no
teste, e se esse acerto cobre o equilíbrio do payout informado. O payout não muda mais o lado: só diz quais forças pagam.
O alerta sonoro sai a partir da força escolhida em AJUSTES (padrão: FORTE). Com dados ruins continua bloqueado — uma
conclusão sobre dados ruins seria inventada.

**O que mudou na análise.** A fusão da 6.0.0 achatava as conclusões mais convictas: cada modelo treinado passava por uma
tabela de 10 faixas, e os 5% de casos em que ele mais acerta eram misturados à média da faixa. Medido no teste do BTC,
1 minuto, os 5% mais convictos: Boosting regularizado sozinho 61,2%, fusão da 6.0.0 56,8%. Três correções:

1. os cinco modelos treinados entram na fusão com a própria chance, sem tabela;
2. as tabelas dos outros especialistas ganharam faixas finas nas duas caudas (0,5%, 1%, 2,5%, 5% e os simétricos);
3. na fusão, os modelos treinados quase não são encolhidos pela regularização e os demais são: a fusão parte dos
   modelos e cada um dos outros precisa merecer o peso (regularização escolhida em ordem de tempo, dentro de C).

**Resultado no teste do BTC (jul–dez/2026, entrada ideal), expiração de 1 minuto**

| Força | Por dia | Acerto na 6.1.0 |
|---|---|---|
| FRACA | 672 | 51,6% ± 0,2% |
| MÉDIA | 478 | 54,2% ± 0,2% |
| FORTE | 145 | 57,0% ± 0,3% |
| MUITO FORTE | 65 | 59,5% ± 0,5% |
| EXTREMA | 19 | 61,5% ± 0,9% |

| Medida (1 minuto) | 6.0.0 | 6.1.0 |
|---|---|---|
| Todas as velas | 53,4% ± 0,1% · log loss 0,6903 | 53,6% ± 0,1% · log loss 0,6895 |
| Os 15% mais convictos | 56,2% | 58,1% ± 0,3% (228/dia) |
| Os 5% mais convictos | 56,8% ± 0,5% | 60,0% ± 0,4% (83/dia) |
| Chance calibrada ≥ 55,5% | 56,2% ± 0,4% (132/dia) | 59,1% ± 0,3% (162/dia) |
| As que cobrem o payout de 83%, entrando 2 s atrasado (43 dias) | 54,5% ± 0,8% | 57,5% ± 0,8% |
| Idem, 5 s atrasado | 53,9% ± 0,8% | 56,4% ± 0,8% |
| Idem, com a previsão emitida aos 57 s da vela | 54,2% ± 0,8% | 56,8% ± 0,8% |

Nas expirações de 2, 3 e 5 minutos o ganho foi pequeno (FORTE 55,0% / 54,6% / 54,5%; MUITO FORTE 55,5% / 54,7% / 55,7%).
Por isso o aplicativo novo abre em 1 minuto. No ouro (PAXG/USDT, não é o XAUUSD da corretora; 29% de empates), 1 minuto:
FORTE 56,2% ± 0,4%, MUITO FORTE 60,3% ± 0,6%, EXTREMA 68,0% ± 1,4% (7,5 por dia); atraso de entrada não medido.

**Limites desta medição.** A fusão ainda fica abaixo do melhor modelo sozinho nos 5% e 1% mais convictos (60,0% contra
61,2%; 61,5% contra 64,7%) e acima dele em todas as velas. O período de teste foi mais previsível que o de ajuste. As
linhas de atraso e dos 57 s vêm de 43 dias. As conclusões fortes de 1 minuto se concentram em momentos calmos: no teste,
uma pesquisa paralela mediu 13% de empates entre os 5% mais convictos, contra 4% no geral — se a corretora conta empate
como perda, o resultado é pior do que o mostrado. Nada foi validado em aparelho físico nem na cotação da corretora.

> As seções 1 a 8 descrevem a 6.0.0. Onde elas citam números do teste, valem os da seção 0 e os relatórios
> `docs/board-lab-btcusdt.md` e `docs/board-lab-xauusd.md`, gerados de novo para a 6.1.0.

## 1. Auditoria: o que foi reaproveitado e o que saiu

| Componente | Destino |
|---|---|
| Feed da Binance (WebSocket, reconexão, relógio sincronizado), `DataQuality` | reaproveitado |
| 48 variáveis da vela (`NcFeatures`), treinador de árvores e de regressão (`NcTrain`), modelo de vela neutra | reaproveitado |
| Temas Miami, banner, gráficos, janela flutuante, serviço em primeiro plano, banco SQLite | reaproveitado e adaptado |
| Telas SCALPING, OPERAÇÕES e INTELIGÊNCIA, janela de scalping, alvos 1/2/3, stop, operação guiada, níveis de entrada, custo por operação | removido do aplicativo |
| Tabelas `pred`, `trade`, `sig` do banco | apagadas na atualização (eram o registro do scalping) |
| Classes de scalping do módulo `:engine` (`OracleStation`, `GuidedScalp`…) | continuam no motor, sem uso pelo Oráculo; BTC Signal, Trader Tony e Sinal 30s não foram tocados |

Ponto de retorno antes da transformação: commit `2ee87c4` (tag local `checkpoint/pre-oraculo-6.0`).

## 2. Os 100 especialistas

Definidos em `engine/.../Board.kt`, 25 por departamento: PRICE ACTION, ANÁLISE TÉCNICA, ESTATÍSTICA e PADRÕES. A lista
completa, com o acerto de cada um no teste, está em `docs/board-lab-btcusdt.md` e `docs/board-lab-xauusd.md`.

**O que um especialista é.** Um método quantitativo com nome, código (PA-01 … PD-25), metodologia escrita e variáveis. Não
são 100 modelos de linguagem, e o aplicativo diz isso na tela:

- 92 medem uma coisa diretamente nas últimas 130 velas (RSI, rejeição de pavio, cadeia de Markov de 27 estados, engolfo…);
- 5 são modelos treinados sobre as mesmas 48 variáveis (regressão logística, bayesiano, Random Forest, Gradient Boosting e
  um boosting regularizado próprio, no lugar do XGBoost);
- 3 são derivados desses cinco (ensemble, calibração pela discordância, avaliação de incerteza).

**Como a leitura vira previsão.** A leitura de um especialista é um número ou uma categoria. O que ela significou não é
suposto: o laboratório contou, por faixa da leitura e por regime de volatilidade, quantas vezes a vela de expiração
fechou verde. Essa frequência é a chance do especialista. Com menos de 150 casos na faixa, ou sem a condição que ele
estuda (não há rompimento, não há doji), ele responde **NÃO TENHO EVIDÊNCIAS SUFICIENTES**.

**Relatório individual** (tela ESPECIALISTAS → toque no especialista): direção, score de convicção, evidência usada
(leitura e número de casos), condições contrárias, incerteza, qualidade dos dados, identificador da metodologia, tempo de
processamento, peso na fusão, acerto no teste por expiração e por regime, e a memória de acertos e erros neste aparelho.

## 3. Fusão (Oráculo Supreme Fusion Engine)

Não é votação. É uma regressão logística sobre o log-odds dos 100, ajustada em conjunto: especialistas parecidos dividem o
peso em vez de contar como confirmações independentes. A força da regularização é escolhida em ordem de tempo (ajusta em
dois terços do período, escolhe no terço final). Depois vem a calibração (Platt) e as faixas de confiança.

Cada departamento tem a sua própria fusão dos 25 (PRICE ACTION SCORE, TECHNICAL SCORE, STATISTICAL SCORE, PATTERN SCORE).
O painel mostra também o COLLECTIVE AGREEMENT SCORE e o PREDICTION QUALITY SCORE. Scores não são probabilidade; a única
probabilidade é a chance calibrada, a que foi comparada com o que aconteceu.

**Recomendação.** COMPRA ou VENDA só quando a chance calibrada do lado passa do ponto de equilíbrio do payout informado,
com 1 ponto de folga: `chance ≥ 1 ÷ (1 + payout) + 0,01`. Na 6.0.0, caso contrário, a tela dizia AGUARDAR; desde a 6.1.0 o lado é sempre concluído e esta regra só marca se a conclusão cobre o payout (seção 0).

**Previsão congelada.** A previsão é recalculada a cada segundo (ANTECIPADA até 30 s, AO VIVO, FINAL a partir de 55 s). A
que estiver valendo quando a vela abre é congelada, gravada com horário, preço de abertura, fonte e payout, e liquidada no
fechamento da vela de expiração. Nunca é alterada depois.

## 4. Expirações e payout

Quatro expirações, cada uma com modelos, tabelas, fusão e calibração próprios: 1, 2, 3 e 5 minutos. Entrada = abertura da
próxima vela; resultado = fechamento da vela de expiração contra essa abertura; igual = empate, devolvido.

Ponto de equilíbrio = 1 ÷ (1 + payout): 80% → 55,56% · 83% → 54,64% · 87% → 53,48% · 90% → 52,63%.

## 5. Validação

`Backtest board` (`engine/.../BoardLab.kt`), em ordem de tempo, com 60 velas descartadas entre as etapas:

| Etapa | BTCUSDT | Para quê |
|---|---|---|
| A | 2025-01 a 2025-12 | treino dos cinco modelos |
| B | 2026-01 a 2026-03 | tabela de cada especialista |
| C | 2026-04 a 2026-06 | fusão, departamentos, calibração, faixas |
| D | 2026-07-01 a 2026-12-02 | teste — nada disto foi visto antes |

O pacote testado é o mesmo que o aplicativo carrega; o laboratório recalcula 2.302 velas do teste pelo motor do
aplicativo e a maior diferença foi 0,000 pp.

### BTCUSDT, teste (223 mil velas)

| Expiração | Lado certo, todas as velas | Entradas com chance ≥ 55,5% | Por dia | Acerto (entrada ideal) | Previsão aos 57 s da vela | Entrada 2 s atrasada |
|---|---|---|---|---|---|---|
| 1 min | 53,4% ± 0,1% | 20.397 | 132 | 56,2% ± 0,4% | 54,2% ± 0,8% | 54,5% ± 0,8% |
| 2 min | 52,3% ± 0,1% | 21.772 | 141 | 54,8% ± 0,3% | 54,0% ± 0,7% | 53,8% ± 0,7% |
| 3 min | 52,2% ± 0,1% | 22.165 | 143 | 54,7% ± 0,3% | 54,7% ± 0,7% | 53,3% ± 0,7% |
| 5 min | 52,2% ± 0,1% | 20.244 | 131 | 55,4% ± 0,3% | 56,4% ± 0,7% | 55,8% ± 0,7% |

Leitura honesta, com payout de 83% (equilíbrio 54,64%):

- **1 minuto** paga com a entrada ideal (vela já fechada, entrada no preço exato da abertura) e **deixa de pagar** com a
  entrada que uma pessoa consegue fazer: 1 a 2 segundos de atraso já levam o acerto para o equilíbrio.
- **5 minutos** foi a única expiração em que o resultado ficou acima do equilíbrio também com a previsão emitida aos 57 s
  e com 2 a 30 s de atraso. Por isso o aplicativo abre nela. As colunas de 57 s e de atraso vêm de 43 dias de dados de
  1 segundo — amostra bem menor que a do teste completo.
- Quatro expirações foram comparadas; a melhor de quatro parece melhor do que é.

Referências no mesmo teste (1 min): aleatório 50,0%, classe majoritária 50,2%, persistência 51,8%, melhor especialista
sozinho 53,9% (opina em 79% das velas), Gradient Boosting sozinho 53,3%, ensemble dos quatro departamentos 53,3%, fusão
dos 100 53,4%. A fusão dos 100 empata com os melhores modelos individuais; ela não os supera por margem relevante.

### XAUUSD (via PAXG/USDT), teste (229 mil velas)

1 min: 52,8% ± 0,1%; entradas com chance ≥ 55,5%: 55,8% ± 0,2%. 5 min: 51,4% ± 0,1%; ≥ 55,5%: 54,4% ± 0,4% (não paga a 83%).
29% das velas de 1 minuto do PAXG são empates (token pouco negociado). O PAXG acompanha a onça, mas **não é a cotação
XAUUSD da corretora**: estes números não se transferem para ela. Não há dados de 1 segundo do ouro: atraso de entrada
**não medido**.

## 6. O que está ativo, em teste e fora

| Estado | Item |
|---|---|
| Ativo | 100 especialistas (todos opinaram no teste; BTC: 77 acima de 50% por mais de 2 erros-padrão; ouro: 66) · 4 expirações · fusão, departamentos, calibração · regime (tendência, volatilidade, compressão/expansão) · bloqueio por dados · registro de previsões · janela flutuante · alerta da previsão final |
| Em teste (mede, não influencia o peso treinado) | memória de acertos por especialista no aparelho, com intervalo de Wilson e amostra mínima de 30; peso por desempenho recente (ligado só onde reduziu o log loss no período C: expiração de 1 min) |
| Depende de serviço externo | só os dados públicos da Binance; nenhuma IA externa é chamada |
| Não existe | ordens automáticas, leitura de conta, credenciais, cotação da corretora, ativos OTC, martingale, re-treino no aparelho |

Nenhum modelo altera a própria metodologia em produção: a tela SISTEMA mostra quem piorou no aparelho; a correção passa
pelo laboratório e chega numa nova versão.

Desempenho: um ciclo dos 100 especialistas para as quatro expirações leva cerca de 1,5 ms em JVM de servidor (não medido
em telefone).

## 7. Limites

- A previsão é sobre as velas da **Binance**. A corretora de opções tem cotação própria (na captura enviada, o "Bitcoin"
  da corretora estava em outro preço): se as velas dela forem diferentes, a previsão não vale para ela.
- Payout variável, spread, regra de empate e preço de liquidação da corretora não são lidos pelo aplicativo.
- Nada foi validado em aparelho físico: telas conferidas por renderização (Robolectric), motor por 437 testes.

## 8. Reproduzir

```
java -Xmx9g -cp <classes>:<kotlin-stdlib> btc.engine.BacktestKt board <m1.csv> BTCUSDT BoardBtc BoardBtc.kt board-lab-btcusdt.md [1s.csv]
```
