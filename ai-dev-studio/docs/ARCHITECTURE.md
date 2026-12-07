# AI Dev Studio — Arquitetura

## Auditoria do ambiente que guiou o desenho

| Pergunta | Resposta |
|---|---|
| O ambiente oferece execução local? | Sim: Node.js, git e o Claude Code CLI executam aqui. O celular do dono não executa agentes; por isso o produto é **servidor + interface web** |
| Que mecanismo executa os agentes? | O Claude Code headless (`claude -p`), que já traz ferramentas de arquivo e shell e um sistema de permissões real; e, para quem usa chaves de API, um laço de ferramentas próprio |
| Há credenciais de provedores? | Só a sessão do Claude Code. Nenhuma chave de API da Anthropic ou OpenAI: esses caminhos estão implementados, mas não foram exercitados contra os serviços reais |
| Há isolamento de kernel? | Docker está disponível. O estúdio roda com ou sem contêiner e informa qual camada está ativa |

## Componentes

```
web/            Interface (HTML + JS sem framework, sem build). Fala com /api e /api/stream (SSE).
server/
  index.js      HTTP, sessão do dono, rotas, eventos ao vivo, arquivos estáticos
  vault.js      Senha do dono (scrypt) e cofre AES-256-GCM
  providers.js  Provedores, status honesto, modelos, fallback, limites, custos
  engine.js     Execução de um agente: Claude Code CLI | Claude API (SDK) | OpenAI-compatível
  sandbox.js    Prisão de caminhos, ambiente limpo, política de comandos
  git.js        Worktrees, merges, tags (versões, checkpoints, backups), rollback, clone, push
  projects.js   Projetos, importação, varredura do código, memória por projeto
  offices.js    Os dez escritórios, seus agentes e o placar de qualidade
  cto.js        Orquestração: plano, agenda, revisão, testes, build, aprovação, entrega
test/           Testes do estúdio
```

Uma única dependência de runtime: `@anthropic-ai/sdk`.

## Dados em disco (`STUDIO_HOME`)

```
vault.json                 sal, verificador e segredos cifrados
providers.json             provedores, ordem de fallback, modelo por escritório, limites
usage.jsonl                uma linha por chamada de agente (tokens, custo, escritório, pedido)
agents.json                contadores reais de cada agente
import/                    pastas que o dono coloca para importar
projects/<id>/
  project.json             nome, versão, configurações
  repo/                    o repositório git do projeto (branch main)
  worktrees/<pedido>/…     _main (integração) e uma worktree por tarefa
  home/                    HOME dos comandos deste projeto
  memory/                  facts.json, ARCHITECTURE.md, DECISIONS.md, KNOWN_ISSUES.md, HISTORY.md, RULES.md
  runs/<pedido>.json       estado do pedido      runs/<pedido>.events.jsonl   tudo o que aconteceu
```

Nenhum caminho é compartilhado entre projetos. O contexto que um agente recebe
(`projects.briefing`) é montado só a partir da pasta do próprio projeto.

## Isolamento do trabalho dos agentes

- `main` não muda durante um pedido.
- Cada pedido tem o branch de integração `studio/<pedido>/main`.
- Cada tarefa tem o branch `studio/<pedido>/<tarefa>` e uma worktree própria, cortada do
  estado atual da integração.
- O CTO declara os arquivos de cada tarefa. Duas tarefas que possuem o mesmo arquivo ou
  pasta nunca rodam ao mesmo tempo; tarefa sem arquivos declarados é tratada como dona de tudo.
- A integração é serializada. Se ainda assim houver conflito, o merge é abortado, o autor
  resolve na própria worktree, a resolução é revisada e só então integrada.

## Regras que o código impõe

| Regra | Onde |
|---|---|
| Nenhum código concluído sem revisão | `cto.codeTask`: só há merge após veredito `approve`; revisão ilegível conta como falha |
| Nenhuma entrega com testes falhando | `cto.testStage`: após duas rodadas de depuração o pedido falha; a aprovação final não é oferecida |
| Sem testes ≠ validado | `validation: "no-tests"` aparece na aprovação e no histórico |
| Nenhum agente sobrescreve outro | trava por arquivo + worktrees + merge serializado |
| Nenhum segredo em log | `util.redact` em eventos, saídas de comando e respostas da API |
| Nenhum deploy / push / migração sem autorização | `sandbox.classify` + aprovação do dono; no Claude Code, regras deny |
| Histórico de alterações | commits por tarefa, tags `vN`, `checkpoint/<pedido>`, `HISTORY.md` |
| Resultado verificável | cada tarefa tem critério de aceite, diff, veredito da revisão e saída dos testes guardados |
| Nada de progresso simulado | um evento só é emitido quando uma ferramenta rodou; após reinício os pedidos viram `INTERRUPTED` |

## Decisões

1. **Claude Code como motor padrão.** Ele já resolve edição de arquivos, shell e permissões,
   e nega leitura fora da pasta de trabalho. Reimplementar isso seria pior e menos seguro.
2. **Servidor sem framework e sem banco.** Arquivos JSON com escrita atômica bastam para um
   dono, deixam os dados legíveis e permitem rodar em qualquer máquina com Node.
3. **Revisão e testes são etapas do pipeline, não tarefas do plano.** O CTO não pode
   esquecê-las nem removê-las.
4. **Um pedido por projeto.** Simples de entender e impossível de gerar duas equipes
   editando a mesma base.
5. **Aprovação final sempre manual.** A aprovação do plano é configurável; a entrega não.
6. **Preço desconhecido não vira zero.** Custos de modelos sem tabela aparecem como desconhecidos.
