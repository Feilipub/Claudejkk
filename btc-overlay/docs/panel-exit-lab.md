# BTC Signal — Laboratório da saída do painel principal

Pergunta: o painel avisa a saída tarde demais. Dá para avisar antes, e avisar antes melhora o resultado? Este relatório mede; não promete nada.

Dados reais Binance BTCUSDT. M1: 2025-01-01 a 2026-12-02 (1009440 candles). 1 segundo: 2026-11-23 00:00 a 2026-11-28 11:21 UTC (5.47 dias, todos dentro do período de teste). Custo de US$ 6.4 por operação a 1 BTC. Tudo é simulação sobre preços históricos; nenhuma ordem foi enviada. XAUUSD não foi medido.

## Como o painel sai hoje (e por que o aviso chega tarde)

- A saída do painel é decidida em `ScalpEngine.step` (`Scalp.kt`): sinal contrário confirmado, recuo de N ATR desde o melhor ponto, ou tempo máximo. As três só valem no FECHAMENTO do candle M1 (o candle aberto é só uma prévia; `ScalpDesk.kt`). Exceção: com a "confirmação intrabar" ligada (padrão só no perfil Ultra) o recuo também fecha dentro do candle.
- O "melhor ponto" que a regra usa é o melhor FECHAMENTO. A máxima que o preço tocou dentro do candle não entra na conta: um pavio de 70 pontos que volta no mesmo minuto não existe para a regra de hoje.
- O recuo exigido é grande: 2,5 ATR no Conservador, 1,48 no Agressivo, 0,97 no Ultra, medido entre fechamentos.
- No candle aberto o painel só mostra "SAÍDA PROVÁVEL" (aviso que pode voltar atrás) se o preço ATUAL já estiver N ATR abaixo do melhor fechamento; o alerta sonoro SAIA DA OPERAÇÃO só toca depois do fechamento (`OverlayService.publish`).
- Resultado: no caso da captura de tela (máxima e devolução no mesmo minuto) o painel não tinha como avisar antes do fechamento, e mesmo no fechamento só avisaria se o recuo passasse do limite inteiro.

## O preço mostrado no painel atrasa?

- O painel mostra o preço da Binance (BTCUSDT à vista), não o da corretora. A diferença medida entre as duas (`LiveState.brokerOffset`, só quando a tela do MetaTrader está sendo lida) é usada na etiqueta das salas, não no preço do painel. Na captura, 50.850 no painel contra máxima de 50.844 na corretora é coerente com essa diferença.
- Os 79 pontos entre 50.850 (painel) e 50.771 (corretora, no mesmo instante) NÃO se explicam por essa diferença, a não ser que o pavio tenha existido só na corretora. Daqui não há como conferir qual dos dois foi.
- Não há limitador de 1 segundo no preço: cada negócio da Binance entra no candle e é publicado no máximo a cada 150 ms. Mas o preço e o "Resultado bruto" só chegavam à tela depois da análise inteira daquele instante (indicadores, salas, Oráculo, mentes), na mesma fila. Num celular lento isso é um atraso real, de frações de segundo a mais. Corrigido: o preço e o resultado do painel agora vêm direto do último negócio recebido; a análise continua no ritmo dela.
- Continua igual, de propósito: na virada do minuto os negócios do novo candle esperam o primeiro evento de candle da Binance (até uns 2 s).
- Nenhum desses atrasos chega perto de um minuto. O que atrasa o aviso é a regra de saída, não a tela.

## O que foi testado

As ENTRADAS são as de hoje (os três perfis, entrada no fechamento do candle). Sobre as mesmas entradas, a saída de hoje é comparada com a saída de hoje MAIS uma regra rápida, que só pode sair antes:

- (a) DEVOLUÇÃO: depois de o melhor ponto ficar pelo menos m ATR além da entrada, sair quando o preço devolver a fração g desse ganho (ou k ATR desde o melhor ponto; a seleção escolhe a forma).
- (b) VELOCIDADE CONTRÁRIA: sair quando o preço estiver s ATR pior que o melhor preço visto nos últimos 60 segundos.
- (c) PAVIO DE REJEIÇÃO: o candle em formação fez um novo melhor ponto da operação e o preço já está w ATR atrás dele (o caso da captura de tela).
- (a)+(b)+(c) juntas, cada uma com o limite escolhido sozinha.

