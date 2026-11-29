import { post } from "../api";
import { go, useApi } from "../hooks";
import { Badge, Card, DemoTag, Empty, ago, eur, useAction } from "../ui";

export default function Approvals() {
  const { data, reload } = useApi<any[]>("/purchases");
  const { data: dash } = useApi<any>("/dashboard", [data]);
  const { run, busy } = useAction();
  const list = data || [];
  const pending = list.filter((p) => p.status === "pending_approval");
  const approved = list.filter((p) => p.status === "approved");
  const history = list.filter((p) => !["pending_approval", "approved"].includes(p.status));
  const cap = dash?.capital;

  const Row = ({ pr }: { pr: any }) => (
    <div className="card" style={{ marginBottom: 10 }}>
      <div className="card-b row between gap wrap">
        <div className="grow">
          <div className="row gap-s"><b>#{pr.id}</b> <a href={`#/products/${pr.product_id}`}>{pr.product?.title}</a> <DemoTag show={pr.product?.is_demo} /> <Badge v={pr.status} /></div>
          <div className="small muted">{pr.reason} · criado por {pr.created_by} há {ago(pr.created_at)} {pr.order_id && <> · pedido <a href={`#/orders/${pr.order_id}`}>#{pr.order_id}</a></>}</div>
          {pr.capital_check?.reasons?.length > 0 && <div className="small bad">⚠ {pr.capital_check.reasons.join("; ")}</div>}
          {pr.product?.source_url && <a className="small" href={pr.product.source_url} target="_blank" rel="noreferrer">abrir anúncio de origem ↗</a>}
        </div>
        <div style={{ fontSize: 22, fontWeight: 700 }}>{eur(pr.amount)}</div>
        <div className="row gap-s">
          {pr.status === "pending_approval" && <>
            <button className="btn primary" disabled={busy} onClick={() => run(() => post(`/purchases/${pr.id}/approve`).then(reload), "Aprovado. Faça a compra manualmente na plataforma e registe-a aqui.")}>Aprovar</button>
            <button className="btn danger" disabled={busy} onClick={() => run(() => post(`/purchases/${pr.id}/reject`, { reason: "rejeitado pelo operador" }).then(reload), "Rejeitado")}>Rejeitar</button>
          </>}
          {pr.status === "approved" && <>
            <button className="btn primary" disabled={busy} onClick={() => { const v = prompt(`Quanto pagou (total, com portes)? Aprovado: €${pr.amount}`, String(pr.amount)); if (v) run(() => post(`/purchases/${pr.id}/execute`, { executed_amount: Number(v.replace(",", ".")) }).then(reload), "Compra registada"); }}>Registar compra feita</button>
            <button className="btn danger" disabled={busy} onClick={() => { const r = prompt("O que aconteceu? (ex.: vendido a outro, vendedor não responde)"); if (r) run(() => post(`/purchases/${pr.id}/fail`, { reason: r }).then(reload), "Falha registada"); }}>Não foi possível</button>
          </>}
        </div>
      </div>
    </div>
  );

  return (
    <>
      <div className="page-h"><div><h1>Aprovações de compra</h1><p>Nenhum pagamento é feito pelo sistema. Aprove, compre manualmente na plataforma de origem e registe o valor pago.</p></div></div>
      {cap && <div className="notice info" style={{ marginBottom: 16 }}>Capital disponível <b>{eur(cap.available)}</b> · máximo por item <b>{eur(cap.max_item_capital)}</b> · reserva intocável <b>{eur(cap.reserve)}</b> · posições {cap.open_positions}/{cap.max_open_positions}</div>}
      <Card title={`Aguardam aprovação (${pending.length})`}>{pending.length ? pending.map((pr) => <Row key={pr.id} pr={pr} />) : <Empty>Nada para aprovar. <a onClick={() => go("scanner")}>Ver oportunidades</a></Empty>}</Card>
      <div style={{ height: 16 }} />
      <Card title={`Aprovadas — por comprar (${approved.length})`}>{approved.length ? approved.map((pr) => <Row key={pr.id} pr={pr} />) : <Empty>Nenhuma</Empty>}</Card>
      <div style={{ height: 16 }} />
      <Card title="Histórico">
        {history.length === 0 ? <Empty>Sem histórico</Empty> : <div className="table-wrap"><table>
          <thead><tr><th>#</th><th>Produto</th><th>Aprovado</th><th>Pago</th><th>Estado</th><th>Data</th></tr></thead>
          <tbody>{history.map((pr) => <tr key={pr.id}><td>{pr.id}</td><td>{pr.product?.title}</td><td>{eur(pr.amount)}</td><td>{eur(pr.executed_amount)}</td><td><Badge v={pr.status} /></td><td className="small muted">{ago(pr.decided_at || pr.created_at)}</td></tr>)}</tbody>
        </table></div>}
      </Card>
    </>
  );
}
