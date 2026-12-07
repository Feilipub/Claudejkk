# BTC Signal 5.3 — Oráculo Supreme

Scalping M1. O Oráculo deixa de comentar e passa a dar quatro comandos, que são estados reais do motor de decisão:

| Comando | Quando |
|---|---|
| **ENTRE NO SCALP — COMPRA / VENDA** | Uma leitura nova apareceu (etapa 1) e passou pela validação (etapa 2). Vem com preço de referência, motivo, força, alvo, stop técnico e duração estimada. |
| **SAIA DO SCALP** | Stop técnico tocado, alvo alcançado, leitura confirmada para o lado oposto ou 10 candles sem chegar ao alvo. Sempre com o motivo. |
| **ATENÇÃO** | Entrada bloqueada (veto de risco, spread, dados atrasados, alvo que não paga o custo) ou, com operação aberta: momentum enfraquecendo, especialistas divergindo, risco de reversão, operação sem dados. Nunca é uma ordem de entrada. |

O Oráculo nunca envia ordens e não aumenta lote. A operação que ele acompanha é virtual (pelo preço); o resultado mostrado não é a posição da corretora.

## 1. A comissão dos cinco traders: o que existe de verdade

O "repositório dos cinco traders" deste projeto são os cinco agentes revisores em `.claude/agents/scalper-*.md` (momentum, fluxo de ordens, risco, price action, operador de mesa), criados na vistoria da versão 5.2. **Não há no repositório material documentado de traders reais** — nenhuma estratégia, citação ou histórico de pessoas. Por isso nada aqui é atribuído a traders: os cinco agentes leram o código atual e apontaram, com arquivo e linha, onde a entrada atrasa. Cada proposta foi tratada como hipótese e só entrou no que o laboratório pôde medir.

### O que cada um encontrou

| Revisor | Causas de atraso apontadas | O que disse para NÃO afrouxar |
|---|---|---|
| Momentum | O Oráculo só abria projeção em candle fechado; os especialistas neutros (detectores de evento que ficam em zero quase sempre) diluíam o consenso, que raramente chegava a 0,25 no candle do impulso; bloqueio de 2 candles após invalidação; o relógio intravela zerava com qualquer oscilação de um tick | Stop dentro de 2× o custo, veto de risco, bloqueio por dados atrasados, piso de volatilidade, mínimo de 300 casos para projetar |
| Fluxo de ordens | Espera média de ~30 s pelo fechamento; intravela só no perfil Ultra; horário do evento da corretora era lido e descartado; latência do feed era só exibida, nunca bloqueava; spread do BTC só existe com a leitura de tela ligada | Nunca simular livro ou negócios que a fonte não entrega; bloquear entrada com feed atrasado |
| Risco | O veto de risco só calava o texto dos especialistas: nem o motor nem o Oráculo o consultavam antes de falar; não há limite diário de perda nesse caminho | Todos os bloqueios acima; ADICIONAR LOTE nunca vira comando do Oráculo; ATENÇÃO nunca manda agir |
| Price action | Reversão mede o esticão pelo fechamento; falso rompimento pede dois fechamentos; retração espera fechar acima da máxima anterior | Rompimento e impulso continuam confirmados no fechamento (rompimento intravela é exatamente o que o falso rompimento explora) |
| Operador de mesa | Comando escondido num chip de 8,5 sp e numa frase de até 4 linhas; janela só redesenhava no relógio de 1 s; todos os avisos com o mesmo som e vibração | Uma só animação curta por evento; nada de animação com a janela minimizada |

### Comparação e o que virou regra

