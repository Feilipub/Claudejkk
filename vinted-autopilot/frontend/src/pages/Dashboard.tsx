import { post } from "../api";
import { go, useApi } from "../hooks";
import { Badge, Card, DemoTag, Empty, LineChart, ScoreRing, Stat, ago, eur, pct, useAction } from "../ui";

const SEV_COLOR: Record<string, string> = { critical: "var(--red)", warning: "var(--amber)", info: "var(--blue)" };

export default function Dashboard() {
  const { data: d, reload } = useApi<any>("/dashboard");
  const { run, busy } = useAction();
  if (!d) return <div className="muted">A carregar…</div>;
  const c = d.capital;
  const alertsN = Object.values(d.alerts_open as Record<string, number>).reduce((a, b) => a + b, 0);
  return (
    <>
      <div className="page-h">
        <div><h1>Dashboard</h1><p>Visão geral da operação de revenda</p></div>
        <div className="row gap-s">
          <button className="btn" disabled={busy} onClick={() => run(() => post("/automation/pipeline").then(reload), "Pipeline de agentes executado")}>▶ Executar agentes</button>
          <button className="btn primary" onClick={() => go("scanner")}>⌕ Procurar oportunidades</button>
        </div>
      </div>

      {d.has_demo_data && (
        <div className="notice info row between gap wrap" style={{ marginBottom: 16 }}>
          <span><b>Dados DEMO presentes.</b> Produtos marcados <DemoTag show /> são sintéticos, para testar o fluxo — não são ofertas reais.</span>
          <button className="btn sm danger" disabled={busy} onClick={() => confirm("Apagar todos os dados DEMO?") && run(() => post("/demo/purge").then(reload), "Dados demo apagados")}>Apagar dados demo</button>
        </div>
      )}
      {d.pending_approvals > 0 && (
        <div className="notice warn row between gap wrap" style={{ marginBottom: 16 }}>
          <span><b>{d.pending_approvals} compra(s) aguardam a sua aprovação.</b> O sistema nunca paga sozinho.</span>
          <button className="btn sm" onClick={() => go("approvals")}>Rever aprovações →</button>
        </div>
      )}

      <div className="grid g5" style={{ marginBottom: 16 }}>
        <Stat label="Capital disponível" value={eur(c.available)} sub={`reserva ${eur(c.reserve)} · máx/item ${eur(c.max_item_capital)}`} tone="good" />
        <Stat label="Capital comprometido" value={eur(c.committed + c.inventory_at_cost)} sub={`${eur(c.committed)} pendente · ${eur(c.inventory_at_cost)} em stock`} />
        <Stat label="Vendas (entregues)" value={eur(d.sales)} sub={`${d.orders_total} pedidos · ${d.orders_open} em curso`} />
        <Stat label="Lucro realizado" value={eur(d.profit)} tone={d.profit >= 0 ? "good" : "bad"} sub={`património ${eur(c.equity)} / investido ${eur(d.capital_injected)}`} />
        <Stat label="Alertas abertos" value={alertsN} tone={(d.alerts_open.critical || 0) > 0 ? "bad" : alertsN ? "warn" : undefined} sub={`${d.alerts_open.critical || 0} críticos`} />
        <Stat label="Produtos monitorados" value={d.products_monitored} sub={`${d.products_total} no total`} />
        <Stat label="Produtos aprovados" value={d.products_approved} sub={`posições ${c.open_positions}/${c.max_open_positions}`} />
        <Stat label="Pedidos" value={d.orders_total} />
        <Stat label="Taxa de sucesso" value={pct(d.success_rate)} sub="entregues / (entregues+cancel.+devol.)" />
        <Stat label="Margem média" value={pct(d.avg_margin_pct)} sub="sobre preço de venda" />
      </div>

      <div className="grid g2">
        <Card title="Património e caixa">
          <LineChart series={[
            { label: "Património", color: "var(--green)", points: d.equity_series.map((s: any) => ({ x: s.day, y: s.equity })) },
            { label: "Caixa", color: "var(--blue)", points: d.equity_series.map((s: any) => ({ x: s.day, y: s.cash })) },
          ]} />
          <div className="row gap small muted" style={{ marginTop: 6 }}><span style={{ color: "var(--green)" }}>● Património</span><span style={{ color: "var(--blue)" }}>● Caixa</span></div>
        </Card>
        <Card title="Alertas" actions={<a href="#/automation" className="small">ver todos</a>}>
          {d.alerts.length === 0 ? <Empty>Sem alertas abertos</Empty> : d.alerts.map((a: any) => (
            <div key={a.id} className="alert-row">
              <span className="dot" style={{ background: SEV_COLOR[a.severity] }} />
              <div className="grow"><div>{a.message}</div><div className="small muted">{a.source} · {ago(a.created_at)}</div></div>
            </div>
          ))}
        </Card>
        <Card title="Melhores oportunidades (aprovação possível)" className="span2" actions={<a href="#/scanner" className="small">scanner →</a>}>
          {d.top_opportunities.length === 0 ? <Empty>Sem oportunidades viáveis. Execute uma pesquisa no Scanner.</Empty> : (
            <div className="table-wrap"><table>
              <thead><tr><th>Score</th><th>Produto</th><th>Custo</th><th>Revenda rec.</th><th>Lucro est.</th><th>Margem</th><th>Canal</th><th>Confiança</th></tr></thead>
              <tbody>{d.top_opportunities.map((p: any) => (
                <tr key={p.id} className="click" onClick={() => go(`products/${p.id}`)}>
                  <td><ScoreRing score={p.score} /></td>
                  <td className="title"><div className="t">{p.title}</div><div className="small muted">{p.brand} <DemoTag show={p.is_demo} /></div></td>
                  <td>{eur(p.price + p.inbound_shipping)}</td><td>{eur(p.recommended_price)}</td>
                  <td className="good">{eur(p.est_profit)}</td><td>{pct(p.margin_pct)}</td>
                  <td>{p.target_channel}</td><td><Badge v={p.data_confidence} /></td>
                </tr>))}
              </tbody>
            </table></div>
          )}
        </Card>
      </div>
    </>
  );
}
