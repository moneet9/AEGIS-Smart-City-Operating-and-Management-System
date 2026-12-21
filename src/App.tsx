import { useEffect, useMemo, useState } from "react";
import * as echarts from "echarts";
import {
  type Alert,
  type Approval,
  type Asset,
  type AssetStatus,
  type Department,
  type Role,
  type WorkOrder,
  assets as seedAssets,
  departments,
  initialAlerts,
  initialApprovals,
  initialWorkOrders,
  trendData,
  wards,
} from "./data";
import { cityService, downloadCsv } from "./services";

type Page = "overview" | "map" | "alerts" | "work-orders" | "approvals" | "audit" | "reports" | "ai-evaluation" | "users" | "settings" | "system" | `dept:${string}`;
type AuditEntry = { id: number; action: string; detail: string; user: string; time: string };

const iconPaths: Record<string, string> = {
  grid: "M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h6v6h-6z",
  map: "m3 6 5-3 8 3 5-3v15l-5 3-8-3-5 3zM8 3v15m8-12v15",
  bell: "M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9M10 21h4",
  wrench: "M14.7 6.3a4 4 0 0 0-5-5l2.2 2.2-2.4 2.4-2.2-2.2a4 4 0 0 0 5 5L4 17l3 3 8.3-8.3a4 4 0 0 0 5-5l-2.2 2.2-2.4-2.4z",
  check: "m5 12 4 4L19 6",
  file: "M6 2h9l4 4v16H6zM14 2v5h5M9 13h6M9 17h6",
  shield: "M12 2 4 5v6c0 5 3.4 9.3 8 11 4.6-1.7 8-6 8-11V5zM9 12l2 2 4-4",
  users: "M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8M22 21v-2a4 4 0 0 0-3-3.9M16 3.1a4 4 0 0 1 0 7.8",
  settings: "M12 15.5a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7zM19.4 15a1.7 1.7 0 0 0 .3 1.9l.1.1-2.8 2.8-.1-.1a1.7 1.7 0 0 0-1.9-.3 1.7 1.7 0 0 0-1 1.5V21h-4v-.1a1.7 1.7 0 0 0-1-1.5 1.7 1.7 0 0 0-1.9.3l-.1.1L4.2 17l.1-.1a1.7 1.7 0 0 0 .3-1.9 1.7 1.7 0 0 0-1.5-1H3v-4h.1a1.7 1.7 0 0 0 1.5-1 1.7 1.7 0 0 0-.3-1.9L4.2 7 7 4.2l.1.1a1.7 1.7 0 0 0 1.9.3 1.7 1.7 0 0 0 1-1.5V3h4v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.9-.3l.1-.1L19.8 7l-.1.1a1.7 1.7 0 0 0-.3 1.9 1.7 1.7 0 0 0 1.5 1h.1v4h-.1a1.7 1.7 0 0 0-1.5 1z",
  monitor: "M3 4h18v12H3zM8 20h8M12 16v4",
  search: "m21 21-4.4-4.4M19 11a8 8 0 1 1-16 0 8 8 0 0 1 16 0",
  menu: "M4 6h16M4 12h16M4 18h16",
  close: "M6 6l12 12M18 6 6 18",
  chevron: "m9 18 6-6-6-6",
  download: "M12 3v12m0 0 4-4m-4 4-4-4M4 21h16",
  plus: "M12 5v14M5 12h14",
  spark: "m12 3 1.4 4.1L17 9l-3.6 2.3L12 16l-1.4-4.7L7 9l3.6-1.9zM5 15l.8 2.2L8 18l-2.2.8L5 21l-.8-2.2L2 18l2.2-.8zM19 14l.8 2.2 2.2.8-2.2.8L19 20l-.8-2.2L16 17l2.2-.8z",
  moon: "M20 15a8 8 0 0 1-11-11 8.5 8.5 0 1 0 11 11",
  sun: "M12 4V2m0 20v-2M4 12H2m20 0h-2M5.6 5.6 4.2 4.2m15.6 15.6-1.4-1.4M18.4 5.6l1.4-1.4M4.2 19.8l1.4-1.4M12 17a5 5 0 1 0 0-10 5 5 0 0 0 0 10",
  activity: "M3 12h4l3-8 4 16 3-8h4",
  logout: "M10 17l5-5-5-5M15 12H3M15 3h6v18h-6",
  arrow: "M5 12h14m-5-5 5 5-5 5",
  edit: "M12 20h9M16.5 3.5a2.1 2.1 0 0 1 3 3L8 18l-4 1 1-4z",
  trash: "M3 6h18M8 6V4h8v2M19 6l-1 15H6L5 6M10 11v6m4-6v6",
  clock: "M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20M12 6v6l4 2",
  layers: "m12 2 9 5-9 5-9-5zM3 12l9 5 9-5M3 17l9 5 9-5",
  building: "M4 21V4h11v17M15 9h5v12M8 8h3m-3 4h3m-3 4h3m7-3h2m-2 4h2M2 21h20",
  sensor: "M12 12h.01M8.5 8.5a5 5 0 0 0 0 7M15.5 8.5a5 5 0 0 1 0 7M5 5a10 10 0 0 0 0 14M19 5a10 10 0 0 1 0 14",
  signal: "M8 2h8v20H8zM12 6h.01M12 12h.01M12 18h.01",
  droplet: "M12 2s7 7.3 7 13a7 7 0 0 1-14 0c0-5.7 7-13 7-13z",
  bolt: "m13 2-9 12h7l-1 8 9-12h-7z",
  wind: "M3 8h12a3 3 0 1 0-3-3M3 12h16a2 2 0 1 1-2 2M3 16h8a3 3 0 1 1-3 3",
  volume: "M11 5 6 9H2v6h4l5 4zM15 9a4 4 0 0 1 0 6m2-9a8 8 0 0 1 0 12",
  waves: "M2 7c3-3 5 3 8 0s5 3 8 0 4 0 4 0M2 12c3-3 5 3 8 0s5 3 8 0 4 0 4 0M2 17c3-3 5 3 8 0s5 3 8 0 4 0 4 0",
};

function Icon({ name, size = 18 }: { name: string; size?: number }) {
  return <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d={iconPaths[name] || iconPaths.activity} /></svg>;
}

function StatusBadge({ status }: { status: string }) {
  const key = status.toLowerCase().replace(" ", "-");
  return <span className={`status status-${key}`}><span className="status-dot" />{status}</span>;
}

function Sparkline({ values = trendData, color = "var(--accent)", height = 72 }: { values?: number[]; color?: string; height?: number }) {
  const min = Math.min(...values) - 4, max = Math.max(...values) + 4;
  const points = values.map((v, i) => `${(i / (values.length - 1)) * 100},${height - ((v - min) / (max - min)) * height}`).join(" ");
  return <svg className="sparkline" viewBox={`0 0 100 ${height}`} preserveAspectRatio="none" aria-label="Trend chart"><defs><linearGradient id="chartFill" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stopColor={color} stopOpacity=".28" /><stop offset="1" stopColor={color} stopOpacity="0" /></linearGradient></defs><polygon points={`0,${height} ${points} 100,${height}`} fill="url(#chartFill)" /><polyline points={points} fill="none" stroke={color} strokeWidth="2" vectorEffect="non-scaling-stroke" /></svg>;
}

function EChartLine({ values, height = 180 }: { values: number[]; height?: number }) {
  const [element, setElement] = useState<HTMLDivElement | null>(null);
  useEffect(() => {
    if (!element) return;
    const chart = echarts.init(element);
    chart.setOption({
      animationDuration: 450,
      grid: { left: 40, right: 14, top: 12, bottom: 24 },
      tooltip: { trigger: "axis" },
      xAxis: { type: "category", boundaryGap: false, data: values.map((_, i) => `${i + 1}`), axisLabel: { color: "#8190a7" }, axisLine: { lineStyle: { color: "#35465d" } } },
      yAxis: { type: "value", min: 0, max: 100, axisLabel: { color: "#8190a7" }, splitLine: { lineStyle: { color: "#29394f" } } },
      series: [{ name: "City health", type: "line", smooth: true, symbol: "none", data: values, lineStyle: { width: 3, color: "#4c8cff" }, areaStyle: { color: "rgba(76,140,255,.16)" } }],
    });
    const resize = () => chart.resize();
    window.addEventListener("resize", resize);
    return () => { window.removeEventListener("resize", resize); chart.dispose(); };
  }, [element, values]);
  return <div ref={setElement} className="echart-line" style={{ height }} role="img" aria-label="City health trend chart" />;
}