| Princípio (convergência entre revisores) | Regra implementada | Medido? |
|---|---|---|
| Não esperar o fechamento (momentum, fluxo, price action) | Detecção a cada atualização; a leitura precisa durar 20 s / 10 s / 3 s conforme o nível; uma oscilação de menos de 3 s não zera o relógio | Sim, seção 10 do laboratório (dados de 1 segundo) |
| Neutros não devem diluir (momentum) | Com 2 ou mais membros de uma família tomando lado, os silenciosos saem da média daquela família | Sim, seção 9 |
| Especialistas rápidos com peso próprio (momentum, fluxo) | "Leitura rápida": famílias momentum, rompimento, fluxo, continuação e price action podem detectar sozinhas, desde que o consenso geral não esteja contra | Sim, seção 9 (linha "leitura rápida") |
| O risco manda (risco, fluxo) | Etapa 2: veto do Risk Manager, spread elevado, feed com mais de 1,5 s de atraso, menos de 40% dos indicadores com dados, stop dentro de 2× o custo ou alvo menor que 3× o custo bloqueiam a entrada e geram ATENÇÃO | Regras testadas; o veto por spread não é simulável no histórico |
| Entrada é evento, não estado (operador, risco) | Só se entra quando a leitura **aparece**, no máximo 1 candle depois; leitura parada não gera nova entrada; após stop ou saída por tempo o mesmo lado espera | Sim, reduziu as operações em ~40% |
| Comando legível em menos de 1 s (operador) | Faixa colorida com o comando em letras grandes; vibração diferente para compra (2 pulsos), venda (3), saída (3 longos), alvo (1 longo), atenção (2 curtos) | Visual, conferido no emulador |
| Medir a latência de ponta a ponta (fluxo) | Cada comando carrega evento da corretora → recebido → calculado → exibido; o que não foi medido aparece como "–" | Medido ao vivo e gravado no registro |

### Propostas da comissão que NÃO entraram (e por quê)

- Mudar o núcleo de sinais (perfil Agressivo com impulso, tirar filtros de nota e concordância dos setups): você pediu para preservar o núcleo, e nada no laboratório mostrou vantagem que justificasse.
- Stop estrutural (pavio do candle) no lugar do stop de 1 ATR: a chance mostrada no alvo foi medida com 1 ATR; trocar o stop sem refazer a tabela tornaria a probabilidade falsa.
- Gatilhos de fluxo intravela (OFI, microprice, livro): não há histórico de livro para testar; ficaria sem prova.
- Limite diário de perda e de operações: continua faltando neste caminho (o aplicativo não conhece suas operações reais sem a leitura de tela).

## 2. Motor de decisão rápida

1. **Etapa 1 — detecção rápida.** A cada atualização do preço: consenso ponderado ≥ limiar do nível, ou leitura rápida ≥ limiar com pelo menos duas famílias rápidas do mesmo lado, ou gatilho do motor principal.
2. **Etapa 2 — validação.** Reaproveita o que a etapa 1 já calculou e só confere risco, spread, idade dos dados, stop e alvo contra o custo.

| Nível | Consenso mínimo | Leitura rápida | A leitura precisa durar | Mesmo lado após stop |
|---|---|---|---|---|
| Agressivo | 0,25 | 0,50 | 20 s | espera 1 candle |
| Muito agressivo | 0,18 | 0,40 | 10 s | espera 1 candle |
| Ultra agressivo | 0,12 | 0,30 | 3 s | livre no candle seguinte |

O nível muda só a sensibilidade. Nenhum nível muda tamanho de posição.

Por que demorava: (a) o Oráculo só falava em candle fechado, espera média de ~30 s; (b) neutros diluindo o consenso; (c) bloqueio de 2 candles; (d) uma mensagem por atualização empurrava a seguinte para o próximo candle. O cálculo em si nunca foi o gargalo: indicadores sobre 500 candles levam cerca de 6 ms e a decisão menos de 0,1 ms no computador de teste.

## 3. Inteligência dos especialistas: o que existe de fato

- **Memória estratégica.** Cada chamada direcional feita em candle fechado é conferida 5 candles depois contra o preço real (certa = andou mais que o custo). Guardada por especialista e por contexto de tendência; sobrevive ao reinício do aplicativo.
- **Especialização dinâmica.** Peso por contexto (tendência fraca, moderada, forte) medido no treino. Regra: só liga se melhorar a validação. **Não melhorou; está desligado.** A tabela fica no relatório.
- **Auditor.** Aponta, em cada leitura: excesso de confiança (concordância alta com chance histórica de ~50%), análises repetidas (4 ou mais leituras da mesma família no mesmo lado valem uma voz), divergências com o motivo do especialista que discorda, dados faltando e especialistas que perderam eficiência ao vivo.
- **Não feito:** reinterpretação contextual de cada indicador (por exemplo RSI alto em impulso). Os especialistas continuam com as regras da 5.2.

## 4. Resultados

