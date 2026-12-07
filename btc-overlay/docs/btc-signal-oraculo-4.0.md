# BTC Signal 7.6.0 — Oráculo 4.0 (reversão, previsão, tempo, alvos, scores)

Task: pedido "ORÁCULO SUPREME 4.0". Números: `docs/oracle-intel-lab.md`, gerado por `Backtest intel` (BTCUSDT M1 real, 2025-01-01 a 2026-12-02).

## O que foi feito

O motor atual não foi refeito. A 4.0 é uma camada de inteligência sobre ele (`OracleIntel.kt`), ligada à tela do Oráculo:

| Pedido | Implementação | Medido |
|---|---|---|
| Reversal Intelligence, 3 estágios | `ReversalIntel`: perna de 2 ATR, 11 grupos de evidência (cada grupo conta uma vez), OBSERVAÇÃO / EM DESENVOLVIMENTO / CONFIRMADA; recuo normal marcado à parte; lido só em candle fechado | Os estágios **não preveem** a reversão: ~50% em todos, base 49% |
| Prediction Engine | Cenário principal / alternativo / de reversão com região, horizonte, condição, parcela medida e invalidação; "sem previsão confiável" quando não há lado ou histórico | Erro de calibração no teste: 0,7 pp |
| Operation Time Engine | Duração como intervalo rápido / provável / lento, chance de tocar o alvo em 2, 3, 5 e 10 min, tempo restante por idade × progresso; nunca encerra operação | 83,6% dos casos dentro do intervalo (antes 78,9%) |
| Sensibilidade | Estágios do sinal: inicial, em formação, forte, confirmado, invalidado (lidos do estado do motor) | Não altera entradas |
| Target Engine | Alvo 1 (60% do principal), Alvo 2 (o alvo do Oráculo, intocado), Alvo 3 (só em tendência e com 15% de alcance), com preço, pontos, %, tempo, R:R, base e parcela medida | Erro 0,6 / 0,7 / 1,7 pp |
| Scores | 8 scores 0–100 com pesos escritos e linha de auditoria para cada um | O score de oportunidade **não ordenou** o lucro no teste |
| Gestão dinâmica | Avisos uma vez por causa: momentum perdendo força, possível reversão, reversão confirmada, tempo revisado (além de alvo próximo, projeção atualizada, invalidada e SAIA, que já existiam) | — |
| Interface | `OracleIntelPanel`: PRINCIPAL, PREVISÃO, OPERAÇÃO, INTELIGÊNCIA; verde/vermelho, amarelo, azul, cinza; um pulso suave quando o estágio muda | Conferida por renderização a 360 dp, não em aparelho |

## Preservação da assertividade

Referência: Oráculo Agressivo, teste 2026-07-01 a 2026-12-02: 40.386 operações, acerto líquido 46,2%, −6,47 por operação depois do custo de 6,40, −0,07 antes. Cinco alternativas com a leitura de reversão (sair, não entrar, combinação) foram comparadas na validação e no teste. Nenhuma superou o atual na validação; **nenhuma foi adotada**. `OracleSignal.revExit` e `revBlock` ficam em 0: entradas, stop, alvo e saídas são idênticos à 7.5.0 (teste `theLabAdoptedNothingSoTheDecisionEngineIsTheOneFromBefore`).

## O que não está verificado

- A 4.0 não tornou o Oráculo lucrativo: ele segue perdendo o custo em cada operação.
- XAUUSD: nenhuma tabela medida; a tela diz "não medido".
- Nada foi testado em aparelho físico; spread e escorregamento são custo fixo; a reação manual não é modelada.
