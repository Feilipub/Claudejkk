# Implantação

O sistema é **um contentor** (API + UI + agendador) + uma base de dados.
Corre continuamente; o agendador precisa de um serviço *sempre ligado*.

> A imagem Docker foi escrita mas **não foi construída** no ambiente de
> desenvolvimento (sem daemon Docker). A mesma configuração de runtime
> (modo produção, token, UI servida, agendador) foi verificada diretamente com uvicorn.
> Faça `docker build .` uma vez antes do primeiro deploy.

## Opção A — Render (mais simples, ~$7/mês + base de dados)
1. No Render: *New → Blueprint*, apontar para este repositório.
   O `render.yaml` está em `vinted-autopilot/`; copie-o para a raiz do repositório
   (o Render procura o blueprint na raiz) ou crie o serviço manualmente:
   *Web Service → Docker*, Root Directory `vinted-autopilot`, Health check `/api/health`.
2. Variáveis: `APP_ENV=production`, `ADMIN_TOKEN` (gerado), `SEED_DEMO=false`,
   `DATABASE_URL` (da base Postgres do Render), opcionais eBay/Telegram.
3. Abra o URL, introduza o `ADMIN_TOKEN`.
4. Em *Financial Center*, confirme a entrada de capital inicial (€100).

Plano *free* adormece após inatividade → os agentes param. Use *starter*.

## Opção B — VPS (Hetzner/OVH ~€4-5/mês) com Docker Compose
```bash
git clone <repo> && cd <repo>/vinted-autopilot
cp env.example .env   # definir APP_ENV=production, ADMIN_TOKEN=$(openssl rand -hex 32), SEED_DEMO=false
docker compose up -d --build
```
Coloque um proxy HTTPS à frente (Caddy: `caddy reverse-proxy --from dominio.it --to :8000`).

## Opção C — mínima (SQLite, 1 contentor)
```bash
docker build -t resale-autopilot .
docker run -d -p 8000:8000 -v autopilot-data:/data \
  -e ADMIN_TOKEN=... -e SEED_DEMO=false resale-autopilot
```

## Variáveis de ambiente
Ver `env.example`. Obrigatórias em produção: `ADMIN_TOKEN`. Recomendadas:
`DATABASE_URL` (Postgres), `SEED_DEMO=false`.

## Backups
* Postgres: `pg_dump` diário (Render faz backups automáticos nos planos pagos).
* SQLite: copiar `/data/autopilot.db` (modo WAL — copiar também `-wal`/`-shm` ou usar `sqlite3 .backup`).

## Esquema da base de dados
Criado automaticamente no arranque (`create_all`). Para alterações futuras de
esquema em produção, adicionar Alembic antes da primeira migração.

## Monitorização
* `/api/health` para o health check da plataforma.
* Alertas críticos → Telegram (`TELEGRAM_BOT_TOKEN`, `TELEGRAM_CHAT_ID`) ou webhook.
* Logs estruturados em stdout + tabela `logs` (UI *Automation Center → Logs*).

## Testes
```bash
cd backend && .venv/bin/python -m pytest      # 50 testes
cd frontend && npm run build                    # typecheck + build
```
