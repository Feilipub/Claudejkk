import { useState } from "react";
import { del, patch, post } from "../api";
import { go, useApi } from "../hooks";
import { useMeta } from "../meta";
import { Badge, Card, DemoTag, Empty, Field, Modal, ScoreRing, eur, pct, useAction } from "../ui";

const CSV_EXAMPLE = `title,price,inbound_shipping,brand,category,condition,size,url,seller_name,seller_rating,seller_rating_count,platform
Felpa Nike vintage,10,3.5,Nike,clothing,good,M,https://www.vinted.it/items/...,mario_r,4.9,85,vinted`;

export default function Scanner() {
  const meta = useMeta();
  const { data: conns } = useApi<any[]>("/connectors");
  const [filters, setFilters] = useState({ status: "", q: "", channel: "", category: "", sort: "score", min_score: "" });
  const qs = new URLSearchParams(Object.entries(filters).filter(([, v]) => v) as [string, string][]).toString();
  const { data: products, reload } = useApi<any[]>(`/products?${qs}`, [qs]);
  const { data: searches, reload: reloadSearches } = useApi<any[]>("/searches");
  const [scan, setScan] = useState({ connector: "demo", keywords: "", max_price: "", category: "", target_channel: "vinted", save: false });
  const [modal, setModal] = useState<"" | "manual" | "csv">("");
  const [compare, setCompare] = useState<number[]>([]);
  const { run, busy } = useAction();

  const searchable = (conns || []).filter((c) => c.can_search && c.enabled);
  const doScan = () => run(async () => {
    const r = await post<any[]>("/scanner/search", { ...scan, max_price: scan.max_price ? Number(scan.max_price) : null, category: scan.category || null });
    reload(); reloadSearches();
    return r;
  }, "Pesquisa concluída — resultados analisados");

  const shown = products || [];
  const cmp = shown.filter((p) => compare.includes(p.id));

  return (
    <>
      <div className="page-h">
        <div><h1>Marketplace Scanner</h1><p>Encontrar, filtrar, comparar e aprovar oportunidades</p></div>
        <div className="row gap-s">
          <button className="btn" onClick={() => setModal("manual")}>+ Adicionar oferta</button>
          <button className="btn" onClick={() => setModal("csv")}>⇪ Importar CSV</button>
        </div>
      </div>

      <div className="grid g3" style={{ marginBottom: 16 }}>
        <Card title="Pesquisar" className="span2">
          <div className="form-grid">
            <Field label="Fonte (conector)">
              <select value={scan.connector} onChange={(e) => setScan({ ...scan, connector: e.target.value })}>
                {searchable.map((c) => <option key={c.key} value={c.key}>{c.label}</option>)}
              </select>
            </Field>
            <Field label="Palavras-chave"><input value={scan.keywords} placeholder="ex.: levis, nike air max, *" onChange={(e) => setScan({ ...scan, keywords: e.target.value })} onKeyDown={(e) => e.key === "Enter" && doScan()} /></Field>
            <Field label="Preço máx. (€)"><input type="number" value={scan.max_price} onChange={(e) => setScan({ ...scan, max_price: e.target.value })} /></Field>
            <Field label="Categoria">
              <select value={scan.category} onChange={(e) => setScan({ ...scan, category: e.target.value })}>
                <option value="">todas</option>{Object.entries(meta.categories).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
              </select>
            </Field>
            <Field label="Canal de revenda">
              <select value={scan.target_channel} onChange={(e) => setScan({ ...scan, target_channel: e.target.value })}>
                {Object.entries(meta.channels).map(([k, v]: any) => <option key={k} value={k}>{v.label}</option>)}
              </select>
            </Field>
            <label className="row gap-s small" style={{ alignSelf: "end", paddingBottom: 8 }}>
              <input type="checkbox" checked={scan.save} onChange={(e) => setScan({ ...scan, save: e.target.checked })} /> guardar para o Market Scout
            </label>
          </div>
          <div className="row between" style={{ marginTop: 12 }}>
            <span className="small muted">{(conns || []).filter((c) => !c.enabled).map((c) => c.label).join(", ")} — sem API pública: use “Adicionar oferta” / CSV.</span>
            <button className="btn primary" disabled={busy || !scan.keywords} onClick={doScan}>Pesquisar e analisar</button>
          </div>
        </Card>
        <Card title="Pesquisas guardadas (Market Scout)">
          {(searches || []).length === 0 ? <Empty>Nenhuma</Empty> : (searches || []).map((s) => (
            <div key={s.id} className="row between gap-s" style={{ padding: "6px 0", borderBottom: "1px solid var(--line)" }}>
              <div><b>{s.keywords}</b> <span className="small muted">· {s.connector} → {s.target_channel}{s.max_price ? ` · ≤€${s.max_price}` : ""}</span>
                <div className="small muted">último: {s.last_result_count ?? "—"} resultados</div></div>
              <div className="row gap-s">
                <button className="btn sm" onClick={() => run(() => patch(`/searches/${s.id}`, { active: !s.active }).then(reloadSearches))}>{s.active ? "ativa" : "pausada"}</button>
                <button className="btn sm ghost" onClick={() => run(() => del(`/searches/${s.id}`).then(reloadSearches))}>✕</button>
              </div>
            </div>
          ))}
        </Card>
      </div>

      <Card title={`Oportunidades (${shown.length})`} actions={
        <div className="row gap-s wrap">
          <input placeholder="filtrar…" value={filters.q} onChange={(e) => setFilters({ ...filters, q: e.target.value })} style={{ width: 140 }} />
          <select value={filters.status} onChange={(e) => setFilters({ ...filters, status: e.target.value })}>
            <option value="">todos estados</option>
            <option value="analyzed">viáveis (analisados)</option>
            <option value="approved,purchased,listed,ordered">aprovados/em curso</option>
            <option value="rejected">rejeitados</option><option value="blocked">bloqueados</option><option value="sold">vendidos</option>
          </select>
          <select value={filters.category} onChange={(e) => setFilters({ ...filters, category: e.target.value })}>
            <option value="">categorias</option>{Object.entries(meta.categories).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
          </select>
          <input type="number" placeholder="score mín." value={filters.min_score} onChange={(e) => setFilters({ ...filters, min_score: e.target.value })} style={{ width: 100 }} />
          <select value={filters.sort} onChange={(e) => setFilters({ ...filters, sort: e.target.value })}>
            <option value="score">ordenar: score</option><option value="margin">margem</option><option value="profit">lucro</option><option value="price">preço</option><option value="created">recentes</option>
          </select>
          {compare.length >= 2 && <button className="btn sm primary" onClick={() => setModal("compare" as any)}>Comparar ({compare.length})</button>}
        </div>}>
        {shown.length === 0 ? <Empty>Nenhum produto. Faça uma pesquisa ou adicione ofertas.</Empty> : (
          <div className="table-wrap"><table>
            <thead><tr><th></th><th>Score</th><th>Produto</th><th>Fornecedor</th><th>Custo</th><th>Revenda</th><th>Lucro</th><th>Margem</th><th>Demanda</th><th>Estado</th><th></th></tr></thead>
            <tbody>{shown.map((p) => (
              <tr key={p.id} className="click" onClick={() => go(`products/${p.id}`)}>
                <td onClick={(e) => e.stopPropagation()}><input type="checkbox" checked={compare.includes(p.id)} onChange={(e) => setCompare(e.target.checked ? [...compare, p.id] : compare.filter((x) => x !== p.id))} /></td>
                <td><ScoreRing score={p.score} /></td>
                <td className="title"><div className="t">{p.title}</div><div className="small muted">{meta.categories[p.category]} · {p.connector} <DemoTag show={p.is_demo} /></div></td>
                <td className="small">{p.supplier ? <>{p.supplier.name}<div className="muted">{pct(p.supplier.reliability)} fiável</div></> : "—"}</td>
                <td>{eur(p.price + p.inbound_shipping)}</td>
                <td>{eur(p.recommended_price ?? p.est_resale_price)}</td>
                <td className={p.est_profit > 0 ? "good" : "bad"}>{eur(p.est_profit)}</td>
                <td>{pct(p.margin_pct)}</td>
                <td className="small">{p.demand?.sold ?? 0} vend. / {p.demand?.active ?? 0} ativos</td>
                <td><Badge v={p.status} />{p.gate_failures?.length > 0 && <div className="small bad" title={p.gate_failures.join("\n")}>{p.gate_failures[0].slice(0, 42)}…</div>}</td>
                <td onClick={(e) => e.stopPropagation()}>
                  {p.status === "analyzed" && <button className="btn sm primary" disabled={busy} onClick={() => run(() => post(`/products/${p.id}/approve`).then(reload), "Aprovado — pedido de compra criado para a sua aprovação")}>Aprovar</button>}
                </td>
              </tr>))}
            </tbody>
          </table></div>
        )}
      </Card>

      {modal === "manual" && <ManualModal onClose={() => setModal("")} onDone={(id) => { setModal(""); go(`products/${id}`); }} />}
      {modal === "csv" && <CsvModal onClose={() => setModal("")} onDone={() => { setModal(""); reload(); }} />}
      {(modal as string) === "compare" && (
        <Modal title="Comparar produtos" wide onClose={() => setModal("")}>
          <div className="table-wrap"><table>
            <tbody>
              {[["Produto", (p: any) => p.title], ["Score", (p: any) => p.score], ["Custo total", (p: any) => eur(p.price + p.inbound_shipping)],
                ["Preço rec.", (p: any) => eur(p.recommended_price)], ["Preço mínimo", (p: any) => eur(p.min_price)], ["Lucro", (p: any) => eur(p.est_profit)],
                ["Margem", (p: any) => pct(p.margin_pct)], ["Dias p/ vender", (p: any) => p.demand?.est_days_to_sell], ["Vendidos/ativos", (p: any) => `${p.demand?.sold}/${p.demand?.active}`],
                ["Fornecedor", (p: any) => p.supplier?.name || "—"], ["Fiabilidade", (p: any) => pct(p.supplier?.reliability)], ["Confiança", (p: any) => p.data_confidence], ["Estado", (p: any) => p.status],
              ].map(([label, fn]: any) => (<tr key={label}><th>{label}</th>{cmp.map((p) => <td key={p.id}>{fn(p)}</td>)}</tr>))}
            </tbody>
          </table></div>
        </Modal>
      )}
    </>
  );
}

function ManualModal({ onClose, onDone }: { onClose: () => void; onDone: (id: number) => void }) {
  const meta = useMeta();
  const [f, setF] = useState<any>({ title: "", price: "", inbound_shipping: "0", platform: "vinted", source_url: "", brand: "", category: "clothing", condition: "", size: "", seller_name: "", seller_rating: "", seller_rating_count: "", target_channel: "vinted", fulfilment_mode: "buy_first" });
  const { run, busy } = useAction();
  const set = (k: string) => (e: any) => setF({ ...f, [k]: e.target.value });
  const submit = () => run(async () => {
    const body: any = { ...f, price: Number(f.price), inbound_shipping: Number(f.inbound_shipping || 0) };
    for (const k of ["condition", "size", "brand", "source_url", "seller_name"]) if (!body[k]) body[k] = null;
    body.seller_rating = f.seller_rating ? Number(f.seller_rating) : null;
    body.seller_rating_count = f.seller_rating_count ? Number(f.seller_rating_count) : null;
    const p = await post("/products", body);
    onDone(p.id);
  }, "Oferta registada e analisada");
  return (
    <Modal title="Adicionar oferta manualmente" onClose={onClose} wide>
      <p className="small muted" style={{ marginTop: 0 }}>Para plataformas sem API (Vinted, Subito, Wallapop, Facebook): copie os dados do anúncio que está a ver. Indique a condição exatamente como o vendedor a declara.</p>
      <div className="form-grid">
        <Field label="Título *"><input value={f.title} onChange={set("title")} /></Field>
        <Field label="Preço (€) *"><input type="number" value={f.price} onChange={set("price")} /></Field>
        <Field label="Portes até si (€)"><input type="number" value={f.inbound_shipping} onChange={set("inbound_shipping")} /></Field>
        <Field label="Plataforma de origem"><select value={f.platform} onChange={set("platform")}>{["vinted", "subito", "wallapop", "facebook", "ebay", "wholesale", "other"].map((x) => <option key={x}>{x}</option>)}</select></Field>
        <Field label="Link do anúncio"><input value={f.source_url} onChange={set("source_url")} /></Field>
        <Field label="Marca"><input value={f.brand} onChange={set("brand")} /></Field>
        <Field label="Categoria"><select value={f.category} onChange={set("category")}>{Object.entries(meta.categories).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select></Field>
        <Field label="Condição (declarada)"><select value={f.condition} onChange={set("condition")}><option value="">desconhecida</option>{Object.entries(meta.conditions).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select></Field>
        <Field label="Tamanho"><input value={f.size} onChange={set("size")} /></Field>
        <Field label="Vendedor"><input value={f.seller_name} onChange={set("seller_name")} /></Field>
        <Field label="Avaliação (0-5)"><input type="number" step="0.1" value={f.seller_rating} onChange={set("seller_rating")} /></Field>
        <Field label="Nº avaliações"><input type="number" value={f.seller_rating_count} onChange={set("seller_rating_count")} /></Field>
        <Field label="Revender em"><select value={f.target_channel} onChange={set("target_channel")}>{Object.entries(meta.channels).map(([k, v]: any) => <option key={k} value={k}>{v.label}</option>)}</select></Field>
        <Field label="Modelo" hint="Dropship só com grossista com acordo"><select value={f.fulfilment_mode} onChange={set("fulfilment_mode")}><option value="buy_first">comprar primeiro</option><option value="dropship">dropship</option></select></Field>
      </div>
      <div className="row between" style={{ marginTop: 14 }}>
        <span className="small muted">Depois adicione comparáveis de mercado na página do produto para estimar o preço de revenda.</span>
        <button className="btn primary" disabled={busy || !f.title || !f.price} onClick={submit}>Guardar e analisar</button>
      </div>
    </Modal>
  );
}

function CsvModal({ onClose, onDone }: { onClose: () => void; onDone: () => void }) {
  const meta = useMeta();
  const [csv, setCsv] = useState(CSV_EXAMPLE);
  const [channel, setChannel] = useState("vinted");
  const [res, setRes] = useState<any>(null);
  const { run, busy } = useAction();
  return (
    <Modal title="Importar ofertas (CSV)" onClose={onClose} wide>
      <p className="small muted" style={{ marginTop: 0 }}>Colunas: title, price (obrigatórias), url, inbound_shipping, brand, category, condition, size, color, description, image_url, seller_name, seller_url, seller_rating, seller_rating_count, platform, external_id, available.</p>
      <textarea value={csv} onChange={(e) => setCsv(e.target.value)} style={{ minHeight: 180 }} className="mono" />
      <div className="row between" style={{ marginTop: 10 }}>
        <div className="row gap-s"><span className="small">Revender em</span><select value={channel} onChange={(e) => setChannel(e.target.value)}>{Object.entries(meta.channels).map(([k, v]: any) => <option key={k} value={k}>{v.label}</option>)}</select>
          <input type="file" accept=".csv,text/csv" onChange={async (e) => { const f = e.target.files?.[0]; if (f) setCsv(await f.text()); }} /></div>
        <button className="btn primary" disabled={busy} onClick={() => run(async () => { const r = await post("/products/import", { csv, target_channel: channel }); setRes(r); if (!r.errors.length) onDone(); })}>Importar</button>
      </div>
      {res && <div className="notice info" style={{ marginTop: 10 }}>{res.imported} importados. {res.errors.map((e: string) => <div key={e} className="bad small">{e}</div>)}</div>}
    </Modal>
  );
}
