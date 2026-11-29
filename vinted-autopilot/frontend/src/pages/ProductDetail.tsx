import { useState } from "react";
import { del, patch, post } from "../api";
import { go, useApi } from "../hooks";
import { useMeta } from "../meta";
import { Badge, Bar, Card, DemoTag, Empty, Field, LineChart, ScoreRing, Stat, ago, eur, pct, useAction } from "../ui";

const SUB_LABEL: Record<string, string> = {
  margin: "Margem", demand: "Demanda", velocity: "Velocidade de venda", competition: "Concorrência (baixa=bom)",
  return_risk: "Risco de devolução (baixo=bom)", availability: "Disponibilidade", shipping: "Custo de transporte",
  supplier: "Confiabilidade fornecedor", capital: "Capital necessário",
};

export default function ProductDetail({ id }: { id: number }) {
  const meta = useMeta();
  const { data: p, reload, setData } = useApi<any>(`/products/${id}`, [id]);
  const { run, busy } = useAction();
  const [comp, setComp] = useState({ title: "", price: "", sold: false, url: "" });
  const [img, setImg] = useState("");
  if (!p) return <div className="muted">A carregar…</div>;
  const strategies = p.pricing?.strategies || {};
  const ref = p.pricing?.market_reference || {};
  const upd = (body: any, msg = "Atualizado") => run(async () => setData(await patch(`/products/${id}`, body)), msg);
  const image = p.own_images?.[0] || p.image_url;

  return (
    <>
      <div className="page-h">
        <div className="row gap">
          <a href="#/scanner" className="btn ghost">←</a>
          {image ? <img className="thumb" src={image} alt="" style={{ width: 64, height: 64 }} /> : <div className="thumb" style={{ width: 64, height: 64 }}>▢</div>}
          <div>
            <h1>{p.title}</h1>
            <p className="row gap-s wrap"><Badge v={p.status} /> <DemoTag show={p.is_demo} /> {meta.categories[p.category]} · {p.brand || "sem marca"} · origem: {p.connector}
              {p.source_url && <a href={p.source_url} target="_blank" rel="noreferrer">ver anúncio ↗</a>}</p>
          </div>
        </div>
        <div className="row gap-s wrap">
          <button className="btn" disabled={busy} onClick={() => run(async () => setData(await post(`/products/${id}/analyze`)), "Reanalisado")}>↻ Reanalisar</button>
          {p.status === "analyzed" && <button className="btn primary" disabled={busy} onClick={() => run(() => post(`/products/${id}/approve`).then(reload), "Aprovado — pedido de compra aguarda a sua aprovação")}>✓ Aprovar</button>}
          {["identified", "analyzed", "approved", "rejected"].includes(p.status) && <button className="btn danger" disabled={busy} onClick={() => { const r = prompt("Motivo da rejeição?", "não interessa"); if (r) run(() => post(`/products/${id}/reject`, { reason: r }).then(reload), "Rejeitado"); }}>Rejeitar</button>}
          {["purchased", "approved", "listed"].includes(p.status) && <button className="btn" disabled={busy} onClick={() => run(async () => { const l = await post(`/products/${id}/listing`, {}); go(`listings/${l.id}`); })}>✎ Preparar anúncio</button>}
        </div>
      </div>

      {p.gate_failures?.length > 0 && <div className="notice bad" style={{ marginBottom: 12 }}><b>Bloqueado pelas regras:</b><ul style={{ margin: "4px 0 0" }}>{p.gate_failures.map((g: string) => <li key={g}>{g}</li>)}</ul></div>}

      <div className="grid g5" style={{ marginBottom: 16 }}>
        <Stat label="Preço original" value={eur(p.price)} sub={`+ portes ${eur(p.inbound_shipping)} · ${p.available ? "disponível" : "INDISPONÍVEL"}`} tone={p.available ? undefined : "bad"} />
        <Stat label="Revenda estimada (mediana)" value={eur(p.est_resale_price)} sub={`${ref.n || 0} comparáveis (${ref.basis || "—"})`} />
        <Stat label="Preço recomendado" value={eur(p.recommended_price)} sub={`mínimo aceitável ${eur(p.min_price)}`} />
        <Stat label="Lucro / margem" value={eur(p.est_profit)} sub={`margem ${pct(p.margin_pct)} · ROI ${pct(strategies[p.pricing?.recommended_strategy || "balanced"]?.roi)}`} tone={p.est_profit > 0 ? "good" : "bad"} />
        <div className="stat row gap"><ScoreRing score={p.score} /><div><div className="stat-l">Score</div><div className="small">confiança <Badge v={p.data_confidence} /></div><div className="small muted">{p.demand?.est_days_to_sell ?? "—"} dias p/ vender</div></div></div>
      </div>

      <div className="grid g3">
        <Card title="Pontuação por fator">
          {Object.entries(SUB_LABEL).map(([k, label]) => (
            <div key={k} style={{ marginBottom: 8 }}>
              <div className="row between small"><span>{label}</span><b>{p.subscores?.[k] ?? "—"}</b></div>
              <Bar value={p.subscores?.[k] ?? 0} />
            </div>
          ))}
        </Card>

        <Card title="Preço — estratégias" className="span2">
          <div className="table-wrap"><table>
            <thead><tr><th>Estratégia</th><th>Preço</th><th>Taxas</th><th>Custo unit.</th><th>Reserva devol.</th><th>Lucro</th><th>Margem</th><th>ROI</th><th></th></tr></thead>
            <tbody>{["aggressive", "balanced", "premium"].map((k) => { const s = strategies[k]; if (!s) return null; return (
              <tr key={k} style={k === p.pricing?.recommended_strategy ? { background: "color-mix(in srgb, var(--green) 7%, transparent)" } : {}}>
                <td><b>{{ aggressive: "Agressivo", balanced: "Equilibrado", premium: "Premium" }[k]}</b>{k === p.pricing?.recommended_strategy && <span className="badge t-green" style={{ marginLeft: 6 }}>recomendado</span>}</td>
                <td>{eur(s.price)}</td><td>{eur(s.fees)}</td><td>{eur(s.unit_cost)}</td><td>{eur(s.return_reserve)}</td>
                <td className={s.net_profit > 0 ? "good" : "bad"}>{eur(s.net_profit)}</td><td>{pct(s.margin_pct)}</td><td>{pct(s.roi)}</td>
                <td>{s.viable ? <Badge v="success" label="viável" /> : <span className="small bad" title={s.failures.join("\n")}>✕ {s.failures[0]}</span>}</td>
              </tr>); })}</tbody>
          </table></div>
          <p className="small muted">Custo unitário = preço + portes + embalagem + custo operacional. Taxas e política do canal <b>{meta.channels[p.target_channel]?.label}</b>: {meta.channels[p.target_channel]?.notes}</p>
          <div className="row gap-s wrap small">Mercado: p25 {eur(ref.p25)} · mediana {eur(ref.median)} · p75 {eur(ref.p75)} · min {eur(ref.min)} · max {eur(ref.max)}</div>
        </Card>

        <Card title="Demanda e concorrência">
          <dl className="kv">
            <dt>Vendidos (comparáveis)</dt><dd>{p.demand?.sold ?? 0}</dd>
            <dt>Anúncios ativos</dt><dd>{p.demand?.active ?? 0}</dd>
            <dt>Sell-through</dt><dd>{pct(p.demand?.sell_through)}</dd>
            <dt>Dias estimados p/ vender</dt><dd>{p.demand?.est_days_to_sell ?? "—"}</dd>
            <dt>Base dos preços</dt><dd>{ref.basis === "sold" ? "preços vendidos" : ref.basis === "asking" ? "preços pedidos" : "sem dados (markup)"}</dd>
          </dl>
          <h3 style={{ margin: "14px 0 6px" }}>Riscos</h3>
          {p.risks.length === 0 ? <span className="small muted">Nenhum identificado</span> : p.risks.map((r: any) => (
            <div key={r.code} className="small" style={{ padding: "3px 0" }}><Badge v={r.level} /> {r.message}</div>))}
        </Card>

        <Card title={`Comparáveis de mercado (${p.comparables.length})`} className="span2">
          <div className="row gap-s wrap" style={{ marginBottom: 10 }}>
            <input placeholder="título do comparável" value={comp.title} onChange={(e) => setComp({ ...comp, title: e.target.value })} style={{ flex: 2 }} />
            <input placeholder="€" type="number" value={comp.price} onChange={(e) => setComp({ ...comp, price: e.target.value })} style={{ width: 80 }} />
            <input placeholder="link (opcional)" value={comp.url} onChange={(e) => setComp({ ...comp, url: e.target.value })} style={{ flex: 1 }} />
            <label className="row gap-s small"><input type="checkbox" checked={comp.sold} onChange={(e) => setComp({ ...comp, sold: e.target.checked })} />vendido</label>
            <button className="btn sm primary" disabled={busy || !comp.title || !comp.price} onClick={() => run(async () => {
              setData(await post(`/products/${id}/comparables`, [{ ...comp, price: Number(comp.price), url: comp.url || null }]));
              setComp({ title: "", price: "", sold: false, url: "" });
            }, "Comparável adicionado — reanalisado")}>+ Adicionar</button>
          </div>
          <p className="small muted" style={{ marginTop: 0 }}>Registe anúncios semelhantes no canal de revenda (de preferência <b>vendidos</b>, ex.: filtro “vendidos” no Vinted/eBay). Mais dados → maior confiança.</p>
          {p.comparables.length === 0 ? <Empty>Sem comparáveis: o preço é estimado por markup (confiança baixa).</Empty> : (
            <div className="table-wrap" style={{ maxHeight: 260, overflow: "auto" }}><table>
              <thead><tr><th>Título</th><th>Preço</th><th>Vendido</th><th>Canal</th><th>Fonte</th><th></th></tr></thead>
              <tbody>{p.comparables.map((c: any) => (
                <tr key={c.id}><td className="title"><div className="t">{c.url ? <a href={c.url} target="_blank" rel="noreferrer">{c.title}</a> : c.title}</div></td>
                  <td>{eur(c.price)}</td><td>{c.sold ? "✓" : ""}</td><td>{c.channel}</td><td className="small muted">{c.source}</td>
                  <td><button className="btn sm ghost" onClick={() => run(async () => setData(await del(`/products/${id}/comparables/${c.id}`)))}>✕</button></td></tr>))}
              </tbody>
            </table></div>
          )}
        </Card>

        <Card title="Dados operacionais">
          <div className="grid">
            <Field label="Condição verificada por si" hint={`Declarada pela origem: ${p.source_condition ? meta.conditions[p.source_condition] || p.source_condition : "desconhecida"}`}>
              <select value={p.verified_condition || ""} onChange={(e) => e.target.value && upd({ verified_condition: e.target.value })}>
                <option value="">— não verificada —</option>{Object.entries(meta.conditions).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
              </select>
            </Field>
            <Field label="Canal de revenda">
              <select value={p.target_channel} onChange={(e) => upd({ target_channel: e.target.value })}>{Object.entries(meta.channels).map(([k, v]: any) => <option key={k} value={k}>{v.label}</option>)}</select>
            </Field>
            <Field label="Modelo">
              <select value={p.fulfilment_mode} onChange={(e) => upd({ fulfilment_mode: e.target.value })}><option value="buy_first">comprar primeiro (stock próprio)</option><option value="dropship">dropship (só grossista c/ acordo)</option></select>
            </Field>
            <Field label="Verificação manual de preço na origem" hint={`última verificação: ${ago(p.last_checked_at)}`}>
              <div className="row gap-s">
                <input type="number" defaultValue={p.price} id="mprice" style={{ width: 90 }} />
                <label className="row gap-s small"><input type="checkbox" defaultChecked={p.available} id="mavail" />disponível</label>
                <button className="btn sm" onClick={() => upd({ price: Number((document.getElementById("mprice") as HTMLInputElement).value), available: (document.getElementById("mavail") as HTMLInputElement).checked }, "Preço registado")}>Registar</button>
              </div>
            </Field>
            <Field label="Fotos próprias (URLs)" hint="As fotos do anúncio de origem pertencem ao autor — use as suas.">
              <div className="row gap-s"><input value={img} onChange={(e) => setImg(e.target.value)} placeholder="https://…/foto.jpg" className="grow" />
                <button className="btn sm" disabled={!img} onClick={() => { upd({ own_images: [...(p.own_images || []), img], image_rights: "own" }, "Foto adicionada"); setImg(""); }}>+</button></div>
              <div className="row gap-s wrap" style={{ marginTop: 6 }}>{(p.own_images || []).map((u: string) => <img key={u} src={u} className="thumb" alt="" />)}</div>
            </Field>
            {p.status === "purchased" && !p.owned && (
              <div className="notice info small">Item comprado. Quando o receber, inspecione-o e escolha a condição verificada acima, depois clique:
                <button className="btn sm primary" style={{ marginTop: 6 }} disabled={!p.verified_condition} onClick={() => run(async () => setData(await post(`/products/${id}/received`, { verified_condition: p.verified_condition })), "Item marcado como recebido")}>Marcar como recebido</button></div>
            )}
          </div>
        </Card>

        <Card title="Histórico de preços na origem" className="span2">
          <LineChart height={130} series={[{ label: "preço", color: "var(--indigo)", points: p.price_history.map((h: any) => ({ x: h.observed_at, y: h.price })) }]} />
          <div className="small muted">{p.price_history.map((h: any, i: number) => <span key={i}>{eur(h.price)}{h.available ? "" : " (indisp.)"} · {ago(h.observed_at)} ({h.source}){i < p.price_history.length - 1 ? "  →  " : ""}</span>)}</div>
        </Card>

        <Card title="Fornecedor">
          {p.supplier ? <dl className="kv">
            <dt>Nome</dt><dd>{p.supplier.name} <DemoTag show={p.supplier.is_demo} /></dd>
            <dt>Plataforma</dt><dd>{p.supplier.platform}</dd>
            <dt>Avaliação</dt><dd>{p.supplier.rating ?? "—"} ({p.supplier.rating_count ?? 0})</dd>
            <dt>Confiabilidade</dt><dd>{pct(p.supplier.reliability)}</dd>
            <dt>Histórico</dt><dd>{p.supplier.orders_ok} ok / {p.supplier.orders_failed} falhas</dd>
          </dl> : <Empty>Sem fornecedor associado</Empty>}
        </Card>

        {p.purchase_requests?.length > 0 && <Card title="Pedidos de compra" className="span2">
          {p.purchase_requests.map((pr: any) => <div key={pr.id} className="row between" style={{ padding: "6px 0" }}><span>#{pr.id} · {eur(pr.amount)} · {pr.reason}</span><Badge v={pr.status} /></div>)}
          <a href="#/approvals" className="small">gerir aprovações →</a>
        </Card>}
      </div>
    </>
  );
}
