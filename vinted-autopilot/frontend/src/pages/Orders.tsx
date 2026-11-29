import { useEffect, useState } from "react";
import { api, post } from "../api";
import { useApi } from "../hooks";
import { useMeta } from "../meta";
import { Badge, Card, DemoTag, Empty, Field, Modal, dt, eur, useAction } from "../ui";

const ORDER_ACTIONS: Record<string, string[]> = {
  order_received: ["source_purchase_pending", "shipping", "cancelled"],
  source_purchase_pending: ["cancelled"],
  source_purchase_confirmed: ["shipping", "cancelled"],
  shipping: ["in_transit", "cancelled"],
  in_transit: ["delivered", "returned"],
  delivered: ["after_sales", "returned"],
  after_sales: ["returned"],
};

export default function Orders({ focus }: { focus?: number }) {
  const meta = useMeta();
  const [filter, setFilter] = useState<string>("");
  const { data: pipeline, reload: reloadPipe } = useApi<any[]>("/pipeline");
  const { data: orders, reload } = useApi<any[]>(`/orders${filter ? `?status=${filter}` : ""}`, [filter]);
  const [open, setOpen] = useState<number | undefined>(focus);
  useEffect(() => { if (focus) setOpen(focus); }, [focus]);
  const labels = Object.fromEntries(meta.pipeline.map((p) => [p.key, p.label]));

  return (
    <>
      <div className="page-h"><div><h1>Order Manager</h1><p>Pipeline completo: do produto identificado ao pós-venda</p></div></div>
      <Card title="Pipeline">
        <div className="pipeline">
          {(pipeline || []).map((s) => (
            <div key={s.key} className={`pipe ${filter === s.key ? "on" : ""}`} onClick={() => s.scope === "order" ? setFilter(filter === s.key ? "" : s.key) : (window.location.hash = s.scope === "listing" ? "#/listings" : "#/scanner")}>
              <div className="n">{s.count}</div><div className="l">{s.label}</div>
            </div>))}
        </div>
      </Card>
      <div style={{ height: 16 }} />
      <Card title={`Pedidos ${filter ? `· ${labels[filter]}` : ""}`} actions={filter && <button className="btn sm" onClick={() => setFilter("")}>limpar filtro</button>}>
        {(orders || []).length === 0 ? <Empty>Sem pedidos. Vendas registam-se no Listing Studio (“Registar venda”).</Empty> : (
          <div className="table-wrap"><table>
            <thead><tr><th>ID</th><th>Produto</th><th>Canal</th><th>Venda</th><th>Custo</th><th>Margem</th><th>Estado</th><th>Enviar até</th><th>Rastreio</th></tr></thead>
            <tbody>{(orders || []).map((o) => (
              <tr key={o.id} className="click" onClick={() => setOpen(o.id)}>
                <td className="mono">{o.code} <DemoTag show={o.is_demo} /></td><td className="title"><div className="t">{o.product_title}</div></td>
                <td>{o.channel}</td><td>{eur(o.sale_price)}</td><td>{eur(o.acquisition_cost)}</td>
                <td className={o.margin >= 0 ? "good" : "bad"}>{eur(o.margin)}</td><td><Badge v={o.status} /></td>
                <td className="small">{dt(o.ship_by)}</td><td className="mono">{o.tracking_number || "—"}</td>
              </tr>))}</tbody>
          </table></div>)}
      </Card>
      {open && <OrderModal id={open} onClose={() => { setOpen(undefined); window.location.hash = "#/orders"; }} onChange={() => { reload(); reloadPipe(); }} />}
    </>
  );
}