ATR é o do candle de entrada, o mesmo da regra de recuo. O melhor ponto usa máximas e mínimas reais. A saída rápida é pelo preço do instante em que a regra dispara (fechamento do candle no M1, fechamento do segundo nos dados de 1 segundo), nunca pelo preço do limite. Depois de uma saída rápida o mesmo lado fica bloqueado por 3 candles (o consenso que abriu a operação ainda é o mesmo); o lado oposto não é bloqueado.

Limites desta medição, sem rodeios:
- No histórico M1 não se sabe a ordem da máxima e da mínima dentro do candle. Por isso, no M1 as regras rodam SÓ no fechamento de cada candle (máxima, mínima e fechamento já conhecidos). Nada intravela é deduzido do M1.
- O comportamento dentro do candle só existe nos dados de 1 segundo: 5.47 dias. É pouco; vale como evidência fraca. O aplicativo recebe cada negócio; aqui a leitura é 1 por segundo.
- Os limites foram escolhidos no M1 (fechamento). A janela de 60 s da regra (b), o aviso em 60% do limite e o bloqueio de 3 candles foram fixados antes, sem busca.
- A entrada intravela do perfil Ultra não foi simulada: os três perfis entram no fechamento. Sem atraso de execução manual nem slippage além do custo.
- "Devolução do melhor ponto" cai quase por construção quando se sai antes; por isso ela sozinha não basta para adotar nada.

## Regra de adoção (escrita antes de olhar os números do teste)

Para cada perfil, a candidata é a alternativa com a maior diferença pareada na SELEÇÃO (2025-01-01 a 2026-06-30). Ela vira padrão LIGADO só se, no TESTE (2026-07-01 em diante), tudo isto for verdade:

1. mesmas entradas, M1: o líquido por operação melhora em mais de 2 erros-padrão (EP por blocos de dia) da diferença pareada;
2. simulação livre (com reentradas), M1: o bruto por operação não piora;
3. simulação livre, M1: o líquido POR DIA melhora (para a melhora não ser só "opera mais" ou "opera menos"); operações por dia são mostradas;
4. dados de 1 segundo, mesmas entradas: a devolução média entre o melhor ponto e o sinal de saída é menor que a de hoje, com pelo menos 30 operações na amostra, e a diferença pareada ali não é pior que −2 EP.

Se não passar: fica como opção DESLIGADA, com o rótulo "não comprovado no teste", só se reduzir a devolução média (M1 e, havendo 30 operações, 1 segundo) sem perda mensurável (diferença pareada não abaixo de −2 EP no M1 nem nos dados de 1 segundo). Senão fica FORA do aplicativo para aquele perfil.

Condição 5, acrescentada DEPOIS de ver os números (só aperta a regra, nunca afrouxa): na simulação livre dos dados de 1 segundo, que é a única que roda as regras dentro do candle com reentradas, como o aplicativo faria, o líquido por dia não pode ficar pior que o de hoje. As condições 2 e 3 olham só o M1, onde as regras rodam no fechamento; sem a 5, um perfil poderia virar padrão com a medição intravela contra ele.

O AVISO ("operação devolvendo", informação e não comando) fica ligado só se, nos dados de 1 segundo, ele vier antes da saída rápida em mais da metade das saídas rápidas, com pelo menos 30 saídas rápidas na amostra. A parcela de alarmes falsos é mostrada de qualquer jeito.

Alternativas tentadas: 47 por perfil (20 de devolução em fração, 16 de devolução em ATR, 5 de velocidade, 5 de pavio, 1 combinação), 141 no total. Com tantas tentativas, a melhor da seleção sempre parece boa; o que conta é o teste.

## Perfil Conservador

Saída de hoje: recuo de 2.50 ATR entre fechamentos, máximo de 30 candles, sinal contrário.

### Seleção (2025-01-01 a 2026-06-30, M1, regras no fechamento, mesmas entradas)

