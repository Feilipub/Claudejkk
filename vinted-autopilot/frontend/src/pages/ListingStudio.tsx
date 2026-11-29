import { useEffect, useState } from "react";
import { api, patch, post } from "../api";
import { useApi } from "../hooks";
import { useMeta } from "../meta";
import { Badge, Card, DemoTag, Empty, Field, eur, useAction, useToast } from "../ui";

const GROUPS: [string, string][] = [["needs_input", "Requer dados"], ["ready", "Prontos a publicar"], ["published", "Publicados"], ["paused", "Pausados"], ["sold,withdrawn", "Vendidos / retirados"]];

export default function ListingStudio({ focus }: { focus?: number }) {
  const meta = useMeta();
  const { data: listings, reload } = useApi<any[]>("/listings");
  const { data: toList, reload: reloadTo } = useApi<any[]>("/products?status=purchased,approved");
  const [sel, setSel] = useState<number | undefined>(focus);
  const [cur, setCur] = useState<any>(null);
  const { run, busy } = useAction();
  const toast = useToast();

  useEffect(() => { if (focus) setSel(focus); }, [focus]);
  useEffect(() => { if (sel) api(`/listings/${sel}`).then(setCur).catch(() => setCur(null)); else setCur(null); }, [sel]);

  const refresh = (l: any) => { setCur(l); reload(); reloadTo(); };
  const withoutListing = (toList || []).filter((p) => !(listings || []).some((l) => l.product_id === p.id && l.status !== "withdrawn"));

  return (
    <>
      <div className="page-h"><div><h1>Listing Studio</h1><p>Anúncios gerados só com factos verificados. Publicação manual na plataforma (sem API de publicação para Vinted/Subito) — copie o bloco pronto.</p></div></div>
      <div className="grid g3">
        <div className="grid" style={{ alignContent: "start" }}>
          <Card title={`Itens sem anúncio (${withoutListing.length})`}>
            {withoutListing.length === 0 ? <Empty>Nenhum. Itens aparecem aqui após compra.</Empty> : withoutListing.map((p) => (
              <div key={p.id} className="row between gap-s" style={{ padding: "6px 0", borderBottom: "1px solid var(--line)" }}>
                <span className="small">{p.title} <DemoTag show={p.is_demo} /></span>
                <button className="btn sm" disabled={busy} onClick={() => run(async () => { const l = await post(`/products/${p.id}/listing`, {}); setSel(l.id); refresh(l); }, "Rascunho gerado")}>Gerar</button>
              </div>))}
          </Card>
          <Card title="Fila de anúncios">
            {GROUPS.map(([st, label]) => {
              const items = (listings || []).filter((l) => st.split(",").includes(l.status));
              if (!items.length) return null;
              return (<div key={st} style={{ marginBottom: 10 }}>
                <div className="small muted" style={{ fontWeight: 600, margin: "4px 0" }}>{label} ({items.length})</div>
                {items.map((l) => (
                  <div key={l.id} onClick={() => setSel(l.id)} className="row between gap-s" style={{ padding: "7px 8px", borderRadius: 8, cursor: "pointer", background: sel === l.id ? "var(--panel-2)" : undefined, border: sel === l.id ? "1px solid var(--line)" : "1px solid transparent" }}>
                    <span className="small" style={{ overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>{l.title}</span>
                    <span className="row gap-s"><b className="small">{eur(l.price)}</b><Badge v={l.status} /></span>
                  </div>))}
              </div>);
            })}
            {(listings || []).length === 0 && <Empty>Sem anúncios ainda</Empty>}
          </Card>
        </div>

        <div className="span2">
          {!cur ? <Card><Empty>Selecione um anúncio da fila.</Empty></Card> : <Editor key={cur.id} l={cur} meta={meta} busy={busy} run={run} toast={toast} onChange={refresh} />}
        </div>
      </div>
    </>
  );
}

function Editor({ l, meta, busy, run, toast, onChange }: any) {
  const [f, setF] = useState({ title: l.title, description: l.description, category: l.category, price: String(l.price), keywords: (l.keywords || []).join(", ") });
  const editable = !["published", "sold", "withdrawn"].includes(l.status);
  const save = () => run(async () => onChange(await patch(`/listings/${l.id}`, editable ? {
    title: f.title, description: f.description, category: f.category, price: Number(f.price),
    keywords: f.keywords.split(",").map((s: string) => s.trim()).filter(Boolean),
  } : { price: Number(f.price) })), "Guardado e revalidado");
  const strategies = l.product?.pricing || {};
  const maxLen = meta.channels[l.channel]?.max_title_len || 80;

  return (
    <Card title={<span>Anúncio #{l.id} · {meta.channels[l.channel]?.label} <Badge v={l.status} /> <DemoTag show={l.product?.is_demo} /></span>}
      actions={<a href={`#/products/${l.product_id}`} className="small">produto →</a>}>
      {l.compliance_issues.length > 0 && <div className="notice warn" style={{ marginBottom: 12 }}>
        <b>Para publicar, resolva:</b>
        <ul style={{ margin: "4px 0 0" }}>{l.compliance_issues.map((i: any, n: number) => <li key={n}><Badge v={i.level === "blocking" ? "critical" : "info"} label={i.level === "blocking" ? "bloqueia" : "info"} /> {i.message}</li>)}</ul>
        <div className="small muted" style={{ marginTop: 4 }}>Condição, fotos e posse resolvem-se na página do produto; depois clique “Regenerar”.</div>
      </div>}
      {l.paused_reason && <div className="notice bad small" style={{ marginBottom: 12 }}>Pausado: {l.paused_reason}</div>}
      <div className="grid">
        <Field label={`Título (${f.title.length}/${maxLen})`}><input value={f.title} maxLength={maxLen} disabled={!editable} onChange={(e) => setF({ ...f, title: e.target.value })} /></Field>
        <Field label="Descrição"><textarea value={f.description} disabled={!editable} style={{ minHeight: 200 }} onChange={(e) => setF({ ...f, description: e.target.value })} /></Field>
        <div className="form-grid">
          <Field label="Categoria"><input value={f.category} disabled={!editable} onChange={(e) => setF({ ...f, category: e.target.value })} /></Field>
          <Field label={`Preço (mín. ${eur(l.product?.min_price)})`}><input type="number" value={f.price} disabled={["sold", "withdrawn"].includes(l.status)} onChange={(e) => setF({ ...f, price: e.target.value })} /></Field>
          <Field label="Condição"><input value={l.condition_text || "— não verificada —"} disabled /></Field>
        </div>
        <div className="row gap-s wrap small">Estratégias:
          {["aggressive", "balanced", "premium"].map((k) => strategies[k] && <button key={k} className="btn sm" disabled={!strategies[k].viable} onClick={() => setF({ ...f, price: String(strategies[k].price) })}>{k} {eur(strategies[k].price)} ({eur(strategies[k].net_profit)} lucro)</button>)}
        </div>
        <Field label="Palavras-chave"><input value={f.keywords} disabled={!editable} onChange={(e) => setF({ ...f, keywords: e.target.value })} /></Field>
        <div className="row gap-s wrap">{(l.images || []).map((u: string) => <img key={u} src={u} className="thumb" style={{ width: 70, height: 70 }} alt="" />)}{!l.images?.length && <span className="small muted">Sem fotos com direitos de uso.</span>}</div>
        <div className="row gap-s wrap">
          <button className="btn" disabled={busy || ["sold", "withdrawn"].includes(l.status)} onClick={save}>Guardar</button>
          {editable && <button className="btn" disabled={busy} onClick={() => run(async () => onChange(await post(`/products/${l.product_id}/listing`, { strategy: l.strategy, channel: l.channel })), "Regenerado")}>↻ Regenerar</button>}
          {l.status === "ready" && <button className="btn primary" disabled={busy} onClick={() => { const url = prompt("Publicou na plataforma? Cole o link do anúncio (opcional):", ""); if (url !== null) run(async () => onChange(await post(`/listings/${l.id}/publish`, { external_url: url || null })), "Marcado como publicado"); }}>Marcar como publicado</button>}
          {l.status === "published" && <button className="btn primary" disabled={busy} onClick={() => { const v = prompt("Venda recebida! Preço de venda (€):", String(l.price)); if (v) { const buyer = prompt("Referência do comprador / pedido na plataforma (opcional):", "") || null; run(async () => { await post("/orders", { listing_id: l.id, sale_price: Number(v.replace(",", ".")), buyer_ref: buyer }); onChange(await api(`/listings/${l.id}`)); }, "Pedido criado no Order Manager"); } }}>Registar venda</button>}
          {["published", "ready"].includes(l.status) && <button className="btn" disabled={busy} onClick={() => run(async () => onChange(await post(`/listings/${l.id}/pause`, { reason: "pausado pelo operador" })), "Pausado")}>Pausar</button>}
          {l.status === "paused" && <button className="btn" disabled={busy} onClick={() => run(async () => onChange(await post(`/listings/${l.id}/resume`)), "Revalidado")}>Retomar</button>}
          {!["sold", "withdrawn"].includes(l.status) && <button className="btn danger" disabled={busy} onClick={() => confirm("Retirar anúncio?") && run(async () => onChange(await post(`/listings/${l.id}/withdraw`)), "Retirado")}>Retirar</button>}
          {l.external_url && <a href={l.external_url} target="_blank" rel="noreferrer" className="btn ghost">ver na plataforma ↗</a>}
        </div>
        <div>
          <div className="row between"><h3>Bloco para copiar e colar</h3><button className="btn sm" onClick={() => { navigator.clipboard?.writeText(l.export_text).then(() => toast("Copiado")); }}>Copiar</button></div>
          <pre className="export">{l.export_text}</pre>
        </div>
      </div>
    </Card>
  );
}
