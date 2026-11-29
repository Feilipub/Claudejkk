# Integrações — estado real

Regra do projeto: **nenhuma integração finge funcionar.** O estado de cada
conector é visível em *Automation Center → Integrações*.

| Plataforma | Estado | Como funciona | Alternativa |
|---|---|---|---|
| **eBay** (pesquisa, verificação de preço, comparáveis) | Implementado com a **Browse API oficial** (OAuth client-credentials). Ativo só com `EBAY_CLIENT_ID`/`EBAY_CLIENT_SECRET`. **Não foi testado contra a API real** neste desenvolvimento (sem credenciais) — os testes usam duplos. | `connectors/ebay.py` | — |
| **Vinted** | Sem API pública para terceiros; scraping viola os termos. Não automatizado. | — | Entrada manual / CSV no Scanner |
| **Subito.it** | Sem API pública. | — | Manual / CSV |
| **Wallapop** | Sem API pública. | — | Manual / CSV |
| **Facebook Marketplace** | A Meta não oferece API de pesquisa do Marketplace. | — | Manual / CSV |
| **Grossistas** | Variável (feeds CSV/XML, APIs próprias). | Import CSV genérico; marcar fornecedor como grossista com acordo | Conector dedicado por fornecedor (ver abaixo) |
| **Publicação de anúncios** | Vinted/Subito: sem API de publicação. eBay: Sell Inventory API existe mas requer OAuth de utilizador — **não implementado**. | Listing Studio gera bloco pronto a copiar; operador publica e “marca como publicado” com o link | Próximo passo: conector eBay Sell API |
| **Compras/pagamentos** | **Intencionalmente nunca automatizado.** | Pedido de compra → aprovação → pagamento manual → registo | — |
| **Notificações** | Telegram Bot API / webhook genérico para alertas críticos. | `services/notify.py` | — |

## Limitações do eBay Browse API
* Só devolve anúncios **ativos** (preços pedidos). Preços de venda exigem a
  Marketplace Insights API, restrita a parceiros aprovados → a confiança dos
  comparáveis eBay fica em “média” no máximo.
* Limite por omissão: 5 000 chamadas/dia.
* Quando o produto se destina ao Vinted e a origem não tem comparáveis, o
  Demand Analyst usa anúncios eBay como **proxy** de mercado (marcado `ebay` como canal).

## Obter credenciais eBay (gratuito)
1. Criar conta em https://developer.ebay.com → *Application Keys* → Production keyset.
2. Copiar *App ID (Client ID)* e *Cert ID (Client Secret)* para as variáveis de ambiente.
3. Reiniciar. Em *Integrações* o eBay passa a “✓”. Criar uma pesquisa guardada com conector `ebay`.

## Taxas e políticas (verificadas nov/2026, fontes públicas)
* **Vinted**: sem comissão para o vendedor; o comprador paga a Proteção ao Comprador (≈5% + €0,70) e o envio.
* **eBay.it particulares**: desde 1 set 2026 sem comissão sobre o valor final para vendedores privados no EEE (o comprador paga uma taxa de proteção).
* **eBay dropshipping**: permitido só com artigos próprios ou grossista com acordo; comprar a outro retalhista/marketplace após a venda é proibido.
* Perfil `ebay_it_business` e `subito`: **não verificados** (marcados na UI).

Fontes: [smartworld.it — eBay zero commissioni privati](https://www.smartworld.it/news/ebay-commissioni-zero-venditori-privati-come-funziona.html),
[telefonino.net](https://www.telefonino.net/notizie/ebay-azzera-le-commissioni-per-i-privati-in-italia-vendere-lusato-diventa-gratis-e-lia-crea-le-inserzioni/),
[money.it — Vinted](https://www.money.it/vinted-come-funziona-come-si-usa),
[eBay — Drop shipping policy](https://www.ebay.com/help/selling/posting-items/setting-postage-options/drop-shipping?id=4176).

## Adicionar um conector
Implementar `connectors/base.py::Connector` (`search`, `refresh`, `comparables`,
`kind = "api" | "manual" | "demo"`) e registá-lo em `connectors/registry.py`.
Use apenas APIs oficiais ou feeds fornecidos com autorização.
