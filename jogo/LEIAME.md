# Criaturas do Brasil — versão base 0.1

Arquivo jogável: `jogo/criaturas-do-brasil.html` (um HTML só, funciona offline no celular e no PC).

## Como montar de novo
```
python3 -I tools/sprites/converter_criaturas.py <pasta com as 60 .webp> jogo/assets   # só se mudar as artes
python3 -I tools/build.py                                                             # gera o HTML único
```
Para desenvolver, abra `jogo/index.html` (carrega `src/*.js` e `assets/`).

## Estrutura
| Arquivo | O que tem |
|---|---|
| `src/dados.js` | tipos, tabela de eficácia, golpes, regras da batalha, regiões, iniciais, treinadores, lore |
| `dados/bestiario.json` | as 60 criaturas (nome, animal, tipos — exatamente como no README) |
| `src/sprites.js` | herói/NPCs/iniciais quadro a quadro (4 direções x 4 quadros + parado) e animação das 60 por fatias |
| `src/tiles.js` | tiles 16x16 por bioma |
| `src/mapa.js` | mundo padrão 72x54 e leitura do JSON do editor (formato documentado no topo do arquivo) |
| `src/jogo.js` | laço, movimento por tile, batalha em tempo real, captura, treinadores, menus, salvar |
| `tools/sprites/` | conversor de traço único (paleta mestra de 64 cores, até 15 cores por sprite, contorno 1 px) |

## Lore (resumo)
O Ipê Ancestral, cujas raízes tocavam todos os biomas, deu origem às Criaturas. O Bando Cinzento o incendiou
para caçar criaturas raras. Sobraram seis Sementes de Ipê, guardadas pelos Guardiões de cada bioma
(Jussara do Cerrado, Tchê Lauro do Pampa, Dona Aurora do Pantanal, Iberê da Mata Atlântica, Seu Bento da Caatinga,
Iara da Amazônia). O jogador, guiado pelo Prof. Ipê, reúne as sementes e completa a Brasilex.

## Referências usadas (só ideias e números, nenhum código copiado)
- pret/pokeemerald — ritmo de caminhada (1 tile a cada 16 quadros; ciclo parado/pé esq./parado/pé dir.).
- smogon/pokemon-showdown (MIT) — estrutura da fórmula de dano e da tabela de tipos, reescritas.
- KilledByAPixel/LittleJS (MIT) — escala inteira sem suavização.
- pagefaultgames/pokerogue (AGPL) — só referência visual; código não usado por causa da licença.

## Provisório (aguardando o Felipe)
- Atributos, golpes e evoluções das 60: provisórios por tamanho/tipo até chegarem as fichas do bestiário.
- Herói e iniciais: desenho provisório; serão refeitos com geração por IA + conversor de traço único.
- As 60 no mapa usam o desenho de lado nas 4 direções (espelhado), com patas animadas por fatias;
  folhas completas 4x4 por criatura ainda não existem.
- Formato real do JSON do editor: precisa de um exemplo exportado para confirmar o leitor.