| Regra | Operações | Líquido por op. | Bruto por op. | Acerto após custo | Devolução do melhor ponto (US$) | Devolução (ATR) | Capturado do MFE | Operações cortadas | Cortes cedo demais | Diferença pareada ± EP |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Hoje | 928 | -19.49 | -13.09 | 33.2% | 210.8 | 3.18 | -7% | 0.0% | 0.0% | +0.00 ± 0.00 |
| (a) devolução de 50% depois de 0.5 ATR a favor | 928 | -9.48 | -3.08 | 49.9% | 124.1 | 1.90 | -2% | 69.7% | 54.9% | +10.01 ± 5.81 |
| (b) velocidade contrária de 0.75 ATR em 60 s | 928 | -15.99 | -9.59 | 34.7% | 141.1 | 2.05 | -5% | 85.3% | 40.0% | +3.50 ± 6.00 |
| (c) pavio de 0.5 ATR após novo extremo | 928 | -9.70 | -3.30 | 38.6% | 100.7 | 1.56 | -2% | 74.7% | 63.6% | +9.80 ± 7.23 |
| (a)+(b)+(c) | 928 | -10.17 | -3.77 | 40.0% | 78.7 | 1.17 | -2% | 96.0% | 59.8% | +9.32 ± 7.36 |

Candidata do perfil (maior diferença pareada na seleção): **(a) devolução de 50% depois de 0.5 ATR a favor**.

### Teste (2026-07-01 a 2026-12-02, M1, regras no fechamento, mesmas entradas)

| Regra | Operações | Líquido por op. | Bruto por op. | Acerto após custo | Devolução do melhor ponto (US$) | Devolução (ATR) | Capturado do MFE | Operações cortadas | Cortes cedo demais | Diferença pareada ± EP |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Hoje | 200 | -9.93 | -3.53 | 32.5% | 155.0 | 3.19 | -2% | 0.0% | 0.0% | +0.00 ± 0.00 |
| (a) devolução de 50% depois de 0.5 ATR a favor | 200 | -1.10 | 5.30 | 47.5% | 87.8 | 1.91 | 3% | 68.0% | 59.6% | +8.83 ± 8.09 |
| (b) velocidade contrária de 0.75 ATR em 60 s | 200 | -2.45 | 3.95 | 37.0% | 104.0 | 2.12 | 3% | 81.0% | 43.2% | +7.48 ± 7.80 |
| (c) pavio de 0.5 ATR após novo extremo | 200 | -4.40 | 2.00 | 40.0% | 70.0 | 1.58 | 1% | 74.5% | 65.8% | +5.53 ± 10.32 |
| (a)+(b)+(c) | 200 | 1.97 | 8.37 | 42.5% | 55.4 | 1.28 | 6% | 93.5% | 64.2% | +11.90 ± 10.29 |

### Teste nos dados de 1 segundo (11 operações em 5.47 dias, regras a cada segundo, mesmas entradas)

| Regra | Operações | Líquido por op. | Bruto por op. | Acerto após custo | Devolução do melhor ponto (US$) | Devolução (ATR) | Capturado do MFE | Operações cortadas | Cortes cedo demais | Diferença pareada ± EP |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Hoje | 11 | -12.50 | -6.10 | 36.4% | 178.3 | 3.16 | -4% | 0.0% | 0.0% | +0.00 ± 0.00 |
| (a) devolução de 50% depois de 0.5 ATR a favor | 11 | -19.09 | -12.69 | 81.8% | 59.9 | 1.13 | -7% | 81.8% | 88.9% | -6.59 ± 47.06 |
| (b) velocidade contrária de 0.75 ATR em 60 s | 11 | -29.33 | -22.93 | 9.1% | 53.9 | 0.91 | -13% | 100.0% | 81.8% | -16.83 ± 60.45 |
| (c) pavio de 0.5 ATR após novo extremo | 11 | -17.01 | -10.61 | 45.5% | 47.7 | 0.93 | -6% | 90.9% | 90.0% | -4.51 ± 59.54 |
| (a)+(b)+(c) | 11 | -15.34 | -8.94 | 45.5% | 31.7 | 0.53 | -5% | 100.0% | 81.8% | -2.84 ± 60.36 |
| Candidata, só no fechamento do candle (mesmos dias) | 11 | -33.26 | -26.86 | 54.5% | 87.3 | 1.54 | -16% | 81.8% | 77.8% | -20.76 ± 51.06 |

### Simulação livre (reentradas incluídas; depois de uma saída rápida o mesmo lado fica bloqueado por 3 candles)

