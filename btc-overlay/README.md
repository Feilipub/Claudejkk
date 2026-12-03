# BTC Sinal — painel flutuante de consenso (M1)

App Android que fica flutuando sobre o MetaTrader e mostra só **▲ COMPRA** ou **▼ VENDA**.

## Regra
- 36 indicadores com períodos curtíssimos para M1 (SMMA 3, EMA 3/8, MACD 5/13/4, RSI 7,
  Estocástico 5/3, StochRSI, CCI 7, Williams %R, Momentum, ROC, Awesome, Parabolic SAR,
  Supertrend 7/2, Bollinger, Keltner, Donchian, Ichimoku 5/13, DMI, Aroon, TRIX, Ultimate,
  MFI, OBV, VWAP, Heikin-Ashi, Chaikin MF, Vortex, Regressão linear, Elder Ray, HMA, DEMA,
  TEMA, KAMA, WMA, SMA, vela atual). Cada um vota compra (+1) ou venda (−1).
- O sinal **só vira** quando ≥ 80% (ajustável) votam no lado oposto; senão mantém a posição.
  Sempre há uma posição aberta depois do primeiro consenso.
- Padrão: decide no fechamento de cada vela de 1 min (mostra "virando p/ …" durante a vela).
  Opção "tick a tick": decide a cada atualização de preço (várias por segundo).
- Preço: WebSocket da Binance (BTCUSDT), cálculo dos 36 indicadores em ~1–2 ms.

## Backtest (set–dez/2026, 93 dias, velas fechadas, spread US$ 6,40)
| Consenso | Operações/dia | Acerto | Resultado (1 BTC) |
|---|---|---|---|
| 80% | 114 | 30,5% | −US$ 77.933 |
| 90% | 74 | 32,0% | −US$ 67.782 |

Sem spread, 80% acerta 32,8% e ainda fica negativo. **Use em conta demo.**
Rodar: `./gradlew :engine:installDist && engine/build/install/engine/bin/engine dados.csv 6.4 0.8`

## Instalar
APK gerado pelo GitHub Actions (workflow "btc-overlay APK", artefato `btc-sinal-apk`).
Abrir → "Iniciar painel flutuante" → permitir "Sobrepor a outros apps".
Toque: detalhes · Arrastar: mover · Segurar 1,5 s: fechar.