function Donut({ value, label }: { value: number; label: string }) {
  return <div className="donut" style={{ "--value": `${value * 3.6}deg` } as React.CSSProperties}><div><strong>{value}</strong><span>{label}</span></div></div>;
}

function Button({ children, variant = "primary", icon, onClick, disabled, type = "button" }: { children: React.ReactNode; variant?: "primary" | "secondary" | "ghost" | "danger"; icon?: string; onClick?: () => void; disabled?: boolean; type?: "button" | "submit" }) {
  return <button type={type} className={`btn btn-${variant}`} onClick={onClick} disabled={disabled}>{icon && <Icon name={icon} size={16} />}{children}</button>;
}

function EmptyState({ title, detail }: { title: string; detail: string }) {
  return <div className="empty"><Icon name="search" size={28} /><strong>{title}</strong><span>{detail}</span></div>;
}

function Modal({ title, children, onClose }: { title: string; children: React.ReactNode; onClose: () => void }) {
  return <div className="modal-backdrop" role="presentation" onMouseDown={(e) => e.target === e.currentTarget && onClose()}><div className="modal" role="dialog" aria-modal="true" aria-label={title}><div className="modal-head"><h2>{title}</h2><button className="icon-btn" onClick={onClose} aria-label="Close"><Icon name="close" /></button></div>{children}</div></div>;
}

const navPrimary = [
  ["overview", "Command center", "grid"], ["map", "Digital twin", "map"], ["alerts", "Alerts", "bell"],
  ["work-orders", "Work orders", "wrench"], ["approvals", "Approvals", "check"], ["reports", "Reports", "file"],
] as const;
const navAdmin = [["ai-evaluation", "AI evaluation", "spark"], ["audit", "Audit log", "shield"], ["users", "Users & roles", "users"], ["settings", "Settings", "settings"], ["system", "System health", "monitor"]] as const;

function Login({ onLogin }: { onLogin: (role: Role) => void }) {
  const [email, setEmail] = useState("operator@aegis.city");
  const [password, setPassword] = useState("aegis2025");
  const [role, setRole] = useState<Role>("Supervisor");
  const [error, setError] = useState("");
  const submit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!email.includes("@") || password.length < 6) return setError("Enter a valid email and a password of at least 6 characters.");
    onLogin(role);
  };
  return <main className="login-page">
    <section className="login-visual">
      <div className="brand brand-large"><span className="brand-mark"><Icon name="shield" size={27} /></span><div><b>AEGIS</b><small>Unified City Operations</small></div></div>
      <div className="login-copy"><span className="eyebrow">CITY OPERATIONS PLATFORM</span><h1>See the whole city.<br /><em>Act with confidence.</em></h1><p>A unified operational picture for safer, more resilient and responsive urban services.</p></div>
      <div className="network-art"><div className="radar r1" /><div className="radar r2" /><div className="radar r3" />{[1,2,3,4,5,6].map(n => <span key={n} className={`node n${n}`} />)}</div>
      <div className="login-metrics"><div><strong>20,000</strong><span>Connected sensors</span></div><div><strong>99.97%</strong><span>Platform uptime</span></div><div><strong>&lt; 8 min</strong><span>Response time</span></div></div>
    </section>
    <section className="login-form-wrap"><form className="login-card" onSubmit={submit}><div className="mobile-brand brand"><span className="brand-mark"><Icon name="shield" /></span><b>AEGIS</b></div><span className="secure-label"><Icon name="shield" size={14} /> SECURE ACCESS</span><h2>Welcome back</h2><p>Sign in to the city command platform</p>
      <label>Email address<input value={email} onChange={e => setEmail(e.target.value)} type="email" autoComplete="email" /></label>
      <label>Password<input value={password} onChange={e => setPassword(e.target.value)} type="password" autoComplete="current-password" /></label>
      <label>Access profile<select value={role} onChange={e => setRole(e.target.value as Role)}>{(["Viewer","Operator","Supervisor","Admin"] as Role[]).map(r => <option key={r}>{r}</option>)}</select></label>
      {error && <div className="form-error">{error}</div>}
      <Button type="submit">Sign in securely <Icon name="arrow" size={16} /></Button>
      <div className="login-help"><button type="button" onClick={() => alert("Contact your city platform administrator to reset access.")}>Forgot password?</button><span>Protected by city SSO policy</span></div>
    </form></section>
  </main>;
}

function MapCanvas({ filteredAssets, selected, onSelect, layers = ["Assets", "Alerts", "Ward boundaries"] }: { filteredAssets: Asset[]; selected?: Asset | null; onSelect?: (a: Asset) => void; layers?: string[] }) {
  const points = filteredAssets.slice(0, 42);
  return <div className="city-map">
    <svg viewBox="0 0 900 520" role="img" aria-label="Schematic digital twin map of city assets">
      <rect width="900" height="520" fill="var(--map-bg)" />
      <g className="terrain"><path d="M0 390C130 310 150 500 300 420s190-40 310 20 210 20 290-30v110H0z" /><path d="M0 80c150 90 240-50 390 50s230-30 510 30" /></g>
      <g className="roads">{[80,180,285,400].map((y,i)=><path key={y} d={`M-20 ${y} C180 ${y-70+i*22} 300 ${y+80} 920 ${y-20}`} />)}{[130,330,560,760].map((x,i)=><path key={x} d={`M${x} -20 C${x+70} 160 ${x-80} 350 ${x+20} 540`} />)}</g>
      {layers.includes("Ward boundaries") && <g className="boundaries"><path d="M290 0v520M590 0v520M0 260h900" /><text x="30" y="40">NORTH</text><text x="620" y="40">EAST</text><text x="30" y="300">WEST</text><text x="620" y="300">SOUTH</text></g>}
      {layers.includes("Assets") && points.map((a, i) => {
        const x = 48 + ((i * 137) % 810), y = 48 + ((i * 83) % 420);
        return <g key={a.id} className={`map-marker marker-${a.status.toLowerCase()} ${selected?.id === a.id ? "selected" : ""}`} onClick={() => onSelect?.(a)} role="button" tabIndex={0}><circle cx={x} cy={y} r={selected?.id === a.id ? 11 : 7} /><circle cx={x} cy={y} r="2.5" fill="white" /><title>{a.name}: {a.status}</title></g>;
      })}
      {layers.includes("Alerts") && <g className="alert-pulses"><circle cx="710" cy="118" r="15" /><circle cx="215" cy="380" r="15" /></g>}
    </svg>
    <div className="map-legend"><span><i className="legend-ok" />Operational</span><span><i className="legend-warn" />Warning</span><span><i className="legend-critical" />Critical</span><span><i className="legend-off" />Offline</span></div>
  </div>;
}