| Período · regra | Operações | Por dia | Líquido por op. | Bruto por op. | Líquido por dia |
|---|---|---|---|---|---|
| Teste M1 · hoje | 200 | 1.3 | -9.93 | -3.53 | -12.8 |
| Teste M1 · (a) devolução de 50% depois de 0.5 ATR a favor | 208 | 1.3 | -1.94 | 4.46 | -2.6 |
| Teste M1 · (b) velocidade contrária de 0.75 ATR em 60 s | 204 | 1.3 | -3.07 | 3.33 | -4.0 |
| Teste M1 · (c) pavio de 0.5 ATR após novo extremo | 208 | 1.3 | -6.78 | -0.38 | -9.1 |
| Teste M1 · (a)+(b)+(c) | 209 | 1.3 | -1.23 | 5.17 | -1.7 |
| 1 segundo · hoje | 11 | 2.0 | -12.50 | -6.10 | -25.1 |
| 1 segundo · (a) devolução de 50% depois de 0.5 ATR a favor | 14 | 2.6 | -29.19 | -22.79 | -74.7 |
| 1 segundo · (b) velocidade contrária de 0.75 ATR em 60 s | 14 | 2.6 | -26.82 | -20.42 | -68.6 |
| 1 segundo · (c) pavio de 0.5 ATR após novo extremo | 14 | 2.6 | -28.58 | -22.18 | -73.1 |
| 1 segundo · (a)+(b)+(c) | 14 | 2.6 | -13.08 | -6.68 | -33.5 |

### Aviso "operação devolvendo" da candidata (limites em 60%)

Dados de 1 segundo: 9 saídas rápidas; em 78% delas o aviso veio antes (mediana de 36 s antes). Avisos em 9 de 11 operações; alarme falso (a saída de hoje terminou em preço MELHOR que o do aviso) em 44% dos avisos. No M1 do teste (regras no fechamento): avisos em 151 de 200 operações, alarme falso em 36%.

### Veredito do perfil Conservador

Candidata: (a) devolução de 50% depois de 0.5 ATR a favor. (1) melhora de mais de 2 EP no M1: NÃO (+8.83 ± 8.09). (2) bruto por operação não piora na simulação livre: sim (4.46 contra -3.53). (3) líquido por dia melhora: sim (-2.6 contra -12.8; 1.3 contra 1.3 operações por dia). (4) devolução menor nos dados de 1 segundo, com 30 operações: NÃO (59.9 contra 178.3 em 11 operações; diferença pareada -6.59 ± 47.06). (5, acrescentada depois) líquido por dia não piora na simulação livre de 1 segundo: NÃO (-74.7 contra -25.1).

Limites da candidata: os limites em ATR escolhidos na seleção ficaram na borda inferior da grade testada, o que costuma indicar ajuste ao período; o teste acima é o que vale. O aviso disparou em 9 de 11 operações nos dados de 1 segundo: quando dispara em quase todas, informa pouco.

**Resultado: não passou. Fica como opção DESLIGADA, rotulada "não comprovado no teste": reduz a devolução média e não mostrou perda mensurável.** O aviso fica DESLIGADO: só 9 saídas rápidas nos dados de 1 segundo, amostra insuficiente para dizer que ele vem antes.

## Perfil Agressivo

Saída de hoje: recuo de 1.48 ATR entre fechamentos, máximo de 17 candles, sinal contrário.

### Seleção (2025-01-01 a 2026-06-30, M1, regras no fechamento, mesmas entradas)

| Regra | Operações | Líquido por op. | Bruto por op. | Acerto após custo | Devolução do melhor ponto (US$) | Devolução (ATR) | Capturado do MFE | Operações cortadas | Cortes cedo demais | Diferença pareada ± EP |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Hoje | 75686 | -7.72 | -1.32 | 33.0% | 113.4 | 2.20 | -1% | 0.0% | 0.0% | +0.00 ± 0.00 |
| (a) devolução de 0.5 ATR depois de 0.5 ATR a favor | 75686 | -5.35 | 1.05 | 43.6% | 71.4 | 1.41 | 1% | 60.6% | 50.7% | +2.37 ± 0.39 |
| (b) velocidade contrária de 0.75 ATR em 60 s | 75686 | -6.64 | -0.24 | 34.9% | 98.9 | 1.90 | -0% | 37.2% | 32.3% | +1.09 ± 0.25 |
| (c) pavio de 0.5 ATR após novo extremo | 75686 | -5.60 | 0.80 | 36.5% | 71.8 | 1.44 | 1% | 57.0% | 51.7% | +2.12 ± 0.39 |
| (a)+(b)+(c) | 75686 | -4.98 | 1.42 | 38.1% | 62.7 | 1.25 | 1% | 74.9% | 49.1% | +2.74 ± 0.42 |

