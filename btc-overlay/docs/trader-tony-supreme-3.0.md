# Trader Tony — SUPREME 3.0 (aplicativo 3.0.0)

Relatório técnico da atualização. Regra do documento: só aparece como "medido" o que
tem número reproduzível em `docs/supreme-lab.md`; o resto está marcado como não medido.

## 1. Auditoria antes de mexer

O que existia e foi **preservado sem alteração de regra**:

| Peça | Arquivo | Papel |
|---|---|---|
| Quadro por tick | `TonyFrame` | regime, momentum, estrutura, níveis, 6 gatilhos de playbook |
| Cérebro | `TonyBrain` | consenso de 31 grupos, avaliação, alvos de tabelas medidas (`TonyCell`) |
| Operador | `TraderTony` | fases, entrada, stop, alvo, gestão, saída, reconciliação, persistência |
| Pipeline | `TonyCore` | salas → super salas → mentes → mesa/Oráculo → risco → Tony |
| Escritório | `TonyOffice` | 500 capangas, perfil Contínuo |
| Diário, voz, memória, risco | `TonyJournal`, `TonyVoice`, `TonyMemory`, `TonyRisk` | registro, falas, observação, limites |
| Laboratório | `TonyLab` → `TonyStats` | números do backtest que o app mostra |

Checkpoint Git antes da mudança: commit `1c9dcd3` (tag local `checkpoint/pre-supreme-3.0`).

## 2. O que a 3.0 acrescenta

A SUPREME é uma **camada sobre o Tony existente**, não um substituto. As entradas
continuam sendo decididas pelos mesmos playbooks habilitados pelo laboratório.

- **Tony Brain, 12 núcleos** (`TonySupreme.kt`): Market, Price Action, Momentum, Liquidity,
  Pattern Recognition, Entry, Exit, Target Prediction, Risk, Market Psychology, Performance,
  Strategic Decision. Cada um devolve estado, lado, força (0 a 1), fatos numéricos e o tempo
  que levou em microssegundos. Núcleo sem dado declara "indisponível"; não inventa leitura.
- **Supreme Scalping Engine, 11 detectores** (`TonySetups.kt`): entrada antecipada,
  aceleração de momentum, rompimento, pullback, reversão, micro tendência, expansão de
  volatilidade, anomalia de volume, exaustão de preço, rompimento falho, varredura de
  liquidez. Classes EARLY / STRONG / CONFIRMED / INVALID são **contagem de checagens**,
  não probabilidade. Candle em formação só gera EARLY.
- **50 especialistas com assistentes e debate** (`TonyDebate.kt`): cada especialista tem
  estilo, critério, histórico próprio por regime, erros registrados; o assistente endossa,
  ressalva ou contesta. O debate **não é votação por maioria**: vence o lado de quem tem
  histórico positivo naquele regime; sem histórico é inconclusivo. O Tony pode discordar
  do debate e do Oráculo, e a divergência fica registrada. Peso do debate no consenso: 0,
  porque o valor dele não foi medido.
- **Decisão Suprema**: STRONG BUY, BUY, WAIT, SELL, STRONG SELL, EXIT, INVALIDATED, com
  comando, preço, horário, justificativa, stop, invalidação, núcleos que contribuíram e
  latência. Sem probabilidade inventada.
- **Target Master 2.0**: TARGET 1/2/3 com preço, pontos, percentual, R:R, base técnica e
  condição; recalculado a cada candle; "probabilidade indisponível" quando não há tabela
  calibrada. Perfis sem tabela medida (Contínuo) mostram só o alvo que realmente existe.
- **Exit Master**: PROTEJA O LUCRO, MOMENTUM ENFRAQUECENDO, ALVO ATINGIDO, SAÍDA
  RECOMENDADA, OPERAÇÃO ENCERRADA, cada um com o motivo numérico. Nenhuma saída por tempo
  aleatório. Fechar sozinho a operação simulada para proteger lucro só fica ligado se o
  laboratório aprovar (ver seção 4).
- **Decisão rápida em M1**: só M1; cache do tick em formação, reaproveitamento dos leitores
  pesados quando a decisão estoura o prazo, prazo configurável (padrão 250 ms), contagem
  de decisões fora do prazo, média e percentis de latência medidos no aparelho.
- **Market Intelligence Center**: conexão (só conta como conectada com dado chegando),
  atraso, lacunas no histórico M1, spread, sincronia preço × relógio, anomalias e registro
  de eventos, para BTCUSDT e XAUUSD.