function Dashboard({ alerts, onNavigate }: { alerts: Alert[]; onNavigate: (p: Page) => void }) {
  return <div className="page">
    <div className="page-title"><div><span className="eyebrow">LIVE OPERATIONS</span><h1>Command center</h1><p>City-wide operational intelligence and response coordination</p></div><div className="updated"><span className="live-pulse" /> All systems reporting <b>just now</b></div></div>
    <div className="kpi-grid">
      <div className="card health-card"><div><span className="card-label">CITY HEALTH INDEX</span><h2>87<span>/100</span></h2><p className="positive">↑ 2.4% from yesterday</p></div><Donut value={87} label="Healthy" /></div>
      {[["Connected sensors","19,842","99.2%","sensor"],["Open incidents","24","6 critical","bell"],["Active work orders","142","18 due today","wrench"]].map((k,i)=><div className="card metric-card" key={k[0]}><div className={`metric-icon metric-${i}`}><Icon name={k[3]} /></div><span className="card-label">{k[0]}</span><h2>{k[1]}</h2><p>{k[2]}</p><Sparkline values={trendData.map((v,j)=>v-(i*8)+(j%3)*i)} height={34} /></div>)}
    </div>
    <div className="dashboard-grid">
      <section className="card wide trend-card"><div className="card-head"><div><h3>City performance</h3><p>Composite operational health by hour · Apache ECharts</p></div><div className="segmented"><button className="active">24H</button><button>7D</button><button>30D</button></div></div><EChartLine values={trendData} /></section>
      <section className="card"><div className="card-head"><div><h3>Operations by status</h3><p>Across all departments</p></div></div><div className="status-bars">{[["Operational",87,"#27b47e"],["Warning",8,"#f1a13b"],["Critical",3,"#ef5b65"],["Offline",2,"#8190a7"]].map(([n,v,c])=><div key={n}><div><span>{n}</span><b>{v}%</b></div><i><em style={{width:`${v}%`,background:c}} /></i></div>)}</div></section>
      <section className="card wide"><div className="card-head"><div><h3>Priority incidents</h3><p>Requires operational attention</p></div><button className="text-btn" onClick={()=>onNavigate("alerts")}>View all <Icon name="arrow" size={14} /></button></div><div className="incident-list">{alerts.slice(0,4).map(a=><button key={a.id} onClick={()=>onNavigate("alerts")}><span className={`incident-icon sev-${a.severity}`}><Icon name={a.severity==="critical"?"bell":"activity"} size={17} /></span><span><b>{a.title}</b><small>{a.asset} · {a.ward}</small></span><StatusBadge status={a.severity} /><time>{a.time}</time></button>)}</div></section>
      <section className="card"><div className="card-head"><div><h3>Department health</h3><p>Lowest scores first</p></div></div><div className="department-health">{departments.slice(0,6).map((d,i)=><button key={d.id} onClick={()=>onNavigate(`dept:${d.id}`)}><span>{d.short}</span><div><b>{d.name}</b><i><em style={{width:`${72+i*4}%`}} /></i></div><strong>{72+i*4}</strong></button>)}</div></section>
    </div>
  </div>;
}

function DepartmentPage({ department, assets, globalWard, role, addAudit }: { department: Department; assets: Asset[]; globalWard: string; role: Role; addAudit: (a:string,d:string)=>void }) {
  const [query,setQuery]=useState(""), [status,setStatus]=useState("All"), [sort,setSort]=useState<keyof Asset>("name"), [page,setPage]=useState(1);
  const [selected,setSelected]=useState<Asset|null>(null), [form,setForm]=useState<"create"|"edit"|"command"|null>(null), [notice,setNotice]=useState("");
  const filtered=useMemo(()=>assets.filter(a=>a.department===department.id&&(globalWard==="All wards"||a.ward===globalWard)&&(status==="All"||a.status===status)&&(a.name.toLowerCase().includes(query.toLowerCase())||a.id.toLowerCase().includes(query.toLowerCase()))).sort((a,b)=>String(a[sort]).localeCompare(String(b[sort]))),[assets,department,globalWard,status,query,sort]);
  const rows=filtered.slice((page-1)*8,page*8);
  useEffect(()=>setPage(1),[query,status,globalWard]);
  const exportRows=()=>downloadCsv(`${department.id}-assets.csv`,filtered.map(a=>({ID:a.id,Name:a.name,Ward:a.ward,Type:a.type,Status:a.status,Reading:a.reading,Health:a.health})));
  const submit=(e:React.FormEvent<HTMLFormElement>)=>{e.preventDefault();const data=new FormData(e.currentTarget);const label=String(data.get("name")||data.get("command"));addAudit(form==="command"?"Command requested":form==="edit"?"Asset updated":"Asset created",`${label} · ${department.name}`);setNotice(form==="command"?"Command submitted for supervisor approval.":"Changes saved successfully.");setForm(null);setTimeout(()=>setNotice(""),3500)};
  return <div className="page">
    <div className="page-title"><div><span className="eyebrow">DEPARTMENT OPERATIONS</span><h1>{department.name}</h1><p>{department.total.toLocaleString()} {department.assetLabel.toLowerCase()} monitored city-wide</p></div><div className="title-actions"><Button variant="secondary" icon="download" onClick={exportRows}>Export CSV</Button><Button icon="plus" onClick={()=>setForm("create")} disabled={role==="Viewer"}>Add asset</Button></div></div>
    {notice&&<div className="notice"><Icon name="check" />{notice}</div>}
    <div className="dept-kpis">{department.kpis.map((k,i)=><div className="card" key={k.label}><div><span className="card-label">{k.label}</span><h2>{k.value}<small>{k.unit}</small></h2><p className={k.delta>=0?"positive":"negative"}>{k.delta>=0?"↑":"↓"} {Math.abs(k.delta)}% vs prior period</p></div><Sparkline values={trendData.map((v,j)=>v+(i*4)+(j%4)*k.delta/2)} height={48} /></div>)}</div>
    <div className="dept-grid"><section className="card wide"><div className="card-head"><div><h3>Live performance</h3><p>5-second telemetry window · updated now</p></div><select aria-label="Metric"><option>Primary metric</option><option>Asset health</option><option>Exceptions</option></select></div><div className="chart-wrap compact"><Sparkline height={150}/><div className="x-axis"><span>-60 min</span><span>-45 min</span><span>-30 min</span><span>-15 min</span><span>Now</span></div></div></section><section className="card map-card"><div className="card-head"><div><h3>Asset distribution</h3><p>{globalWard}</p></div></div><MapCanvas filteredAssets={filtered} selected={selected} onSelect={setSelected} layers={["Assets"]}/></section></div>
    <section className="card table-card"><div className="card-head table-toolbar"><div><h3>Asset registry</h3><p>{filtered.length} matching assets</p></div><div className="filters"><div className="search-field"><Icon name="search" size={15}/><input value={query} onChange={e=>setQuery(e.target.value)} placeholder="Search assets…" aria-label="Search assets"/></div><select value={status} onChange={e=>setStatus(e.target.value)} aria-label="Filter status"><option>All</option>{["Operational","Warning","Critical","Offline"].map(s=><option key={s}>{s}</option>)}</select></div></div>
      {rows.length?<><div className="table-scroll"><table><thead><tr>{[["id","Asset ID"],["name","Name"],["ward","Ward"],["type","Type"],["status","Status"],["reading","Latest reading"],["health","Health"]].map(([key,label])=><th key={key}><button onClick={()=>setSort(key as keyof Asset)}>{label}{sort===key&&<span> ↑</span>}</button></th>)}<th>Actions</th></tr></thead><tbody>{rows.map(a=><tr key={a.id} onClick={()=>setSelected(a)}><td className="mono">{a.id}</td><td><b>{a.name}</b><small>Updated {a.updatedAt}</small></td><td>{a.ward}</td><td>{a.type}</td><td><StatusBadge status={a.status}/></td><td>{a.reading}</td><td><span className="health-value">{a.health||"—"}</span></td><td><button className="icon-btn" aria-label={`Edit ${a.name}`} onClick={e=>{e.stopPropagation();setSelected(a);setForm("edit")}} disabled={role==="Viewer"}><Icon name="edit" size={16}/></button></td></tr>)}</tbody></table></div><div className="pagination"><span>Showing {(page-1)*8+1}–{Math.min(page*8,filtered.length)} of {filtered.length}</span><div><button onClick={()=>setPage(p=>Math.max(1,p-1))} disabled={page===1}>Previous</button><button onClick={()=>setPage(p=>p+1)} disabled={page*8>=filtered.length}>Next</button></div></div></>:<EmptyState title="No assets found" detail="Try changing the search or status filter."/>}
    </section>
    {selected&&<aside className="detail-drawer"><div className="drawer-head"><span className="asset-avatar"><Icon name={department.icon}/></span><div><small>{selected.id}</small><h2>{selected.name}</h2></div><button className="icon-btn" onClick={()=>setSelected(null)}><Icon name="close"/></button></div><StatusBadge status={selected.status}/><div className="detail-grid"><div><span>Health score</span><b>{selected.health||"No data"}</b></div><div><span>Latest reading</span><b>{selected.reading}</b></div><div><span>Ward</span><b>{selected.ward}</b></div><div><span>Last update</span><b>{selected.updatedAt}</b></div></div><h3>24-hour telemetry</h3><Sparkline height={90}/><div className="drawer-actions"><Button variant="secondary" icon="edit" onClick={()=>setForm("edit")} disabled={role==="Viewer"}>Edit asset</Button><Button icon="bolt" onClick={()=>setForm("command")} disabled={role==="Viewer"}>Request action</Button></div><p className="safe-note"><Icon name="shield" size={14}/> Operational commands always require supervisor approval.</p></aside>}
    {form&&<Modal title={form==="create"?"Add new asset":form==="edit"?"Edit asset":"Request operational action"} onClose={()=>setForm(null)}><form className="modal-form" onSubmit={submit}>{form==="command"?<><label>Command<select name="command" required><option value="">Select an action</option><option>Restart controller</option><option>Run diagnostic</option><option>Place in maintenance mode</option><option>Isolate asset</option></select></label><label>Reason<textarea name="reason" required minLength={10} placeholder="Explain why this action is needed"/></label><div className="warning-box"><Icon name="shield"/>AI cannot submit or approve this request. A supervisor must review it.</div></>:<><label>Asset name<input name="name" defaultValue={form==="edit"?selected?.name:""} required minLength={3}/></label><div className="form-row"><label>Ward<select name="ward" defaultValue={selected?.ward}>{wards.slice(1).map(w=><option key={w}>{w}</option>)}</select></label><label>Status<select name="status" defaultValue={selected?.status}><option>Operational</option><option>Warning</option><option>Offline</option></select></label></div><label>Asset type<input name="type" defaultValue={selected?.type||department.assetLabel} required/></label></>}<div className="modal-actions"><Button variant="secondary" onClick={()=>setForm(null)}>Cancel</Button><Button type="submit">{form==="command"?"Submit for approval":"Save changes"}</Button></div></form></Modal>}
  </div>
}