Candidata do perfil (maior diferença pareada na seleção): **(a)+(b)+(c)**.

### Teste (2026-07-01 a 2026-12-02, M1, regras no fechamento, mesmas entradas)

| Regra | Operações | Líquido por op. | Bruto por op. | Acerto após custo | Devolução do melhor ponto (US$) | Devolução (ATR) | Capturado do MFE | Operações cortadas | Cortes cedo demais | Diferença pareada ± EP |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Hoje | 21853 | -5.75 | 0.65 | 32.0% | 76.3 | 2.29 | 1% | 0.0% | 0.0% | +0.00 ± 0.00 |
| (a) devolução de 0.5 ATR depois de 0.5 ATR a favor | 21853 | -4.85 | 1.55 | 41.2% | 48.2 | 1.51 | 2% | 57.7% | 49.5% | +0.90 ± 0.46 |
| (b) velocidade contrária de 0.75 ATR em 60 s | 21853 | -4.90 | 1.50 | 33.8% | 66.5 | 2.00 | 2% | 35.0% | 31.8% | +0.85 ± 0.30 |
| (c) pavio de 0.5 ATR após novo extremo | 21853 | -4.71 | 1.69 | 35.2% | 48.6 | 1.55 | 2% | 53.4% | 50.0% | +1.04 ± 0.48 |
| (a)+(b)+(c) | 21853 | -4.66 | 1.74 | 36.5% | 42.8 | 1.36 | 2% | 71.1% | 47.8% | +1.09 ± 0.51 |

### Teste nos dados de 1 segundo (694 operações em 5.47 dias, regras a cada segundo, mesmas entradas)

| Regra | Operações | Líquido por op. | Bruto por op. | Acerto após custo | Devolução do melhor ponto (US$) | Devolução (ATR) | Capturado do MFE | Operações cortadas | Cortes cedo demais | Diferença pareada ± EP |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Hoje | 694 | -9.60 | -3.20 | 32.1% | 119.7 | 2.11 | -3% | 0.0% | 0.0% | +0.00 ± 0.00 |
| (a) devolução de 0.5 ATR depois de 0.5 ATR a favor | 694 | -6.76 | -0.36 | 52.9% | 54.7 | 0.95 | -0% | 69.2% | 66.3% | +2.84 ± 2.99 |
| (b) velocidade contrária de 0.75 ATR em 60 s | 694 | -4.61 | 1.79 | 32.1% | 53.1 | 0.91 | 2% | 98.7% | 49.8% | +4.99 ± 2.59 |
| (c) pavio de 0.5 ATR após novo extremo | 694 | -6.77 | -0.37 | 34.1% | 47.8 | 0.85 | -0% | 78.8% | 64.5% | +2.83 ± 3.06 |
| (a)+(b)+(c) | 694 | -6.20 | 0.20 | 33.6% | 37.9 | 0.66 | 0% | 99.3% | 59.9% | +3.40 ± 3.23 |
| Candidata, só no fechamento do candle (mesmos dias) | 694 | -4.53 | 1.87 | 38.3% | 61.3 | 1.06 | 2% | 81.4% | 51.9% | +5.07 ± 2.13 |

### Simulação livre (reentradas incluídas; depois de uma saída rápida o mesmo lado fica bloqueado por 3 candles)

