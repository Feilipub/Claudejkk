# FRC Trader · BTC Signal 7.3 — central de scalping M1 com painéis flutuantes, 50 especialistas, 3 salas de operação e Oráculo de uma só voz

Painel flutuante para Android que fica por cima do MetaTrader e mostra COMPRA, VENDA, SAIA DA OPERAÇÃO, POSSÍVEL REVERSÃO ou AGUARDANDO. O app nunca envia ordens.

## BTC Signal 7.3.4 — salas com saída calculada por indicadores

- `RoomExit`: a operação aberta das salas é lida contra indicadores a cada atualização. Fecha no **alvo calculado** (banda de 2 desvios da média de 20, quando fica antes do alvo fixo) e **trava o lucro** quando o preço devolve 0,2 ATR depois de andar 0,4 ATR a favor. A janela mostra "SAÍDA CALC." (preço e tempo estimado), "TRAVA" e se os indicadores estão a favor ou contra.
- Medido em `docs/room-exit-lab.md`: de −3,59 para −3,12 por operação no teste, acerto de 39% para 42%, duração de 2,1 para 1,6 min. Melhora, sem pagar o custo. As regras "momento virou" e "corte antes do stop" pioraram e ficam desligadas.
- Entrada das salas confirmada em 1,5 s em vez de 3 s (não medido). Interruptor em Ajustes.

## Trader Tony 1.2.0 e BTC Signal 7.3.3 — Escritório do Tony (500 capangas scalpers M1)

- `TonyOffice`: 500 regras M1 diferentes (10 famílias × 50 parâmetros) votam em todo candle fechado; cada uma tem placar próprio conferido 3 candles depois, e placar negativo vai para o banco.
- **Perfil Contínuo agora entra sempre**: sem operação aberta, pega o lado do escritório no candle fechado (antes esperava a virada da convergência e ficava parado). Limite de perdas seguidas da Central de Risco passa a vir desligado.
- Medido em `docs/office-lab.md`: cerca de 300 entradas por dia, −3,7 a −4,8 por operação depois do custo; operar contra o escritório dá o mesmo. **Frequência, não lucro.**

## Trader Tony 1.1.0 e BTC Signal 7.3.2 — perfil Contínuo, janela flutuante própria e intro

- **Perfil Contínuo** (nos dois aplicativos): entradas o tempo todo. É o "Tony básico" do laboratório: entra a cada virada da convergência, alvo fixo de 2 ATR, stop de 1 ATR. Medido no teste: 198 entradas por dia, −3,25 ± 0,29 por operação depois do custo. É o perfil que mais perde por dia no teste; existe porque o usuário pediu entradas contínuas.
- **Trader Tony**: janela flutuante própria por cima da corretora (permissão "Sobrepor a outros apps", concedida só pelo usuário), intro de abertura, e a tela não fica mais por baixo das barras do sistema no Android 15.

## Trader Tony 1.0.0 — aplicativo independente (módulo `:tony`) e BTC Signal 7.3.1

- **Trader Tony virou um aplicativo próprio** (`tony.trader`, APK separado). Não precisa do BTC Signal instalado. Usa a mesma biblioteca de análise (`:engine`): 150 traders e seus revisores, mentes, máquinas, Oráculo e conselho, motor do Tony. Sete seções: HOME, LIVE, GRÁFICO, INTELIGÊNCIA, HISTÓRICO, PERFORMANCE, CONFIGURAÇÕES. Central de Risco, memória com detecção de degradação, banco local de auditoria, notificações por evento. Documentação: `docs/trader-tony-app.md`.
- XAUUSD no Trader Tony exige uma fonte de cotações configurada por você (endereço HTTPS com bid/ask). Sem ela, fica sem leitura.
- Não há IA externa; nenhuma ordem é enviada; o laboratório continua dizendo que o Tony **não paga o custo**.
- **BTC Signal 7.3.1**: a janela do Tony (e a do Oráculo) minimizada reabre com um toque; o aviso "SEM LEITURA… sem conexão" não fica mais preso na abertura quando os dados já estão chegando; o texto de espera informa a frequência medida de cada perfil.

## 7.3.0 — Trader Tony (segundo modo de operação), saída rápida do painel, intérpretes e profetas do Oráculo

Conferido em imagens geradas fora do aparelho, nos testes do motor e nos laboratórios; nada foi rodado em um telefone. Nenhuma estratégia paga o custo, o Tony incluído.

- **Dois modos, nunca juntos:** a tela inicial escolhe entre 1 · Operação normal e 2 · Trader Tony. No modo Tony, painel, especialistas, salas, Oráculo e robô continuam analisando e alimentam o Tony, mas não entregam entrada nem saída (ficam só no registro) e as janelas deles saem da tela; avisos de conexão, dados atrasados e spread continuam. A execução assistida fica desligada nesse modo. Voltar ao modo 1 não apaga nada.
- **Trader Tony (`TraderTony.kt`, `TonyFrame.kt`, `TonyBrain.kt`, `TonyVoice.kt`, `TonyJournal.kt`, `docs/tony-lab.md`):** operador independente, uma operação por vez, M1. Lê regime (9), momentum, estrutura e volume, seis playbooks, consenso próprio das 30 famílias das salas depois dos revisores mais o Oráculo como um grupo; recusa entrada atrasada; três alvos com a frequência medida ou "probabilidade indisponível"; saídas por alvo, stop, momentum, invalidação, tempo e custo. Falas originais de um banco fixo (não é IA; nenhum filme ou pessoa é citado); a personalidade não muda regra nenhuma. Nunca envia ordem. A posição é simulada por preço de referência, a menos que o usuário marque ENTREI / SAÍ DE VERDADE.
- **Janela do Tony:** preta e dourada, com avatar (foto CC0 de tubos de neon), estado, fala, entrada, três alvos, stop, resultado, tempo, força do movimento, radar da próxima oportunidade, fontes e discordâncias, diálogo, histórico do aparelho e o que o laboratório mediu. Configurações próprias na janela (ativo, perfil, som, vibração, intensidade, preços, alvos, estatísticas, transparência, desativar). Estado e diário são gravados e retomados depois de fechar o app. Tela "Histórico e desempenho do Tony".
- **O que foi medido do Tony (teste 2026-02-25 a 2026-12-02, custo US$ 6,40):** Moderado 1,1 op./dia, +0,22 ± 2,55 por operação (−6,50 com o stop pago no fechamento do candle); Agressivo 13,5 op./dia, −3,19 ± 1,19. **Não paga o custo.** Perde menos por dia que Oráculo e salas porque opera muito menos; por operação o Agressivo não se distingue das salas. O período de teste não era virgem. Entrada dentro do candle em formação não validada (desligada). XAUUSD, mentes e máquinas como peso: não medidos.
- **Saída rápida do painel (`PanelExit.kt`, `docs/panel-exit-lab.md`):** o painel só decidia a saída no fechamento do candle e pelo melhor fechamento; um pavio era invisível. Novas regras: devolução do lucro, velocidade contra em 60 s e pavio de rejeição, com aviso a 60% dos limites e bloqueio do mesmo lado por 3 candles. Medido: Agressivo −5,75 → −4,66 e Ultra −5,03 → −4,31 por operação; nenhum perfil passa a pagar o custo e a regra corta cedo demais em 44% a 60% dos casos. A saída rápida vem DESLIGADA (opção em Avisos); o aviso vem ligado no Agressivo e no Ultra. O preço e o resultado do painel agora usam o último negócio recebido, sem esperar a análise.
- **Oráculo:** sete intérpretes e cinco profetas (contagens do passado) na janela; o veto de custo/execução não foi adotado. **Salas:** dez máquinas analíticas; a intuição foi retirada das mentes (não ajudou).
- **Não verificado:** nada em aparelho; a troca de modo com a central ligada, a retomada do Tony depois de um reinício do sistema e os sons do Tony só foram exercitados em teste de motor e em imagem; XAUUSD no Tony depende da leitura da tela do MetaTrader e não tem medição.

## 7.2.0 — Comissão de 10 analistas: Oráculo refeito, mentes dos traders, Miami de verdade