function DigitalTwin({ assets, ward }: { assets: Asset[]; ward: string }) {
  const [layers,setLayers]=useState(["Assets","Alerts","Ward boundaries"]),[selected,setSelected]=useState<Asset|null>(null),[query,setQuery]=useState("");
  const filtered=assets.filter(a=>(ward==="All wards"||a.ward===ward)&&(a.name.toLowerCase().includes(query.toLowerCase())||a.id.toLowerCase().includes(query.toLowerCase())));
  const toggle=(l:string)=>setLayers(x=>x.includes(l)?x.filter(v=>v!==l):[...x,l]);
  return <div className="page map-page"><div className="page-title"><div><span className="eyebrow">SPATIAL OPERATIONS</span><h1>City digital twin</h1><p>Real-time schematic view of connected infrastructure</p></div><div className="updated"><span className="live-pulse"/>1,000 sensors streaming</div></div><div className="map-layout"><aside className="map-controls card"><div className="search-field"><Icon name="search" size={15}/><input placeholder="Find asset or ID…" value={query} onChange={e=>setQuery(e.target.value)}/></div><h3><Icon name="layers"/> Map layers</h3>{["Assets","Alerts","Ward boundaries"].map(l=><label className="check-row" key={l}><input type="checkbox" checked={layers.includes(l)} onChange={()=>toggle(l)}/><span>{l}</span><b>{l==="Assets"?filtered.length:l==="Alerts"?6:8}</b></label>)}<hr/><h3>Asset types</h3>{departments.slice(0,7).map(d=><button className="layer-link" key={d.id}><span><Icon name={d.icon} size={15}/>{d.name}</span><b>{assets.filter(a=>a.department===d.id).length}</b></button>)}</aside><div className="map-main"><MapCanvas filteredAssets={filtered} selected={selected} onSelect={setSelected} layers={layers}/>{selected&&<div className="map-popover"><div><small>{selected.id}</small><h3>{selected.name}</h3></div><StatusBadge status={selected.status}/><dl><div><dt>Ward</dt><dd>{selected.ward}</dd></div><div><dt>Reading</dt><dd>{selected.reading}</dd></div><div><dt>Health</dt><dd>{selected.health}</dd></div></dl><button onClick={()=>setSelected(null)} aria-label="Close"><Icon name="close" size={15}/></button></div>}</div></div></div>;
}

function AlertsPage({ alerts,setAlerts,role,addAudit }: { alerts:Alert[];setAlerts:React.Dispatch<React.SetStateAction<Alert[]>>;role:Role;addAudit:(a:string,d:string)=>void }) {
  const [severity,setSeverity]=useState("All"),[query,setQuery]=useState("");
  const filtered=alerts.filter(a=>(severity==="All"||a.severity===severity.toLowerCase())&&a.title.toLowerCase().includes(query.toLowerCase()));
  const act=(id:string,status:Alert["status"])=>{setAlerts(a=>a.map(x=>x.id===id?{...x,status,owner:"Current user"}:x));addAudit(`Alert ${status.toLowerCase()}`,id)};
  return <div className="page"><div className="page-title"><div><span className="eyebrow">INCIDENT MANAGEMENT</span><h1>Alerts</h1><p>Triage, assign and resolve operational exceptions</p></div><Button variant="secondary" icon="download" onClick={()=>downloadCsv("alerts.csv",filtered.map(a=>({...a})))}>Export CSV</Button></div><div className="summary-strip">{[["Open",alerts.filter(a=>a.status==="Open").length,"critical"],["Acknowledged",alerts.filter(a=>a.status==="Acknowledged").length,"warning"],["Resolved today",18,"normal"],["Mean response","6m 14s","normal"]].map(x=><div key={x[0]}><span className={`summary-dot ${x[2]}`}/><span>{x[0]}</span><b>{x[1]}</b></div>)}</div><section className="card table-card"><div className="card-head table-toolbar"><div><h3>Alert queue</h3><p>{filtered.length} results</p></div><div className="filters"><div className="search-field"><Icon name="search" size={15}/><input value={query} onChange={e=>setQuery(e.target.value)} placeholder="Search alerts…"/></div><select value={severity} onChange={e=>setSeverity(e.target.value)}><option>All</option><option>Critical</option><option>Warning</option><option>Offline</option></select></div></div><div className="alert-cards">{filtered.map(a=><article key={a.id}><span className={`incident-icon sev-${a.severity}`}><Icon name="bell"/></span><div className="alert-main"><div><StatusBadge status={a.severity}/><span className="mono">{a.id}</span><time>{a.time}</time></div><h3>{a.title}</h3><p>{a.asset} · {a.ward} · {departments.find(d=>d.id===a.department)?.name}</p>{a.owner&&<small>Assigned to {a.owner}</small>}</div><div className="alert-actions"><StatusBadge status={a.status}/>{a.status==="Open"&&<Button variant="secondary" onClick={()=>act(a.id,"Acknowledged")} disabled={role==="Viewer"}>Acknowledge</Button>}{a.status==="Acknowledged"&&<Button onClick={()=>confirm("Resolve this alert?")&&act(a.id,"Resolved")} disabled={role==="Viewer"}>Resolve</Button>}</div></article>)}</div></section></div>;
}