| Período · regra | Operações | Por dia | Líquido por op. | Bruto por op. | Líquido por dia |
|---|---|---|---|---|---|
| Teste M1 · hoje | 21853 | 141.0 | -5.75 | 0.65 | -810.6 |
| Teste M1 · (a) devolução de 0.5 ATR depois de 0.5 ATR a favor | 25780 | 166.3 | -4.90 | 1.50 | -815.4 |
| Teste M1 · (b) velocidade contrária de 0.75 ATR em 60 s | 23109 | 149.1 | -5.20 | 1.20 | -775.6 |
| Teste M1 · (c) pavio de 0.5 ATR após novo extremo | 25674 | 165.6 | -4.85 | 1.55 | -803.0 |
| Teste M1 · (a)+(b)+(c) | 26905 | 173.6 | -4.77 | 1.63 | -827.9 |
| 1 segundo · hoje | 694 | 126.8 | -9.60 | -3.20 | -1217.2 |
| 1 segundo · (a) devolução de 0.5 ATR depois de 0.5 ATR a favor | 899 | 164.2 | -10.30 | -3.90 | -1691.0 |
| 1 segundo · (b) velocidade contrária de 0.75 ATR em 60 s | 913 | 166.8 | -6.15 | 0.25 | -1025.3 |
| 1 segundo · (c) pavio de 0.5 ATR após novo extremo | 934 | 170.6 | -6.83 | -0.43 | -1165.4 |
| 1 segundo · (a)+(b)+(c) | 981 | 179.2 | -6.15 | 0.25 | -1102.6 |

### Aviso "operação devolvendo" da candidata (limites em 60%)

Dados de 1 segundo: 689 saídas rápidas; em 90% delas o aviso veio antes (mediana de 14 s antes). Avisos em 693 de 694 operações; alarme falso (a saída de hoje terminou em preço MELHOR que o do aviso) em 31% dos avisos. No M1 do teste (regras no fechamento): avisos em 17009 de 21853 operações, alarme falso em 31%.

### Veredito do perfil Agressivo

Candidata: (a)+(b)+(c). (1) melhora de mais de 2 EP no M1: sim (+1.09 ± 0.51). (2) bruto por operação não piora na simulação livre: sim (1.63 contra 0.65). (3) líquido por dia melhora: NÃO (-827.9 contra -810.6; 173.6 contra 141.0 operações por dia). (4) devolução menor nos dados de 1 segundo, com 30 operações: sim (37.9 contra 119.7 em 694 operações; diferença pareada +3.40 ± 3.23). (5, acrescentada depois) líquido por dia não piora na simulação livre de 1 segundo: sim (-1102.6 contra -1217.2).

Limites da candidata: os limites em ATR escolhidos na seleção ficaram na borda inferior da grade testada, o que costuma indicar ajuste ao período; o teste acima é o que vale. O aviso disparou em 693 de 694 operações nos dados de 1 segundo: quando dispara em quase todas, informa pouco.

**Resultado: não passou. Fica como opção DESLIGADA, rotulada "não comprovado no teste": reduz a devolução média e não mostrou perda mensurável.** O aviso "operação devolvendo" fica LIGADO (veio antes da saída rápida na maioria dos casos).

## Perfil Ultra agressivo

Saída de hoje: recuo de 0.97 ATR entre fechamentos, máximo de 11 candles, sinal contrário.

### Seleção (2025-01-01 a 2026-06-30, M1, regras no fechamento, mesmas entradas)

| Regra | Operações | Líquido por op. | Bruto por op. | Acerto após custo | Devolução do melhor ponto (US$) | Devolução (ATR) | Capturado do MFE | Operações cortadas | Cortes cedo demais | Diferença pareada ± EP |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Hoje | 160305 | -5.64 | 0.76 | 31.0% | 82.0 | 1.62 | 1% | 0.0% | 0.0% | +0.00 ± 0.00 |
| (a) devolução de 0.5 ATR depois de 0.5 ATR a favor | 160305 | -4.53 | 1.87 | 38.5% | 61.3 | 1.22 | 2% | 42.4% | 45.7% | +1.11 ± 0.18 |
| (b) velocidade contrária de 0.75 ATR em 60 s | 160305 | -5.46 | 0.94 | 31.8% | 79.7 | 1.57 | 1% | 8.6% | 30.0% | +0.18 ± 0.06 |
| (c) pavio de 0.5 ATR após novo extremo | 160305 | -4.56 | 1.84 | 34.5% | 62.0 | 1.25 | 2% | 38.3% | 46.5% | +1.08 ± 0.17 |
| (a)+(b)+(c) | 160305 | -4.42 | 1.98 | 36.3% | 57.9 | 1.17 | 2% | 49.1% | 45.3% | +1.22 ± 0.19 |

