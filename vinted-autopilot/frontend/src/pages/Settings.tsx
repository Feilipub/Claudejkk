import { useEffect, useState } from "react";
import { put } from "../api";
import { useApi } from "../hooks";
import { useMeta } from "../meta";
import { Card, Field, useAction } from "../ui";

const GROUPS: [string, string, Record<string, string>][] = [
  ["capital.", "Capital", { "capital.initial": "Capital inicial (referência)", "capital.max_item_fraction": "Máx. por item (fração do património)", "capital.reserve_fraction": "Reserva intocável (fração)", "capital.max_open_positions": "Máx. posições abertas", "capital.reinvest_ratio": "Fração do lucro a reinvestir" }],
  ["pricing.", "Preços e margens", { "pricing.min_margin_pct": "Margem mínima (fração)", "pricing.min_profit_abs": "Lucro mínimo (€)", "pricing.min_roi": "ROI mínimo (fração)", "pricing.packaging_cost": "Embalagem (€)", "pricing.ops_cost_per_unit": "Custo operacional/unid. (€)", "pricing.return_shipping_cost": "Custo de devolução (€)", "pricing.return_loss_fraction": "Perda em devolução (fração do preço)", "pricing.aggressive_undercut": "Fator agressivo (× p25)" }],
  ["scoring.", "Score", { "scoring.approve_threshold": "Score mínimo p/ auto-aprovar", "scoring.auto_approve": "Auto-aprovar (cria só pedido de compra)", "scoring.target_margin_pct": "Margem alvo (100 pts)", "scoring.target_roi": "ROI alvo (100 pts)", "scoring.demand_target_sold": "Vendas alvo (100 pts)", "scoring.competition_ceiling": "Anúncios ativos = 0 pts", "scoring.max_days_to_sell": "Dias p/ vender = 0 pts" }],
  ["risk.", "Risco e operação", { "risk.max_category_concentration": "Concentração máx. por categoria", "risk.max_cancel_rate": "Taxa máx. cancelamento", "risk.min_supplier_reliability": "Confiabilidade mín. fornecedor", "monitor.stale_after_hours": "Verificação de preço desatualizada após (h)", "orders.purchase_sla_hours": "SLA compra de origem (h)", "orders.ship_by_days": "Prazo de envio (dias)", "orders.tracking_stale_days": "Rastreio parado após (dias)" }],
  ["schedule.", "Agendamento (minutos — aplica-se no reinício)", { "schedule.scout_minutes": "Scout + análise", "schedule.monitor_minutes": "Monitor de inventário", "schedule.orders_minutes": "Pedidos", "schedule.risk_minutes": "Risco", "schedule.finance_minutes": "Finanças" }],
];

export default function Settings() {
  const meta = useMeta();
  const { data, setData } = useApi<Record<string, any>>("/settings");
  const [draft, setDraft] = useState<Record<string, any>>({});
  const { run, busy } = useAction();
  useEffect(() => { if (data) setDraft(data); }, [data]);
  if (!data) return <div className="muted">A carregar…</div>;
  const changed = Object.keys(draft).filter((k) => JSON.stringify(draft[k]) !== JSON.stringify(data[k]));
  const save = () => run(async () => setData(await put("/settings", Object.fromEntries(changed.map((k) => [k, draft[k]])))), "Configurações guardadas");
  const input = (k: string) => {
    const v = draft[k];
    if (typeof v === "boolean") return <select value={String(v)} onChange={(e) => setDraft({ ...draft, [k]: e.target.value === "true" })}><option value="false">não</option><option value="true">sim</option></select>;
    // Backend coerces ints to float where the setting is a float.
    return <input type="number" step="any" value={v ?? ""} onChange={(e) => setDraft({ ...draft, [k]: Number(e.target.value || "0") })} />;
  };
  const weights = draft["scoring.weights"] || {};
  return (
    <>
      <div className="page-h"><div><h1>Configurações</h1><p>Parâmetros de negócio (guardados na base de dados, sem redeploy)</p></div>
        <button className="btn primary" disabled={busy || !changed.length} onClick={save}>Guardar {changed.length ? `(${changed.length})` : ""}</button></div>
      <div className="grid g2">
        {GROUPS.map(([, title, keys]) => <Card key={title} title={title}><div className="form-grid">{Object.entries(keys).map(([k, l]) => <Field key={k} label={l}>{input(k)}</Field>)}</div></Card>)}
        <Card title="Pesos do score (0-100 por fator)">
          <div className="form-grid">{Object.keys(weights).map((k) => <Field key={k} label={k}><input type="number" value={weights[k]} onChange={(e) => setDraft({ ...draft, "scoring.weights": { ...weights, [k]: Number(e.target.value) } })} /></Field>)}</div>
        </Card>
        <Card title="Canais e taxas (ficheiro app/data/channels.json)" className="span2">
          {Object.entries(meta.channels).map(([k, c]: any) => <div key={k} style={{ padding: "6px 0", borderBottom: "1px solid var(--line)" }}>
            <b>{c.label}</b> · taxa {(c.seller_fee_pct * 100).toFixed(1)}% + €{c.seller_fee_fixed} · dropship: {String(c.allows_dropship)} · {c.verified ? <span className="good">verificado</span> : <span className="warn">por verificar</span>}
            <div className="small muted">{c.notes}</div></div>)}
        </Card>
      </div>
    </>
  );
}