function WorkOrdersPage({ orders,setOrders,role,addAudit }: { orders:WorkOrder[];setOrders:React.Dispatch<React.SetStateAction<WorkOrder[]>>;role:Role;addAudit:(a:string,d:string)=>void }) {
  const [form,setForm]=useState(false),[filter,setFilter]=useState("All");
  const submit=(e:React.FormEvent<HTMLFormElement>)=>{e.preventDefault();const d=new FormData(e.currentTarget);const next:WorkOrder={id:`WO-${1050+orders.length}`,title:String(d.get("title")),asset:String(d.get("asset")),ward:String(d.get("ward")),priority:d.get("priority") as WorkOrder["priority"],status:"Open",assignee:String(d.get("assignee")),due:String(d.get("due"))};setOrders(x=>[next,...x]);addAudit("Work order created",`${next.id} · ${next.title}`);setForm(false)};
  const advance=(o:WorkOrder)=>{const next=o.status==="Open"?"In progress":o.status==="In progress"?"Complete":o.status;setOrders(x=>x.map(v=>v.id===o.id?{...v,status:next}:v));addAudit("Work order updated",`${o.id} → ${next}`)};
  const shown=orders.filter(o=>filter==="All"||o.status===filter);
  return <div className="page"><div className="page-title"><div><span className="eyebrow">FIELD OPERATIONS</span><h1>Work orders</h1><p>Plan, assign and track maintenance activity</p></div><Button icon="plus" onClick={()=>setForm(true)} disabled={role==="Viewer"}>Create work order</Button></div><div className="board-tabs">{["All","Open","In progress","Blocked","Complete"].map(s=><button className={filter===s?"active":""} onClick={()=>setFilter(s)} key={s}>{s}<span>{s==="All"?orders.length:orders.filter(o=>o.status===s).length}</span></button>)}</div><div className="work-grid">{shown.map(o=><article className="card work-card" key={o.id}><div><span className={`priority priority-${o.priority.toLowerCase()}`}>{o.priority}</span><span className="mono">{o.id}</span></div><h3>{o.title}</h3><p><Icon name="sensor" size={14}/>{o.asset} · {o.ward}</p><dl><div><dt>Assigned to</dt><dd>{o.assignee}</dd></div><div><dt>Due</dt><dd>{o.due}</dd></div></dl><div className="work-footer"><StatusBadge status={o.status}/>{!["Complete","Blocked"].includes(o.status)&&<button onClick={()=>advance(o)} disabled={role==="Viewer"}>Advance <Icon name="arrow" size={14}/></button>}</div></article>)}</div>{form&&<Modal title="Create work order" onClose={()=>setForm(false)}><form className="modal-form" onSubmit={submit}><label>Work description<input name="title" required minLength={5}/></label><div className="form-row"><label>Asset ID<input name="asset" required placeholder="e.g. EL-0009"/></label><label>Ward<select name="ward">{wards.slice(1).map(w=><option key={w}>{w}</option>)}</select></label></div><div className="form-row"><label>Priority<select name="priority"><option>Medium</option><option>High</option><option>Critical</option><option>Low</option></select></label><label>Assignee<input name="assignee" required/></label></div><label>Due date<input name="due" type="date" required/></label><div className="modal-actions"><Button variant="secondary" onClick={()=>setForm(false)}>Cancel</Button><Button type="submit">Create order</Button></div></form></Modal>}</div>;
}

function ApprovalsPage({ approvals,setApprovals,role,addAudit }: { approvals:Approval[];setApprovals:React.Dispatch<React.SetStateAction<Approval[]>>;role:Role;addAudit:(a:string,d:string)=>void }) {
  const decide=(a:Approval,status:"Approved"|"Rejected")=>{if(!confirm(`${status==="Approved"?"Approve":"Reject"} ${a.command}?`))return;setApprovals(x=>x.map(v=>v.id===a.id?{...v,status}:v));addAudit(`Command ${status.toLowerCase()}`,`${a.id} · ${a.command}`)};
  return <div className="page"><div className="page-title"><div><span className="eyebrow">SAFETY CONTROL</span><h1>Command approvals</h1><p>Independent review for operational commands</p></div><div className="safe-chip"><Icon name="shield"/> Two-person control enabled</div></div><div className="approval-list">{approvals.map(a=><article className="card approval-card" key={a.id}><div className={`risk risk-${a.risk.toLowerCase()}`}><Icon name="bolt"/></div><div><div className="approval-meta"><span className="mono">{a.id}</span><span className={`priority priority-${a.risk.toLowerCase()}`}>{a.risk} risk</span><span>{a.requestedAt}</span></div><h3>{a.command}</h3><p>{a.asset} · Requested by <b>{a.requestedBy}</b></p></div><div className="approval-actions"><StatusBadge status={a.status}/>{a.status==="Pending"&&<><Button variant="secondary" onClick={()=>decide(a,"Rejected")} disabled={!["Supervisor","Admin"].includes(role)}>Reject</Button><Button onClick={()=>decide(a,"Approved")} disabled={!["Supervisor","Admin"].includes(role)}>Approve</Button></>}</div></article>)}</div>{!["Supervisor","Admin"].includes(role)&&<div className="permission-note"><Icon name="shield"/>Your {role} role can review requests, but only Supervisors and Admins can make approval decisions.</div>}</div>;
}

function ReportsPage() {
  const [selected,setSelected]=useState<string[]>(["City health","Incidents"]),[generating,setGenerating]=useState(false),[done,setDone]=useState("");
  const toggle=(x:string)=>setSelected(s=>s.includes(x)?s.filter(v=>v!==x):[...s,x]);
  const generate=()=>{if(!selected.length)return;setGenerating(true);setTimeout(()=>{downloadCsv("aegis-city-report.csv",departments.map(d=>({Department:d.name,Assets:d.total,Health:82+(d.name.length%14),Status:"Operational"})));setGenerating(false);setDone("Report generated and downloaded.");},700)};
  return <div className="page"><div className="page-title"><div><span className="eyebrow">ANALYSIS & COMPLIANCE</span><h1>Reports</h1><p>Build and export operational performance reports</p></div></div><div className="report-layout"><section className="card report-builder"><h3>New report</h3><p>Select sections and reporting period</p><label>Report name<input defaultValue="City operations summary"/></label><div className="form-row"><label>From<input type="date" defaultValue="2025-03-01"/></label><label>To<input type="date" defaultValue="2025-03-31"/></label></div><span className="field-label">Include sections</span><div className="report-options">{["City health","Incidents","Asset availability","Work orders","Department KPIs","Audit events"].map(x=><label key={x}><input type="checkbox" checked={selected.includes(x)} onChange={()=>toggle(x)}/><span><Icon name={x==="Audit events"?"shield":"activity"}/>{x}</span></label>)}</div><Button icon="download" onClick={generate} disabled={!selected.length||generating}>{generating?"Generating…":"Generate CSV report"}</Button>{done&&<div className="notice"><Icon name="check"/>{done}</div>}</section><section className="card saved-reports"><h3>Recent reports</h3>{["Weekly command briefing","Monthly resilience scorecard","Incident response audit","Utilities availability"].map((x,i)=><div key={x}><span className="report-icon"><Icon name="file"/></span><div><b>{x}</b><small>{i+1} days ago · CSV · {(1.2+i*.4).toFixed(1)} MB</small></div><button onClick={()=>downloadCsv(`${x}.csv`,[{Report:x,Status:"Complete"}])} className="icon-btn"><Icon name="download"/></button></div>)}</section></div></div>;
}

