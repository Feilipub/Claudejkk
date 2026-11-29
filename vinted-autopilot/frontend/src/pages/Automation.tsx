import { useState } from "react";
import { post } from "../api";
import { useApi } from "../hooks";
import { Badge, Card, Empty, ago, dt, useAction } from "../ui";

export default function Automation() {
  const { data: a, reload } = useApi<any>("/automation");
  const [alertStatus, setAlertStatus] = useState("open");
  const { data: alerts, reload: reloadAlerts } = useApi<any[]>(`/alerts?status=${alertStatus}`, [alertStatus]);
  const [logLevel, setLogLevel] = useState("");
  const { data: logs } = useApi<any[]>(`/logs?limit=150${logLevel ? `&level=${logLevel}` : ""}`, [logLevel, a]);
  const [tab, setTab] = useState("agents");
  const { run, busy } = useAction();
  if (!a) return <div className="muted">A carregar…</div>;
  const P = a.pending;
  const pend: [string, number, string][] = [
    ["Compras a aprovar", P.purchase_approvals, "#/approvals"], ["Compras aprovadas por executar", P.purchases_to_execute, "#/approvals"],
    ["Itens a receber/inspecionar", P.items_to_receive, "#/scanner"], ["Anúncios que requerem dados", P.listings_need_input, "#/listings"],
    ["Anúncios prontos a publicar", P.listings_ready_to_publish, "#/listings"], ["Pedidos a enviar", P.orders_to_ship, "#/orders"],
  ];
  return (
    <>
      <div className="page-h"><div><h1>Automation Center</h1><p>8 agentes especializados partilham a base de dados. Tudo o que envolve dinheiro ou publicação espera por si.</p></div>
        <button className="btn primary" disabled={busy} onClick={() => run(() => post("/automation/pipeline").then(() => { reload(); reloadAlerts(); }), "Pipeline executado")}>▶ Executar todos os agentes</button></div>

      <Card title="Atividades pendentes (requerem humano)">
        <div className="pipeline">{pend.map(([l, n, href]) => <a key={l} href={href} className="pipe" style={{ textDecoration: "none", color: "inherit" }}><div className={`n ${n ? "warn" : ""}`}>{n}</div><div className="l">{l}</div></a>)}</div>
      </Card>
      <div style={{ height: 16 }} />
      <div className="tabs">{[["agents", "Agentes"], ["alerts", "Alertas"], ["logs", "Logs"], ["runs", "Execuções / erros"], ["connectors", "Integrações"]].map(([k, l]) =>
        <button key={k} className={tab === k ? "on" : ""} onClick={() => setTab(k)}>{l}</button>)}</div>

      {tab === "agents" && <div className="grid g4">
        {a.agents.map((ag: any) => (
          <Card key={ag.key} title={ag.label} actions={<button className="btn sm" disabled={busy} onClick={() => run(() => post(`/agents/${ag.key}/run`).then(reload), `${ag.label} executado`)}>▶</button>}>
            <p className="small muted" style={{ marginTop: 0 }}>{ag.role}</p>
            {ag.last_run ? <><div className="row gap-s"><Badge v={ag.last_run.status} /><span className="small muted">{ago(ag.last_run.started_at)} · {ag.last_run.trigger}</span></div>
              <div className="small" style={{ marginTop: 6 }}>{ag.last_run.summary}</div></> : <span className="small muted">Nunca executado</span>}
            {ag.errors_24h > 0 && <div className="small bad">{ag.errors_24h} erro(s) em 24h</div>}
          </Card>))}
        <Card title="Agendamentos" className="span2">
          {a.jobs.length === 0 ? <Empty>Agendador desligado (AUTOMATION_ENABLED=false)</Empty> : a.jobs.map((j: any) => <div key={j.id} className="row between small" style={{ padding: "4px 0" }}><b>{j.id}</b><span className="muted">{j.agents.join(" → ")}</span><span>próx.: {dt(j.next_run)}</span></div>)}
          <p className="small muted">Notificações externas (Telegram/webhook) para alertas críticos: <b>{a.notifications_enabled ? "ativas" : "não configuradas"}</b>.</p>
        </Card>
      </div>}

      {tab === "alerts" && <Card title="Alertas" actions={<select value={alertStatus} onChange={(e) => setAlertStatus(e.target.value)}><option value="open">abertos</option><option value="open,acknowledged">abertos + vistos</option><option value="all">todos</option></select>}>
        {(alerts || []).length === 0 ? <Empty>Sem alertas</Empty> : <div className="table-wrap"><table>
          <thead><tr><th>Severidade</th><th>Mensagem</th><th>Origem</th><th>Quando</th><th>Estado</th><th></th></tr></thead>
          <tbody>{(alerts || []).map((al) => <tr key={al.id}>
            <td><Badge v={al.severity} /></td><td>{al.message}{al.entity_type === "product" && <> · <a href={`#/products/${al.entity_id}`}>produto</a></>}{al.entity_type === "order" && <> · <a href={`#/orders/${al.entity_id}`}>pedido</a></>}{al.entity_type === "purchase_request" && <> · <a href="#/approvals">aprovação</a></>}</td>
            <td className="small">{al.source}</td><td className="small">{ago(al.created_at)}</td><td><Badge v={al.status} /></td>
            <td className="row gap-s">{al.status === "open" && <button className="btn sm" onClick={() => run(() => post(`/alerts/${al.id}/acknowledge`).then(reloadAlerts))}>visto</button>}
              {al.status !== "resolved" && <button className="btn sm" onClick={() => run(() => post(`/alerts/${al.id}/resolve`).then(reloadAlerts))}>resolver</button>}</td>
          </tr>)}</tbody>
        </table></div>}
      </Card>}

      {tab === "logs" && <Card title="Logs de atividade" actions={<select value={logLevel} onChange={(e) => setLogLevel(e.target.value)}><option value="">todos</option><option value="warning,error">avisos e erros</option></select>}>
        <div className="table-wrap" style={{ maxHeight: 520, overflow: "auto" }}><table>
          <tbody>{(logs || []).map((l) => <tr key={l.id}><td className="small muted" style={{ whiteSpace: "nowrap" }}>{dt(l.at)}</td><td><Badge v={l.level === "warning" ? "warning" : l.level === "error" ? "error" : "info"} label={l.level} /></td><td className="small"><b>{l.source}</b></td><td className="small">{l.message}</td></tr>)}</tbody>
        </table></div>
      </Card>}

      {tab === "runs" && <Card title="Execuções recentes">
        <div className="table-wrap"><table>
          <thead><tr><th>Agente</th><th>Estado</th><th>Gatilho</th><th>Resumo</th><th>Início</th></tr></thead>
          <tbody>{a.runs.map((r: any) => <tr key={r.id}><td>{r.agent}</td><td><Badge v={r.status} /></td><td className="small">{r.trigger}</td>
            <td className="small">{r.summary}{r.error && <details><summary className="bad">erro</summary><pre className="export">{r.error}</pre></details>}</td><td className="small">{dt(r.started_at)}</td></tr>)}</tbody>
        </table></div>
      </Card>}

      {tab === "connectors" && <Card title="Integrações — estado real">
        <div className="table-wrap"><table>
          <thead><tr><th>Fonte</th><th>Tipo</th><th>Ativa</th><th>Pesquisa</th><th>Monitoriza</th><th>Comparáveis</th><th>Notas</th></tr></thead>
          <tbody>{a.connectors.map((c: any) => <tr key={c.key}><td><b>{c.label}</b></td><td><Badge v={c.kind} /></td><td>{c.enabled ? "✓" : "✕"}</td>
            <td>{c.can_search ? "✓" : "—"}</td><td>{c.can_refresh ? "✓" : "—"}</td><td>{c.can_comparables ? "✓" : "—"}</td><td className="small">{c.notes}</td></tr>)}</tbody>
        </table></div>
      </Card>}
    </>
  );
}
