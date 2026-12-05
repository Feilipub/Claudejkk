# Salas — saída calculada por indicadores: o que foi medido

`RoomExit` lê a operação aberta das salas contra indicadores a cada atualização e manda FECHAR antes do alvo fixo, do stop ou do relógio.
Regras testadas (`RoomExitLab`, BTCUSDT M1, 180 dias; escolha nos primeiros 120, teste nos últimos 60; custo US$ 6,40; candles fechados;
mesa das salas como é distribuída):

| Regra sozinha | Escolha: líquido/op | Teste: líquido/op (± EP) | Teste: acerto | Duração |
|---|---|---|---|---|
| Base (alvo, stop, relógio, virada) | −4,24 | −3,59 ± 0,42 | 39,2% | 2,1 min |
| Momento virou (candle forte contra) | −4,51 | −3,85 ± 0,40 | 37,5% | 2,0 |
| Devolução 0,6/0,3 ATR | −3,97 | −3,34 ± 0,38 | 41,4% | 1,8 |
| Devolução 1,0/0,5 ATR | −4,17 | −3,35 ± 0,40 | 40,8% | 2,0 |
| Corte antes do stop (50% / 70%) | −4,36 | −3,62 / −3,61 | 39,0% | 2,1 |
| Alvo calculado na banda | −3,90 | −3,12 ± 0,41 | 40,9% | 2,0 |
| Preço parado na metade do tempo | −4,26 | −3,60 ± 0,42 | 38,8% | 2,1 |

Combinação escolhida no período de escolha (72 testadas): **alvo calculado na banda + trava de devolução 0,4/0,2 ATR** — escolha −3,67;
teste **−3,12 ± 0,35**, acerto 42,3%, duração 1,6 min (14.890 operações: 6.048 por tempo, 3.878 stop, 2.810 trava, 1.438 alvo fixo, 716 alvo calculado).

**Conclusão.** A saída calculada melhora o resultado em cerca de 0,5 por operação e encurta as operações, mas a diferença no teste é de
pouco mais de um erro-padrão e as salas **continuam sem pagar o custo**. As regras "momento virou" e "corte antes do stop" pioraram
o resultado e ficam desligadas. No aplicativo a trava é conferida a cada atualização de preço (dentro do candle), o que não foi medido.
Os planos de duração das salas (`RoomStats`) foram escolhidos antes em dados que incluem este período.
