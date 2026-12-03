# BTC Sinal 2.0 — inteligência de scalping BTCUSDT M1

App Android que flutua sobre o MetaTrader. **Nunca envia ordens**: mostra o estado e você decide.

| Estado | Cor | Quando |
|---|---|---|
| ▲ COMPRA / ▼ VENDA | verde / vermelho | posição virtual aberta pelo consenso confirmado |
| ⚠ SAIA DA OPERAÇÃO | laranja | risco da posição ≥ 75 (Exit Intelligence). Não inverte a posição |
| POSSÍVEL REVERSÃO | amarelo | evidência de virada ≥ 50 (Reversal Intelligence). Não inverte |
| AGUARDANDO | cinza | sem posição, sem confirmação, ou dados atrasados |

## Arquitetura
- `engine/` (Kotlin puro, testável no JVM, usado pelo app e pelo backtest):
  - `Indicators.kt` — 36 indicadores M1, cada um num grupo (médias, osciladores, momentum, tendência, canais, volume, velas).
  - `Features.kt` — contexto sem dados futuros: ADX, ATR e largura de Bollinger em percentil, volume relativo, topos/fundos confirmados 3 velas depois, divergências RSI/MACD, rompimentos falsos, rejeições.
  - `Intelligence.kt` — Market Regime Engine, Sideways Detector, consenso ponderado, Entry Confirmation (A+/A/B/C), Reversal Intelligence, Exit Intelligence (risco 0–100), Position Management (stop por ATR, trailing, MFE/MAE).
  - `SignalEngine.kt` — `Decider` (decisor único) e `LiveEngine`.
  - `CandleBook.kt`, `BinanceFeed.kt` — vela em formação × fechada, buracos, eventos fora de ordem, backoff exponencial, latência, relógio do servidor, vigia de dados atrasados.
  - `EngineConfig.kt` — todos os parâmetros; os padrões são os validados.
  - `Backtest.kt` — treino 2025 / validação 2026-S1 / teste 2026-S2 → `docs/backtest-report.md`.
- `app/` — painel flutuante, tela inicial, estatísticas (24 h / 7 d / 30 d), registro local dos sinais simulados.

## Regras de decisão
1. Entrar ou inverter: consenso bruto **e** ponderado ≥ alvo (85% validado; +5 pontos em mercado lateral) **e** nota ≥ mínima (A validado).
2. SAIA DA OPERAÇÃO: risco ≥ 75; rearma abaixo de 60; por padrão só avisa (opção de fechar a posição virtual, com 3 velas de espera).
3. POSSÍVEL REVERSÃO: só aviso, fica visível por 2 velas.
4. Sem decisões com dados atrasados (mais de 5 s sem mensagem).

## Resultados (ver `docs/backtest-report.md`)
Teste fora da amostra, jul–dez/2026, custo de US$ 6,40 por operação, por 1 BTC:

| Configuração | Operações | Acerto | Profit factor | Resultado |
|---|---|---|---|---|
| Validada: 85%, nota ≥ A, saída só aviso | 1.557 | 36,5% | 0,82 | −US$ 45.012 |
| Mesma, fechando no alerta SAIA | 2.862 | 25,8% | 0,86 | −US$ 23.651 |
| v1 (36 votos iguais, 80%) | 17.661 | 30,1% | 0,83 | −US$ 131.343 |

Nenhuma configuração foi lucrativa depois do custo. Use em conta demo.

## Comandos
```
./gradlew :engine:test                       # 32 testes (unidade, integração, reconexão, sem look-ahead, desempenho)
./gradlew :engine:installDist && engine/build/install/engine/bin/engine dados.csv docs/backtest-report.md 6.4
./gradlew :app:assembleRelease               # exige Android SDK (o CI gera o APK)
```
