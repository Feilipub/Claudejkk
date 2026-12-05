# O que foi executado de verdade

Tudo abaixo rodou nesta máquina de desenvolvimento, com o provedor **Claude Code (CLI)**
e o modelo `claude-sonnet-5-5`. Nada foi simulado.

## Pedido 1 — criar do zero ("Conversor de Moedas", Node.js)

| Etapa | Resultado |
|---|---|
| Plano do CTO | escopo `small`, 2 tarefas: T1 Backend (biblioteca + CLI), T2 QA (testes), T2 depende de T1 |
| T1 | Tomás Albuquerque (Backend), worktree própria, aprovada na revisão por Sofia Marchetti |
| T2 | Beatriz Antunes (QA), aprovada na revisão por Elias Brandt |
| Testes | `npm test` → 23 passaram, 0 falharam |
| Build | o projeto não tem comando de build (registrado assim) |
| Entrega | aprovada pelo dono → checkpoint → versão `v1` → `ARCHITECTURE.md` escrito pelo escritório de Arquitetura |
| Custo | US$ 0,46 |

## Pedido 2 — atualizar o projeto existente (opção `--json` no CLI)

| Etapa | Resultado |
|---|---|
| Plano do CTO | escopo `small`, 2 tarefas (Backend, QA) |
| Falha real | na T2 o provedor recusou: *"You've hit your 5-hour limit"*. O pedido foi para `FAILED` com essa mensagem; nada foi integrado |
| Retomada | "Retomar" depois do reset do limite: T1 (já integrada) foi mantida, T2 rodou de novo |
| Testes | `npm test` → 30 passaram, 0 falharam |
| Entrega | aprovada → versão `v2`; `node bin/cli.js 100 USD BRL --rates rates.json --json` responde em JSON |

## Sondagens na API em execução

Sem sessão → 401. Senha errada → 401. Ref de git começando com `-` → recusada.
`../../vault.json` → "Caminho fora do projeto". Terminal: leitura de chave SSH → bloqueada;
`git push` → pede confirmação; comando do projeto → executa. Importação de `.zip` → projeto criado
com a linguagem detectada.

## Não verificado

- Claude API e OpenAI contra os serviços reais (não havia chave).
- `Dockerfile`: a construção falhou em `apt-get` por causa da rede deste ambiente.
- Projetos Android/Gradle, Python, Go etc. dentro do estúdio: a detecção de comandos existe,
  mas só um projeto Node.js foi construído e testado de ponta a ponta.
- Uso real pelo celular através de um túnel HTTPS; as telas foram verificadas em 360 px de largura por captura.
- Servidor rodando em Termux.
