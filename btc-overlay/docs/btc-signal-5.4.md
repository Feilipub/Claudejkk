# BTC Signal 5.4.0

Pedido: mais especialistas, melhor captação de sinais, modo automático de volta e uma alternativa para o celular aceitar as permissões do aplicativo.

## 1. Dez especialistas novos (41–50)

| # | Especialista | Família | Teste: chamadas | Acerto líquido | Expectativa (US$/chamada) | Mais parecido com |
|---|---|---|---|---|---|---|
| 41 | Round Number Reaction | Liquidez | 51028 | 36.1% | -7.82 | Estocástico(3) 78% |
| 42 | Session Range Extremes | Liquidez | 3312 | 40.6% | +4.46 | Liquidity Sweep 90% |
| 43 | Average Trade Size Analyst | Fluxo | 12892 | 33.2% | -8.94 | Fluxo(2) 87% |
| 44 | Delta Divergence Detector | Fluxo | 37502 | 35.2% | -8.94 | Buyers vs Sellers 96% |
| 45 | Compression Breakout (NR7) | Rompimento | 18833 | 35.5% | -6.38 | RSI(2) 90% |
| 46 | Engulfing Reversal | Reversão | 7358 | 37.3% | -2.31 | Estocástico(3) 94% |
| 47 | Rolling VWAP Deviation | Reversão | 14218 | 36.7% | -4.60 | Precision Exit 79% |
| 48 | Squeeze Release | Rompimento | 588 | 34.0% | -6.15 | EMA 2/5 100% |
| 49 | Run-Length Exhaustion | Reversão | 3881 | 38.0% | -2.21 | Sequência 100% |
| 50 | Efficiency Ratio Trend | Tendência | 24921 | 34.5% | -6.58 | EMA 2/5 99% |

Fonte: `docs/scalp-lab-report.md` §5 e §8 (BTCUSDT Binance M1, teste fora da amostra, custo de US$ 6,40 por operação a 1 BTC).

Leitura honesta: nove dos dez perdem depois do custo e vários repetem quase sempre um especialista que já existia (48, 49 e 50 concordam 99–100%). Só o 42 ficou positivo na validação (+2,18) e no teste (+4,46), com poucas chamadas (≈21 por dia); isso é um indício, não uma vantagem comprovada.

Efeito no Oráculo (teste, nível Agressivo): 5.3 = 258 operações/dia, 46,3% de acerto, profit factor 0,74, −6,43 por operação; 5.4 = 262/dia, 46,2%, 0,73, −6,45. **Mais especialistas não melhoraram o resultado.** O Oráculo continua perdendo em média depois do custo.

## 2. Captação de sinais

O aplicativo passou a assinar também o fluxo de negócios (`@aggTrade`) da Binance. O candle em formação agora acompanha cada negócio (publicado no máximo a cada 400 ms), em vez de esperar a atualização de candle, que chega a cada 1–2 s. O volume e o delta continuam vindo só do candle, para não contar duas vezes. Coberto por teste (`DataLayerTest`). O ganho de tempo no aparelho não foi medido; ele aparece na linha de latência da janela do Oráculo.

## 3. Modo Autônomo de volta

- Configuração do robô › Modo de execução volta a oferecer **Autônomo**, com um aviso ao selecionar. Ele só age depois do toque em **AUTO** no painel, com todos os limites de risco preenchidos.
- **Paper trading:** completo (abre e fecha sozinho, nada sai do aparelho).
- **MetaTrader 5:** abre pelo botão BUY/SELL de um clique (como no Copiloto) e fecha pela aba Negociação: toque longo na posição › “Fechar posição” › “Fechar com lucro/prejuízo”. Cada item é procurado pelo texto na leitura daquele instante; nenhum toque usa coordenada guardada. Se houver mais de uma posição do ativo, lado diferente do registrado, item não reconhecido ou campo de senha na tela, a sequência para e o painel pede o fechamento manual. Depois do toque final o robô só lê; sem confirmação ele entra em estado seguro. Três falhas seguidas desligam novas tentativas.
- **Conta real:** o Autônomo só liga depois de 3 fechamentos automáticos confirmados em conta demo neste aparelho.
- O lote nunca é alterado pelo robô; não há martingale.

Limites que continuam valendo:

- O fechamento pela tela do MetaTrader **não foi testado em um aparelho real** pelo desenvolvedor (os nomes dos itens podem variar com a versão e o idioma do MetaTrader). Por isso a etapa em conta demo é obrigatória.
- O robô **não coloca stop no MetaTrader**. O stop dele só funciona com o MetaTrader na frente, tela ligada, internet e o aplicativo rodando.
- As entradas do robô vêm do Conselho (motor de sinal + agentes), que nos testes históricos também não mostrou lucro depois dos custos.

## 4. O celular não aceita a permissão

O aplicativo não usa “administrador do dispositivo”. O que o Android 13+ e a Samsung bloqueiam em aplicativos instalados por APK é a permissão de **acessibilidade** (“configuração restrita”). Caminhos manuais:

1. Tente ligar a acessibilidade uma vez (aparece o aviso de bloqueio). Depois: Configurações › Aplicativos › BTC Signal › ⋮ (canto superior direito) › **Permitir configurações restritas** › confirme com o PIN/digital. Volte e ligue a acessibilidade.
2. Samsung (One UI 6+): Configurações › Segurança e privacidade › **Bloqueador automático** › desligar, se ele impedir a instalação do APK.
3. Instalar pelo computador com `adb install BTC-Signal-5.4.0.apk` (depuração USB ligada).

O aplicativo não concede permissões sozinho nem contorna as proteções do sistema.
