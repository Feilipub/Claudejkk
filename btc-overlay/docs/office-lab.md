# Escritório do Tony — 500 capangas scalpers M1: o que foi medido

`TonyOffice` (engine): 500 regras M1 diferentes, 10 famílias × 50 combinações de parâmetros (Momento, Médias, RSI, Rompimento,
Armadilha, Bandas, Impulso, Pullback, Fluxo, Faixa). Cada uma vota compra/venda/nada em todo candle fechado. Cada chamada é conferida
3 candles depois contra o preço que veio; o peso de cada capanga é o próprio placar recente (média móvel do resultado em ATR);
placar negativo = banco (peso zero). Não há IA: são regras e contagem. Nada foi ajustado aos dados (grade fixa de parâmetros).

Medição (`OfficeLab`, BTCUSDT M1, 90 dias — `last90.csv`, sem dado de agressão, então a família Fluxo ficou calada; custo US$ 6,40):
sem operação aberta e escritório com lado no candle fechado → entrada na abertura seguinte, stop 1 ATR, alvo 2 ATR, 30 candles,
stop conferido antes do alvo dentro do candle. Três terços de 30 dias:

| Regra | Terço | Operações (por dia) | Líquido/op (± EP) | Bruto/op | Com lucro |
|---|---|---|---|---|---|
| Escritório ponderado (a que o app usa) | 1 | 9.693 (315) | −3,69 ± 0,69 | +2,71 | 36,4% |
| | 2 | 9.168 (298) | −4,51 ± 0,66 | +1,89 | 35,8% |
| | 3 | 9.217 (300) | −4,77 ± 0,96 | +1,63 | 34,3% |
| Maioria simples | 1 | 9.644 (313) | −3,48 ± 0,70 | +2,92 | 36,6% |
| | 2 | 9.151 (297) | −4,57 ± 0,66 | +1,83 | 35,9% |
| | 3 | 9.396 (305) | −6,20 ± 0,94 | +0,20 | 33,6% |
| CONTRA o escritório | 1 | 9.519 (309) | −3,92 ± 0,69 | +2,48 | 36,0% |
| | 2 | 8.999 (292) | −3,20 ± 0,67 | +3,20 | 37,0% |
| | 3 | 9.158 (298) | −3,62 ± 0,96 | +2,78 | 35,6% |

**Conclusão.** O escritório entrega entradas o tempo todo (cerca de 300 por dia), mas não mostrou vantagem: operar contra ele dá
resultado igual ou melhor, e em todos os casos o resultado depois do custo é negativo, perto do próprio custo. O perfil Contínuo
existe porque o usuário pediu entradas contínuas; ele não é mais preciso que os outros e é o que mais perde por dia.
A medição simula a regra do Contínuo fora do motor completo (sem Central de Risco, sem veto de dados); não foi feita em XAUUSD.
