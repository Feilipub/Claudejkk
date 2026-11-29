# Resale Autopilot — motor de revenda (Itália, capital inicial €100)

Sistema funcional para encontrar, analisar, precificar, anunciar e acompanhar
oportunidades de revenda em marketplaces de segunda mão, com **8 agentes
automáticos**, controlo de capital e aprovação humana obrigatória para tudo o que
envolve dinheiro ou publicação.

![Dashboard](docs/screenshots/dashboard.png)

## O que está feito (e o que não está)

| Área | Estado |
|---|---|
| Backend FastAPI + SQLAlchemy (SQLite ou PostgreSQL) | ✅ funcional |
| Motor de preços (custos, taxas, devoluções, 3 estratégias, preço mínimo) | ✅ funcional + testado |
| Score de oportunidades 0-100 (9 fatores, pesos configuráveis) + regras de bloqueio | ✅ funcional + testado |
| Gestão de capital (reserva, limite por item, posições, reinvestimento) | ✅ funcional + testado |
| 8 agentes + agendador (APScheduler) + logs + alertas | ✅ funcional |
| Listing Studio (geração só com factos verificados, verificação de conformidade, exportação) | ✅ funcional |
| Order Manager (13 estados, histórico, SLA, rastreio) | ✅ funcional |
| Fornecedores (histórico de preços, confiabilidade) + Inventory Monitor | ✅ funcional |
| Financial Center (razão, P&L, relatórios CSV, reinvestimento) | ✅ funcional |
| Frontend React (10 ecrãs, responsivo, claro/escuro) | ✅ funcional |
| Pesquisa **eBay** (Browse API oficial) | ✅ implementado — **não testado contra a API real** (precisa das suas credenciais) |
| Vinted / Subito / Wallapop / Facebook Marketplace | ⚠️ **sem API pública** → entrada manual / CSV (sem scraping) |
| Publicação automática de anúncios | ⚠️ não existe API de publicação para Vinted/Subito → bloco pronto a copiar + “marcar como publicado” |
| Compras / pagamentos | 🚫 **nunca automáticos** por desenho: o sistema cria pedidos de compra; você aprova, paga na plataforma e regista |
| Notificações Telegram/webhook | ✅ implementado, desligado até configurar |
| Docker / Render | ✅ ficheiros prontos — a imagem Docker **não foi construída** neste ambiente (sem daemon Docker) |

Detalhe honesto de cada integração: [docs/INTEGRATIONS.md](docs/INTEGRATIONS.md).

## ⚠️ Antes de operar com dinheiro real — leia isto

1. **Dropshipping de marketplace para marketplace não é permitido.** O Vinted é
   para particulares venderem artigos que possuem; o eBay proíbe comprar a outro
   retalhista/marketplace depois de vender (só permite dropship de grossista com
   acordo). Por isso o modelo por omissão é **comprar primeiro** (arbitragem com
   stock próprio). O sistema bloqueia dropship onde a política o proíbe.
2. **Revenda habitual com lucro é atividade comercial** em Itália (Partita IVA;
   as plataformas reportam vendedores ao fisco ao abrigo da DAC7). As taxas zero
   do Vinted e do eBay.it são para **particulares**. Consulte um commercialista.
3. Os valores de taxas em `backend/app/data/channels.json` foram verificados em
   nov/2026 em fontes públicas; volte a verificá-los periodicamente.

## Arranque rápido (local)

```bash
# Backend
cd backend
python3 -m venv .venv && .venv/bin/pip install -r requirements-dev.txt
.venv/bin/python -m pytest            # 50 testes
.venv/bin/uvicorn app.main:app --reload --port 8000

# Frontend (noutro terminal) — desenvolvimento com hot reload
cd frontend && npm install && npm run dev   # http://localhost:5173
# ou: npm run build  → o backend serve a UI em http://localhost:8000
```

Na primeira execução são criados: as configurações por omissão, a entrada de
capital de €100 no razão e (se `SEED_DEMO=true`) uma pesquisa DEMO com dados
**sintéticos** marcados `DEMO`. Clique em “Executar agentes” no Dashboard para
ver o pipeline completo. Apague os dados demo com o botão no Dashboard.

## Deploy na nuvem

Ver [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md). Resumo: um único contentor
(API + UI + agendador) + PostgreSQL. Render (`render.yaml`) ≈ $7/mês web +
base de dados; ou qualquer VPS com `docker compose up -d`.

## Documentação

- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — arquitetura, modelo de dados, agentes, fórmulas
- [docs/OPERATIONS.md](docs/OPERATIONS.md) — rotina diária do operador e o que é delegado vs. humano
- [docs/INTEGRATIONS.md](docs/INTEGRATIONS.md) — estado real de cada integração e alternativas
- [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md) — implantação, segurança, backups
- [docs/screenshots/](docs/screenshots/) — capturas de todos os ecrãs
