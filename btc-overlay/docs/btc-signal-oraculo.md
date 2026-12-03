# BTC Signal 5.2 — Oráculo (versão 5.2.1)

Data: 2026-12-03. Pedido: "ORÁCULO INTELLIGENCE SYSTEM": 15 novos especialistas de scalping, uma terceira
janela flutuante porta-voz dos especialistas, projeção de preço, consenso ponderado.
O núcleo de sinais (motor de scalping e seus três perfis) **não foi alterado** nesta entrega.
Números: `scalp-lab-report.md` (seções 5 e 8), gerado pelo código com velas reais de BTCUSDT M1.

## 1. Resumo honesto

- O Oráculo existe e funciona como pedido: consolida os 40 especialistas, projeta um alvo, uma zona, um nível de invalidação, tempo em candles e uma chance histórica, e fala só quando algo relevante muda.
- **A projeção é estatisticamente honesta, mas não prevê a direção.** Fora da amostra, o alvo foi alcançado antes da invalidação em 48,5% (validação) e 50,0% (teste) dos casos, igual à chance mostrada (50%). É equivalente a cara ou coroa: o consenso dos especialistas não mostrou vantagem de direção.
- O consenso do Oráculo, seguido como sinal, acerta 34–35% depois do custo, igual aos especialistas isolados.
- A premissa do pedido ("a assertividade atual está boa") não é o que o laboratório mede: nenhum perfil dá lucro depois do custo. Por isso o núcleo ficou como está, sem "melhorias" não demonstradas.
- Nada do Oráculo foi visto com dados ao vivo. A versão 5.2.0 abriu em emulador (tela inicial, painel e janela dos especialistas, sem dados porque o emulador não alcança a Binance). A janela do Oráculo só foi compilada.

## 2. Os 15 especialistas novos (ids 26 a 40)

Cada um tem uma grandeza própria, dados de entrada, critério, invalidação (texto em `Specialists.about`,
mostrado no aplicativo) e histórico medido. Todos usam só M1.

| # | Especialista | O que calcula | Acerto líquido (teste) | Mais parecido com | Concordância |
|---|---|---|---|---|---|
| 26 | Micro Momentum Hunter | variação de 3 candles em desvios-padrão | 34,2% | Scalper VWAP(5) | 99% |
| 27 | Rapid Entry Specialist | candle forte saindo de candle estreito | 34,8% | Scalper Estocástico(3) | 96% |
| 28 | Candle Psychology Analyst | posição do fechamento (CLV) de 3 candles | 34,5% | Scalper VWAP(5) | 88% |
| 29 | Wick Rejection Hunter | pavio que fura o extremo de 5 candles | 37,0% | Scalper de Pavio | 89% |
| 30 | Micro Breakout Specialist | rompimento de 5 candles com volume | 33,2% | Scalper Micro-rompimento | 100% |
| 31 | Pullback Scalper | retomada depois de recuo, EMA 8/21 | 34,0% | Scalper Estocástico(3) | 91% |
| 32 | Momentum Exhaustion Detector | movimento esticado com corpos encolhendo | 35,6% | Precision Exit | 34% |
| 33 | Volume Explosion Analyst | volume 2 desvios acima da média | 33,0% | Scalper Estocástico(3) | 83% |
| 34 | Buyers vs Sellers Specialist | saldo comprador − vendedor de 5 candles, absorção | 34,4% | Scalper de Fluxo(2) | 70% |
| 35 | Volatility Burst Hunter | candle 2× maior que a média de 20 | 33,7% | Scalper VWAP(5) | 91% |
| 36 | False Breakout Hunter | rompimento que voltou para a faixa | 36,7% | Precision Exit | 92% |
| 37 | Short-Term Trend Continuation | regressão linear de 8 fechamentos, R² | 34,1% | Scalper EMA 2/5 | 99% |
| 38 | Mean Reversion Scalper | distância à média de 10 em desvios | 37,0% | Precision Exit | 83% |
| 39 | Liquidity Sweep Detector | varredura do extremo de 15 candles | 38,1% | Liquidez | 90% |
| 40 | Precision Exit Specialist | 3 sinais de saída contra o movimento curto | 36,0% | Scalper Estocástico(3) | 77% |

Sobre duplicidade: a fórmula de cada um é diferente, mas a medição mostra que **quando chamam, a maioria
aponta o mesmo lado que um especialista que já existia** (83% a 100%). Em M1, leituras diferentes do mesmo
candle acabam concordando. Só o Momentum Exhaustion Detector (34%) e o Buyers vs Sellers (70%) trazem
opinião claramente própria. O Oráculo trata isso agrupando por famílias (item 3). Nenhum dos 15 tem
expectativa positiva depois do custo; os de reversão (29, 36, 38, 39) são os menos negativos.

## 3. Consenso matemático