Conferido em imagens geradas fora do aparelho e nos laboratórios; nada foi rodado em um telefone. Nenhuma estratégia paga o custo.

- **Comissão:** dez revisores (estatístico-chefe, price action, microestrutura, sinal e interface do Oráculo, mente do trader, regime, saídas, quant e execução manual) em `.claude/agents/comite-*.md`.
- **Janela do Oráculo:** os seis números da operação ficam fixos sob a faixa (entrada, alvo, stop, resultado, candles, alvo ÷ stop com o acerto necessário para empatar); o resto é uma coluna rolável com seções (porquê, gráfico, confiança, sessão, salas, histórico). Nenhum texto abaixo de 10 sp. A barra pequena diz o lado e a entrada na faixa. "Força" saiu; entra o histórico medido do nível.
- **Sinal do Oráculo (`docs/oracle-signal-lab.md`):** 38 alternativas medidas, nenhuma adotada. O ganho de alvo 3 ATR / stop 0,75 ATR some quando alvo e stop são pagos no fechamento do candle e aparece igual com as direções invertidas: é contabilidade de saída, não direção.
- **Custo do usuário:** o Oráculo usa o custo das Configurações nos filtros de custo e no resultado virtual. Fora de US$ 6,40, não medido.
- **Mentes dos traders e máquinas analíticas (`docs/minds-lab.md`):** cada um dos 150 traders tem percepção de estrutura, estado (observando, armando, pronto, na ideia, invalidado, parado), convicção, paciência, invalidação e um pensamento, e consulta as máquinas analíticas do seu estilo: dez instrumentos de medição sobre os mesmos candles de M1 (Estrutura, Níveis, Volatilidade, Custo, Impulso, Rejeição, Compressão, Volume, Relógio, Memória de contexto), que não são inteligência artificial. A intuição foi retirada porque não ajudou. No teste (stop exato, depois do custo): salas −4,10 por operação, mentes sem máquinas −2,72, mentes com máquinas −2,08 (diferença +0,64 ± 0,32; com stop no fechamento do candle +0,46 ± 0,36). Nada paga o custo; o teste já foi medido três vezes, então as mentes são informação e não definem alertas.
- **Miami:** tema Miami Neon nas janelas; fotos reais de licença livre (Ocean Drive à noite, palmeiras ao pôr do sol) no banner, na abertura e no fundo das telas; fontes Mr Dafoe, Tilt Neon e Righteous (OFL). Créditos nas Configurações e em `assets/licenses`. Nenhuma imagem de filme ou de jogo.
- **Não medido:** XAUUSD, candle em formação, atraso do toque manual.

## 7.1.3 — Design: revisão de operador de mesa

Só exibição. Conferido em imagens geradas fora do aparelho; nada foi rodado em um telefone.

- **Saída é laranja em todo lugar:** o FECHE da faixa das salas e o aviso de FECHE no Oráculo deixam de ser dourados; o stop aparece em laranja na faixa das salas, como no Oráculo.
- **O lado mantém a cor:** a faixa não troca o verde/vermelho por dourado nos últimos 10 s nem com dados atrasados (só a linha "DADOS ATRASADOS" fica dourada).
- **Faixa pequena do Oráculo:** mostra alvo e stop ("alvo … · stop … · 2 c"); o aviso das salas é a parte que encolhe, e os três botões ficam sempre na janela.
- **Faixa das salas mais baixa:** duas linhas quando só há duas; a terceira aparece quando existe.
- **Painel:** "Resultado bruto" vem antes da entrada (era a parte cortada) e usa o mesmo formato de número do cabeçalho; "Duração: sem base estatística" vira texto discreto em vez de um botão falso. "ANALISANDO" no Oráculo fica discreto.

## 7.1.2 — Design: tela das salas

Só exibição. Conferido em imagens geradas fora do aparelho; nada foi rodado em um telefone.

- **Linha de cada trader:** nome e voto na mesma linha, a regra embaixo na largura toda, depois "% de chamadas" e o assistente revisor. Antes o texto ficava espremido em uma coluna estreita.
- **Textos longos do laboratório recolhidos:** mostram as seis primeiras linhas e abrem com um toque ("Ler tudo"). O resultado medido vem primeiro, então continua visível com o cartão fechado; o das Super Salas ganhou uma frase de resumo no começo.

## 7.1.1 — Design: Oráculo e botões de escolha

Só exibição. Telas conferidas em imagens geradas fora do aparelho (dados de exemplo); nada foi rodado em um telefone.

- **Faixa do Oráculo:** cor sólida só para um comando novo (entre, saia); quando vira estado ("NA COMPRA · BUSCANDO ALVO") passa a vidro tingido, como a faixa das salas.
- **Cabeçalho do Oráculo:** o aviso das salas ocupa o lugar do nome, em vez de deixar "OR…".
- **Botões de escolha das telas do app:** o selecionado é dourado (verde e vermelho ficam para compra e venda); um rótulo longo encolhe em vez de quebrar cortado ("Ultra agressivo").

## 7.1.0 — Design da faixa das salas e saídas mais claras

Exibição e alertas; nenhum resultado de sinal muda. As telas foram desenhadas fora do aparelho (as classes reais do app, com dados de exemplo e fonte Roboto); nada foi rodado em um telefone.

- **Faixa das salas redesenhada** no mesmo estilo do painel e do Oráculo: vidro escuro tingido com a cor do lado, o lado e o tempo grandes na cor (verde, vermelho, laranja no FECHE), "SALAS:" pequeno, níveis em uma linha menor. A faixa passa a ter a largura do texto: antes ocupava 320 dp e cobria o eixo de preços.
- **Saídas** (auditoria de saídas da 7.0.5): um aviso de FECHE/SAIA não é apagado por outro aviso durante 10 s; saída em candle aberto aparece como "SAÍDA PROVÁVEL" com alerta de atenção (o alerta forte fica para a saída decidida no fechamento); alvo e stop dizem "MT5" ou "Binance" em todas as janelas; fechar e virar no mesmo instante aparece como "FECHE → SALAS: …" no Oráculo.
- **Não feito:** chave separada para "saída sempre toca"; checar stop e alvo antes da análise completa (muda o momento do alerta em relação ao que o laboratório mediu).

## 7.0.5 — Correção da 7.0.4 (auditoria de travamentos)

- **Defeito da 7.0.4 corrigido:** a faixa das salas não recebia dados (a chamada que a atualiza ficou dentro de um comentário) e ficaria em "AGUARDANDO DADOS". A 7.0.4 não foi distribuída.
- **Quem já usava o app mantém tamanhos e posições:** os tamanhos menores da 7.0.3 valem só para instalação nova e "restaurar padrão". Layouts salvos guardam tamanho e posição mesmo quando nunca alterados.
- **Especialistas:** o botão ⤢ não pula mais o tamanho cheio em telas de 360 dp.
- **Robô:** fechar o serviço também barra entradas na fila; um INICIAR antigo na fila não desfaz um PAUSAR ou emergência tocado depois.

## 7.0.4 — Uma voz só (auditoria de contradições) e PAUSAR imediato

Textos e exibição, mais uma trava do robô; nenhum resultado de sinal muda. Nada foi rodado em aparelho.

- **FECHE das salas aparece no Oráculo:** por 12 s o cabeçalho do Oráculo mostra "SALAS: FECHE A COMPRA/VENDA" em cor de aviso; a mesma cor quando as salas estão do outro lado da operação aberta.
- **Aviso com a origem certa:** a contagem dos especialistas chega ao painel como "Especialistas: …", não mais "Painel: …" (o painel podia estar em AGUARDAR).
- **O aviso mais novo é a primeira linha de avisos do painel**, não a que é cortada. "SINAL EM FORMAÇÃO" ficou mais curto: "(não confirmado)".
- **Super Salas no Oráculo:** com o consenso ponderado nos alertas, o bloco diz "definem os alertas das salas" em vez de "não é sinal".
- **Faixa das salas:** o motivo de um FECHE é desenhado menor para não perder o final; depois de já ter tido dados, a falta deles aparece como "DADOS ATRASADOS", não "AGUARDANDO DADOS".
- **Robô:** PAUSAR e emergência barram na hora uma entrada que ainda está na fila ou conferindo a tela. Um toque já enviado não é desfeito; fechar nunca é bloqueado.