function AIEvaluationPage({ assets, alerts, addAudit }: { assets: Asset[]; alerts: Alert[]; addAudit: (action: string, detail: string) => void }) {
  const [scope, setScope] = useState("All departments");
  const [lastRun, setLastRun] = useState("");
  const departmentsInData = [...new Set(assets.map((asset) => asset.department))];
  const scopedAssets = scope === "All departments" ? assets : assets.filter((asset) => asset.department === scope);
  const positive = (asset: Asset) => asset.status !== "Operational";
  const predicted = (asset: Asset) => asset.health < 75 || asset.status === "Offline";
  const tp = scopedAssets.filter((asset) => positive(asset) && predicted(asset)).length;
  const fp = scopedAssets.filter((asset) => !positive(asset) && predicted(asset)).length;
  const fn = scopedAssets.filter((asset) => positive(asset) && !predicted(asset)).length;
  const precision = tp + fp ? Math.round((tp / (tp + fp)) * 100) : 100;
  const recall = tp + fn ? Math.round((tp / (tp + fn)) * 100) : 100;
  const agreement = scopedAssets.length ? Math.round(((tp + scopedAssets.length - tp - fp - fn) / scopedAssets.length) * 100) : 0;
  const flagged = scopedAssets.filter((asset) => predicted(asset)).slice(0, 8);
  const runEvaluation = () => {
    const time = new Date().toLocaleString();
    setLastRun(time);
    addAudit("AI evaluation run", `${scope} · ${scopedAssets.length} assets · ${agreement}% proxy agreement`);
  };
  return <div className="page">
    <div className="page-title"><div><span className="eyebrow">AI GOVERNANCE</span><h1>AI evaluation</h1><p>Review signal quality, coverage and safety before relying on AI insights</p></div><div className="title-actions"><Button variant="secondary" icon="download" onClick={() => downloadCsv("aegis-ai-evaluation.csv", scopedAssets.map((asset) => ({ Asset: asset.id, Department: departments.find((d) => d.id === asset.department)?.name ?? asset.department, Status: asset.status, Health: asset.health, Flagged: predicted(asset) ? "Yes" : "No", ProxyLabel: positive(asset) ? "Needs attention" : "Operational" })))}>Export results</Button><Button icon="activity" onClick={runEvaluation}>Run evaluation</Button></div></div>
    <div className="evaluation-toolbar card"><label>Evaluation scope<select value={scope} onChange={(event) => setScope(event.target.value)}><option>All departments</option>{departmentsInData.map((id) => <option value={id} key={id}>{departments.find((d) => d.id === id)?.name ?? id}</option>)}</select></label><span><i className="live-pulse"/> Dataset ready · {scopedAssets.length} assets</span><small>{lastRun ? `Last run ${lastRun}` : "No evaluation run in this session"}</small></div>
    <div className="system-kpis evaluation-kpis">{[[`${agreement}%`, "Proxy label agreement", "Agreement with asset status proxy"], [`${precision}%`, "Precision", `${tp} true positives · ${fp} false positives`], [`${recall}%`, "Recall", `${tp} detected · ${fn} missed proxy cases`], [`${scopedAssets.length ? Math.round((scopedAssets.length / Math.max(1, assets.length)) * 100) : 0}%`, "Asset coverage", `${scopedAssets.length} of ${assets.length} available assets`]].map(([value, label, detail]) => <div className="card" key={label}><strong>{value}</strong><span>{label}</span><small>{detail}</small></div>)}</div>
    <div className="evaluation-grid"><section className="card"><div className="card-head"><div><h3>Evaluation checks</h3><p>Operational guardrails and data quality</p></div><StatusBadge status="Ready"/></div><div className="evaluation-checks">{[["Coverage", `${scopedAssets.length} assets included`, "Pass"], ["Critical alert traceability", `${alerts.filter((alert) => alert.severity === "critical" && alert.status !== "Resolved").length} active critical alerts linked to operations`, "Review"], ["Command safety", "AI insights are read-only; commands require approval", "Pass"], ["Data freshness", `${scopedAssets.filter((asset) => asset.updatedAt.includes("ago") && Number.parseInt(asset.updatedAt) > 10).length} assets older than 10 minutes`, "Review"]].map(([label, detail, status]) => <div key={label}><span className={status === "Pass" ? "check-pass" : "check-review"}><Icon name={status === "Pass" ? "check" : "clock"} size={15}/></span><div><b>{label}</b><small>{detail}</small></div><StatusBadge status={status}/></div>)}</div></section><section className="card evaluation-method"><div className="card-head"><div><h3>How to read these results</h3><p>Transparent evaluation basis</p></div></div><p>For this demo, non-operational asset status is used as a proxy label and low health or offline status is treated as an AI flag. These metrics check agreement with that rule; they are not measured model accuracy.</p><div><b>What to add for production evaluation</b><span>Human-reviewed ground truth, time-based holdout data, per-department error rates, drift monitoring and documented model/version metadata.</span></div></section></div>
    <section className="card table-card evaluation-table"><div className="card-head"><div><h3>Flagged asset sample</h3><p>{flagged.length} of {scopedAssets.filter(predicted).length} flagged assets · inspect before action</p></div></div>{flagged.length ? <div className="table-scroll"><table><thead><tr><th>Asset</th><th>Department</th><th>Status</th><th>Health</th><th>Evaluation signal</th></tr></thead><tbody>{flagged.map((asset) => <tr key={asset.id}><td className="mono">{asset.id}</td><td>{departments.find((d) => d.id === asset.department)?.name}</td><td><StatusBadge status={asset.status}/></td><td>{asset.health || "—"}</td><td>{asset.status === "Offline" ? "Offline reading" : "Health below 75"}</td></tr>)}</tbody></table></div> : <EmptyState title="No flagged assets" detail="No assets matched the current evaluation rule."/>}</section>
  </div>;
}

function AuditPage({ entries }: { entries:AuditEntry[] }) {
  const [q,setQ]=useState("");
  const shown=entries.filter(e=>(e.action+e.detail+e.user).toLowerCase().includes(q.toLowerCase()));
  return <div className="page"><div className="page-title"><div><span className="eyebrow">GOVERNANCE</span><h1>Audit log</h1><p>Immutable record of user and system activity</p></div><Button variant="secondary" icon="download" onClick={()=>downloadCsv("audit-log.csv",shown)}>Export CSV</Button></div><section className="card table-card"><div className="card-head table-toolbar"><div><h3>Activity events</h3><p>{shown.length} events</p></div><div className="search-field"><Icon name="search" size={15}/><input placeholder="Search activity…" value={q} onChange={e=>setQ(e.target.value)}/></div></div><div className="timeline">{shown.map(e=><div key={e.id}><span className="timeline-icon"><Icon name={e.action.includes("approved")?"check":"shield"} size={15}/></span><div><b>{e.action}</b><p>{e.detail}</p></div><span>{e.user}</span><time>{e.time}</time></div>)}</div></section></div>;
}

function UsersPage({ role,addAudit }: { role:Role;addAudit:(a:string,d:string)=>void }) {
  const [users,setUsers]=useState([{name:"Maya Rao",email:"maya@aegis.city",role:"Supervisor",status:"Active",last:"Now"},{name:"Nina Shah",email:"nina@aegis.city",role:"Operator",status:"Active",last:"4m ago"},{name:"Kabir Mehta",email:"kabir@aegis.city",role:"Operator",status:"Active",last:"12m ago"},{name:"Arun Das",email:"arun@aegis.city",role:"Viewer",status:"Active",last:"1h ago"},{name:"Leena Iyer",email:"leena@aegis.city",role:"Admin",status:"Active",last:"Yesterday"}]);
  const [form,setForm]=useState(false);
  const add=(e:React.FormEvent<HTMLFormElement>)=>{e.preventDefault();const d=new FormData(e.currentTarget);const name=String(d.get("name"));setUsers(x=>[...x,{name,email:String(d.get("email")),role:String(d.get("role")),status:"Invited",last:"Never"}]);addAudit("User invited",name);setForm(false)};
  return <div className="page"><div className="page-title"><div><span className="eyebrow">ACCESS CONTROL</span><h1>Users & roles</h1><p>Manage access according to least-privilege policy</p></div><Button icon="plus" onClick={()=>setForm(true)} disabled={role!=="Admin"}>Invite user</Button></div>{role!=="Admin"&&<div className="permission-note"><Icon name="shield"/>Only Administrators can modify user access.</div>}<section className="card table-card"><div className="table-scroll"><table><thead><tr><th>User</th><th>Role</th><th>Status</th><th>Last active</th><th>Access</th></tr></thead><tbody>{users.map((u,i)=><tr key={u.email}><td><div className="user-cell"><span>{u.name.split(" ").map(x=>x[0]).join("")}</span><div><b>{u.name}</b><small>{u.email}</small></div></div></td><td><StatusBadge status={u.role}/></td><td><StatusBadge status={u.status}/></td><td>{u.last}</td><td><select value={u.role} disabled={role!=="Admin"} onChange={e=>{const next=e.target.value;setUsers(x=>x.map((v,j)=>j===i?{...v,role:next}:v));addAudit("User role changed",`${u.name} → ${next}`)}}><option>Viewer</option><option>Operator</option><option>Supervisor</option><option>Admin</option></select></td></tr>)}</tbody></table></div></section>{form&&<Modal title="Invite a user" onClose={()=>setForm(false)}><form className="modal-form" onSubmit={add}><label>Full name<input name="name" required/></label><label>Work email<input name="email" type="email" required/></label><label>Role<select name="role"><option>Viewer</option><option>Operator</option><option>Supervisor</option><option>Admin</option></select></label><div className="modal-actions"><Button variant="secondary" onClick={()=>setForm(false)}>Cancel</Button><Button type="submit">Send invitation</Button></div></form></Modal>}</div>;
}

