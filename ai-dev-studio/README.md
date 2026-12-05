# AI Dev Studio

**One owner. Multiple AI teams.** Uma empresa de desenvolvimento de software operada por
agentes de IA: um CTO orquestrador e dez escritórios especializados que planejam, programam,
revisam, testam e fazem o build de projetos reais.

Não é um chat nem uma tela que simula escritórios. Cada agente é um processo real que lê e
altera arquivos em uma worktree git isolada e executa comandos de verdade. Nada chega ao seu
projeto sem revisão, testes e a sua aprovação.

## Como funciona

```
Seu pedido ─▶ CTO analisa o projeto e monta o plano (só os escritórios necessários)
           ─▶ [você aprova o plano, se o pedido for médio ou grande]
           ─▶ cada tarefa: agente trabalha em branch + worktree próprios
                           ─▶ Code Review aprova ou rejeita (rejeição volta ao autor)
                           ─▶ integração no branch do pedido (conflito = autor resolve + nova revisão)
           ─▶ auditoria de Segurança / Desempenho quando o plano pede
           ─▶ testes do projeto executados de verdade (falha → Debugging & Repair → de novo)
           ─▶ build do projeto (quando existe)
           ─▶ VOCÊ aprova a entrega ─▶ checkpoint ─▶ merge em main ─▶ versão vN ─▶ memória atualizada
```

Estados de um pedido: `ANALYZING → PLANNING → ASSIGNING TASKS → CODING → REVIEWING →
DEBUGGING → TESTING → BUILDING → WAITING FOR APPROVAL → COMPLETED`
(mais `FAILED`, `CANCELLED` e `INTERRUPTED`, que existem porque coisas falham de verdade).

### Os escritórios

| # | Escritório | Faz |
|---|---|---|
| — | **CTO** | Entende o pedido, lê o projeto, divide em tarefas, define dependências e donos de arquivos |
| 01 | Software Architects | Estrutura, contratos, tecnologias; mantém a documentação de arquitetura |
| 02 | Frontend & UI Design | Telas, componentes, responsividade, acessibilidade |
| 03 | Backend Engineers | APIs, banco, autenticação, lógica de negócio, integrações |
| 04 | AI Engineering | Integração de modelos, agentes, ferramentas, automações |
| 05 | Debugging & Repair | Reproduz a falha, acha a causa raiz, corrige e prova |
| 06 | QA & Testing | Escreve e roda testes que falhariam se a função estivesse quebrada |
| 07 | Security Engineers | Autenticação, segredos, entradas inseguras, dependências |
| 08 | Performance Engineers | Inicialização, memória, CPU, rede, banco |
| 09 | DevOps & Release | Builds, empacotamento (APK etc.), CI, versionamento |
| 10 | Code Review & Final Audit | Último portão: aprova ou rejeita cada tarefa (somente leitura) |

Cada escritório tem três agentes com nome, especialidade, histórico e uma nota de qualidade
calculada só de resultados reais (aprovações na revisão, retrabalho, falhas).

## Rodando

Requisitos: **Node.js 20+**, **git**, e um provedor de IA (ver abaixo). `unzip` para importar `.zip`.

```bash
cd ai-dev-studio
npm install
npm start                 # http://127.0.0.1:4780
```

No primeiro acesso você cria a **senha do dono**. Ela protege o estúdio e deriva a chave que
criptografa as credenciais. Não há recuperação de senha.

### Com Docker (recomendado: é o isolamento de verdade)

```bash
docker compose up -d --build
docker compose exec studio claude     # faça /login uma vez, se for usar o Claude Code
```

O contêiner roda sem privilégios, com todas as capabilities removidas. Agentes e comandos de
build só alcançam o que existe dentro dele e do volume `/data`.

### Do celular

O estúdio é um servidor: precisa de uma máquina ligada (PC, notebook, VPS). A interface é
feita para tela de celular. Para abrir do telefone, **não** exponha a porta direto na
internet: use um túnel com HTTPS (Tailscale, Cloudflare Tunnel) apontando para
`127.0.0.1:4780`. Rodar o servidor no próprio Android via Termux deve funcionar para Node e
git, mas **não foi testado**.

| Variável | Padrão | Para quê |
|---|---|---|
| `STUDIO_HOME` | `~/.ai-dev-studio` | Onde ficam projetos, memória, cofre e histórico |
| `STUDIO_HOST` | `127.0.0.1` | Endereço de escuta. Mudar expõe o estúdio na rede |
| `STUDIO_PORT` | `4780` | Porta |

## Provedores de IA