## 7.0.3 — Menos tela coberta (auditoria de espaço)

Só exibição e disposição; nenhum resultado de sinal muda. Medidas estimadas pelo código e por uma captura de tela de 360 dp de largura; nada foi rodado em aparelho.

- **Primeira abertura menor:** painel 210×120, Oráculo em faixa 230×84, janela dos especialistas 280×340 abaixo da barra SELL / lote / BUY (a posição antiga estava em pixels, não em dp). Vale para instalação nova e "restaurar padrão" (desde a 7.0.5, quem já usava o app mantém o que tinha); o botão ⤢ volta aos tamanhos maiores.
- **Faixa das salas com altura fixa (3 linhas) no modo pequeno:** não cresce sozinha para cima de outra janela. Com dados atrasados, lado e tempo ficam na primeira linha. A linha de níveis com a origem ("MT5" ou "BINANCE") é desenhada menor para caber em uma linha.
- **Painel:** a linha de força usa a maior de três formas que cabe, em vez de terminar em "…". O tamanho do meio do ⤢ passa a 300×300 (era 360×400). Modo COMPACTO com no máximo 56 dp de altura.
- **Oráculo:** o ✕ só oculta a janela com toque longo (um toque avisa); no tamanho médio a faixa do comando fica em uma linha, para a linha do resultado aparecer; o bloco das Super Salas só é montado no tamanho cheio e avisa "DADOS ATRASADOS" no começo.
- **Tela das salas:** cada linha de trader mostra só "% de chamadas"; a legenda fica uma vez acima da lista.
- **Não feito:** ajustar a altura do painel ao conteúdo (o espaço vazio quando ele é redimensionado para um tamanho alto continua).

## 7.0.2 — Pendências da 7.0.1

- Os números das Super Salas na tela das salas (resultado do veto dos assistentes e datas dos períodos) passaram a ser lidos do arquivo gerado pelo laboratório.
- Com o consenso ponderado ligado nos alertas, a tela das salas avisa que o lado é o ponderado e as contagens são votos brutos.
- Posição inicial das janelas (só em instalação nova ou ao restaurar posições): faixa das salas e bolha dos especialistas começam abaixo da barra SELL / lote / BUY do MetaTrader; o painel principal desce para não ficar por baixo da faixa. Baseado na captura de tela do usuário; não conferido em outros tamanhos de tela.

## 7.0.1 — Auditoria das Super Salas

Um auditor leu a 7.0.0 (nada foi rodado em aparelho; os tempos abaixo são estimativas dele, não medições).
- **Os alertas não esperam mais as Super Salas.** Na 7.0.0 a revisão rodava antes de publicar cada atualização (estimativa: 0,5–3 ms por atualização e 20–100 ms na primeira). Agora roda depois dos alertas; só com o consenso ponderado ligado nos alertas ela precisa rodar antes.
- Candle em formação é revisado no máximo uma vez por segundo (antes, a cada mudança de preço, até 6 passagens pelas regras).
- O bloco do Oráculo não monta mais o texto de revisão de quase todos os pares a cada segundo, e um erro nele custa só o bloco.
- Se as Super Salas se desligarem por erro, a tela e o painel dizem isso em vez de "aguardando a primeira leitura".
- Desligadas, nada delas é carregado na partida. A memória do aparelho é gravada ao parar a central.
- Palavras: "CONFIRMADO/confirmada" virou "candle fechado" (o limite de 4 famílias não foi medido); "perde a validade abaixo de X" virou "nível mais próximo contra a compra: X"; o cartão chama-se "Auditoria das contagens".

**Não feito:** com o consenso ponderado ligado nos alertas, o motivo do alerta ainda mostra contagens brutas de votos ao lado do lado ponderado; o resultado "−4,32" do veto dos assistentes e as datas dos períodos estão escritos à mão na tela das salas.

## 7.0.0 — Super Salas: 150 assistentes revisores, consenso ponderado e auditoria

Pedido "Supreme Scalping Intelligence". Feito de verdade no motor e medido; **o laboratório não mostrou melhoria que pague o custo**, então as Super Salas entram como informação e revisão e os alertas continuam nas salas atuais por padrão. Nada foi rodado em aparelho.

**O que é (e o que não é)**
- Não há modelo de linguagem nem rede neural no aparelho. Cada um dos 150 traders (50 por sala) ganhou um **assistente revisor**: um revisor determinístico, com especialidade própria escolhida para o ponto cego daquele estilo (ex.: "Caça-armadilha" para rompimento, "Vigia da tendência forte" para RSI no extremo), que confere evidências que a regra do trader não usa (atraso, esticão, fluxo contrário, falta de espaço, armadilha, perpétuo contra, movimento pequeno demais para o custo) e consulta a memória daquele trader no contexto atual. Os 150 têm conjuntos de checagem diferentes entre si (testado).
- Memória por trader em 6 contextos (volatilidade × tendência/lateral): a base vem só do período de escolha; a memória do aparelho serve para mostrar e auditar e nunca muda pesos sozinha.
- Consenso: as 5 variantes de um estilo contam como uma opinião; peso por desempenho medido no contexto, limitado a 0,25–2,0.
- Auditoria de inteligência: estilos repetindo a mesma análise, assistentes que só concordam, traders abaixo do histórico, dados atrasados, tempo de avaliação.

**Medido** (`docs/super-rooms-lab.md`; BTC M1, teste fev–dez 2026, US$ por operação a 1 BTC, custo 6,40, mesmas saídas)

| Versão | Op./dia | Acerto líq. | Líquido | Antes do custo |
|---|---|---|---|---|
| Salas atuais | 238 | 37,9% | −4,10 | +2,30 |
| + assistentes vetando votos | 304 | 38,8% | −4,32 | +2,08 |
| + estilos correlacionados como uma opinião | 264 | 38,4% | −4,02 | +2,38 |
| + pesos por contexto (escolhida) | 224 | 39,3% | −3,78 | +2,62 |
| Tudo junto | 317 | 38,7% | −4,02 | +2,38 |

A escolhida ficou +0,32 acima das salas atuais: 1,2 erro padrão, não separável de acaso; em janelas sucessivas, acima em 2 de 4. O veto dos assistentes sozinho piorou. Entradas com o primeiro candle contra: 46–48% em todas. Nenhuma versão paga o custo. Velocidade no computador do laboratório: 85 µs por avaliação (383 µs com os textos); no celular não foi medida.

**No aplicativo**
- Tela das salas: relatório ponderado da sala, as 50 duplas (avatar desenhado, voto, veredito do assistente CONCORDA / DISCORDA / ATRASADO, peso, histórico no contexto), diálogo trader × assistente ao tocar, auditoria de inteligência e o cartão do que foi medido.
- Oráculo (só no tamanho completo): bloco "SUPER SALAS (informação, não é sinal)" com uma linha por sala, evidência mais forte, objeção, tempo de avaliação e estado dos dados. Os quatro comandos e as regras do Oráculo não mudaram.
- Faixa das salas expandida: "revisores: N de M votos do lado com ressalva".
- Configurações › Super Salas: liga/desliga tudo (volta ao comportamento anterior) e, desligado por padrão, "usar o consenso ponderado nos alertas" com os números acima ao lado.

**Limitações:** só BTCUSDT (XAUUSD sem histórico: não medido); candle em formação não medido; com o consenso ponderado ligado nos alertas, a faixa e a voz "Salas" do Oráculo podem citar lados diferentes sem operação aberta; a memória do aparelho pode perder até um minuto ao parar.

## 6.11.0 — Ciclo 11: primeira captura em aparelho, preço da corretora e segurança do robô