Os números completos estão em `docs/scalp-lab-report.md` (seção 9, candles fechados, validação e teste) e `docs/oracle-rapid-lab.md` (dentro da vela, dados de 1 segundo). Resumo no fim deste arquivo, na seção 6.

## 5. Interface

Janela do Oráculo: faixa de comando, grade da operação (entrada, agora, alvo, distância, candles, stop), momentum, risco de reversão, força, resultado pelo preço, gráfico com entrada/alvo/stop, linha de latência, registro da sessão, auditor e histórico. Animação própria para compra, venda, saída, atenção e alvo alcançado; desligadas com "Animações: desligadas".

Configurações › Oráculo: nível de agressividade com a estatística medida daquele nível.

## 6. Resultados medidos (BTCUSDT real, custo de US$ 6,40 por operação)

### Candles fechados, teste fora da amostra (2026-S2, 155 dias)

| Nível | Operações/dia | Terminaram com ganho | Profit factor | Resultado médio por operação (1 BTC) | No lote 0,01 | Antes do custo |
|---|---|---|---|---|---|---|
| Referência 5.2 | 210 | 48,8% | 0,74 | −US$ 6,57 | −US$ 0,066 | −US$ 0,17 |
| Agressivo | 258 | 46,3% | 0,74 | −US$ 6,43 | −US$ 0,064 | −US$ 0,03 |
| Muito agressivo | 274 | 45,0% | 0,73 | −US$ 6,36 | −US$ 0,064 | +US$ 0,04 |
| Ultra agressivo | 287 | 43,4% | 0,72 | −US$ 6,54 | −US$ 0,065 | −US$ 0,14 |

### Dentro da vela, dados de 1 segundo (5 dias do período de teste, leituras a cada 10 s)

| Nível | Operações/dia | Terminaram com ganho | Profit factor | Resultado médio | Segundo médio da entrada | Entradas antes do fechamento | Antecipação sobre a Referência | Preço melhor que a Referência | Entradas que a Referência nunca confirmou (acerto) |
|---|---|---|---|---|---|---|---|---|---|
| Referência 5.2 | 269 | 46,9% | 0,77 | −US$ 7,82 | 60 | 0% | — | — | — |
| Agressivo | 440 | 45,4% | 0,76 | −US$ 7,91 | 46 | 57% | 45 s | US$ 23,56 | 841 (23,4%) |
| Muito agressivo | 557 | 42,6% | 0,76 | −US$ 6,97 | 38 | 73% | 64 s | US$ 37,04 | 1.400 (21,4%) |
| Ultra agressivo | 605 | 40,0% | 0,74 | −US$ 7,23 | 39 | 73% | 71 s | US$ 42,32 | 1.677 (19,2%) |

### O que isso prova e o que não prova

- **A demora foi resolvida.** O comando sai, em média, 45 a 71 segundos antes do que sairia esperando o fechamento, e quando a Referência também confirma a entrada o preço é US$ 24 a 42 melhor.
- **Isso não virou lucro.** A antecipação é paga pelas entradas que nunca se confirmam: só 19% a 23% delas terminam com ganho. No fim, todos os níveis perdem em média o valor do custo por operação: antes do custo o resultado é praticamente zero, ou seja, o lado escolhido não acerta mais do que o acaso.
- **Mais agressivo = mais operações, não mais acerto.** Do Agressivo ao Ultra o número de operações sobe e a parcela com ganho cai.
- **Conta prática.** No lote 0,01, cerca de US$ 0,065 de perda média por comando seguido. Seguir todos os comandos do nível Agressivo (258 a 440 por dia) custou, no histórico, de US$ 17 a US$ 35 por dia.
- **XAUUSD não foi medido.** Não há histórico de ouro no laboratório; para ele o Oráculo usa alvo técnico de 1 ATR e avisa que não há projeção.
- **Paper trading.** Cada operação do Oráculo ao vivo fica gravada no registro do aplicativo (`ORACLE_TRADE`, com nível, motivo de saída, segundo da entrada e resultado), e cada comando com a trilha de latência. Não há ainda resultado de paper trading ao vivo desta versão: ele começa a existir quando o aplicativo rodar.

Não verificado nesta versão: o aplicativo não foi executado em emulador nem em aparelho depois das mudanças (só compilação e 153 testes automáticos do motor); latência real no seu celular; consumo de bateria.