function OrderModal({ id, onClose, onChange }: { id: number; onClose: () => void; onChange: () => void }) {
  const meta = useMeta();
  const labels = Object.fromEntries(meta.pipeline.map((p) => [p.key, p.label]));
  const [o, setO] = useState<any>(null);
  const [t, setT] = useState({ tracking_number: "", carrier: "", note: "" });
  const { run, busy } = useAction();
  useEffect(() => { api(`/orders/${id}`).then(setO); }, [id]);
  if (!o) return null;
  const act = (target: string) => run(async () => {
    setO(await post(`/orders/${id}/transition`, { target, note: t.note || null, tracking_number: t.tracking_number || null, carrier: t.carrier || null }));
    onChange();
  }, `→ ${labels[target]}`);
  return (
    <Modal title={`${o.code} · ${o.product_title}`} wide onClose={onClose}>
      <div className="grid g2">
        <div>
          <dl className="kv">
            <dt>Estado</dt><dd><Badge v={o.status} /></dd>
            <dt>Canal</dt><dd>{o.channel}</dd>
            <dt>Comprador</dt><dd>{o.buyer_ref || "—"}</dd>
            <dt>Preço de venda</dt><dd>{eur(o.sale_price)}</dd>
            <dt>Custo de aquisição</dt><dd>{eur(o.acquisition_cost)}</dd>
            <dt>Taxas</dt><dd>{eur(o.fees)}</dd>
            <dt>Envio (vendedor)</dt><dd>{eur(o.outbound_shipping_cost)}</dd>
            <dt>Margem</dt><dd className={o.margin >= 0 ? "good" : "bad"}>{eur(o.margin)}</dd>
            <dt>Enviar até</dt><dd>{dt(o.ship_by)}</dd>
            <dt>Transportadora</dt><dd>{o.carrier || "—"}</dd>
            <dt>Rastreio</dt><dd className="mono">{o.tracking_number || "—"}</dd>
            <dt>Entrega</dt><dd>{o.delivery_info || "—"}</dd>
          </dl>
          {o.purchase_requests?.length > 0 && <div style={{ marginTop: 12 }}><h3>Compra de origem</h3>{o.purchase_requests.map((pr: any) => <div key={pr.id} className="small">#{pr.id} {eur(pr.amount)} <Badge v={pr.status} /> <a href="#/approvals">gerir</a></div>)}</div>}
        </div>
        <div>
          <h3 style={{ marginBottom: 8 }}>Histórico</h3>
          <div className="timeline">{o.events.map((e: any, i: number) => (
            <div key={i}><b>{labels[e.to] || e.to}</b><div className="small muted">{dt(e.at)} · {e.actor}{e.note ? ` · ${e.note}` : ""}</div></div>))}</div>
        </div>
      </div>
      {ORDER_ACTIONS[o.status] && (
        <div style={{ marginTop: 16, borderTop: "1px solid var(--line)", paddingTop: 12 }}>
          <div className="form-grid" style={{ marginBottom: 10 }}>
            <Field label="Nº de rastreio"><input value={t.tracking_number} onChange={(e) => setT({ ...t, tracking_number: e.target.value })} /></Field>
            <Field label="Transportadora"><input value={t.carrier} placeholder="Poste, InPost, BRT…" onChange={(e) => setT({ ...t, carrier: e.target.value })} /></Field>
            <Field label="Nota"><input value={t.note} onChange={(e) => setT({ ...t, note: e.target.value })} /></Field>
          </div>
          <div className="row gap-s wrap">
            {ORDER_ACTIONS[o.status].map((s) => (
              <button key={s} className={`btn ${["cancelled", "returned"].includes(s) ? "danger" : s === o.next_suggested ? "primary" : ""}`} disabled={busy}
                onClick={() => (!["cancelled", "returned"].includes(s) || confirm(`Confirmar: ${labels[s]}?`)) && act(s)}>→ {labels[s]}</button>))}
          </div>
          {o.status === "source_purchase_pending" && <p className="small muted">A compra de origem avança em <a href="#/approvals">Aprovações</a>: aprove, compre manualmente e registe o valor pago — o pedido passa a “compra confirmada”.</p>}
        </div>)}
    </Modal>
  );
}
