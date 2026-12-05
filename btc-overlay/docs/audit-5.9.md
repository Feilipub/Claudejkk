# Auditoria 5.9 — 15 revisores, 36 críticas

Revisores: os cinco traders (`scalper-*`) e dez auditores novos (`.claude/agents/auditor-*.md`), todos com perfil agressivo e rápido de scalper M1. São agentes de revisão que leram o código; não são pessoas, não operaram e nenhum deles rodou o aplicativo em um aparelho.

## Medido no laboratório (BTCUSDT M1, custo US$ 6,40 por operação em 1 BTC, fora da amostra)

| Mudança | Resultado por operação | Decisão |
|---|---|---|
| Deixar de fechar na virada das salas | −4,43 → −4,10 (bruto +2,30) | adotado |
| Reentrar no mesmo lado depois de fechar | −5,07, ~800 operações por dia | rejeitado |
| Selo "FORTE" com ATR ≥ 70,31 | −2,61 | ligado como aviso, continua negativo |

Tudo continua perdendo depois do spread. Tabelas completas em `rooms-lab.md`.

## Corrigido

**Alertas**
- VENDA do painel tem vibração e som próprios (três pulsos), diferente de COMPRA.
- Quando painel, Oráculo e salas falam no mesmo instante, toca só o mais urgente (saída > entrada > resto).
- FECHE e nova ENTRADA no mesmo momento: dois avisos separados por 0,7 s.
- "Opinião mudou" sai do padrão de alertas ligados.

**Saída**
- Sem dados ou sem conexão, o relógio da operação continua e o FECHE por tempo é avisado ("SEM DADOS: confira o preço na corretora").
- A faixa das salas não esconde mais a operação aberta quando os dados atrasam: mostra lado, tempo restante, alvo e stop com "DADOS ATRASADOS".

**Clareza**
- Fora de operação: "VOCÊ ESTÁ FORA · lado X mantido".
- Em operação: preço de entrada junto de alvo e stop; "FORTE" quando vale o selo.
- "EQUIPE (maioria simples)"; estatística marcada "níveis sem spread".
- Tela inicial: aviso de que tudo perde depois do spread; versão lida do próprio pacote.
- Tela das salas: números novos do laboratório; rótulo correto da estatística de cada trader.

**Espaço na tela**
- Um toque na faixa das salas encolhe para instrução + barra; toque longo abre a tela das salas.

**Velocidade e bateria**
- As 150 regras não são recalculadas quando o candle não mudou.
- Faixa das salas redesenha a cada 250 ms (100 ms só nos últimos 10 s e no FECHE).

**Criptomoedas / swing**
- Alvo do swing usa o primeiro nível real a pelo menos 2 ATR.
- Swing lê só candles fechados.
- Sem leitura, os níveis antigos somem da tela.
- Pedidos de rede não se acumulam.
- Textos: "lado atual, não é sinal novo"; H4, D1, stop e alvo do swing marcados como sem medição; "1 ATR para cada lado, não é probabilidade".

**Robô**
- Nenhum toque é feito se o MetaTrader não estiver na frente.
- Fechamento só é dado como feito com a confirmação da plataforma ou com a posição ausente em três leituras seguidas; só a confirmação da plataforma conta para liberar a conta real.
- Fechamento automático que falha desliga o modo autônomo e trava novas entradas.

**Estabilidade**
- Encerramento do serviço protegido passo a passo, para não deixar janelas presas na tela.
- Painel inicia sozinho ao voltar da tela de permissão de sobreposição.

## Feito depois, na 6.0.0

- Etiqueta única "SALA EM OPERAÇÃO" no painel e no Oráculo.
- Máxima e mínima dos negócios entre duas atualizações de preço.
- Aviso quando o sistema encerra o painel (notificação e cartão na tela inicial).
- Operação das salas sobrevive a reinício do aplicativo.
- Outras moedas e swing H1/H4/D1 medidos: `coins-lab.md`.

## Não verificado

Nada desta versão foi executado em aparelho ou emulador: passou nos testes do motor e na compilação. Vibração, som, toque na faixa e o robô precisam ser conferidos no telefone.
