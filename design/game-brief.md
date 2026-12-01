# Game Brief: Reinos da Live

## Conceito

MMO RPG cooperativo jogado pela audiência de uma TikTok LIVE. Cada espectador
vira um herói persistente. O grupo luta sozinho (auto-battle), e a audiência
interfere pelo chat, pelos likes e pelos presentes. O streamer só apresenta.

## Pilares

1. **Zero atrito:** qualquer comentário já coloca o espectador no jogo.
2. **Todo gesto conta:** comentário, like, follow, share e presente têm efeito visível na hora.
3. **Progressão que traz de volta:** nível, ouro e equipamento salvos entre lives.
4. **Espetáculo para quem só assiste:** números de dano, chefes, alertas de presente e tremor de tela.

## Loop principal

Ondas de inimigos → os heróis atacam sozinhos → os espectadores usam comandos e
mandam likes e presentes → inimigos morrem → XP e ouro → nível e equipamento →
chefe a cada 10 ondas → próxima região → novo ciclo depois da 6ª região.

## Plataforma e tecnologia

Overlay HTML5 Canvas (1080×1920) servido por Node.js. Eventos da live via
`tiktok-live-connector` v2. A simulação roda no servidor (fonte da verdade) e
manda o estado por WebSocket. Escolhemos web em vez de engine porque uma
fonte de navegador entra direto no OBS e no TikTok LIVE Studio, sem build.

## Fórmulas (valores em `assets/data/game_config.json`)

| Fórmula | Definição |
|---|---|
| XP para o próximo nível | `xp_base × nível^xp_exponent` |
| HP do herói | `hp_classe × (1 + hp_per_level × (nível−1)) × (1 + gear_bonus_per_tier × tier)` |
| ATK do herói | `atk_classe × (1 + atk_per_level × (nível−1)) × (1 + gear_bonus_per_tier × tier)` |
| Custo de equipamento | `gear_cost_base × gear_cost_mult^tier` |
| HP base do inimigo | `base_hp × hp_growth_per_wave^(ondaGlobal−1) × cycle_difficulty_mult^ciclo` |
| Escala por tamanho do grupo | `1 + party_hp_scale × (heróis−1)` (metade disso nos monstros comuns) |
| HP do chefe | `HP base × boss_hp_mult × escala do grupo` |
| Multiplicador de dano | `rage_damage_mult` (Fúria) × `share_buff_mult` (share), quando ativos |
| Meteoro | `diamantes × meteor_damage_per_diamond × (1 + 0.15 × ondaGlobal)` |

Os valores foram ajustados com uma simulação headless de 20 minutos:

- **18 espectadores, sem presentes:** cerca de 1 região a cada 8 a 10 min, com wipes ocasionais.
- **Com presentes frequentes:** 4 regiões em 12 min, e então uma parede de dificuldade que pede mais presentes.

## Critérios de aceitação

- [x] Comentário entra no jogo; comandos de classe, ataque, skill e upgrade funcionam
- [x] Likes causam dano e ativam a Fúria
- [x] 5 faixas de presente com efeitos distintos
- [x] Progresso persiste entre sessões
- [x] Fila quando o grupo está cheio
- [x] Chefe a cada 10 ondas, 6 regiões, ciclos
- [x] Simulação longa sem NaN nem exceções (testes automatizados)
- [x] Overlay verificado com screenshot (`production/qa/evidence/`)