function SettingsPage({ dark,setDark,addAudit }: { dark:boolean;setDark:(v:boolean)=>void;addAudit:(a:string,d:string)=>void }) {
  const [prefs,setPrefs]=useState({critical:true,warning:true,email:false,sound:true,stale:true});
  const flip=(key:keyof typeof prefs)=>{setPrefs(p=>({...p,[key]:!p[key]}));addAudit("Setting updated",key)};
  return <div className="page"><div className="page-title"><div><span className="eyebrow">CONFIGURATION</span><h1>Settings</h1><p>Customize platform behavior and notification policy</p></div><Button onClick={()=>addAudit("Settings saved","Platform preferences")}>Save changes</Button></div><div className="settings-grid"><section className="card settings-card"><h3>Appearance</h3><p>Set the control room display theme.</p><div className="theme-options"><button className={!dark?"active":""} onClick={()=>setDark(false)}><Icon name="sun"/><span>Light</span></button><button className={dark?"active":""} onClick={()=>setDark(true)}><Icon name="moon"/><span>Dark</span></button></div></section><section className="card settings-card"><h3>Alert notifications</h3><p>Choose events that require your attention.</p>{([["critical","Critical alerts"],["warning","Warning alerts"],["sound","Control room sound"],["email","Email digest"],["stale","Stale data warnings"]] as [keyof typeof prefs,string][]).map(([k,l])=><label className="toggle-row" key={k}><span>{l}</span><input type="checkbox" checked={prefs[k]} onChange={()=>flip(k)}/><i/></label>)}</section><section className="card settings-card"><h3>Data freshness</h3><p>Telemetry is marked stale after this window.</p><label>Stale threshold<select defaultValue="10"><option value="5">5 minutes</option><option value="10">10 minutes</option><option value="30">30 minutes</option></select></label><label>Default time range<select><option>Last 24 hours</option><option>Last 7 days</option><option>Last 30 days</option></select></label></section><section className="card settings-card"><h3>Command safeguards</h3><p>Global safety rules are enforced for every department.</p><div className="safeguard"><Icon name="shield"/><div><b>Two-person approval</b><span>Required for all operational commands</span></div><StatusBadge status="Enabled"/></div><div className="safeguard"><Icon name="clock"/><div><b>Approval expiry</b><span>Requests expire after 30 minutes</span></div><StatusBadge status="Enabled"/></div></section></div></div>;
}

function SystemPage() {
  const services=[["Telemetry gateway","Operational","99.99%","42 ms"],["Alert processing","Operational","99.97%","68 ms"],["Digital twin engine","Operational","99.95%","81 ms"],["Command service","Operational","100%","55 ms"],["Audit ledger","Operational","100%","36 ms"],["Reporting service","Warning","99.71%","240 ms"]];
  return <div className="page"><div className="page-title"><div><span className="eyebrow">PLATFORM OPERATIONS</span><h1>System health</h1><p>Infrastructure status, data flow and service availability</p></div><div className="safe-chip"><span className="live-pulse"/>Platform operational</div></div><div className="system-kpis">{[["99.97%","30-day uptime"],["42ms","Median latency"],["1,024/s","Events processed"],["0","Failed commands"]].map(x=><div className="card" key={x[1]}><strong>{x[0]}</strong><span>{x[1]}</span></div>)}</div><div className="system-layout"><section className="card"><div className="card-head"><div><h3>Service status</h3><p>Updated 15 seconds ago</p></div></div><div className="service-list">{services.map(s=><div key={s[0]}><span className="service-icon"><Icon name="monitor"/></span><b>{s[0]}</b><StatusBadge status={s[1]}/><span>{s[2]} uptime</span><span>{s[3]}</span></div>)}</div></section><section className="card"><div className="card-head"><div><h3>Event throughput</h3><p>Messages per second</p></div></div><Sparkline values={trendData.map(v=>v+Math.random()*8)} height={160}/><div className="system-stats"><div><span>WebSocket clients</span><b>184</b></div><div><span>Queue depth</span><b>23</b></div><div><span>Stale streams</span><b>7</b></div></div></section></div></div>;
}

function AIChat({ open,onClose,online }: { open:boolean;onClose:()=>void;online:boolean }) {
  const [messages,setMessages]=useState<{from:"ai"|"user";text:string}[]>([{from:"ai",text:"I’m AEGIS Assist. I can summarize the current asset and alert data, or explain a sensor forecast. I provide read-only insights and cannot execute commands."}]),[input,setInput]=useState(""),[busy,setBusy]=useState(false);
  const send=async(e:React.FormEvent)=>{e.preventDefault();if(!input.trim()||!online||busy)return;const q=input.trim();setMessages(m=>[...m,{from:"user",text:q}]);setInput("");setBusy(true);const assetId=q.match(/\b(?:AQ|WQ|NS|LP|PI|EL|WS|SL|GI|TR|VP|IN|WM|HE|WF|MS)-\d{4}\b/i)?.[0]?.toUpperCase();try{const result=await cityService.askAssistant(q,assetId);const citations=result.sources?.length?"\n\nSources:\n"+result.sources.map(source=>`[${source.citation}] ${source.title} — ${source.source} (chunk ${source.chunk}/${source.chunks})`).join("\n"):"";setMessages(m=>[...m,{from:"ai",text:result.answer+citations}])}catch(error){const detail=error instanceof Error&&error.message.includes("(404")?"AI is not enabled. Configure AI_ENABLED=true and AI_MODEL_PROVIDER=openai for the city-api service.":"I couldn’t get an answer from the AI service. Check that the API and local model are available.";setMessages(m=>[...m,{from:"ai",text:detail}])}finally{setBusy(false)}};
  if(!open)return null;
  return <aside className="ai-panel"><div className="ai-head"><span><Icon name="spark"/><div><b>AEGIS Assist</b><small>{online?"Connected · read-only":"Offline"}</small></div></span><button onClick={onClose} className="icon-btn"><Icon name="close"/></button></div>{!online&&<div className="ai-offline"><Icon name="monitor"/><h3>Assistant unavailable</h3><p>The AI service is offline. City operations and manual controls remain available.</p></div>}<div className="messages">{messages.map((m,i)=><div className={`message ${m.from}`} key={i}>{m.from==="ai"&&<span><Icon name="spark" size={15}/></span>}<p>{m.text}</p></div>)}</div>{online&&<form className="ai-input" onSubmit={send}><textarea value={input} onChange={e=>setInput(e.target.value)} placeholder="Ask about city operations…" rows={2} disabled={busy}/><button aria-label="Send" disabled={!input.trim()||busy}><Icon name="arrow"/></button><small><Icon name="shield" size={12}/>{busy?"Checking city data…":"AI provides read-only insights; it cannot execute commands."}</small></form>}</aside>;
}

