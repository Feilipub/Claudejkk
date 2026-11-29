# Arquitetura

## Princípio: a arquitetura mais simples que cresce

```
┌──────────────────────── um contentor ────────────────────────┐
│  React SPA (build estático)                                   │
│      │  /api (JSON, bearer token)                             │
│  FastAPI ── routes ── services ── core (funções puras)        │
│      │                    │                                   │
│  APScheduler ─── 8 agentes ─┘   connectors (eBay, manual, demo)│
└──────────────────────────────┬───────────────────────────────┘
                               │ SQLAlchemy
                     SQLite (dev) / PostgreSQL (prod)
```

* **Um processo, um worker.** O agendador corre dentro da API (`--workers 1`).
  Para escalar: mover os jobs para um worker/cron separado — os agentes já são
  stateless sobre a base de dados.
* **Os agentes só comunicam pela base de dados** (estados, alertas, pedidos de
  compra). Não há chamadas diretas entre agentes → cada um é testável isoladamente.
* **`core/` é puro** (sem I/O): preços, score, capital, máquina de estados,
  gerador de anúncios. Toda a matemática é testada unitariamente.
* **Parâmetros de negócio na base de dados** (`settings`), semeados de
  `app/data/defaults.json`, editáveis na UI. Taxas/políticas dos canais e
  categorias em `app/data/*.json` (dados, não código).

## Estrutura

```
backend/app/
  main.py            app, arranque, seed, UI estática
  config.py          variáveis de ambiente (infraestrutura)
  models.py          15 tabelas
  core/              pricing, scoring, capital, order_states, listing_gen  (puros)
  services/          analysis, operations, products, capital_service, activity, notify, settings_store, catalog
  connectors/        base, ebay (API oficial), manual (CSV), demo, registry
  agents/            agents.py (8 agentes), base.py (runner), scheduler.py
  api/               routes.py, serialize.py
  data/              defaults.json, channels.json, categories.json
backend/tests/       50 testes (unitários + fluxos end-to-end pela API)
frontend/src/        App, pages/ (10 ecrãs), ui.tsx, api.ts
```

## Modelo de dados

| Tabela | Função |
|---|---|
| `products` | oferta na origem + análise (preço, score, riscos, bloqueios, estado) |
| `suppliers` | vendedor/fornecedor de origem, avaliação, confiabilidade, histórico ok/falhas |
| `price_history` | cada alteração de preço/disponibilidade na origem |
| `market_comparables` | anúncios comparáveis no mercado de revenda (vendidos/ativos) |
| `search_queries` | pesquisas guardadas executadas pelo Market Scout |
| `listings` | anúncios (rascunho → requer dados → pronto → publicado → vendido) |
| `orders`, `order_events` | pedidos de venda e histórico completo de estados |
| `purchase_requests` | pedidos de gasto de capital (aprovação humana obrigatória) |
| `ledger` | razão de caixa (entrada de capital, compras, vendas, taxas, devoluções) |
| `alerts`, `logs`, `agent_runs` | observabilidade |
| `finance_snapshots` | série diária de património/caixa/lucro |
| `settings` | parâmetros de negócio |

Estados do produto: `identified → analyzed → approved → purchased → listed → ordered → sold`,
com `rejected` (falha regras antes de aprovação) e `blocked` (falha regras depois).

## Os 8 agentes

| Agente | Faz | Agenda (omissão) |
|---|---|---|
| Market Scout | executa pesquisas guardadas nos conectores ativos e ingere ofertas | 6 h |
| Demand Analyst | recolhe comparáveis (procura, concorrência, preço de revenda) | 6 h (após Scout) |
| Price Analyst | preço + score + regras de bloqueio; auto-aprovação opcional (só cria pedido de compra) | 6 h |
| Listing Builder | gera anúncios conformes para itens comprados | 6 h |
| Inventory Monitor | volta a verificar preço/disponibilidade na origem; **bloqueia** e pausa anúncios se a margem quebrar | 1 h |
| Order Manager | SLA: compra pendente, prazo de envio, rastreio em falta/parado | 30 min |
| Risk Manager | política da plataforma, preço abaixo do mínimo, margens negativas, concentração, taxa de cancelamento, fornecedores fracos, preços suspeitos (contrafação/burla) | 2 h |
| Finance Agent | snapshot diário, alerta de drawdown, plano de reinvestimento | 6 h |

Cada execução fica em `agent_runs`; um erro gera alerta e não interrompe os outros.

## Fórmulas

### Preço (`core/pricing.py`)
```
custo_unitário = preço_aquisição + portes_entrada + embalagem + custo_operacional
taxas(P)       = P × (taxa_vendedor% + taxa_pagamento%) + taxa_fixa
reserva_dev(P) = taxa_devolução × (custo_envio_devolução + P × perda_devolução%)
lucro(P)       = P − taxas(P) − envio_saída − custo_unitário − reserva_dev(P)
margem = lucro/P ;  ROI = lucro/custo_unitário
```
Preço mínimo aceitável = menor P que cumpre **margem ≥ 25%, lucro ≥ €5 e ROI ≥ 30%**
(resolvido em forma fechada, lucro é linear em P). Estratégias a partir dos
comparáveis (preços vendidos quando ≥3, senão pedidos): agressivo = p25×0,97,
equilibrado = mediana, premium = p75. Sem comparáveis: markup sobre custo com
confiança “baixa”. Taxa de devolução = risco da categoria (+10 pp se condição desconhecida).

### Score (`core/scoring.py`) — 9 fatores 0-100, média ponderada
margem (margem% e ROI vs. alvos) · demanda (vendidos e sell-through) ·
velocidade (dias estimados p/ vender) · concorrência (anúncios ativos) ·
risco de devolução · disponibilidade (frescura da verificação) · transporte
(portes / preço) · confiabilidade do fornecedor · capital necessário (custo / limite por item).

**Regras de bloqueio** (independentes do score): margem/lucro/ROI insuficientes,
custo acima do limite por item, item indisponível, violação de política do canal.

### Capital (`core/capital.py`)
```
património = caixa + stock_ao_custo
reserva    = património × 15%   (nunca gasta)
disponível = caixa − comprometido − reserva
máx/item   = património × 25%   → com €100: nunca mais de €25 num só item
```
máx. 4 posições abertas. Revalidado no momento da aprovação.

### Confiabilidade do fornecedor
Avaliação da plataforma (0-5) encolhida para 0,5 com peso de 20 avaliações
(poucas avaliações ≈ pouca evidência), depois misturada com o histórico real
de compras (cada falha pesa 3× um sucesso).

## Segurança
* Token de administrador (bearer, comparação em tempo constante); obrigatório em produção.
* Sem credenciais de marketplaces armazenadas; segredos só por variáveis de ambiente.
* Contentor corre como utilizador não-root.
* Nenhum caminho de código executa pagamentos.
