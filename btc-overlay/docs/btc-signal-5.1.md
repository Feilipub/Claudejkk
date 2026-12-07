# BTC Signal 5.1 — relatório técnico e comparação com a 5.0

Data: 2026-12-03. Pedidos: "DYNAMIC FUTURISTIC UI & AGGRESSIVE SCALPING UPDATE" e, em seguida,
"mais 10 especialistas em scalping, com mensagens prontas e matemática mais curta para o M1".
Os números vêm de `scalp-lab-report.md`, gerado pelo próprio código com velas reais de BTCUSDT M1
(Binance, 2025 e 2026), custo de US$ 6,40 por operação (spread + slippage), separação treino /
validação / teste.

## 1. Resumo honesto

- Os perfis agressivos emitem **muito mais sinais e mais curtos**. Isso foi medido.
- **Nenhum perfil deu lucro depois do custo**, em nenhum dos três períodos. Mais sinais não é mais eficiência.
- Os 10 scalpers novos acertam entre 34% e 36% das chamadas depois do custo, igual aos 15 anteriores. Eles são mais rápidos, não mais certeiros.
- Nada desta versão foi executado em aparelho ou emulador. Interface, animações, redimensionamento, sons e consumo de bateria não foram verificados; só compilam.

## 2. Motor de scalping: antes e depois

| | 5.0 (único modo) | 5.1 Conservador | 5.1 Agressivo | 5.1 Ultra agressivo |
|---|---|---|---|---|
| Tipos de entrada | consenso | consenso | consenso, rompimento antecipado, retração em microtendência | os cinco (mais impulso e reversão rápida) |
| Menor nota aceita | A+ | A+ | B | C |
| Devolução que encerra | 2,5 ATR | 2,5 ATR | 1,48 ATR | 0,97 ATR |
| Duração máxima | 30 candles | 30 | 17 | 11 |
| Confirmação intrabar | não | não | não | sim, após 9 s |
| Sinais por dia (teste) | 1,3 | 1,3 | 142 | 297 |
| Duração média (candles) | 15,4 | 15,4 | 6,9 | 4,3 |
| Acerto líquido (teste) | 32,3% | 32,5% | 32,0% | 29,6% |
| Profit factor (teste) | 0,86 | 0,86 | 0,84 | 0,82 |
| Profit factor (validação) | — | 0,82 | 0,81 | 0,79 |
| Expectativa por operação (teste, US$ por 1 BTC) | −9,9 | −9,93 | −5,80 | −5,09 |
| Profit factor antes do custo (teste) | 0,95 | 0,95 | 1,02 | 1,06 |

Leitura: antes do custo o Agressivo e o Ultra têm uma vantagem bruta mínima (+0,60 e +1,31 por operação),
bem menor que os US$ 6,40 de custo. Como operam centenas de vezes por dia, a perda total é muito maior
que a do Conservador. Por tipo de entrada, o rompimento antecipado teve profit factor 1,35 no teste, mas
0,80 na validação e só 83 operações: não é evidência de vantagem.

A confirmação intrabar **não pode ser testada com histórico de M1** (não há dados dentro do candle).
Os números do Ultra acima são de entradas no fechamento do candle; ao vivo ele entra antes, e esse
comportamento não tem validação nenhuma. Os perfis não passaram por paper trading: isso exige dias de
mercado ao vivo no aparelho.

Ajustes manuais (13 por perfil): sensibilidade de entrada, velocidade de confirmação, momentum,
rompimento antecipado, microtendência, pullback, reversão rápida, pesos de momentum / volume / price
action, tolerância a divergências, volatilidade e intrabar. Ao mexer em qualquer um, o painel deixa de
mostrar confiança e duração calibradas, porque as tabelas do laboratório só valem para o padrão do perfil.

Proteções mantidas em todos os perfis: bloqueio por dado atrasado, por poucos candles, spread alto,
nota de qualidade, somente M1.

Velocidade (medida no computador do laboratório, não no celular): 4,7 ms para calcular os indicadores
de um candle e menos de 20 µs para a decisão.

## 3. Dez scalpers de período curto e mensagens

Cada um é uma fórmula de 2 a 5 candles de M1:

