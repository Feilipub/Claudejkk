import { useEffect, useState } from "react";
import { api, getToken, setToken } from "./api";
import { useHashRoute } from "./hooks";
import { Meta, MetaCtx } from "./meta";
import { Card, Field } from "./ui";
import Dashboard from "./pages/Dashboard";
import Scanner from "./pages/Scanner";
import ProductDetail from "./pages/ProductDetail";
import Approvals from "./pages/Approvals";
import ListingStudio from "./pages/ListingStudio";
import Orders from "./pages/Orders";
import Suppliers from "./pages/Suppliers";
import Finance from "./pages/Finance";
import Automation from "./pages/Automation";
import Settings from "./pages/Settings";

const NAV: [string, string, string][] = [
  ["dashboard", "◧", "Dashboard"],
  ["scanner", "⌕", "Marketplace Scanner"],
  ["approvals", "✓", "Aprovações"],
  ["listings", "✎", "Listing Studio"],
  ["orders", "▤", "Order Manager"],
  ["suppliers", "⛁", "Fornecedores"],
  ["finance", "€", "Financial Center"],
  ["automation", "⚙", "Automation Center"],
  ["settings", "☰", "Configurações"],
];

function Login({ onDone }: { onDone: () => void }) {
  const [t, setT] = useState("");
  const [err, setErr] = useState("");
  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setToken(t.trim());
    try { await api("/auth/check"); onDone(); } catch { setErr("Token inválido"); setToken(""); }
  };
  return (
    <div className="login">
      <Card title="Resale Autopilot — acesso">
        <form onSubmit={submit} className="grid">
          <Field label="Admin token"><input type="password" value={t} onChange={(e) => setT(e.target.value)} autoFocus /></Field>
          {err && <div className="bad small">{err}</div>}
          <button className="btn primary">Entrar</button>
        </form>
      </Card>
    </div>
  );
}

export default function App() {
  const [meta, setMeta] = useState<Meta | null>(null);
  const [authed, setAuthed] = useState<boolean | null>(null);
  const [badges, setBadges] = useState<{ approvals: number; alerts: number }>({ approvals: 0, alerts: 0 });
  const [page, args] = useHashRoute();

  useEffect(() => {
    api<Meta>("/meta").then(async (m) => {
      setMeta(m);
      if (!m.auth_required) return setAuthed(true);
      if (!getToken()) return setAuthed(false);
      try { await api("/auth/check"); setAuthed(true); } catch { setAuthed(false); }
    });
    const on = () => setAuthed(false);
    window.addEventListener("autopilot:unauthorized", on);
    return () => window.removeEventListener("autopilot:unauthorized", on);
  }, []);

  useEffect(() => {
    if (!authed) return;
    const load = () => api("/dashboard").then((d) => setBadges({
      approvals: d.pending_approvals, alerts: (d.alerts_open.critical || 0),
    })).catch(() => {});
    load();
    const t = setInterval(load, 30000);
    return () => clearInterval(t);
  }, [authed, page]);

  if (!meta || authed === null) return <div className="login muted">A carregar…</div>;
  if (!authed) return <Login onDone={() => setAuthed(true)} />;

  const view = (() => {
    switch (page) {
      case "scanner": return <Scanner />;
      case "products": return <ProductDetail id={Number(args[0])} />;
      case "approvals": return <Approvals />;
      case "listings": return <ListingStudio focus={args[0] ? Number(args[0]) : undefined} />;
      case "orders": return <Orders focus={args[0] ? Number(args[0]) : undefined} />;
      case "suppliers": return <Suppliers />;
      case "finance": return <Finance />;
      case "automation": return <Automation />;
      case "settings": return <Settings />;
      default: return <Dashboard />;
    }
  })();

  return (
    <MetaCtx.Provider value={meta}>
      <div className="app">
        <aside className="side">
          <div className="brand"><div className="logo">↻</div><div>Resale Autopilot<div className="small" style={{ color: "#64748b", fontWeight: 500 }}>Italia · €100 start</div></div></div>
          <nav className="nav">
            <div className="nav-sec">Operação</div>
            {NAV.map(([k, icon, label]) => (
              <a key={k} href={`#/${k}`} className={page === k || (k === "scanner" && page === "products") ? "active" : ""}>
                <span style={{ width: 16, textAlign: "center" }}>{icon}</span>{label}
                {k === "approvals" && badges.approvals > 0 && <span className="count">{badges.approvals}</span>}
                {k === "automation" && badges.alerts > 0 && <span className="count" style={{ background: "var(--red)", color: "#fff" }}>{badges.alerts}</span>}
              </a>
            ))}
          </nav>
        </aside>
        <main className="main">{view}</main>
      </div>
    </MetaCtx.Provider>
  );
}