**Da captura de tela enviada pelo usuário (6.10.0 em aparelho, a única evidência real até aqui)**
- A corretora estava cerca de US$ 103 abaixo da Binance (51.712 contra 51.815), mais que a distância até o alvo. Todos os níveis do aplicativo são calculados no preço da Binance. Agora: com a leitura da tela do MetaTrader ligada, faixa das salas e Oráculo mostram alvo e stop no preço da corretora ("MT5"); sem a leitura, a faixa mostra a distância a partir do preço atual e o Oráculo mostra a distância do stop. **Não medido:** o laboratório inteiro usa preços da Binance; não se sabe se essa diferença é estável.
- O painel dizia AGUARDAR e o aviso "8 de 35 scalpers: COMPRE". O texto virou "8 de 35 especialistas rápidos em COMPRA (opinião, não é sinal)".
- Textos cortados encurtados ("SALAS: COMPRA 4:53"; linha de força do painel).
- Confirmado na captura: "FECHE A VENDA →" acima da nova entrada cabe em três linhas na faixa compacta.

**Robô (auditoria da 6.10.0; nada disso foi rodado em aparelho: só conta demo)**
- A posição do robô, o stop e o alvo são gravados antes do toque e sobrevivem a reinício. Ao voltar, o robô NÃO presume que a posição existe: fica pausado, AUTO desligado, em estado seguro, com o stop armado, até ler a posição de novo no MetaTrader. Se a lista estiver vazia, fecha com resultado desconhecido, nunca com a cotação de horas depois. O aviso do vigia passa a dizer "posição aberta sem stop".
- Ordem sem confirmação cuja posição aparece depois (toque atrasado) é adotada com o stop e o alvo da própria ordem, e o alarme repete a cada 20 s enquanto houver ordem sem confirmação.
- Binance fora do ar não cega mais o stop: sem referência confiável, o robô usa a cotação lida do MetaTrader e nunca um preço congelado.
- Com "Execução assistida" desligada o robô não abre nem reabre posição; AUTO é recusado.
- "Timeout" e "sem conexão" do MetaTrader são resultado desconhecido, não recusa (evita ordem duplicada).
- A tecla voltar não é mais pressionada quando o menu não foi identificado.
- Posição que sumiu da lista depois de um fechamento atrasado é registrada como fechada (preço aproximado), em vez de pedir fechamento manual de algo que não existe.
- Textos da tela do robô corrigidos onde tinham ficado falsos.

**Outros**
- Configurações › Avisos mostra o spread do BTC lido do MetaTrader, média por hora, ao lado de "Seu custo" (só com a leitura da tela ligada; só o spread).

**Não feito:** STOP do robô ainda espera na fila atrás de um toque em andamento (até ~20 s); posição inicial das janelas ainda pode cobrir os botões SELL/BUY do MetaTrader; medir no laboratório o efeito da diferença Binance × corretora.

## 6.10.0 — Ciclo 10: o robô depois de mudar de linha de execução

Um auditor tentou quebrar a mudança da 6.9.0 lendo o código (nada foi rodado em aparelho). Nenhuma regra de sinal mudou. **O modo Autônomo continua precisando de teste em conta demo.**

**Corrigido no robô**
- Desligar "Execução assistida" com posição aberta parava o stop do robô e tirava os botões da tela. Agora a posição aberta continua sendo acompanhada e a faixa do robô continua visível até fechar.
- Binance muda sem avisar: o robô continuava achando que estava conectado e, sem leitura do MetaTrader (sempre o caso na simulação), o stop nunca disparava sobre o preço congelado. Agora 10 s de silêncio contam como conexão perdida.
- FECHAR, APROVAR, STOP e os outros comandos passam pela mesma proteção de erro dos passos automáticos: uma falha vira estado seguro em vez de derrubar o aplicativo.
- Reinício rápido da central: o robô antigo não apaga mais os controles do novo nem deixa estado fantasma; nenhum passo roda depois de parado.
- Mudar um ajuste qualquer não joga mais fora o aquecimento do ouro (cerca de 80 min).
- Leitura da tela usa a hora da própria leitura: uma cotação lida uma vez não é mais carimbada como nova enquanto o robô está ocupado.
- Toque sem resposta em 3 s é tratado como "desconhecido" (o robô continua lendo a tela pelo resultado), não como "não executado".

**Outros**
- A faixa das salas para de redesenhar enquanto não está visível.
- Telas das salas e de moedas leem os números do arquivo gerado pelo laboratório; textos do nível do Oráculo dizem que o teste citado é de candles fechados e que o teste curto dentro do candle foi pior (−6,97 a −7,91).

**Não feito:** posição do robô não sobrevive a reinício do aplicativo; registrar o spread real por hora; conferir em aparelho se o texto da faixa compacta cabe em 4 linhas quando há FECHE + entrada + aviso de custo.

## 6.9.0 — Ciclo 9: saídas que não esperam o robô e uma só voz entre as janelas

Dois auditores leram a 6.8.0 (saídas e contradições entre telas). Nada foi rodado em aparelho; nenhuma regra de sinal mudou e nenhum resultado medido mudou.

**Saídas**
- O robô ganhou uma linha de execução própria. Um fechamento no MetaTrader dorme vários segundos (até cerca de 10 s por tentativa, três tentativas) e antes segurava todos os alertas de saída do aplicativo nesse tempo. Os candles chegam ao robô por uma caixa de "o mais recente vence", com a hora de chegada preservada. **Precisa de teste em conta demo: mexe em concorrência e não há como medir no laboratório.**
- FECHE das salas sempre deixa o texto no painel, mesmo com a faixa escondida (o painel e o Oráculo continuam mostrando a operação das salas). O som segue os interruptores.
- FECHE que chega junto com a entrada do lado oposto (o caso normal de stop) não some mais: a faixa mostra "FECHE A COMPRA →" por 12 s acima da nova operação, e o aviso do painel junta os dois.
- Saída por tempo com a conexão viva não diz mais "SEM DADOS" nem sai do placar; o placar não apaga depois de uma saída pelo relógio.
- O aviso de saída do robô já nasce com texto e diz o lado.

**Uma só voz**
- A faixa das salas, o comprimido do painel e a voz dizem quem fala: "SALAS: COMPRA · 0:42", "BTC · PAINEL COMPRA", "Oráculo: compra. Agora."
- Salas em operação no lado oposto ao painel viram aviso ("SALAS DO OUTRO LADO"), visível em todos os tamanhos.
- As frases do Oráculo sobre "pagar o custo" usam o Seu custo. O placar do Oráculo continua em 6,40 e agora diz isso.
- Três placares, três rótulos: Salas (desde que a central ligou, seu custo), Oráculo (sessão, 6,40), Estatísticas (só o painel principal).
- A faixa não mostra mais dois "alvos": a linha de contexto diz "Próximo nível acima/abaixo". A contagem da equipe é só das 150 regras, como no laboratório.
- Palavras que soavam como vantagem: "FORTE" virou "ATR ALTO"; "Confiança 30%" virou "Acerto medido 30%"; "chance histórica" virou "alvo antes do stop em X% do histórico (não é lucro depois do custo)"; saíram "guarda o lucro" e "Estou inteiro nessa".
- Com custo informado abaixo de 2,30 a faixa avisa: "positivo só no papel: depende de sair exatamente no stop".
- Estatísticas: 200 operações e 32,5% (estava 201 e 32%).

**Entrou na 6.10.0:** os números das telas das salas e de moedas passaram a ser lidos do arquivo gerado pelo laboratório; os textos do nível do Oráculo dizem que o teste citado é de candles fechados e que o teste curto dentro do candle (5 dias) foi pior, entre −6,97 e −7,91.

**Não feito:** posição do robô não sobrevive a reinício; registrar o spread real por hora.

## 6.8.0 — Ciclo 8: auditoria dos números da 6.7

Um auditor de números leu o laboratório e os textos da 6.7 (nada foi rodado em aparelho). A conta estava certa; o que mudou foi a forma de dizer e o que entra na soma.

