# BTC Signal 5.2 — vistoria por cinco agentes traders

Data: 2026-12-03. Pedido: rodar o aplicativo, vistoriar, corrigir e deixar profissional, com cinco
agentes de trader agressivo / scalper dizendo o que falta.

Os agentes ficam em `.claude/agents/` (`scalper-momentum-trader`, `scalper-orderflow-trader`,
`scalper-risk-manager`, `scalper-price-action-trader`, `scalper-desk-operator`). São inspetores: só
leem o código e relatam. Cada um entregou bugs e lacunas com arquivo e linha.

## 1. Bugs encontrados e corrigidos

| # | Bug | Quem achou | Correção |
|---|---|---|---|
| 1 | O aviso "Risco excessivo" estava morto: lia o último dos 25 especialistas em vez do de risco. | risco | lê o especialista de risco pelo id |
| 2 | O stop das mensagens afrouxava quando o preço ia contra (era recalculado a cada candle). | price action, risco | o stop só aperta desde o candle de entrada |
| 3 | "Operação no lucro" era lucro bruto: "adicione um lote" podia aparecer com a operação negativa depois do custo. | price action, risco | lucro líquido do custo; e o stop precisa já proteger o primeiro lote |
| 4 | O título "N de 10 scalpers: ENTRE" somava compradores e vendedores. | momentum | conta por direção: COMPRE / VENDA / divididos |
| 5 | 4 scalpers dizendo "adicione" venciam 3 dizendo "saia". | risco | 3 dizendo SAIA ou CUIDADO têm prioridade |
| 6 | O veto de risco e o spread não seguravam o "ENTRE" dos scalpers. | risco, momentum | com veto, vira AGUARDE; stop dentro do custo também |
| 7 | Um aviso de SAIA logo depois de um ENTRE era engolido pelo limite de repetição. | momentum | a chave do limite inclui a mensagem |
| 8 | Rompimento antecipado: o teste de "rompimento novo" nunca filtrava nada. | momentum | compara com a faixa sem o candle anterior |
| 9 | Retração em microtendência disparava sem haver retração. | price action | exige um candle contra a tendência antes |
| 10 | Reversão rápida podia usar um sinal de falso rompimento de até 9 candles atrás. | price action | só o candle que fecha de volta |
| 11 | Intrabar (Ultra): uma saída abria a operação contrária na mesma hora, sem esperar a confirmação; e a operação ficava sem saída no próprio candle de entrada. | momentum, fluxo, risco | a saída só fecha; a devolução também vale no candle de entrada |
| 12 | Corrida de dados: o candle novo ainda aberto podia ser tratado como fechado. | fluxo | o candle fechado é processado separado do aberto |
| 13 | Dado atrasado escondia que havia uma operação aberta. | risco | o texto avisa que a operação ficou sem acompanhamento |
| 14 | Painel e ícone podiam ser arrastados para fora da tela e sumir; girar a tela também os perdia. | operador | posições limitadas à tela, também ao girar; "restaurar tamanho" restaura a posição |
| 15 | Provável falha no Android 15 quando o sistema reiniciava o serviço. | operador | o serviço não é reiniciado em segundo plano; janelas e notificação protegidas |
| 16 | Segurar o painel parado por 1,5 s fechava o aplicativo sem perguntar. | operador | segurar agora minimiza; "Parar" fica na notificação, que também abre o aplicativo |
| 17 | Avisos "opinião mudou" e "mensagem dos scalpers" tocavam com o vai e vem do candle aberto. | operador | valem pelo candle fechado (SAIA e CUIDADO passam na hora) |
| 18 | Estatísticas: "alertas de saída" e "possíveis reversões" eram sempre zero. | operador | contam os avisos certos |
| 19 | Mudar qualquer configuração fechava a janela dos especialistas. | operador | ela reabre |
| 20 | Textos antigos (15 especialistas, 5.0), chave "Compacto na horizontal" que não fazia nada, modo compacto com janela grande e vazia. | operador | corrigidos / removida / altura reduzida |

Também entrou: toda mensagem de stop mostra a **distância até o preço** e a **perda aproximada em
dólares com 0,01 lote**. O preço do stop vem da Binance e difere da cotação da corretora; a distância
vale nas duas.

## 2. Efeito no laboratório (mesmos dados, depois das correções 8, 9 e 10)

| Perfil (teste) | Antes: sinais/dia · PF | Depois: sinais/dia · PF |
|---|---|---|
| Conservador | 1,3 · 0,86 | 1,3 · 0,86 |
| Agressivo | 142 · 0,84 | 141 · 0,84 |
| Ultra agressivo | 297 · 0,82 | 293 · 0,82 |

O resultado geral não mudou: **nenhum perfil dá lucro depois do custo**. Por tipo de entrada, a
reversão rápida do Ultra ficou com profit factor 1,22 na validação e 1,15 no teste, mas com 137 e 160
operações (cerca de 1 por dia): é pouco para confiar e não muda o resultado do perfil.

## 3. O que os agentes disseram que falta (não feito nesta versão)

- **Limite diário para quem opera na mão**: pausar os sinais depois de N perdas no dia. Mais importante para conta pequena.
- **Stop real no laboratório**: hoje a saída é no fechamento do candle; um stop na corretora dispara no pavio. Sem isso, as mensagens de stop e de lote adicional seguem sem validação.
- **Gravar os dados ao vivo** (livro de ofertas, open interest, liquidações): 20% do peso do sinal ao vivo vem de dados que nunca foram testados, porque não há histórico.
- **Fita de negócios e livro mais rápido** (hoje o livro é lido a cada 1 s), e volume proporcional ao tempo dentro do candle aberto.
- **Níveis de estrutura**: máxima / mínima do dia anterior e da sessão, números redondos.
- **Confiança por tipo de entrada e por perfil** (hoje é por perfil e nota; a dos especialistas é medida com a saída do Conservador).
- **Entrada no preço de abertura do candle seguinte** como variante do laboratório, e excursão máxima contra / a favor por operação.
- **Aviso de sinal em formação**, texto do último aviso visível no modo minimizado, som próprio para SAIA.

## 4. Execução do aplicativo

Veja o resumo da entrega: o que foi executado em emulador e o que continua sem verificação em aparelho.
