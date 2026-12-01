# ⚔️ Reinos da Live — Como usar

MMO RPG interativo para **TikTok LIVE**. Quem assiste à sua live vira herói:
comenta para atacar, manda likes para encher a Fúria e envia presentes para
chamar meteoros, dragões e poderes lendários. O progresso de cada espectador
(nível, ouro e equipamento) fica salvo entre uma live e outra.

![Overlay](../production/qa/evidence/overlay-battle-2026-12-01.png)

---

## 🚀 Jeito mais fácil — 1 clique, roda no GitHub (grátis)

1. Entre no GitHub com a sua conta e clique:

   [![Abrir no GitHub Codespaces](https://github.com/codespaces/badge.svg)](https://codespaces.new/feilipub/claudejkk?ref=ccr-af6dbe52-5tndak)

2. Clique em **Create codespace** e espere uns 2 minutos. Tudo é instalado e
   iniciado sozinho, e o arquivo **LINKS.md** abre com os seus dois links.
3. Abra o link do **Painel**, digite seu @ e clique em **Conectar** (com a live já começada).
4. No **TikTok LIVE Studio**: **Adicionar fonte → Link**, cole o link do **Overlay**, tamanho 1080×1920.
5. Deixe a aba do Codespace aberta durante a live.

> O GitHub dá 60 horas grátis por mês. Para o Codespace não desligar no meio
> da live, vá em github.com/settings/codespaces → **Default idle timeout** → 240 minutos.
> Para desligar depois: github.com/codespaces → ⋯ → **Stop codespace**.

## ☁️ Opção A — Online no Render

1. Clique no botão (precisa de uma conta grátis no Render, entre com o GitHub):

   [![Deploy to Render](https://render.com/images/deploy-to-render-button.svg)](https://render.com/deploy?repo=https://github.com/feilipub/claudejkk)

2. Quando ele pedir `TIKTOK_USERNAME`, coloque o seu @ (sem o @).
3. Espere uns 3 minutos. Você recebe um endereço como `https://reinos-da-live.onrender.com`.
4. No **TikTok LIVE Studio**: **Adicionar fonte → Link** (ou "Navegador"), cole esse endereço, tamanho 1080×1920.
5. **Comece a live.** O jogo se conecta sozinho em até 15 segundos.

Painel de controle: `https://SEU-ENDERECO/admin.html?token=TOKEN`. O token
fica em Render → serviço → **Environment** → `ADMIN_TOKEN`.

> No plano grátis o servidor "dorme" depois de 15 min sem acesso e o save dos
> jogadores zera quando ele reinicia. Para manter o progresso, use o plano pago
> com disco, ou rode no seu PC (Opção B).

## 💻 Opção B — No seu computador

### 1. Instalação (uma vez só)

1. Instale o **Node.js 20 ou mais novo**: https://nodejs.org (versão LTS).
2. Baixe este projeto (botão **Code → Download ZIP** no GitHub) e extraia.
3. **Windows:** dê dois cliques em `iniciar.bat`.
   **Mac/Linux:** rode `./iniciar.sh` no terminal.

Na primeira vez ele instala as dependências, cria o arquivo `.env` e abre o
painel em `http://localhost:3000/admin.html`.

## 2. Testar sem estar ao vivo

No painel, clique em **▶ Ligar espectadores falsos**. Aparecem uns 18
espectadores simulados comentando, curtindo e mandando presentes. Também dá
para disparar cada evento pelos botões (Rosa, Leão, likes e outros).

Para iniciar direto em modo simulação: `npm run sim`.

## 3. Colocar na sua LIVE

1. Comece a live no TikTok (pelo **TikTok LIVE Studio** no PC ou pelo **OBS**).
2. Adicione uma fonte de **Navegador / Browser / Link** com:
   - URL: `http://localhost:3000/`
   - Largura **1080**, altura **1920**
   - Para usar só os personagens por cima da câmera: `http://localhost:3000/?transparent=1`
3. No painel, digite seu `@usuario` e clique em **Conectar**. O status fica
   como `conectado em @...`.

Para conectar sozinho toda vez, coloque no `.env`:

```
TIKTOK_USERNAME=seu_usuario
```

> A conexão usa a biblioteca não oficial
> [tiktok-live-connector](https://github.com/zerodytrash/TikTok-Live-Connector).
> Se a conexão falhar muito, crie uma chave grátis em https://www.eulerstream.com
> e coloque em `SIGN_API_KEY=` no `.env`.

---

## 🎮 Como os espectadores jogam

| O espectador faz | O que acontece |
|---|---|
| Comenta qualquer coisa | Entra no jogo com uma classe aleatória |
| `guerreiro` / `mago` / `arqueiro` / `clerigo` | Escolhe ou troca de classe |
| `a`, `1` ou `atacar` | **Golpe forte** (3× dano, espera de 3 s) |
| `s`, `2` ou `skill` | **Especial da classe** (espera de 15 s) |
| `3` ou `upgrade` | Compra equipamento com o ouro (+15% de status por tier) |
| `eu` ou `status` | Mostra nível, ouro e abates em cima do herói |
| ❤️ Likes | Dano direto no inimigo + enche a **Fúria da Torcida** (dano ×2 por 10 s) |
| ➕ Seguir | Poção (revive e cura) + 50 de ouro |
| 📣 Compartilhar | Grupo inteiro com +50% de dano por 15 s |

### Especiais

- ⚔️ **Guerreiro, Golpe Titânico:** 6× de dano e provoca os inimigos (recebe metade do dano)
- 🔮 **Mago, Chuva de Fogo:** acerta todos os inimigos
- 🏹 **Arqueiro, Flecha Tripla:** 3 flechas fortes
- ✨ **Clérigo, Bênção Divina:** cura o grupo e revive um aliado

### 🎁 Presentes (pelo total de diamantes)

| Diamantes | Efeito |
|---|---|
| 1+ (Rosa) | Cura quem mandou e todo o grupo |
| 5+ | Ressurreição em massa |
| 10+ | Chuva de meteoros (dano proporcional aos diamantes) |
| 100+ | Dragão aliado por 30 s |
| 500+ | Poder lendário: limpa a onda, tira 35% da vida do chefe, revive todos e dá +1 de equipamento |

Todo presente também dá ouro e XP para quem enviou.

### O mundo

- 6 regiões (Floresta, Cavernas, Pântano, Deserto, Picos Congelados, Fortaleza do Caos)
- 10 ondas por região, com um **chefe** na 10ª
- Depois da última região começa um **novo ciclo**, mais difícil
- Se todo o grupo morre, volta para o início da região
- Heróis mortos revivem sozinhos depois de 20 s
- Até 30 heróis na tela ao mesmo tempo, os outros esperam na fila. Quem fica
  15 min sem interagir sai e libera a vaga.

---

## ⚙️ Personalizar

Todos os números do jogo ficam em **`assets/data/game_config.json`**: vida,
dano, recompensas, efeitos dos presentes, nomes das regiões e monstros,
comandos aceitos. Edite e reinicie o servidor.

O progresso dos jogadores fica em `saves/players.json`. Para zerar tudo, apague
esse arquivo.

| Variável no `.env` | Para que serve |
|---|---|
| `TIKTOK_USERNAME` | Conecta automaticamente na sua live |
| `PORT` | Porta do servidor (padrão 3000) |
| `SIGN_API_KEY` | Chave Euler Stream (conexão mais estável) |
| `ADMIN_TOKEN` | Protege o painel: acesse `/admin.html?token=SEU_TOKEN` |
| `SIMULATE=1` | Liga a simulação ao iniciar |

## 🧪 Desenvolvimento

```bash
npm install
npm test        # testes automatizados da lógica do jogo
npm run sim     # servidor com espectadores falsos
```

Estrutura:

```
src/server/game/game.js   regras do jogo (sem I/O, testável)
src/server/index.js       servidor HTTP + WebSocket + loop
src/server/tiktok.js      conexão com a LIVE do TikTok
src/server/simulator.js   espectadores falsos
src/server/store.js       save dos jogadores
src/public/overlay.js     visual (canvas 1080x1920)
src/public/admin.html     painel de controle
assets/data/game_config.json   balanceamento
tests/unit/game/          testes
```
