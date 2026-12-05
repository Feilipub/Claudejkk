# Trader Tony — aplicativo independente (1.1.0)

"TRADER TONY — THE SCALPING MASTER". Aplicativo Android próprio (`tony.trader`), instalado ao lado do BTC Signal ou sozinho.
Não precisa do BTC Signal instalado nem aberto, não usa janela flutuante dele e não conversa com ele.

## 1. Auditoria do projeto original: o que foi reaproveitado

| Do BTC Signal | Onde vive | Uso no Trader Tony |
|---|---|---|
| 3 salas × 50 traders (`Rooms`) | `:engine` | lidas a cada candle; evidência do Tony |
| Revisor próprio de cada trader, pesos medidos (`SuperRooms`, `TraderMemory`) | `:engine` | idem; objeções aparecem em INTELIGÊNCIA |
| 150 mentes e máquinas analíticas (`TraderMinds`) | `:engine` | registradas na decisão com peso zero (valor não medido) |
| Oráculo, intérpretes e profetas (`OracleDesk`, `OracleCouncil`) | `:engine` | um grupo entre os do consenso; Tony pode discordar |
| Motor do Tony, playbooks, alvos 1/2/3, saída, voz, diário (`TraderTony`, `TonyBrain`, `TonyVoice`, `TonyJournal`) | `:engine` | núcleo |
| Fonte Binance com reconexão e dados atrasados (`BinanceFeed`) | `:engine` | BTCUSDT |
| Candles a partir de cotações (`QuoteCandles`) | `:engine` | XAUUSD |
| Laboratório/backtest (`TonyLab`, `TonyStats`) | `:engine` | números mostrados em PERFORMANCE |

Não reaproveitado, de propósito: janelas flutuantes, leitura de tela do MT5 (acessibilidade), modo Autônomo, tela de criptomoedas —
pertencem ao BTC Signal e continuam nele. Nada foi removido do BTC Signal.

Novo neste aplicativo: `TonyCore` (orquestra a rede inteira em um passo, testado em `TonyCoreTest`), `TonyRisk` (Central de Risco),
`TonyMemory` (observações e degradação), serviço próprio, banco local, fonte configurável de XAUUSD e a interface de 7 seções.

## 2. Arquitetura

```
:engine (Kotlin puro, testável na JVM)  ←  :app  (BTC Signal)
                                        ←  :tony (Trader Tony)   — nenhuma dependência entre :app e :tony
```

- `TonyService`: serviço em primeiro plano; uma thread de análise, uma de cotações do ouro. Publica o estado em `TonyHub`.
- `MainActivity`: HOME · LIVE · GRÁFICO · INTELIGÊNCIA · HISTÓRICO · PERFORMANCE · CONFIGURAÇÕES. Só lê `TonyHub`.
- Persistência: `SharedPreferences` (configuração, operação aberta, diário) e SQLite `TonyDb` (mensagens, operações, eventos — auditoria).
- Estado mostrado: PARADO, ONLINE, ANALISANDO, AGUARDANDO OPORTUNIDADE, ACOMPANHANDO OPERAÇÃO, CONEXÃO INSTÁVEL, PAUSADO.
  Com o serviço parado a tela diz PARADO; se ele morreu sem você mandar, a tela avisa.
- Reinício: a operação aberta é restaurada e conferida contra os candles que passaram; um candle já analisado não gera mensagem nem entrada de novo.

## 3. Decisão

Só M1. A cada candle fechado: dados íntegros? → salas → revisores → mentes → Oráculo e conselho → evidências → Central de Risco (veto) →
`TraderTony` (regime, momentum, playbooks, ranking, entrada EARLY/PRECISION/CONFIRMED, alvos 1/2/3, stop, invalidação, saída).
Uma operação por vez. Nenhuma unanimidade é exigida; as salas e o Oráculo informam, não mandam.
Todo o núcleo é matemático e roda no aparelho: **não existe IA externa nesta versão** e nenhuma é simulada; as falas vêm de um banco fixo de frases originais.

## 4. Central de Risco

Limite de perda do dia, de operações por sessão, de perdas seguidas, risco máximo por operação, spread máximo, pausa após volatilidade
anormal, pausa manual, bloqueio fixo com dados atrasados/desconectados. Valem para os dois perfis. Só suspendem novas entradas.
**Nenhuma ordem é enviada**: o aplicativo não tem acesso à corretora. Operações são simuladas por preço de referência; REAL é só o que você marca.

## 5. Dependências externas

| Função | Depende de | Situação |
|---|---|---|
| BTCUSDT | API pública da Binance (WebSocket + REST), sem chave | embutido |
| XAUUSD | um endereço HTTPS seu que devolva JSON com bid e ask (corretora/provedor), chave opcional em cabeçalho | **você configura**; sem isso o ouro fica sem leitura e sem entradas. Nunca usa preço de outro ativo |
| IA de raciocínio | — | não usada |
| Servidor próprio | — | não há |

## 6. O que foi medido e o que não foi

- Laboratório (BTCUSDT, candles fechados, custo US$ 6,40 por 1 BTC): Moderado 1,1 operação/dia, +0,22 ± 2,55 por operação (−6,50 com o stop pago
  no fechamento do candle); Agressivo 13,5/dia, −3,19 ± 1,19 (−9,11). **O Tony não paga o custo; não há evidência de lucro.**
- Entradas dentro do candle em formação: não validadas, desligadas.
- XAUUSD: não medido; modelo neutro, sem frequência de alvo.
- `TonyMemory` observa e avisa; não altera parâmetros. Os parâmetros vêm do arquivo gerado pelo laboratório (`TonyStats`), versionado no git — voltar atrás é voltar o arquivo.
- Paper trading = o diário deste aplicativo. Nada aqui foi executado em corretora.
- Não verificado em aparelho: o aplicativo foi compilado e as telas foram renderizadas fora do telefone (Robolectric); serviço em segundo plano,
  sons, notificações e a fonte de XAUUSD não foram exercitados em um dispositivo real.

## 7. Limites do Android

Sem acessibilidade. A janela flutuante própria (1.1.0) exige a permissão "Sobrepor a outros apps", que só o usuário concede; sem ela o sinal chega por notificação (com som/vibração). O sistema pode
encerrar o serviço para economizar bateria; o aplicativo não religa sozinho após reiniciar o telefone.

## 8. Perfil Contínuo (1.1.0)

Terceiro perfil, pedido pelo usuário para ter entradas o tempo todo. Usa a configuração BASICO do laboratório (198 entradas/dia, −3,25 ± 0,29 por operação depois do custo no teste). Não é mais preciso que os outros; é mais frequente e perde mais por dia.