**Corrigido**
- O teste do stop não era um "limite pessimista". Agora são dois cenários lado a lado (`docs/rooms-lab.md` §6): stop sempre no fechamento do candle que o tocou, bruto de +2,30 para −0,60; só quando o fechamento é pior, −2,23. Nenhum é limite: a saída real pode ser pior.
- A faixa das salas dizia "paga custo de até US$ 2,30", o que lia como vantagem para quem tem custo baixo. Agora mostra o bruto com stop exato, o bruto com stop no fechamento e a conta com o seu custo.
- Placar da sessão: operação fechada sem preço conhecido (sem dados ou com o aplicativo fechado) fica fora da soma e é contada à parte; valores com uma casa decimal.
- Horas: 02h, 03h, 15h e 16h passam de 3,00 nos dois períodos, mas o corte é fraco e nenhuma paga 6,40 (15h empata a 4,00). Não é filtro de horário.
- As 67 perdas seguidas são em boa parte efeito do custo: em mercado parado o alvo é menor que o custo e toda operação perde.
- O laboratório escolhia a duração no período de escolha, mas só guardava a combinação se ela aparecesse no teste; as rodadas de escolha agora não dependem do teste. Nenhum número mudou.

**No aplicativo**
- Com operação aberta, a faixa avisa "ALVO A US$ X: NÃO PAGA O SEU CUSTO" quando a distância até o alvo é menor que o custo informado. É só aritmética; nenhuma regra muda.
- "Seu custo" também aparece na tela das salas e na tela de moedas (BTC). Estatísticas e laboratório continuam em US$ 6,40, e o texto do ajuste diz isso.

**Não feito:** os mesmos itens da 6.7.0.

## 6.7.0 — Ciclo 7: custo, ponto de equilíbrio e placar da sessão

Revisão do gestor de risco (agente que leu o código e os relatórios; nada foi rodado em aparelho) e três medições novas no laboratório das salas (`docs/rooms-lab.md` §6, BTC M1, teste, US$ por operação a 1 BTC).

**Medido**
- Ponto de equilíbrio da máquina de alertas das salas: +2,30 antes do custo. Só deixa de perder com custo total abaixo disso; com 6,40 perde 4,10.
- Por hora do dia (UTC): bruto positivo nas 24 horas (0,85 a 4,29); nenhuma paga 6,40. Só 14h e 15h passam de 4,00 no teste; 14h deu 2,87 na seleção e 15h empata a 4,00 e perde a 6,40: não é evidência.
- Dia a dia com custo de 6,40: 89% dos dias no prejuízo; dia mediano −1.071; pior dia −3.670; 67 perdas seguidas na pior sequência.
- Stop realista: fechando no fechamento do candle que tocou o stop só quando ele é pior (16.039 de 66.762 operações), o bruto cai de +2,30 para −2,23; em todos os stops, para −0,60 (ver 6.8.0). O pequeno sinal depende de sair exatamente no stop.

**No aplicativo**
- Configurações › Avisos › "Seu custo": custo de uma operação a 1 BTC na sua corretora. Só é usado para mostrar resultados; nenhuma regra o lê.
- Faixa das salas: "paga custo de até US$ 2,30 por BTC se sair exato no stop (medido); o seu: US$ X" e o placar da sessão das salas (operações, bruto, custo, líquido e o equivalente no lote 0,01), marcado como virtual.
- Tela das salas: os números acima por extenso.

**Não feito:** registrar o spread real lido do MetaTrader por hora; placar único por fonte (salas, Oráculo, painel); reteste dos especialistas "Session Range Extremes" e "perpétuo na frente" só em mudanças de lado.

**Não verificado:** nada foi executado em aparelho. O placar da sessão é virtual: nenhuma ordem é enviada e o preço é o da Binance.

## 6.6.0 — Ciclo 6: auditoria de regressão das versões 6.2–6.5

Um auditor (agente de revisão que leu o código; nada foi rodado em aparelho) procurou erros criados pelas próprias correções recentes.

**Corrigido**
- Alarme falso "DADOS ATRASADOS com operação aberta" a cada reinício com operação das salas restaurada (o feed ainda não tinha recebido a primeira mensagem).
- Uma entrada cortada por uma saída era tocada de novo depois dela: a última coisa sentida depois de um SAIA podia ser "compra". Não é mais repetida.
- A frase do Oráculo podia ficar encurtada depois que sobrava espaço.
- Faixa das salas com dados atrasados: ALVO e STOP vêm antes do texto longo, para nunca serem a linha cortada.
- O aviso de notificação é pedido uma vez, não a cada abertura. Resposta ruim da Binance não impede mais a conexão nem cancela a consulta periódica.

**Novo (sobras das auditorias anteriores)**
- Interruptor "Salas: som e vibração de entrada e FECHE".
- Permissão de notificação pedida ao iniciar, com o motivo.
- Com o feed parado, a regra "sem dados" do Oráculo roda pelo relógio: aviso e, depois de 2 minutos, encerramento do acompanhamento com resultado desconhecido.

**Não feito (pedem medição ou aparelho):** tirar os toques do robô da thread de análise; proteger contra um candle fechado processado duas vezes numa corrida rara; posição inicial da faixa das salas em relação aos botões do MetaTrader.

**Não verificado:** nada foi executado em aparelho.

## 6.5.0 — Ciclo 5: uma só voz de verdade e primeiro minuto

Dois auditores (agentes de revisão que leram o código; nada foi rodado em aparelho) revisaram a 6.4.

**Uma só voz**
- Toda saída diz de quem é e de que lado: "Salas BTC: FECHE A VENDA · motivo", "Oráculo: …", "Painel: …". A faixa das salas mostra "FECHE A COMPRA/VENDA".
- A faixa do Oráculo só é comando enquanto é recente: depois de 10 s vira "NA COMPRA · estado" (antes ficava "ENTRE NO SCALP" a operação inteira) e "SAÍDA há N s" (antes "SAIA DO SCALP" por 90 s).
- O Oráculo não diz mais "uma só voz" nem "estou inteiro" quando as salas estão numa operação cuja leitura já mudou; e diz "Só Salas em COMPRA; o resto neutro" em vez de "ninguém tem convicção".
- Na saída, a manchete do Oráculo é o comando, não o placar. Com as salas operando contra, a linha curta começa com "SALAS CONTRA".
- Salas: "SALAS SEM ENTRADA · leitura: COMPRA (já usada)" no lugar de "VOCÊ ESTÁ FORA"; "SEM LADO" no lugar de "AGUARDE". Painel: "CARREGANDO" e "SEM LEITURA" no lugar de "AGUARDAR" quando não há dados.

**Primeiro minuto**
- As instruções de permissão e a notificação de parada usam o nome que aparece no telefone (BTC Signal).
- Ao iniciar: "Central ligada. Abra o MetaTrader: o painel fica por cima."
- Posições iniciais das janelas em dp, empilhadas sem se cobrir (faixa das salas, painel, Oráculo; ícone à direita). Vale para quem nunca arrastou as janelas.
- Criptomoedas abre no Bitcoin. Textos em português ("Simulação", "contratos em aberto") e caminhos de menu corrigidos.

**Não feito:** pedir a permissão de notificação com explicação antes; reordenar a tela de Configurações; interruptor próprio para os avisos das salas.

**Não verificado:** nada foi executado em aparelho; a disposição inicial é conta feita sobre o código.

## 6.4.0 — Ciclo 4: alertas com uma só forma, faixa das salas que cabe e segurança do robô

Três auditores (agentes de revisão que leram o código; nada foi rodado em aparelho) revisaram a 6.3.

**Alertas**
- Uma tabela única para painel, Oráculo e salas: COMPRA = 2 pulsos curtos, VENDA = 3 curtos, SAÍDA = 3 longos, aviso = 1 longo + 1 curto, dados/conexão = 1 longo, dados parados com operação aberta = 2 longos. A entrada das salas vibrava pela duração, não pelo lado.
- Uma entrada cortada por uma saída, ou que chega durante outra entrada do lado oposto, é tocada em seguida; depois de 2,5 s é descartada.
- "Entrada bloqueada" do Oráculo: no máximo uma vibração por minuto. Esconder a faixa das salas silencia os avisos dela.
- Rótulos: "SAIA DA OPERAÇÃO (saída do painel)" e "Oráculo: entradas, saídas e voz".