export default function App() {
  const [authenticated,setAuthenticated]=useState(false),[role,setRole]=useState<Role>("Supervisor"),[page,setPage]=useState<Page>("overview");
  const [collapsed,setCollapsed]=useState(false),[mobileNav,setMobileNav]=useState(false),[dark,setDark]=useState(true),[ward,setWard]=useState("All wards"),[range,setRange]=useState("24 hours"),[mode,setMode]=useState<"Live"|"History">("Live");
  const [query,setQuery]=useState(""),[aiOpen,setAiOpen]=useState(false),[aiOnline,setAiOnline]=useState(true),[profileOpen,setProfileOpen]=useState(false),[realtimeStatus,setRealtimeStatus]=useState("Connecting live feed");
  const [assetData,setAssetData]=useState<Asset[]>(seedAssets),[alerts,setAlerts]=useState(initialAlerts),[orders,setOrders]=useState(initialWorkOrders),[approvals,setApprovals]=useState(initialApprovals),[tick,setTick]=useState(0);
  const [audit,setAudit]=useState<AuditEntry[]>([
    {id:1,action:"Command approved",detail:"APR-769 · Restart pump controller",user:"Maya Rao",time:"10m ago"},
    {id:2,action:"Alert acknowledged",detail:"ALT-2407 · Riverside flood level",user:"Maya Rao",time:"16m ago"},
    {id:3,action:"Work order created",detail:"WO-1048 · Transformer inspection",user:"Nina Shah",time:"31m ago"},
    {id:4,action:"User signed in",detail:"Successful SSO authentication",user:"Current user",time:"1h ago"},
    {id:5,action:"Settings updated",detail:"Stale threshold changed to 10 minutes",user:"Leena Iyer",time:"Yesterday"},
  ]);
  useEffect(()=>{if(!authenticated||mode!=="Live")return;const id=setInterval(()=>{setTick(t=>t+1);setAssetData(a=>a.map((x,i)=>i%11===0&&x.status!=="Offline"?{...x,health:Math.max(1,Math.min(100,x.health+(Math.random()>.5?1:-1))),updatedAt:"just now"}:x))},5000);return()=>clearInterval(id)},[authenticated,mode]);
  useEffect(()=>{document.documentElement.dataset.theme=dark?"dark":"light"},[dark]);
  useEffect(()=>{if(authenticated){cityService.getAssets().then(setAssetData).catch(()=>{});}},[authenticated]);
  useEffect(()=>{
    if(!authenticated)return;
    const api = new URL(import.meta.env.VITE_API_URL ?? "http://localhost:8080/api", window.location.href);
    const socketPath=`${api.pathname.replace(/\/api\/?$/,"")}/ws/telemetry`;
    const socket = new WebSocket(`${api.protocol === "https:" ? "wss:" : "ws:"}//${api.host}${socketPath}`);
    socket.onopen=()=>setRealtimeStatus("Live feed connected");
    socket.onclose=()=>setRealtimeStatus("Live feed disconnected");
    socket.onerror=()=>setRealtimeStatus("Live feed unavailable");
    socket.onmessage=(message)=>{
      try {
        const event=JSON.parse(message.data) as {assetId?:string;reading?:string;value?:number;unit?:string;status?:string};
        if(!event.assetId)return;
        const status=event.status==="NORMAL"?"Operational":event.status==="WARNING"?"Warning":event.status==="CRITICAL"?"Critical":undefined;
        const reading=event.reading??(event.value!==undefined?`${event.value.toFixed(2)} ${event.unit??""}`.trim():undefined);
        setAssetData(current=>current.map(asset=>asset.id===event.assetId?{...asset,reading:reading??asset.reading,status:status??asset.status,updatedAt:"just now"}:asset));
      } catch { /* Ignore malformed messages and keep the dashboard online. */ }
    };
    return()=>socket.close();
  },[authenticated]);
  const addAudit=(action:string,detail:string)=>setAudit(a=>[{id:Date.now(),action,detail,user:"Current user",time:"just now"},...a]);
  const navigate=(p:Page)=>{setPage(p);setMobileNav(false);setQuery("")};
  const searchResults=query.length>1?assetData.filter(a=>a.name.toLowerCase().includes(query.toLowerCase())||a.id.toLowerCase().includes(query.toLowerCase())).slice(0,6):[];
  if(!authenticated)return <Login onLogin={r=>{setRole(r);setAuthenticated(true)}}/>;
  const currentDept=page.startsWith("dept:")?departments.find(d=>d.id===page.split(":")[1]):null;
  const titleFor=(id:string)=>navPrimary.find(x=>x[0]===id)?.[1]||navAdmin.find(x=>x[0]===id)?.[1]||"";
  return <div className={`app-shell ${collapsed?"sidebar-collapsed":""}`}>
    <aside className={`sidebar ${mobileNav?"mobile-open":""}`}><div className="sidebar-top"><div className="brand"><span className="brand-mark"><Icon name="shield"/></span><div><b>AEGIS</b><small>City Operations</small></div></div><button className="collapse-btn" onClick={()=>setCollapsed(!collapsed)} aria-label="Collapse sidebar"><Icon name="chevron"/></button></div>
      <nav aria-label="Main navigation"><span className="nav-section">OPERATIONS</span>{navPrimary.map(([id,label,icon])=><button key={id} className={page===id?"active":""} onClick={()=>navigate(id)} title={label}><Icon name={icon}/><span>{label}</span>{id==="alerts"&&<b className="nav-count">{alerts.filter(a=>a.status!=="Resolved").length}</b>}{id==="approvals"&&<b className="nav-count">{approvals.filter(a=>a.status==="Pending").length}</b>}</button>)}<span className="nav-section">DEPARTMENTS</span>{departments.map(d=><button key={d.id} className={page===`dept:${d.id}`?"active":""} onClick={()=>navigate(`dept:${d.id}`)} title={d.name}><span className="dept-icon">{d.short}</span><span>{d.name}</span></button>)}<span className="nav-section">ADMINISTRATION</span>{navAdmin.map(([id,label,icon])=><button key={id} className={page===id?"active":""} onClick={()=>navigate(id)} title={label}><Icon name={icon}/><span>{label}</span></button>)}</nav><div className="sidebar-status"><span className="live-pulse"/><div><b>City network online</b><small>{realtimeStatus}{tick?` · Synced ${tick*5}s cycle`:""}</small></div></div></aside>
    <header className="topbar"><button className="mobile-menu icon-btn" onClick={()=>setMobileNav(!mobileNav)}><Icon name="menu"/></button><div className="global-search"><Icon name="search" size={17}/><input value={query} onChange={e=>setQuery(e.target.value)} placeholder="Search assets, alerts, locations…" aria-label="Global search"/><kbd>⌘ K</kbd>{query.length>1&&<div className="search-results">{searchResults.length?searchResults.map(a=><button key={a.id} onClick={()=>{navigate(`dept:${a.department}`);setQuery("")}}><Icon name="sensor"/><span><b>{a.name}</b><small>{a.id} · {a.ward}</small></span><StatusBadge status={a.status}/></button>):<EmptyState title="No matches" detail="Try an asset ID or location."/>}</div>}</div><div className="top-filters"><select value={ward} onChange={e=>setWard(e.target.value)} aria-label="Ward">{wards.map(w=><option key={w}>{w}</option>)}</select><select value={range} onChange={e=>setRange(e.target.value)} aria-label="Time range"><option>1 hour</option><option>24 hours</option><option>7 days</option><option>30 days</option></select><div className="mode-toggle"><button className={mode==="Live"?"active":""} onClick={()=>setMode("Live")}><span className="live-pulse"/>Live</button><button className={mode==="History"?"active":""} onClick={()=>setMode("History")}>History</button></div></div><div className="top-actions"><button className="icon-btn theme-btn" onClick={()=>setDark(!dark)} aria-label="Toggle theme"><Icon name={dark?"sun":"moon"}/></button><button className="icon-btn has-badge" onClick={()=>navigate("alerts")} aria-label="Alerts"><Icon name="bell"/><span>{alerts.filter(a=>a.status==="Open").length}</span></button><button className="ai-button" onClick={()=>setAiOpen(true)}><Icon name="spark"/>Ask AEGIS</button><div className="profile"><button onClick={()=>setProfileOpen(!profileOpen)}><span>MR</span><div><b>Maya Rao</b><small>{role}</small></div><Icon name="chevron" size={14}/></button>{profileOpen&&<div className="profile-menu"><button onClick={()=>{setDark(!dark);setProfileOpen(false)}}><Icon name={dark?"sun":"moon"}/>Switch theme</button><button onClick={()=>{setAiOnline(!aiOnline);setProfileOpen(false)}}><Icon name="monitor"/>{aiOnline?"Simulate AI offline":"Restore AI service"}</button><button onClick={()=>setAuthenticated(false)}><Icon name="logout"/>Sign out</button></div>}</div></div></header>
    <main className="content">
      {page==="overview"&&<Dashboard alerts={alerts} onNavigate={navigate}/>}
      {page==="map"&&<DigitalTwin assets={assetData} ward={ward}/>}
      {page==="alerts"&&<AlertsPage alerts={alerts} setAlerts={setAlerts} role={role} addAudit={addAudit}/>}
      {page==="work-orders"&&<WorkOrdersPage orders={orders} setOrders={setOrders} role={role} addAudit={addAudit}/>}
      {page==="approvals"&&<ApprovalsPage approvals={approvals} setApprovals={setApprovals} role={role} addAudit={addAudit}/>}
      {page==="reports"&&<ReportsPage/>}{page==="audit"&&<AuditPage entries={audit}/>}
      {page==="ai-evaluation"&&<AIEvaluationPage assets={assetData} alerts={alerts} addAudit={addAudit}/>}
      {page==="users"&&<UsersPage role={role} addAudit={addAudit}/>}
      {page==="settings"&&<SettingsPage dark={dark} setDark={setDark} addAudit={addAudit}/>}
      {page==="system"&&<SystemPage/>}
      {currentDept&&<DepartmentPage department={currentDept} assets={assetData} globalWard={ward} role={role} addAudit={addAudit}/>}
    </main>
    <AIChat open={aiOpen} onClose={()=>setAiOpen(false)} online={aiOnline}/>
    {mobileNav&&<div className="mobile-overlay" onClick={()=>setMobileNav(false)}/>}
    <div className="sr-only" aria-live="polite">Data refresh cycle {tick}</div>
  </div>;
}