| # | Scalper | Matemática |
|---|---|---|
| 16 | EMA 2/5 | distância entre a EMA de 2 e a de 5, em ATR |
| 17 | RSI(2) | RSI de 2 candles |
| 18 | Estocástico(3) | %K de 3 candles contra a média de 2 |
| 19 | Aceleração | variação de 2 candles contra a dos 2 anteriores |
| 20 | Micro-rompimento | fechamento fora da máxima / mínima dos 3 candles anteriores |
| 21 | VWAP(5) | preço contra a VWAP de 5 candles |
| 22 | Pavio | pavio de rejeição ≥ 55% do candle |
| 23 | Fluxo(2) | saldo comprador − vendedor de 2 candles sobre o volume |
| 24 | Expansão | amplitude de 3 candles ≥ 1,2 ATR, com direção |
| 25 | Sequência | 2–3 candles seguidos continuam; 5 ou mais = esticado |

Mensagens prontas (uma por scalper, e a mais repetida vira o título "N de 10 scalpers: ..."):

- Sem operação: **ENTRE** (com o preço do stop) ou **AGUARDE**.
- Com operação: **SAIA DA OPERAÇÃO** (scalper contra, forte), **CUIDADO** (contra, fraco, ou operação negativa sem impulso), **AJUSTE O STOP** em mínima / máxima dos 3 últimos candles ∓ 0,2 ATR (operação no lucro), **ADICIONE UM LOTE** (só quando a operação já ganhou pelo menos 1 ATR e o scalper concorda com força), **MANTENHA**.
- "Adicione um lote" **nunca** aparece com a operação negativa. Não existe martingale.
- A "operação" é a operação virtual que o motor está acompanhando, não a posição real na corretora.
- Novo aviso "Mensagem dos scalpers", que toca quando o título muda para ENTRE, SAIA, CUIDADO, AJUSTE O STOP ou ADICIONE.

Resultado medido dos scalpers como sinal isolado (teste, depois do custo): acerto de 33,5% a 35,7%,
expectativa de −5,65 a −8,55 por chamada. As mensagens de stop e de lote adicional **não foram
testadas em backtest**; são regras fixas, não recomendações validadas.

## 4. Janelas flutuantes

Painel de sinal e janela dos especialistas, independentes: arrastar pelo corpo, redimensionar pelo
canto inferior direito, minimizar / restaurar, três tamanhos rápidos (botão ⤢), restaurar tamanho
padrão nas configurações; posição e tamanho salvos. O conteúdo do painel de sinal se reorganiza em
quatro faixas de tamanho (mínimo útil cerca de 150×90 dp); a janela dos especialistas rola e passa de 1
para 2 colunas a partir de 360 dp (mínimo útil cerca de 240×260 dp).

## 5. Visual

- Janela de sinal desenhada em uma única tela: palavra do estado com símbolo e brilho, medidor circular de força, barra de pressão compra/venda, onda de momentum, mini gráfico de candles, anel de contagem regressiva, transições de estado. Visual distinto para COMPRA, VENDA, AGUARDAR e SAIA.
- Janela dos especialistas: gráfico de consenso COMPRA | NEUTRO | VENDA, bloco de duração com faixas de candles e risco de reversão, cartões por especialista (avatar, estado, força, anel de confiança, argumentos, duração), destaque de divergências, linha do tempo de opinião, bloco "MENSAGEM DOS SCALPERS" e seção "SCALPERS M1".
- Todo elemento gráfico usa o dado real: sem sinal, medidor vazio, onda plana e sem brilho; brilho e setas seguem a força medida.
- Personalização: quatro temas (futurista escuro, preto e neon, azul tecnológico, minimalista), intensidade das animações (desligadas a intensas), opacidade, tamanho do texto, cores de compra / venda, gráficos auxiliares, campos visíveis, três layouts salvos.
- Animações param quando a janela está minimizada, oculta ou com animação desligada; o cálculo do sinal roda em outra thread e não espera o desenho.

## 6. Testes

137 testes automáticos do motor passam (5 novos: perfis realmente diferentes, ajuste manual derruba a
calibração, scalpers seguem movimento rápido, mensagens dependem da posição e lote adicional exige
lucro, aviso de mensagem toca uma vez). O aplicativo Android foi verificado por compilação.

## 7. Não verificado

- Qualquer comportamento em aparelho: toque, arraste, redimensionamento, minimizar, animações, consumo de bateria e memória, sons, símbolos "⤢" e "₿" na fonte do aparelho.
- Confirmação intrabar ao vivo; paper trading dos perfis.
- XAUUSD: sem histórico, sem calibração, sem números.
- Mensagens de stop e de lote adicional: sem backtest.