`Oracle.consensus`: os especialistas são agrupados em 11 famílias (tendência, momentum, volume, fluxo,
price action, rompimento, reversão, liquidez, volatilidade, continuação, mercado). Cada família é **uma
voz**, com peso √n limitado a 2, então cinco leituras parecidas de momentum não vencem uma leitura
independente de fluxo. Dentro da família, cada especialista pesa pelo acerto medido, limitado a 0,6–1,4.
Sem dados, o especialista não vota. Risco e saída não entram na direção. O Oráculo mostra a concordância
(% do peso) e as famílias que divergem.

## 4. Projeção de preço

Para o candle atual, na condição de mercado atual (força da tendência, volatilidade, volume, força do
consenso — 24 condições), o laboratório mediu até onde o preço foi a favor nos 10 candles seguintes
antes de andar 1 ATR contra. A projeção mostra:

- **alvo** = mediana desses movimentos (cerca de 0,9 a 1,3 ATR), **zona** = metade central (de quase 0 a cerca de 3 ATR);
- **invalidação** = 1 ATR contra; ela só aperta, nunca afrouxa;
- **tempo** = candles que os casos que chegaram levaram (1 a 4);
- **chance histórica** de chegar ao alvo antes da invalidação;
- **distância** em % e **risco de reversão**.

É recalculada a cada candle fechado; alvo e invalidação pelo preço são checados a cada atualização.
Como a zona é larga, o Oráculo fala em "zona provável" em vez de um preço único. Sem tabela para o ativo
ou a condição, diz "projeção indisponível". **XAUUSD não tem histórico: lá o Oráculo dá consenso e
mensagens, sem projeção.**

Validação fora da amostra (tabela feita só com 2025):

| Período | Projeções | Alvo alcançado | Invalidada antes | Chance mostrada | Dentro da zona | Erro médio | Distância média ao alvo |
|---|---|---|---|---|---|---|---|
| Validação 2026-S1 | 125.717 | 48,5% | 49,9% | 50,0% | 54,7% | 1,65 ATR (US$ 65,9) | US$ 45,3 |
| Teste 2026-S2 | 113.568 | 50,0% | 48,3% | 50,0% | 51,9% | 1,87 ATR (US$ 52,7) | US$ 33,9 |

Leitura: a chance mostrada confere com a realidade, e ela é 50%. O erro médio é maior que a distância
até o alvo. A projeção serve como régua do tamanho típico do movimento e como nível objetivo de
invalidação, não como previsão de direção.

## 5. Mensagens e janela

`OracleDesk` (um por ativo, nunca misturados) produz mensagens curtas com horário, ativo e operação
relacionada, uma por vez, só em mudança relevante. Estados: ANALISANDO, COMPRA / VENDA EM
DESENVOLVIMENTO, OPERAÇÃO ATIVA, BUSCANDO ALVO, ALVO PRÓXIMO, MOMENTUM ENFRAQUECENDO, PROJEÇÃO
ATUALIZADA, PROJEÇÃO INVALIDADA, POSSÍVEL REVERSÃO. Depois de uma invalidação o mesmo lado espera dois
candles. Mensagens de consenso só em candle fechado, para não piscar com o candle aberto.

Janela `OracleWindow`: terceira janela flutuante, independente; arrastar, redimensionar pelo canto,
minimizar (ou segurar), três tamanhos rápidos (faixa de mensagem, padrão, completo), opacidade própria,
posição e tamanho salvos. Mostra estado, mensagem principal, gráfico com preço observado (linha cheia),
projeção (tracejada), zona, invalidação e evolução do alvo, e o histórico. Novo aviso "Mensagem do
Oráculo". Liga/desliga em Configurações › Oráculo.

## 6. Indicadores pedidos: auditoria

Já existiam entre os 86 indicadores do motor, com teste isolado no laboratório: ROC, CMO, TSI, Fisher,
ATR/NATR, largura de Bollinger e Keltner, volume relativo, OBV, CMF, A/D, delta de volume, taker ratio,
desequilíbrio e fluxo do livro, microprice, z-score do spread, varredura, falso rompimento.
Entraram agora, dentro dos especialistas novos (não no consenso do motor, para não mexer no núcleo):
aceleração em desvios-padrão, CLV, corpo/amplitude, desequilíbrio de pavio com localização, z-score de
volume, CVD de 5 candles com absorção, explosão de amplitude, regressão com R², z-score à média curta.
Não implementados: Relative Momentum Index, volatilidade histórica como indicador separado, intensidade
de chegada de negócios (precisa da fita de negócios, que o aplicativo ainda não lê).

## 7. Testes

144 testes automáticos do motor passam (6 novos do Oráculo: família vale uma voz, projeção só com
histórico, resultado por máximas e mínimas, fala só em mudança e cancela projeção quebrada, alvo
alcançado e ativos nunca misturados, 15 especialistas com explicação). Aplicativo verificado por compilação.

## 8. Não verificado / não feito

- Janela do Oráculo e as três janelas juntas em aparelho; consumo de memória e bateria (não mensuráveis aqui).
- Oráculo com dados ao vivo; frequência real de mensagens por hora.
- Atualização da projeção dentro do candle usa o preço atual, mas a tabela é de candles fechados.
- Comparação do scalping antes/depois: o núcleo não mudou, então os resultados dos perfis são os mesmos da 5.2.0.
