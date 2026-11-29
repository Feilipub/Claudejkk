import { ReactNode, createContext, useContext, useState, useCallback } from "react";

export const eur = (v: number | null | undefined, digits = 2) =>
  v === null || v === undefined || Number.isNaN(v) ? "—" : `€${Number(v).toFixed(digits)}`;
export const pct = (v: number | null | undefined, digits = 0) =>
  v === null || v === undefined ? "—" : `${(v * 100).toFixed(digits)}%`;
export const ago = (iso?: string | null) => {
  if (!iso) return "—";
  const s = (Date.now() - new Date(iso).getTime()) / 1000;
  if (s < 60) return "agora";
  if (s < 3600) return `${Math.floor(s / 60)} min`;
  if (s < 86400) return `${Math.floor(s / 3600)} h`;
  return `${Math.floor(s / 86400)} d`;
};
export const dt = (iso?: string | null) => (iso ? new Date(iso).toLocaleString("pt-PT", { dateStyle: "short", timeStyle: "short" }) : "—");

export function Card({ title, actions, children, className = "" }: { title?: ReactNode; actions?: ReactNode; children: ReactNode; className?: string }) {
  return (
    <section className={`card ${className}`}>
      {(title || actions) && (
        <header className="card-h">
          <h3>{title}</h3>
          <div className="row gap-s">{actions}</div>
        </header>
      )}
      <div className="card-b">{children}</div>
    </section>
  );
}

export function Stat({ label, value, sub, tone }: { label: string; value: ReactNode; sub?: ReactNode; tone?: "good" | "bad" | "warn" }) {
  return (
    <div className={`stat ${tone || ""}`}>
      <div className="stat-l">{label}</div>
      <div className="stat-v">{value}</div>
      {sub && <div className="stat-s">{sub}</div>}
    </div>
  );
}

const TONES: Record<string, string> = {
  identified: "gray", analyzed: "blue", approved: "teal", purchased: "violet", listed: "indigo", ordered: "amber",
  sold: "green", rejected: "gray", blocked: "red", draft: "gray", needs_input: "amber", ready: "teal",
  published: "green", paused: "red", withdrawn: "gray", pending_approval: "amber", executed: "green",
  cancelled: "gray", critical: "red", warning: "amber", info: "blue", open: "amber", acknowledged: "blue",
  resolved: "green", success: "green", error: "red", running: "blue", skipped: "gray",
  order_received: "blue", source_purchase_pending: "amber", source_purchase_confirmed: "teal", shipping: "indigo",
  in_transit: "violet", delivered: "green", after_sales: "green", returned: "red", low: "red", medium: "amber", high: "green",
  api: "green", manual: "blue", demo: "violet", unavailable: "gray",
};
const PT: Record<string, string> = {
  identified: "identificado", analyzed: "analisado", approved: "aprovado", purchased: "comprado", listed: "anunciado",
  ordered: "vendido (em curso)", sold: "vendido", rejected: "rejeitado", blocked: "bloqueado", draft: "rascunho",
  needs_input: "requer dados", ready: "pronto", published: "publicado", paused: "pausado", withdrawn: "retirado",
  pending_approval: "aguarda aprovação", executed: "executado", cancelled: "cancelado", open: "aberto",
  acknowledged: "visto", resolved: "resolvido", order_received: "pedido recebido",
  source_purchase_pending: "compra origem pendente", source_purchase_confirmed: "compra origem confirmada",
  shipping: "envio", in_transit: "em trânsito", delivered: "entregue", after_sales: "pós-venda", returned: "devolvido",
  unavailable: "indisponível",
};
export function Badge({ v, label }: { v: string; label?: string }) {
  return <span className={`badge t-${TONES[v] || "gray"}`}>{label || PT[v] || v}</span>;
}
export const DemoTag = ({ show }: { show?: boolean }) => (show ? <span className="badge t-violet" title="Dados sintéticos">DEMO</span> : null);

export function ScoreRing({ score }: { score: number | null | undefined }) {
  const s = score ?? 0;
  const tone = s >= 70 ? "var(--green)" : s >= 50 ? "var(--amber)" : "var(--red)";
  const r = 16, c = 2 * Math.PI * r;
  return (
    <svg width="42" height="42" viewBox="0 0 42 42" className="ring" aria-label={`score ${s}`}>
      <circle cx="21" cy="21" r={r} fill="none" stroke="var(--line)" strokeWidth="4" />
      <circle cx="21" cy="21" r={r} fill="none" stroke={tone} strokeWidth="4" strokeDasharray={`${(s / 100) * c} ${c}`}
        transform="rotate(-90 21 21)" strokeLinecap="round" />
      <text x="21" y="25" textAnchor="middle" fontSize="11" fontWeight="700" fill="var(--text)">{score == null ? "–" : Math.round(s)}</text>
    </svg>
  );
}