Candidata do perfil (maior diferença pareada na seleção): **(a)+(b)+(c)**.

### Teste (2026-07-01 a 2026-12-02, M1, regras no fechamento, mesmas entradas)

| Regra | Operações | Líquido por op. | Bruto por op. | Acerto após custo | Devolução do melhor ponto (US$) | Devolução (ATR) | Capturado do MFE | Operações cortadas | Cortes cedo demais | Diferença pareada ± EP |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Hoje | 45457 | -5.03 | 1.37 | 29.8% | 55.7 | 1.70 | 2% | 0.0% | 0.0% | +0.00 ± 0.00 |
| (a) devolução de 0.5 ATR depois de 0.5 ATR a favor | 45457 | -4.45 | 1.95 | 36.5% | 41.8 | 1.30 | 3% | 40.0% | 44.4% | +0.58 ± 0.23 |
| (b) velocidade contrária de 0.75 ATR em 60 s | 45457 | -5.03 | 1.37 | 30.5% | 54.2 | 1.65 | 2% | 8.2% | 30.7% | -0.01 ± 0.10 |
| (c) pavio de 0.5 ATR após novo extremo | 45457 | -4.37 | 2.03 | 33.1% | 42.2 | 1.33 | 4% | 36.2% | 44.7% | +0.65 ± 0.22 |
| (a)+(b)+(c) | 45457 | -4.31 | 2.09 | 34.7% | 39.6 | 1.25 | 4% | 46.5% | 44.0% | +0.72 ± 0.26 |

### Teste nos dados de 1 segundo (1581 operações em 5.47 dias, regras a cada segundo, mesmas entradas)

| Regra | Operações | Líquido por op. | Bruto por op. | Acerto após custo | Devolução do melhor ponto (US$) | Devolução (ATR) | Capturado do MFE | Operações cortadas | Cortes cedo demais | Diferença pareada ± EP |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Hoje | 1581 | -3.97 | 2.43 | 28.9% | 81.0 | 1.48 | 3% | 0.0% | 0.0% | +0.00 ± 0.00 |
| (a) devolução de 0.5 ATR depois de 0.5 ATR a favor | 1581 | -3.03 | 3.37 | 46.0% | 45.6 | 0.83 | 4% | 61.2% | 54.9% | +0.94 ± 1.57 |
| (b) velocidade contrária de 0.75 ATR em 60 s | 1581 | -3.12 | 3.28 | 32.3% | 49.6 | 0.89 | 4% | 92.3% | 34.0% | +0.85 ± 1.65 |
| (c) pavio de 0.5 ATR após novo extremo | 1581 | -4.38 | 2.02 | 33.3% | 42.4 | 0.77 | 2% | 72.9% | 52.4% | -0.41 ± 0.99 |
| (a)+(b)+(c) | 1581 | -3.61 | 2.79 | 34.9% | 36.2 | 0.66 | 3% | 95.8% | 45.6% | +0.36 ± 1.73 |
| Candidata, só no fechamento do candle (mesmos dias) | 1581 | -5.34 | 1.06 | 35.0% | 56.0 | 1.01 | 1% | 56.1% | 47.9% | -1.37 ± 1.36 |

### Simulação livre (reentradas incluídas; depois de uma saída rápida o mesmo lado fica bloqueado por 3 candles)

| Período · regra | Operações | Por dia | Líquido por op. | Bruto por op. | Líquido por dia |
|---|---|---|---|---|---|
| Teste M1 · hoje | 45457 | 293.3 | -5.03 | 1.37 | -1474.3 |
| Teste M1 · (a) devolução de 0.5 ATR depois de 0.5 ATR a favor | 48267 | 311.4 | -4.68 | 1.72 | -1457.5 |
| Teste M1 · (b) velocidade contrária de 0.75 ATR em 60 s | 45550 | 293.9 | -4.99 | 1.41 | -1465.5 |
| Teste M1 · (c) pavio de 0.5 ATR após novo extremo | 48241 | 311.2 | -4.51 | 1.89 | -1405.1 |
| Teste M1 · (a)+(b)+(c) | 48922 | 315.6 | -4.57 | 1.83 | -1443.5 |
| 1 segundo · hoje | 1581 | 288.8 | -3.97 | 2.43 | -1145.5 |
| 1 segundo · (a) devolução de 0.5 ATR depois de 0.5 ATR a favor | 1746 | 319.0 | -4.49 | 1.91 | -1433.4 |
| 1 segundo · (b) velocidade contrária de 0.75 ATR em 60 s | 1577 | 288.1 | -5.06 | 1.34 | -1458.4 |
| 1 segundo · (c) pavio de 0.5 ATR após novo extremo | 1734 | 316.8 | -6.23 | 0.17 | -1974.5 |
| 1 segundo · (a)+(b)+(c) | 1706 | 311.7 | -5.46 | 0.94 | -1701.5 |

