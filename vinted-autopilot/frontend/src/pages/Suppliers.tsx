import { useState } from "react";
import { api, patch, post } from "../api";
import { useApi } from "../hooks";
import { Bar, Card, DemoTag, Empty, Field, LineChart, Modal, eur, pct, useAction } from "../ui";

const BLANK = { name: "", platform: "wholesale", url: "", rating: "", rating_count: "", avg_ship_days: "", return_policy: "", is_wholesale: false, dropship_agreement: false, notes: "" };

export default function Suppliers() {
  const { data, reload } = useApi<any[]>("/suppliers");
  const [form, setForm] = useState<any>(null);
  const [detail, setDetail] = useState<any>(null);
  const { run, busy } = useAction();
  const save = () => run(async () => {
    const body = { ...form, rating: form.rating === "" ? null : Number(form.rating), rating_count: form.rating_count === "" ? null : Number(form.rating_count), avg_ship_days: form.avg_ship_days === "" ? null : Number(form.avg_ship_days) };
    form.id ? await patch(`/suppliers/${form.id}`, body) : await post("/suppliers", body);
    setForm(null); reload();
  }, "Fornecedor guardado");
  return (
    <>
      <div className="page-h"><div><h1>Fornecedores e vendedores de origem</h1><p>Confiabilidade = avaliação na plataforma (ponderada pelo nº de avaliações) + o seu histórico real de compras.</p></div>
        <button className="btn primary" onClick={() => setForm({ ...BLANK })}>+ Fornecedor</button></div>
      <Card>
        {(data || []).length === 0 ? <Empty>Sem fornecedores. São criados automaticamente quando ofertas são registadas.</Empty> : (
          <div className="table-wrap"><table>
            <thead><tr><th>Nome</th><th>Plataforma</th><th>Avaliação</th><th>Confiabilidade</th><th>Envio</th><th>Compras ok/falha</th><th>Produtos</th><th>Dropship</th><th></th></tr></thead>
            <tbody>{(data || []).map((s) => (
              <tr key={s.id} className="click" onClick={() => api(`/suppliers/${s.id}`).then(setDetail)}>
                <td><b>{s.name}</b> <DemoTag show={s.is_demo} />{s.url && <div><a href={s.url} target="_blank" rel="noreferrer" className="small" onClick={(e) => e.stopPropagation()}>link ↗</a></div>}</td>
                <td>{s.platform}</td><td>{s.rating ?? "—"} <span className="small muted">({s.rating_count ?? 0})</span></td>
                <td style={{ minWidth: 120 }}><div className="small">{pct(s.reliability)}</div><Bar value={s.reliability * 100} /></td>
                <td>{s.avg_ship_days ? `${s.avg_ship_days} d` : "—"}</td><td>{s.orders_ok} / <span className={s.orders_failed ? "bad" : ""}>{s.orders_failed}</span></td>
                <td>{s.product_count}</td><td>{s.is_wholesale && s.dropship_agreement ? "✓ grossista c/ acordo" : "—"}</td>
                <td onClick={(e) => e.stopPropagation()}><button className="btn sm" onClick={() => setForm({ ...BLANK, ...s, rating: s.rating ?? "", rating_count: s.rating_count ?? "", avg_ship_days: s.avg_ship_days ?? "" })}>editar</button></td>
              </tr>))}</tbody>
          </table></div>)}
      </Card>
      {form && <Modal title={form.id ? "Editar fornecedor" : "Novo fornecedor"} onClose={() => setForm(null)}>
        <div className="form-grid">
          {[["name", "Nome"], ["platform", "Plataforma"], ["url", "Link"], ["rating", "Avaliação (0-5)"], ["rating_count", "Nº avaliações"], ["avg_ship_days", "Dias de envio"], ["return_policy", "Política de devolução"]].map(([k, l]) => (
            <Field key={k} label={l}><input value={form[k] ?? ""} onChange={(e) => setForm({ ...form, [k]: e.target.value })} /></Field>))}
        </div>
        <div className="grid" style={{ marginTop: 10 }}>
          <label className="row gap-s"><input type="checkbox" checked={form.is_wholesale} onChange={(e) => setForm({ ...form, is_wholesale: e.target.checked })} /> Grossista / fornecedor profissional</label>
          <label className="row gap-s"><input type="checkbox" checked={form.dropship_agreement} onChange={(e) => setForm({ ...form, dropship_agreement: e.target.checked })} /> Tem acordo escrito de dropshipping (exigido pelo eBay)</label>
          <Field label="Notas"><textarea value={form.notes || ""} onChange={(e) => setForm({ ...form, notes: e.target.value })} /></Field>
          <button className="btn primary" disabled={busy || !form.name} onClick={save}>Guardar</button>
        </div>
      </Modal>}
      {detail && <Modal title={detail.name} wide onClose={() => setDetail(null)}>
        <p className="small muted">{detail.platform} · confiabilidade {pct(detail.reliability)} · {detail.return_policy || "política de devolução não registada"}</p>
        {detail.price_history.length === 0 ? <Empty>Sem produtos</Empty> : detail.price_history.map((p: any) => (
          <div key={p.product_id} style={{ marginBottom: 14 }}>
            <a href={`#/products/${p.product_id}`} onClick={() => setDetail(null)}><b>{p.title}</b></a>
            <span className="small muted"> · {p.history.map((h: any) => eur(h.price)).join(" → ")}</span>
            {p.history.length > 1 && <LineChart height={90} series={[{ label: "preço", color: "var(--indigo)", points: p.history.map((h: any) => ({ x: h.at, y: h.price })) }]} />}
          </div>))}
      </Modal>}
    </>
  );
}