export function Bar({ value, max = 100, tone }: { value: number; max?: number; tone?: string }) {
  const w = Math.max(0, Math.min(100, (value / max) * 100));
  const c = tone || (w >= 70 ? "var(--green)" : w >= 45 ? "var(--amber)" : "var(--red)");
  return <div className="bar"><div style={{ width: `${w}%`, background: c }} /></div>;
}

export function LineChart({ series, height = 160 }: { series: { label: string; color: string; points: { x: string; y: number }[] }[]; height?: number }) {
  const all = series.flatMap((s) => s.points.map((p) => p.y));
  if (!all.length) return <div className="empty">Sem dados ainda — o Finance Agent grava um snapshot diário.</div>;
  const W = 600, H = height, P = 28;
  const min = Math.min(0, ...all), max = Math.max(...all) * 1.1 || 1;
  const n = Math.max(...series.map((s) => s.points.length));
  const x = (i: number) => P + (n <= 1 ? (W - 2 * P) / 2 : (i * (W - 2 * P)) / (n - 1));
  const y = (v: number) => H - P - ((v - min) / (max - min)) * (H - 2 * P);
  return (
    <svg viewBox={`0 0 ${W} ${H}`} className="chart" preserveAspectRatio="none">
      {[0, 0.5, 1].map((t) => (
        <g key={t}>
          <line x1={P} x2={W - P} y1={y(min + t * (max - min))} y2={y(min + t * (max - min))} stroke="var(--line)" />
          <text x={4} y={y(min + t * (max - min)) + 4} fontSize="10" fill="var(--muted)">{Math.round(min + t * (max - min))}</text>
        </g>
      ))}
      {series.map((s) => (
        <g key={s.label}>
          <polyline fill="none" stroke={s.color} strokeWidth="2.5" points={s.points.map((p, i) => `${x(i)},${y(p.y)}`).join(" ")} />
          {s.points.map((p, i) => <circle key={i} cx={x(i)} cy={y(p.y)} r="3" fill={s.color}><title>{`${p.x}: ${p.y.toFixed(2)}`}</title></circle>)}
        </g>
      ))}
    </svg>
  );
}

export function Modal({ title, onClose, children, wide }: { title: string; onClose: () => void; children: ReactNode; wide?: boolean }) {
  return (
    <div className="modal-bg" onMouseDown={onClose}>
      <div className={`modal ${wide ? "wide" : ""}`} onMouseDown={(e) => e.stopPropagation()} role="dialog" aria-label={title}>
        <header className="card-h"><h3>{title}</h3><button className="btn ghost" onClick={onClose}>✕</button></header>
        <div className="card-b">{children}</div>
      </div>
    </div>
  );
}

export function Empty({ children }: { children: ReactNode }) {
  return <div className="empty">{children}</div>;
}

export function Field({ label, children, hint }: { label: string; children: ReactNode; hint?: ReactNode }) {
  return (
    <label className="field">
      <span>{label}</span>
      {children}
      {hint && <small className="muted">{hint}</small>}
    </label>
  );
}

// ---- toasts
type Toast = { id: number; msg: string; tone: "ok" | "err" };
const ToastCtx = createContext<(msg: string, tone?: "ok" | "err") => void>(() => {});
export function ToastProvider({ children }: { children: ReactNode }) {
  const [items, setItems] = useState<Toast[]>([]);
  const push = useCallback((msg: string, tone: "ok" | "err" = "ok") => {
    const id = Date.now() + Math.random();
    setItems((x) => [...x, { id, msg, tone }]);
    setTimeout(() => setItems((x) => x.filter((t) => t.id !== id)), 4500);
  }, []);
  return (
    <ToastCtx.Provider value={push}>
      {children}
      <div className="toasts">{items.map((t) => <div key={t.id} className={`toast ${t.tone}`}>{t.msg}</div>)}</div>
    </ToastCtx.Provider>
  );
}
export const useToast = () => useContext(ToastCtx);

/** Wraps an async action with toast feedback. */
export function useAction() {
  const toast = useToast();
  const [busy, setBusy] = useState(false);
  const run = useCallback(async (fn: () => Promise<unknown>, ok?: string) => {
    setBusy(true);
    try { const r = await fn(); if (ok) toast(ok); return r; }
    catch (e: any) { toast(e.message || String(e), "err"); return undefined; }
    finally { setBusy(false); }
  }, [toast]);
  return { run, busy };
}