**Tela**
- Faixa das salas: lado e tempo numa linha, ALVO e STOP na outra (o STOP podia ser cortado); largura limitada; volta para dentro da tela ao girar; estatística em até duas linhas.
- Oráculo: a frase encurta em vez de sumir. Painel: o último aviso não é mais o primeiro texto a ser cortado.

**Robô (Autônomo) — só correções que o deixam mais cauteloso**
- Preço de saída desconhecido não entra mais na conta do dia (antes podia desligar o limite de perda diária).
- A posição só é dada como fechada depois de 3 leituras seguidas da aba de negociação sem ela; ao sumir, o AUTO desliga.
- Fechamento automático: só conta como falha a tentativa que tocou a tela; o botão FECHAR libera nova tentativa.
- Estado seguro não é mais apagado por uma reconexão; botão "CONFERI" para liberar depois de conferir a plataforma.
- Erro interno desliga o AUTO. O robô se recusa a tocar com leitura de tela velha (mais de 1,5 s), com mensagem de ordem já na tela ou com uma janela do próprio app por cima do botão.
- Confirmação só por mensagem é rotulada "posição não lida" e não conta para liberar a conta real.
- Configuração travada com posição aberta. Posição do robô em apuros (fechamento falhou, estado seguro) vibra como SAÍDA a cada 20 s.
- Textos corrigidos: no Copiloto o robô também fecha no stop/alvo pela tela.

**Medido**
- O plano da equipe mostrado na tela Criptomoedas (alvo 2 ATR, stop 1 ATR, virada ou 5 min; BTC M1, teste): 59.384 sinais, 33,9% no lucro, −US$ 4,43 por operação a 1 BTC; antes do custo +US$ 1,97. Continua perdendo depois do spread (`docs/rooms-lab.md` §4).

**Não feito:** a posição do robô ainda não sobrevive a reinício do aplicativo; o limite de repetição de entradas (60 s) foi mantido como estava, porque é comportamento testado.

**Não verificado:** nada foi executado em aparelho. O modo robô nunca foi testado no MetaTrader real.

## 6.3.0 — Ciclo 3: correções da 6.2 e números conferidos

Dois auditores (agentes de revisão que leram o código; nada foi rodado em aparelho) revisaram a 6.2.

**Falhas da 6.2 corrigidas**
- A vibração de uma ENTRADA logo depois de um FECHE (ou de um SAIA do Oráculo) era engolida: agora é tocada quando a vibração da saída termina.
- A saída normal por tempo aparecia como "SEM DADOS" mesmo com dados chegando: o texto agora só diz isso quando o feed está parado.
- A faixa das salas mostrava "AGUARDANDO DADOS" em vez do FECHE quando o fechamento vinha do relógio.
- Depois de reiniciar com uma operação já vencida, a operação seguinte podia receber um STOP/ALVO falso: corrigido.

**Saída**
- Feed parado com operação aberta: um aviso com vibração ("DADOS ATRASADOS com operação aberta: gerencie pela corretora").
- Um segundo SAIA DA OPERAÇÃO dentro de 1 minuto não é mais descartado.
- Leitura do candle e do "fechado" feita num só passo; chamadas REST com limite de tempo, para não travar a reconexão.
- O ouro não apaga mais as máximas/mínimas guardadas do BTC.

**Números na tela**
- Scalp do BTC na tela Criptomoedas: citava −US$ 4 (outra estratégia); o medido para a virada da equipe é de −US$ 5,0 a −US$ 5,6 por operação a 1 BTC. Alvo e stop daquela tela não foram medidos, e isso agora está escrito.
- Swing: o candle em formação que toca o stop ou o alvo encerra o plano, como no laboratório; "até o alvo" é medido do preço, não da entrada antiga; planos de até 60 candles cabem na janela (264 candles).
- Linha "Medido": M1/H1/H4/D1 por extenso, parcelas "saíram no alvo / no stop" sem ambiguidade, e os dois custos (US$ 6,40 por BTC × 0,20%) identificados.
- Faixa das salas: a estatística é rotulada como "só pelo tempo, sem alvo/stop", ao lado do resultado real com alvo/stop (38%, −US$ 4,10).
- Salas: 36% → 38% (número da variante em uso). Tela inicial: "nenhuma estratégia mostrou vantagem depois do custo" no lugar de "todas perdem".
- Oráculo: a frase "quem entra agora entra atrasado" virou "entrar depois do esticão não foi medido".

**Estabilidade**
- Sair da tela Criptomoedas logo depois de trocar de moeda podia derrubar o aplicativo: corrigido.
- Erro na análise não derruba mais o painel em silêncio: é registrado e aparece como "ERRO DE ANÁLISE".
- O aviso "parou" não dispara mais com o painel vivo e sem dados; se disparar e o painel voltar, o aviso some e um novo encerramento é avisado de novo.
- Nenhum alerta vibra depois de Parar. Animações limitadas a 10–20 quadros por segundo (menos bateria). Reconexão não deixa conexão antiga aberta.

**Não feito:** medir a equipe com alvo/stop de 2/1 ATR no M1 e publicar negócios no primeiro segundo do minuto (ambos mudam o momento em que as regras são avaliadas: pedem laboratório). O Oráculo ainda não é avisado por conta própria quando o feed morre.

**Não verificado:** nada foi executado em aparelho.

## 6.2.0 — Ciclo 2: primeiro minuto, velocidade da saída e tela Criptomoedas

Três auditores (agentes de revisão que leram o código; nada foi rodado em aparelho) revisaram a 6.1. Corrigido:

**Saída mais rápida** (as regras não mudaram; muda só o instante em que são avisadas)
- A saída por tempo das salas é conferida no segundo em que vence, mesmo com o preço parado (antes esperava a próxima mudança de preço: até ~2 s).
- Uma saída nunca mais espera outra saída terminar de vibrar: toca na hora (antes até ~2,3 s de fila quando painel, Oráculo e salas saíam juntos).
- O registro em arquivo saiu do caminho do alerta (escrita em segundo plano; o corte do arquivo agora é por tamanho e não regrava tudo a cada evento).
- Negócio que chega dentro da janela de 150 ms é analisado quando a janela acaba, sem esperar o próximo.
- FECHE + nova ENTRADA: os dois textos aparecem juntos; só a vibração da entrada espera a do FECHE.
- Um único redesenho para vários alertas no mesmo instante.

**Criptomoedas / swing**
- O plano do swing é o que o laboratório mediu: preso ao candle da virada da equipe, com hora da virada, idade em candles, preço ao vivo e distância em % até stop e alvo.
- Plano que já bateu stop, alvo ou passou de 60 candles aparece como TERMINADO, sem níveis para seguir.
- Linha "Medido" por moeda e tempo gráfico, com quantas operações saíram no alvo e no stop.
- Alinhamento H1/H4/D1 com o aviso de que não foi medido; leitura antiga marcada com *.
- Só 3 candles por consulta depois da primeira carga; troca de moeda refaz o pedido na hora.

**Primeiro minuto**
- Botão de iniciar no topo da tela inicial; botão para a lista de otimização de bateria do sistema; aviso quando falta a permissão de sobreposição.
- Faixa das salas com texto escuro sobre dourado; contornos mais discretos; rótulos de tema curtos.

**Não verificado:** nada foi executado em aparelho. Os ganhos de tempo são lidos do código, não medidos. O sinal continua perdendo depois do custo em todas as medições (`docs/`).

## 6.1.0 — Ciclo 1 de melhoria contínua: auditoria da 6.0 (33 críticas)

Três auditores leram o código novo da 6.0. Corrigido:

- **Saídas**: o relógio das salas roda mesmo com a conexão caída (o FECHE por tempo é avisado); operação restaurada depois de um reinício é julgada pelos candles desde a entrada, stop primeiro, e se o tempo já acabou o aviso diz "resultado desconhecido" em vez de inventar alvo; mudar uma configuração não apaga mais a operação que o Oráculo acompanha; o Oráculo encerra o acompanhamento depois de 2 minutos sem dados; negócios durante a reconexão não são descartados; um FECHE nunca é engolido por outro alerta (toca logo em seguida).
- **Voz do Oráculo**: saída e entrada no mesmo instante viram uma frase só ("Fecha a compra e vira: VENDA…"); "uma só voz" só com todas as partes do mesmo lado; dentro da operação o veredito é contado pelo lado da operação; "estamos na frente" só depois de pagar o custo; sem números que mudam nas frases; não promete chamar entrada que o motor já descartou; fala curta ("Compra. Agora.", "Sai. Stop."), respeita o modo silencioso e o som desligado.
- **Aviso de parada**: "Parar" não mostra mais o cartão de parada; o aviso não aparece ao religar; texto neutro ("parou sem você mandar"), com data; painel travado também é avisado; "restaurar padrão" não desliga o vigia.
- **Bateria**: o banner só anima quando está na tela.

Medido neste ciclo: o swing D1 positivo não é vantagem do sinal (`docs/coins-lab.md`); nenhuma faixa de volatilidade paga o custo no scalp (`docs/rooms-lab.md`). Nada foi executado em aparelho.

## 6.0.0 — Oráculo de uma só voz, pendências da auditoria e visual Miami noir

- **Oráculo, uma só voz** (`OracleMind.kt`): especialistas, leitura rápida, motor de sinais, salas e equipe são contados como partes de uma mente. Ele fala em frases de gente ("Agora. Entra na COMPRA a…", "Está contra a gente…", "Alvo batido. Sai agora…"), mostra as partes e, se ligado, fala em voz alta pelo sintetizador do telefone. As frases são montadas por regras fixas a partir da leitura: não há modelo de linguagem e nenhum número é inventado.
- **Núcleo próprio** (`OracleWisdom`): três regras sobre o próprio comportamento (contra as salas, serrote, perdas seguidas). Medidas no laboratório: nenhuma melhorou a validação por margem real, então **nenhuma veta entrada**; ficam como observação dita pelo Oráculo. Tabela em `docs/scalp-lab-report.md`, seção "Núcleo do Oráculo".
- **Pendências da auditoria 5.9, todas feitas**: etiqueta "SALA EM OPERAÇÃO" no painel e no Oráculo; máxima e mínima dos negócios entre duas atualizações (alvo/stop tocados por um instante contam); aviso quando o sistema encerra o painel (notificação por alarme a cada ~3 min e cartão na tela inicial; o painel nunca é religado sozinho); a operação das salas sobrevive a reinício; outras moedas e swing H1/H4/D1 medidos em `docs/coins-lab.md`.
- **Visual**: tema "Miami noir (FRC)" em todo o aplicativo e nas janelas (preto, ouro, vermelho), banner novo na tela inicial, abertura com globo dourado e néon; a abertura aparece sempre uma vez depois de cada atualização. Desenho original: nenhuma imagem, personagem ou fala de filme é reproduzida.

Não verificado: nada foi executado em aparelho. A voz depende de o telefone ter voz em português instalada.

## 5.9.0 — Auditoria dos 15 traders e correções

Quinze revisores (os cinco traders e dez auditores novos em `.claude/agents/auditor-*.md`) leram o código; o relatório e o que foi feito com cada crítica estão em [`docs/audit-5.9.md`](docs/audit-5.9.md). Medido no laboratório: deixar de fechar na virada das salas levou a expectativa de −4,43 para −4,10 por operação (adotado); reentrar no mesmo lado piorou (rejeitado). O resto são correções de alerta, de clareza, de estabilidade e do robô.

## 5.8.0 — Abertura FRC Trader e swing trade com três tempos gráficos

Abertura nova "FRC TRADER" (cena original estilo Miami anos 80: pôr do sol listrado, palmeiras, moldura art-déco dourada). Swing trade: seletor H1/H4/D1, alinhamento dos três tempos, bloco "para onde o preço está indo" (vantagem dos votos, eficiência do movimento, distância ao alvo, ritmo estimado, faixa do próximo candle) e escada animada de níveis com preço, alvo, stop, resistências e suportes. Sem medição nova: o swing continua sem vantagem demonstrada (`docs/rooms-lab.md` §5).

## 5.7.0 — Saída por alvo/stop medida, criptomoedas em dois modos e cockpit animado

As instruções das salas ganharam alvo (2 ATR) e stop (1 ATR), escolhidos no período de escolha entre oito variantes: no teste a perda média caiu de −5,16 para −4,43 por operação (continua negativa; `docs/rooms-lab.md` §2). O selo de volatilidade alta foi testado e ficou desligado. Criptomoedas: modo de operação em destaque (SCALP M1, SWING TRADE ou OS DOIS), cada um com entrada, alvo, stop e saída. Visual: radar animado (HudView) nas telas de salas e criptomoedas, barra de contagem e moldura pulsante na faixa flutuante.

## 5.6.0 — Equipe, alvo/reversão, criptomoedas e swing

Voto único da equipe (50 especialistas + 150 traders, vantagem de 4 votos: lado em 93% das leituras), linha de leitura do mercado ("O preço está buscando o alvo…", "Mercado preparando reversão…") com níveis reais, preço publicado a cada 150 ms, FECHE por virada só depois de 10 s de confirmação, e a tela Criptomoedas (8 moedas da Binance, scalp M1 e swing H1 com entrada, stop e saída). Medição em [`docs/rooms-lab.md`](docs/rooms-lab.md) §4–5: a equipe continua negativa depois do custo e o swing não mostrou vantagem; as outras moedas não têm medição.

## 5.5.0 — Salas de operação

Três salas (Impulso, Reversão, Tendência) com 50 traders cada: 150 agentes de regras fixas, votando sobre os candles reais. As salas dão instruções com relógio — COMPRA/VENDA — SCALP RÁPIDO (1 MIN), FAÇA 2 MINUTOS DE SCALP, SCALP LONGO — 5 MINUTOS, FECHE A OPERAÇÃO — numa faixa flutuante própria, e a leitura delas segue junto com cada entrada do Oráculo. Tela "Salas de operação" com cada trader, regra, voto ao vivo e acerto medido. Medição em [`docs/rooms-lab.md`](docs/rooms-lab.md) e resumo em [`docs/btc-signal-5.5.md`](docs/btc-signal-5.5.md): 36% de acerto e −US$ 5,16 por operação depois do custo (teste fora da amostra); +US$ 1,24 antes do custo.

## 5.4.0 — 50 especialistas, preço negócio a negócio e modo Autônomo de volta

Dez especialistas novos (41–50), leitura do preço a cada negócio (`@aggTrade`) e o modo Autônomo reativado a pedido do usuário, com fechamento pela própria tela do MetaTrader 5. Medições e limites em [`docs/btc-signal-5.4.md`](docs/btc-signal-5.4.md). Resumo honesto: os especialistas novos não deram vantagem (o Oráculo continua negativo depois do custo) e o fechamento automático no MetaTrader não foi testado em aparelho real.

## Oráculo Supreme (5.3.0)

O Oráculo passa a dar quatro comandos reais do motor de decisão: ENTRE NO SCALP — COMPRA, ENTRE NO SCALP — VENDA, SAIA DO SCALP e ATENÇÃO, com alvo, stop técnico, acompanhamento da operação e trilha de latência. Decide dentro da vela em três níveis de agressividade. Medido fora da amostra: os comandos saem 45–71 s mais cedo, mas nenhum nível tem resultado positivo depois do custo (profit factor 0,72–0,77). Detalhes e a revisão dos cinco agentes em `docs/btc-signal-5.3.md`.

## Oráculo (5.2.1)

Terceira janela flutuante: porta-voz dos 50 especialistas, com consenso por famílias, projeção de preço (alvo, zona, invalidação, tempo, chance histórica) e mensagens curtas. 15 especialistas novos de scalping. A projeção é calibrada fora da amostra e equivale a 50%: não prevê direção. Relatório: `docs/btc-signal-oraculo.md`.

## O que há na versão 5.2

Vistoria por cinco agentes traders (`.claude/agents/scalper-*.md`): 20 bugs corrigidos e a lista do que falta em `docs/btc-signal-5.2.md`.