- **Memória e revisão**: os setups liquidados viram achados e **propostas**; nenhuma
  proposta é aplicada sozinha. Mudança de parâmetro só entra por laboratório.
- **Voz**: novas falas (formação, proteger lucro, perda de momentum, alvo atingido). A fala
  é escolhida depois da decisão e não participa dela.
- **App**: LIVE (decisão, Target Master, Exit Master, núcleos), INTEL. (12 núcleos com
  fatos, detectores, debate, 50 especialistas, Market Center), PERF. (antes × depois,
  latência no aparelho, revisão), CONFIG (prazo da decisão).

## 3. Testes

- `TonySupremeTest`: 23 testes (núcleos, detectores, classes, ausência de look-ahead,
  decisão, alvos, Exit Master ligado/desligado, sem sinal duplicado, especialistas, debate,
  persistência, revisão, Market Center, cache, latência, voz, sem dados).
- Suíte completa do motor: ver seção 4 para a contagem da execução final.
- Telas renderizadas a partir do código real em 360 dp (Robolectric) e conferidas.

## 4. O que o laboratório mediu

Ver `docs/supreme-lab.md` (gerado por `SupremeLab.kt`; os números do app vêm de
`SupremeStats.kt`, escrito pelo mesmo programa).

BTCUSDT M1, 180 dias (2026-06-06 a 2026-12-02); primeira metade para a única escolha
(ligar ou não o Exit Master), segunda metade como teste fora da amostra; custo US$ 6,40.

| Perfil | Versão | Ops (teste) | Líquido por op | Acerto | Fator de lucro | Drawdown |
|---|---|---|---|---|---|---|
| Moderado | antes (2.x) | 111 | +1,25 ± 4,78 | 36,9% | 1,07 | 341 |
| Moderado | depois (3.0) | 111 | +0,91 ± 4,60 | 40,5% | 1,05 | 408 |
| Agressivo | antes (2.x) | 1162 | −5,83 ± 2,03 | 33,6% | 0,79 | 7535 |
| Agressivo | depois (3.0) | 1163 | −5,71 ± 1,98 | 36,0% | 0,79 | 7373 |

- **A 3.0 não melhorou o resultado de forma mensurável.** As diferenças acima estão dentro
  do erro. O Moderado não se distingue de zero; o Agressivo perde depois do custo.
- O Exit Master ficou **ligado** porque a regra combinada antes de olhar o teste (não piorar
  a soma no período de escolha em nenhum perfil) foi cumprida. No teste o acerto subiu nos
  dois perfis, mas o resultado por operação não melhorou no Moderado.
- **Nenhum dos 11 detectores pagou o custo** como entrada isolada na escolha e no teste ao
  mesmo tempo. A classe STRONG foi pior (−9,54 por operação) que a CONFIRMED (−4,84):
  mais checagens a favor não significaram entrada melhor. Por isso os detectores
  continuam só informando, sem virar entrada.
- Walk-forward dos detectores (6 dobras): 1789 entradas fora da amostra, −5,97 ± 1,61.
- Debate por histórico no regime: 49,3% a favor em 3 candles, +0,55 ± 0,24 em preço antes
  do custo; contagem de cabeças: +0,19 ± 0,21. O debate é melhor que a maioria simples,
  mas muito menor que o custo de 6,40; o peso dele continua 0.
- Latência do pipeline completo na JVM do laboratório: média 2,6 ms, p95 6,2 ms,
  p99 10,4 ms. Não é a latência do celular.
- Suíte do motor na execução final: 357 testes, nenhum falhando.

## 5. Não verificado

- **Nenhuma validação em aparelho físico.** Não há emulador nem celular neste ambiente:
  instalação, serviço em segundo plano, bateria, alertas sonoros e a latência real no seu
  Samsung não foram testados. A latência que o app mostra em PERF. é medida no próprio
  aparelho e é o número que vale.
- **XAUUSD não foi medido** em laboratório: não há histórico M1 de ouro aqui. Tudo que a
  3.0 mostra para ouro é leitura ao vivo, sem estatística por trás.
- Entradas dentro do candle em formação continuam desligadas (não validadas).
- Slippage real da Exness não é conhecido; o custo usado é fixo (US$ 6,40 por BTC).

## 6. Dependências externas

- BTCUSDT: API pública da Binance (sem chave).
- XAUUSD: a fonte que você configurar no app; sem ela o ouro fica "sem conexão".
- Nenhuma credencial é embutida no app. O app **nunca envia ordem**: é análise,
  recomendação e acompanhamento; quem opera na corretora é você.
