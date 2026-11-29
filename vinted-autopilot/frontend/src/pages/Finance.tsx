import { useState } from "react";
import { getToken, post } from "../api";
import { useApi } from "../hooks";
import { Card, Empty, Field, LineChart, Stat, dt, eur, pct, useAction } from "../ui";

export default function Finance() {
  const { data: f, reload } = useApi<any>("/finance");
  const [entry, setEntry] = useState({ kind: "capital_in", amount: "", note: "" });
  const { run, busy } = useAction();
  if (!f) return <div className="muted">A carregar…</div>;
  const c = f.capital, p = f.pnl;
  const download = async () => {
    const r = await fetch("/api/finance/report.csv", { headers: getToken() ? { Authorization: `Bearer ${getToken()}` } : {} });
    const url = URL.createObjectURL(await r.blob());
    const a = document.createElement("a"); a.href = url; a.download = "orders_report.csv"; a.click(); URL.revokeObjectURL(url);
  };
  return (
    <>
      <div className="page-h"><div><h1>Financial Center</h1><p>Caixa = razão (ledger). Lucro realizado só conta pedidos entregues.</p></div>
        <button className="btn" onClick={download}>⇩ Relatório CSV</button></div>
      <div className="grid g4" style={{ marginBottom: 16 }}>
        <Stat label="Receita" value={eur(p.revenue)} sub={`${p.orders_delivered} pedidos entregues`} />
        <Stat label="Custos (mercadoria + taxas + envio)" value={eur(p.cogs + p.fees_shipping)} sub={`mercadoria ${eur(p.cogs)} · taxas/envio ${eur(p.fees_shipping)}`} />
        <Stat label="Lucro líquido realizado" value={eur(p.net_profit)} tone={p.net_profit >= 0 ? "good" : "bad"} sub={`devoluções ${eur(p.refunds)} · ROI s/ capital ${pct(p.roi_on_capital, 1)}`} />
        <Stat label="Património" value={eur(c.equity)} sub={`investido ${eur(f.capital_injected)}`} tone={c.equity >= f.capital_injected ? "good" : "bad"} />
        <Stat label="Caixa" value={eur(c.cash)} />
        <Stat label="Disponível p/ compras" value={eur(c.available)} sub={`reserva ${eur(c.reserve)}`} tone="good" />
        <Stat label="Comprometido (pendente)" value={eur(c.committed)} />
        <Stat label="Stock ao custo" value={eur(c.inventory_at_cost)} />
      </div>
      <div className="grid g3">
        <Card title="Evolução" className="span2">
          <LineChart series={[
            { label: "Património", color: "var(--green)", points: f.snapshots.map((s: any) => ({ x: s.day, y: s.equity })) },
            { label: "Caixa", color: "var(--blue)", points: f.snapshots.map((s: any) => ({ x: s.day, y: s.cash })) },
            { label: "Stock", color: "var(--violet)", points: f.snapshots.map((s: any) => ({ x: s.day, y: s.inventory })) },
          ]} />
        </Card>
        <Card title="Reinvestimento">
          <dl className="kv">
            <dt>Lucro realizado</dt><dd>{eur(f.reinvestment.realised_profit)}</dd>
            <dt>Reinvestir ({pct(f.reinvestment.reinvest_ratio)})</dt><dd className="good">{eur(f.reinvestment.reinvest)}</dd>
            <dt>Levantável</dt><dd>{eur(f.reinvestment.withdrawable)}</dd>
          </dl>
          <p className="small muted">A percentagem ajusta-se em Configurações (capital.reinvest_ratio). O limite por item cresce com o património (25% por omissão).</p>
        </Card>
        <Card title="Por canal">
          {Object.keys(f.by_channel).length === 0 ? <Empty>Sem vendas</Empty> : Object.entries(f.by_channel).map(([k, v]: any) => <div key={k} className="row between small" style={{ padding: "4px 0" }}><b>{k}</b><span>{v.orders} ped. · {eur(v.revenue)} · lucro {eur(v.profit)}</span></div>)}
        </Card>
        <Card title="Por categoria">
          {Object.keys(f.by_category).length === 0 ? <Empty>Sem vendas</Empty> : Object.entries(f.by_category).map(([k, v]: any) => <div key={k} className="row between small" style={{ padding: "4px 0" }}><b>{k}</b><span>{v.orders} ped. · {eur(v.revenue)} · lucro {eur(v.profit)}</span></div>)}
        </Card>
        <Card title="Movimento manual">
          <div className="grid">
            <Field label="Tipo"><select value={entry.kind} onChange={(e) => setEntry({ ...entry, kind: e.target.value })}>
              <option value="capital_in">Entrada de capital</option><option value="withdrawal">Levantamento</option>
              <option value="fee">Taxa/custo avulso</option><option value="shipping">Envio avulso</option><option value="adjustment">Ajuste (+/−)</option></select></Field>
            <Field label="Valor (€)"><input type="number" value={entry.amount} onChange={(e) => setEntry({ ...entry, amount: e.target.value })} /></Field>
            <Field label="Nota"><input value={entry.note} onChange={(e) => setEntry({ ...entry, note: e.target.value })} /></Field>
            <button className="btn primary" disabled={busy || !entry.amount} onClick={() => run(async () => { await post("/finance/ledger", { ...entry, amount: Number(entry.amount) }); setEntry({ ...entry, amount: "", note: "" }); reload(); }, "Movimento registado")}>Registar</button>
          </div>
        </Card>
        <Card title="Razão (ledger)" className="span2">
          <div className="table-wrap" style={{ maxHeight: 340, overflow: "auto" }}><table>
            <thead><tr><th>Data</th><th>Tipo</th><th>Nota</th><th className="right">Valor</th></tr></thead>
            <tbody>{f.ledger.map((e: any) => <tr key={e.id}><td className="small">{dt(e.at)}</td><td>{e.kind}</td><td className="small">{e.note}{e.is_demo && " (demo)"}</td><td className={`right ${e.amount >= 0 ? "good" : "bad"}`}>{eur(e.amount)}</td></tr>)}</tbody>
          </table></div>
        </Card>
      </div>
    </>
  );
}