## O que há na versão 5.1

Relatório com a comparação antes/depois: `docs/btc-signal-5.1.md`; números do laboratório em `docs/scalp-lab-report.md`.

- **Três perfis de scalping** (`ScalpProfiles` em `Scalp.kt`): Conservador, Agressivo e Ultra agressivo, com 13 ajustes manuais por perfil e cinco tipos de entrada (consenso, rompimento antecipado, impulso, retração em microtendência, reversão rápida). Confirmação intrabar no Ultra (só ao vivo).
- **25 especialistas**: os 15 de análise e **10 scalpers de período curto** (EMA 2/5, RSI(2), estocástico(3), aceleração, micro-rompimento, VWAP(5), pavio, fluxo(2), expansão, sequência). Cada scalper envia uma mensagem pronta: ENTRE, MANTENHA, AJUSTE O STOP (com preço), ADICIONE UM LOTE (só com a operação no lucro), CUIDADO ou SAIA DA OPERAÇÃO.
- **Janelas livres**: painel de sinal e janela dos especialistas com arrastar, redimensionar pelo canto, minimizar, tamanhos rápidos e tamanho padrão; tudo salvo.
- **Visual novo** nas duas janelas, quatro temas, intensidade de animação, gráficos auxiliares; os elementos gráficos seguem os dados reais.
- **Resultado medido**: os perfis agressivos dão muito mais sinais, e nenhum deu lucro depois do spread. Nada foi executado em aparelho.

## O que há na versão 5.0

Revisão geral pedida pelo dono do projeto: saem os robôs autônomos, entra um núcleo de scalping.
Relatório técnico completo em `docs/btc-signal-5.0.md`; números do laboratório em `docs/scalp-lab-report.md`.

- **Scalping Engine** (`Scalp.kt`, `ScalpDesk.kt`): COMPRA / VENDA / AGUARDAR e o alerta SAIA DA OPERAÇÃO, força 0–100, nota A+/A/B/C/INVÁLIDO, confiança calibrada, motivo, fatores a favor e contra, duração estimada em candles.
- **Especialistas** (`Specialists.kt`): 15 analistas que só opinam, com linha do tempo de opinião.
- **Central flutuante**: painel principal personalizável, segundo ícone e janela dos especialistas, 14 tipos de aviso (`Alerts.kt`), introdução de abertura, configurações centralizadas.
- **Resultado medido**: nenhuma configuração de scalping deu lucro depois do spread nos dados reais. O aplicativo mostra isso.

## O que há na versão 4.0

- **15 especialistas** independentes (tendência, momentum, fluxo, liquidez, price action, reversão, volatilidade, volume, rompimento, microestrutura, BTC, ouro, risco com veto, saída, estrategista) e a tela **Trading War Room**.
- **Robô** com três modos (Observador, Copiloto, Autônomo), proteção de capital obrigatória, parada de emergência e **paper trading** como ponto de partida.
- **BTCUSDT** (Binance) e **XAUUSD** (cotação lida da tela da corretora).
- **Leitura de tela** do MetaTrader 4/5 com acessibilidade restrita e OCR no aparelho.
- Resultado medido, limites e o que não foi verificado: `docs/robot-4.0.md` e `docs/council-backtest-report.md`. Resumo honesto: como scalper o conselho perde depois do custo; a configuração escolhida opera ~1,8 vez por dia com fator de lucro 1,14 fora da amostra; a execução pela tela nunca foi testada em aparelho e fica limitada ao modo Copiloto.

## O que há na versão 3.0

- **86 indicadores M1** (36 originais + 50 novos) em 10 grupos: tendência, momentum, volatilidade, volume, livro de ofertas, fluxo de negócios, candles, estrutura de preço, reversão à média, derivativos. Lista e fórmulas: `engine/src/main/kotlin/btc/engine/Indicators.kt`.
- **Dados reais**: velas, número de negócios e volume taker (Binance spot); livro de ofertas de 5 níveis; futuros USDT-M (mark/index, liquidações, vela do perpétuo, open interest). Fonte que não entrega = indicador "indisponível", fora da conta, pesos redistribuídos. Nada é simulado.
- **Consenso de 86**: voto +1/−1/0, peso por grupo, indicadores correlacionados contam como um voto (`Clusters.kt`, gerado do treino), consenso bruto, ponderado, por grupo e por fonte, conflitos, estabilidade e nota de qualidade 0–100.
- **Entrada com 10 verificações** simultâneas (direção, momentum, volume, fluxo, estrutura, volatilidade, liquidez, candle, falso rompimento, condições de entrada). Nota A+/A/B/C pelo número de falhas.
- **Saída em dois níveis**: ATENÇÃO (risco 50) e SAIA DA OPERAÇÃO (risco 75). Nenhum inverte a posição.
- **Inteligência temporal**: SINAL EM FORMAÇÃO durante o candle, CONFIRMADO NO FECHAMENTO ou INVALIDADO. Decisão só no fechamento do M1; o risco é avaliado em tempo real.
- **Tela dos 86 indicadores**: valor, voto, peso, disponibilidade e última atualização de cada um.

## Resultado real (detalhes em `docs/backtest-report.md`)

Teste fora da amostra, jul–dez/2026, custo US$ 6,40 por operação por 1 BTC:

| | Operações | Acerto | Profit factor | Líquido |
|---|---|---|---|---|
| 86 indicadores, configuração validada | 98 (0,6/dia) | 45,9% | 1,34 | +US$ 16.595 |
| 36 indicadores, configuração validada | 342 (2,2/dia) | 44,4% | 1,12 | +US$ 11.862 |
| 86 indicadores em frequência de scalping | 3.931 (25/dia) | 34,6% | 0,89 | −US$ 36.657 |

A configuração validada opera pouco e segura posições por cerca de 38 horas; em 2025 ela perdeu US$ 21.579. A amostra é pequena e o resultado não é garantia. Nove indicadores (livro, open interest, liquidações, prêmio) só existem ao vivo e nunca passaram por backtest. O app não foi testado em um celular real.

## Arquitetura
- `engine/` (Kotlin puro, testável no JVM, usado pelo app e pelo backtest):
  - `Indicators.kt` — os 86 indicadores M1 (valor + voto), grupo e fonte de dados de cada um.
  - `Clusters.kt` — conjuntos de indicadores correlacionados (gerado por `Backtest calibrate`).
  - `Features.kt` — votos, disponibilidade e contexto sem dados futuros (ADX, ATR, percentis, topos/fundos confirmados, divergências, rompimentos falsos).
  - `Intelligence.kt` — regime de mercado, detector de lateralidade, consenso de 86, entrada com 10 verificações, reversão, saída (risco 0–100), gestão de posição.
  - `SignalEngine.kt` — `Decider` (decisor único) e `LiveEngine` (fases do candle, linhas do painel de 86).
  - `Micro.kt` — agregados por minuto do livro de ofertas e dos futuros.
  - `CandleBook.kt`, `BinanceFeed.kt` — velas, livro e futuros ao vivo; reconexão, latência, dados atrasados.
  - `EngineConfig.kt` — todos os parâmetros; os padrões são os validados.
  - `Backtest.kt` — comparativo 36 × 86, treino 2025 / validação 2026-S1 / teste 2026-S2, walk-forward → `docs/backtest-report.md`.
- `app/` — painel flutuante, tela inicial, tela dos 86 indicadores, estatísticas, registro local dos sinais simulados.

## Comandos
```
./gradlew :engine:test                       # 54 testes
LIVE_SMOKE=1 ./gradlew :engine:test --tests 'btc.engine.LiveSmokeTest' -i   # conferência com a Binance real
./gradlew :engine:installDist
engine/build/install/engine/bin/engine calibrate dados.csv engine/src/main/kotlin/btc/engine/Clusters.kt
engine/build/install/engine/bin/engine run dados.csv docs/backtest-report.md 6.4
./gradlew :app:assembleRelease               # exige Android SDK (o CI gera o APK)
```
CSV: `datetime(ms),open,high,low,close,volume,trades,takerBuy,perpClose`.
