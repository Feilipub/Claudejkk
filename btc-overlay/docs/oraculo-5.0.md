# ORÁCULO Independent 5.0 — aplicativo próprio

Aplicativo `oraculo.app` (módulo `:oraculo`), instalado ao lado do BTC Signal. Não abre, não lê e não
depende do BTC Signal. O BTC Signal 7.6.0 não foi alterado: o Oráculo continua existindo dentro dele.

## 1. Auditoria: o que prendia o Oráculo ao BTC Signal

| Dependência | No BTC Signal | No aplicativo novo |
|---|---|---|
| Ciclo de vida | `OverlayService` criava o `OracleDesk` e a janela flutuante | `OracleService` próprio (serviço em primeiro plano) |
| Ouro | cotação lida da tela do MetaTrader (acessibilidade) | PAXG/USDT da Binance por WebSocket, identificado na tela como referência do ouro, **não** a cotação XAUUSD da corretora |
| Preferências e alertas | `Prefs` e sons do BTC Signal | `Prefs`, som e vibração próprios |
| Histórico | memória do serviço | banco SQLite `oraculo.db` (previsões, operações virtuais, sinais), separado por ativo e por motor |
| Interface | janela flutuante sobre o MetaTrader | atividade em tela cheia com nove telas |

Reaproveitado sem mudança de regra (motor puro, módulo `:engine`): `OracleDesk`, `OracleIntel`,
`BinanceFeed`, indicadores. A assertividade medida do Oráculo é a mesma da versão 4.0.

## 2. Arquitetura

- `engine/NextCandle.kt` — variáveis da vela (Candle DNA), nove modelos, fusão, calibração, amplitude, previsão congelada.
- `engine/NextCandleLab.kt` — treino e validação walk-forward; escreve `NextCandleBtc.kt`, `NextCandleGold.kt` e os relatórios.
- `engine/OracleStation.kt` — um ativo: qualidade dos dados, 13 detectores, classe da oportunidade, Reversal Score, sinal, previsão.
- `oraculo/OracleService.kt` — uma estação por ativo, reavaliada a cada atualização do preço (vela em formação incluída) e a cada segundo.
- `oraculo/MainActivity.kt` — HOME, SCALPING, NEXT CANDLE, GRÁFICO, PREVISÕES, OPERAÇÕES, LAB, INTELIGÊNCIA, AJUSTES.

Os dois motores têm parâmetros, históricos e estatísticas separados. Cada ativo tem o seu pacote de
modelos; nada do BTC é usado no ouro.

## 3. Modelos do Next Candle (todos treinados e executados de verdade)

Regressão logística, Gradient Boosting (120 árvores), Random Forest (40 árvores), Markov, Momentum,
Reversão à média, Regime de volatilidade, Sequência de velas e Bayes. **XGBoost não foi usado**: o
Gradient Boosting é implementação própria do mesmo tipo, sem biblioteca nativa. Fusão: regressão
logística sobre os log-odds dos modelos, com fator dinâmico pelo log loss recente, calibração de Platt.
Não é votação.

## 4. Resultados medidos (teste fora da amostra)

| | BTCUSDT | Ouro (PAXG/USDT) |
|---|---|---|
| Período de teste | 2026-07-01 a 2026-12-02 | 2026-07-01 a 2026-12-06 |
| Acerto da direção | 53,5% ± 0,1% (184.559) | 53,1% ± 0,2% (50.813) |
| Repetir a vela anterior (direção) | 51,9% | 52,4% |
| Accuracy de 3 classes | 44,7% (majoritária 41,7%) | 41,6% (majoritária 38,8%; **repetir a vela anterior 45,0%**) |
| Log loss · frequência histórica | 1,0187 · 1,0292 | 1,0647 · 1,0920 |
| Erro de calibração | 1,01 pp | 1,15 pp |
| Confiança ALTA | 57,9% | 57,1% |
| Bruto por previsão seguida · custo | +1,52 · 6,40 | +0,06 · 0,20 |

Leitura honesta:

- Há vantagem estatística pequena e real na direção, nos dois ativos. **Ela é menor que o custo de
  operar**: a previsão da próxima vela não é sinal de entrada.
- No ouro, nas três classes, o motor perde para "repetir a vela anterior" (o PAXG tem 39% de velas
  neutras, que se repetem). A vantagem do ouro está só na direção e no log loss.
- Quando os modelos divergem o acerto não caiu (subiu), então a divergência aparece como indicador e
  não rebaixa a previsão.