### Aviso "operação devolvendo" da candidata (limites em 60%)

Dados de 1 segundo: 1514 saídas rápidas; em 88% delas o aviso veio antes (mediana de 12 s antes). Avisos em 1577 de 1581 operações; alarme falso (a saída de hoje terminou em preço MELHOR que o do aviso) em 29% dos avisos. No M1 do teste (regras no fechamento): avisos em 25451 de 45457 operações, alarme falso em 31%.

### Veredito do perfil Ultra agressivo

Candidata: (a)+(b)+(c). (1) melhora de mais de 2 EP no M1: sim (+0.72 ± 0.26). (2) bruto por operação não piora na simulação livre: sim (1.83 contra 1.37). (3) líquido por dia melhora: sim (-1443.5 contra -1474.3; 315.6 contra 293.3 operações por dia). (4) devolução menor nos dados de 1 segundo, com 30 operações: sim (36.2 contra 81.0 em 1581 operações; diferença pareada +0.36 ± 1.73). (5, acrescentada depois) líquido por dia não piora na simulação livre de 1 segundo: NÃO (-1701.5 contra -1145.5).

Pela regra como foi escrita antes (condições 1 a 4) este perfil teria passado. Ele foi rebaixado pela condição 5, acrescentada depois de ver os números: a única medição do que o aplicativo realmente faria (regras dentro do candle, com reentradas) ficou pior que a saída de hoje.

Limites da candidata: os limites em ATR escolhidos na seleção ficaram na borda inferior da grade testada, o que costuma indicar ajuste ao período; o teste acima é o que vale. O aviso disparou em 1577 de 1581 operações nos dados de 1 segundo: quando dispara em quase todas, informa pouco.

**Resultado: não passou. Fica como opção DESLIGADA, rotulada "não comprovado no teste": reduz a devolução média e não mostrou perda mensurável.** O aviso "operação devolvendo" fica LIGADO (veio antes da saída rápida na maioria dos casos).

## O painel acerta 100% das entradas?

Não. Medido no período de teste (2026-07-01 a 2026-12-02), com a saída de hoje, por 1 BTC, custo de US$ 6.4 incluído no líquido:

| Perfil | Entradas | Por dia | Terminaram com ganho depois do custo | Líquido por operação | Bruto por operação |
|---|---|---|---|---|---|
| Conservador | 200 | 1.3 | 32.5% | -9.93 | -3.53 |
| Agressivo | 21853 | 141.0 | 32.0% | -5.75 | 0.65 |
| Ultra agressivo | 45457 | 293.3 | 29.8% | -5.03 | 1.37 |

A maioria das entradas termina no prejuízo depois do custo, nos três perfis, e o resultado médio por operação é negativo. Seguir todas as entradas do painel perdeu dinheiro nesse período. Uma saída mais rápida muda o quanto se devolve; não transforma essas entradas em entradas certas.

## Leitura das colunas

- Diferença pareada: resultado com a regra menos resultado de hoje, na MESMA operação, média por operação; EP = erro-padrão por blocos de dia. Dentro de ±2 EP é ruído.
- Devolução do melhor ponto: distância entre o melhor preço que a operação viu e o preço do sinal de saída.
- Capturado do MFE: soma do bruto dividida pela soma da melhor excursão a favor até a saída de hoje (mesmo denominador em todas as linhas).
- Cortes cedo demais: parcela dos cortes depois dos quais o preço ainda passou do melhor ponto anterior antes da saída de hoje. O painel não tem alvo; este é o critério de "teria ido além".