Um provedor só aparece como **conectado** depois de uma chamada real bem-sucedida
(botão "Testar conexão"). Chave salva e nunca testada aparece como "chave salva, não verificada".

| Provedor | Como executa | Verificado neste repositório |
|---|---|---|
| **Claude Code (CLI)** | Processo `claude -p` dentro da worktree, com o sistema de permissões do próprio Claude Code (lista de ferramentas, regras allow/deny, edição só dentro da pasta) | **Sim**, de ponta a ponta com execuções reais |
| **Claude API** | SDK oficial `@anthropic-ai/sdk`, laço de ferramentas do estúdio | Código pronto; **não exercitado contra a API real** (sem chave neste ambiente) |
| **OpenAI e compatíveis** (OpenRouter, Groq, Ollama…) | `chat/completions` com ferramentas | Laço de ferramentas testado contra um servidor local que fala o protocolo; **não testado contra a OpenAI real** |

Você escolhe o provedor e o modelo de cada escritório, a ordem de fallback (se um provedor
falhar, o agente continua no próximo conectado), o teto de gasto diário e por pedido, e o
timeout. O custo vem do próprio Claude Code ou é calculado dos tokens pela tabela de preços;
modelo sem preço cadastrado aparece como **custo desconhecido**, nunca como zero.

## Segurança

- **Credenciais**: AES-256-GCM, chave derivada da senha do dono com scrypt, guardada só em
  memória. Em disco não há chave nem senha em texto puro. Depois de reiniciar, o cofre fica
  bloqueado até você entrar.
- **Logs**: todo texto que vai para histórico, eventos ou navegador passa por um filtro que
  remove os segredos do cofre e padrões de chave conhecidos.
- **Arquivos**: as ferramentas dos agentes e a API só aceitam caminhos dentro da pasta do
  projeto, inclusive através de links simbólicos. Projetos importados perdem os links que
  apontam para fora.
- **Comandos**: rodam com ambiente limpo (sem variáveis de API, `HOME` próprio do projeto).
  A política bloqueia `sudo`, acesso a `~/.ssh`, `~/.aws` e afins; e **segura para aprovação**
  exclusão recursiva, `git push`, publicação de pacotes, deploy, migrações de banco, SQL
  destrutivo, alteração de infraestrutura e arquivos de credenciais.
- **Entrega**: `main` nunca é tocado enquanto os agentes trabalham. Antes de cada merge é
  criado um checkpoint; "Reverter" volta para qualquer versão guardando um backup do estado atual.
- **Servidor**: escuta em `127.0.0.1`, sessão por cookie `HttpOnly; SameSite=Strict`,
  bloqueio temporário após senhas erradas.

**Limite honesto:** a política de comandos é uma camada de regras por texto, não uma
fronteira de segurança. O que impede um script de build hostil de alcançar o resto da máquina
é rodar o estúdio no contêiner. A tela "Estado do sistema" mostra qual camada está ativa.

## O que foi verificado

- `npm test`: 17 testes do próprio estúdio (cofre, redação de segredos, prisão de caminhos,
  política de comandos, isolamento de memória entre projetos, pipeline completo com rejeição
  na revisão, paralelismo com trava por arquivo, conflito de merge, aprovação de comando de
  risco, retomada após reinício, rollback). O único substituto é o provedor de IA; git,
  worktrees, edições e o comando de teste do projeto são reais.
- Execução real com o Claude Code: criação de uma biblioteca + CLI em Node.js do zero
  (duas tarefas, dois escritórios, revisão, 23 testes do projeto passando, aprovação,
  versão v1, memória de arquitetura escrita) e uma atualização posterior no mesmo projeto.
  Detalhes e números em `docs/VERIFICACAO.md`.
- **Não verificado:** o `Dockerfile`. A construção da imagem falhou neste ambiente na etapa `apt-get` (rede do sandbox) e não pôde ser concluída; trate-o como não testado.

## O que ainda não existe

- **Deploy e publicação automáticos.** O estúdio prepara builds e pode enviar `main` ao
  remoto quando você confirma, mas não faz deploy em nuvem nem publica em lojas.
- **Builds Android/iOS dentro do contêiner padrão.** A imagem traz Node e Python. Para
  Gradle/Android é preciso uma imagem com JDK e Android SDK; fora do contêiner o estúdio usa
  o que estiver instalado na máquina. Só builds Node.js foram demonstrados aqui.
- **Vários pedidos simultâneos no mesmo projeto.** É um por vez, de propósito.
- **Multiusuário.** Há um dono.

Arquitetura e decisões: `docs/ARCHITECTURE.md`.