- Scalping: é o Oráculo já medido — no teste do BTC, −6,47 por operação depois do custo (−0,07 antes).
  Os 13 detectores e as classes EARLY/ACTIVE/HIGH QUALITY descrevem a leitura; não foram validados
  como previsores. Os estágios de reversão não previram reversão (≈ taxa-base). O Reversal Score é
  contagem de evidências, não probabilidade.

Relatórios completos: `next-candle-lab-btcusdt.md`, `next-candle-lab-xauusd.md`, `oracle-intel-lab.md`.

## 5. O que não foi verificado ou não existe

- Nenhum teste em aparelho físico: compilação pelo CI e telas renderizadas em 360 dp fora do aparelho.
- O ouro é PAXG/USDT; a diferença para o XAUUSD da corretora não foi medida. O motor de scalping não
  tem laboratório próprio para o ouro.
- Custo fixo (ajustável em AJUSTES); spread e escorregamento reais não medidos.
- Livro de ofertas não entra nos modelos do Next Candle (só volume, negócios e agressão dos candles).
- Latência do aparelho entre a previsão final e a abertura da vela.
- O aplicativo não envia ordens, não lê conta de corretora e não guarda credenciais.

## 6. Versão 5.1.0 — janelas flutuantes

Duas janelas por cima de outros aplicativos (`Windows.kt`), uma por motor: SCALPING e NEXT CANDLE.
Cada uma pode ser arrastada, encolhida, trocada de ativo (BTC/OURO) e fechada; um toque abre o
aplicativo na tela do motor. Só aparecem com os motores ligados e depois que o usuário libera
"Sobrepor a outros apps" nas configurações do Android (HOME → JANELAS FLUTUANTES). Desenho conferido
fora do aparelho; a sobreposição em si não foi testada em aparelho físico.

## 7. Versão 5.2.0 — Next Candle 2.0 e scalping guiado pela previsão

**Next Candle 2.0.** 18 variáveis novas (retornos de 2, 30 e 60 velas, fluxo comprador de 10 e 30
velas, delta de volume, VWAP de 20, tamanho médio do negócio, posição na faixa de 60 velas, relógio
dentro dos blocos de 5/15/60 minutos, fim de semana), Gradient Boosting de 300 árvores de
profundidade 4, Random Forest de 80 árvores, e uma faixa nova de confiança, MUITO ALTA (95º
percentil). Os números da seção 4 foram substituídos por estes (mesmo período de teste):

| | BTCUSDT antes → agora | Ouro (PAXG) antes → agora |
|---|---|---|
| Acerto da direção | 53,5% → 53,7% | 53,1% → 53,3% |
| Log loss | 1,0187 → 1,0182 | 1,0647 → 1,0645 |
| Confiança ALTA | 57,9% → 56,8% (a faixa foi dividida) | 57,1% → 55,3% |
| Confiança MUITO ALTA (nova) | 61,6% | 63,0% |

O ganho na direção é pequeno. Com candles de 1 minuto (preço, volume, negócios, agressão) não foi
possível ir além disso; livro de ofertas e negócio a negócio históricos não estão disponíveis aqui.

**Seguir a previsão por 1 a 3 velas** (relatórios, seção 8): nenhum recorte por confiança e
volatilidade pagou o custo — o bruto fica em torno de +2,4 por vela no BTC (custo 6,40).

**Scalping guiado pela previsão** (`GuidedScalp`, relatórios seção 9): entra na abertura da vela
seguinte a uma previsão forte e fica enquanto a previsão mantém o lado, no máximo 30 velas.

| | Oráculo clássico (BTC) | Guiado (BTC) | Guiado (ouro, PAXG) |
|---|---|---|---|
| Bruto por operação | −0,07 | +4,64 | +0,24 |
| Líquido por operação | −6,47 | −1,76 (custo 6,40) | +0,04 (custo 0,20) |
| Operações no teste | 40.386 | 13.238 | 21.216 |

- No BTC a regra **ainda não paga o custo**; pagaria com custo abaixo de 4,64. Filtros de ATR mínimo
  não se sustentaram na fusão e no teste ao mesmo tempo.
- No ouro a regra ficou acima do custo na fusão e no teste, mas em preços do PAXG/USDT: último preço
  de um mercado pouco negociado, que oscila entre compra e venda e pode inflar o resultado. No XAUUSD
  da corretora não foi medido.
- A regra não tem stop nem alvo: foi testada assim. O aplicativo mostra isso.
- O motor guiado é o padrão; o clássico continua disponível em AJUSTES → Motor.
