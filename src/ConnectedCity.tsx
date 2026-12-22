import { useEffect, useRef, useState } from "react";
import { CityMap, Trend } from "./CitySimulation";
import "./city.css";

const departments = [
 ["WS","Water supply","Pump output","#51c8f5",52,"water"],
 ["SL","Street lighting","Brightness","#ffc76a",42,"light"],
 ["EL","Electricity","Simulated output","#bc9aff",54,"power"],
 ["TR","Traffic","Traffic demand","#70d9b3",34,"traffic"],
 ["WM","Waste","Collection workload","#f39c79",26,"waste"],
 ["AQ","Air quality","Ambient concentration","#8ae0df",18,"air"],
 ["WQ","Water quality","Residual concentration","#51c8f5",.75,""],
 ["NS","Noise","Ambient noise","#f39c79",48,""],
 ["LP","Light pollution","Sky brightness","#ffc76a",180,""],
 ["PI","Pollution index","Pollution level","#8ae0df",35,""],
 ["GI","Gas & industry","Pressure scenario","#bc9aff",4.2,""],
 ["VP","Vehicles & parking","Occupancy scenario","#70d9b3",18,""],
 ["IN","Infrastructure","Temperature scenario","#bc9aff",24,""],
 ["HE","Health & emergency","Reading scenario","#70d9b3",76,""],
 ["WF","Weather & flood","Rainfall scenario","#51c8f5",.6,""],
 ["MS","Municipal services","Energy scenario","#ffc76a",18,""],
] as const;
type Code = typeof departments[number][0];
type Target = {code:Code; mode:"manual"|"ai"; percent:number};
type Reading = {eventId:string;assetId:string;value:number;unit:string;status:string;observedAt:string};
type Approval = {id:string;command:string;asset:string;requestedBy:string;status:string;decidedBy?:string;decidedAt?:string};
type Alert = {id:string;title:string;asset:string;severity:string;status:string;time:string};
type MapId = "water"|"light"|"power"|"traffic"|"waste"|"air";
const api = (import.meta.env.VITE_API_URL ?? "http://localhost:8080/api").replace(/\/$/,"");
const mapIds: Record<MapId,Code> = {water:"WS",light:"SL",power:"EL",traffic:"TR",waste:"WM",air:"AQ"};

export default function ConnectedCity() {
 const [selected,setSelected]=useState<Code>("WS");
 const [targets,setTargets]=useState<Record<string,Target>>({});
 const [readings,setReadings]=useState<Record<string,Reading>>({});
 const [history,setHistory]=useState<Record<string,number[]>>({});
 const [draft,setDraft]=useState(100);
 const [online,setOnline]=useState(false),[live,setLive]=useState(false);
 const [message,setMessage]=useState("Connecting to the city API…");
 const [suggestion,setSuggestion]=useState<{percent:number;reason:string}|null>(null);
 const [busy,setBusy]=useState(false);
 const [approvals,setApprovals]=useState<Approval[]>([]);
 const [alerts,setAlerts]=useState<Alert[]>([]);
 const [actor,setActor]=useState("Local operator");
 const seen=useRef(new Set<string>());
 const draftDirty=useRef(false);
 const dept=departments.find(d=>d[0]===selected)!;
 const target=targets[selected];
 function ingest(items:Reading[]){
  const fresh=items.filter(r=>r && Number.isFinite(r.value) && r.assetId && r.eventId && !seen.current.has(r.eventId));
  if(!fresh.length)return;
  fresh.forEach(r=>seen.current.add(r.eventId));
  if(seen.current.size>10000)seen.current=new Set(fresh.map(r=>r.eventId));
  setReadings(old=>{const next={...old};for(const r of fresh){const code=r.assetId.slice(0,2);if(!next[code]||r.observedAt>=next[code].observedAt)next[code]=r;}return next});
  setHistory(old=>{const next={...old};for(const r of fresh){const key=r.assetId.slice(0,2)+"|"+r.unit;next[key]=[...(next[key]??[]).slice(-59),r.value]}return next});
 }
 useEffect(()=>{
  let active=true;
  const refresh=async()=>{
   try{
    const [t,r]=await Promise.all([fetch(api+"/simulation/targets"),fetch(api+"/simulation/targets/readings")]);
    if(!t.ok||!r.ok)throw Error();
    const [ts,rs]=await Promise.all([t.json(),r.json()]);
    if(!active)return;
    setTargets(ts);ingest(rs);setOnline(true);
    const a=await fetch(api+"/approvals");
    if(a.ok&&active)setApprovals(await a.json());
    const alertsResponse=await fetch(api+"/alerts?limit=50");
    if(alertsResponse.ok&&active)setAlerts(await alertsResponse.json());
    setMessage(m=>m.startsWith("Connecting")||m.startsWith("API unavailable")?"City API connected":m);
   }catch{if(active){setOnline(false);setMessage("API unavailable. Start Docker services to connect the city.");}}
  };
  void refresh();const timer=setInterval(()=>void refresh(),10000);
  return()=>{active=false;clearInterval(timer)};
 },[]);
 useEffect(()=>{
  let active=true;let socket:WebSocket|undefined;let retry:ReturnType<typeof setTimeout>;
  const connect=()=>{
   const url=new URL(api,window.location.href);url.pathname=url.pathname.replace(/\/api\/?$/,"")+"/ws/telemetry";url.protocol=url.protocol==="https:"?"wss:":"ws:";
   socket=new WebSocket(url.toString());
   socket.onopen=()=>active&&setLive(true);
   socket.onmessage=e=>{if(!active)return;try{
    const data=JSON.parse(e.data);
    if((data.eventType==="approval-decided"||data.eventType==="approval-created")&&data.approval){
     const approval=data.approval as Approval;
     setApprovals(old=>[approval,...old.filter(a=>a.id!==approval.id)]);
     setMessage(approval.id+" "+approval.status+" by "+approval.decidedBy);
    }else if(data.eventType==="asset-status-changed"){
     void fetch(api+"/alerts?limit=50").then(r=>r.ok?r.json():null).then(a=>{if(active&&a)setAlerts(a)}).catch(()=>{});
    }else ingest([data]);
   }catch{/* Ignore malformed messages. */}};
   socket.onclose=()=>{if(active){setLive(false);retry=setTimeout(connect,3000)}};
   socket.onerror=()=>socket?.close();
  };
  connect();return()=>{active=false;clearTimeout(retry);socket?.close()};
 },[]);
 useEffect(()=>{draftDirty.current=false;setDraft(targets[selected]?.percent??100);setSuggestion(null)},[selected]);
 useEffect(()=>{if(!draftDirty.current)setDraft(targets[selected]?.percent??100)},[selected,targets]);
 async function update(mode:"manual"|"ai",percent:number){
  setBusy(true);
  try{
   const r=await fetch(api+"/simulation/targets/"+selected,{method:"PUT",headers:{"Content-Type":"application/json"},body:JSON.stringify({mode,percent})});
   if(!r.ok)throw Error();
   const next:Target=await r.json();draftDirty.current=false;setTargets(t=>({...t,[next.code]:next}));setDraft(next.percent);
   setMessage(dept[1]+" target saved. New readings follow on the next sensor batch.");
  }catch{setMessage("Could not save target. Check the API connection.");}
  finally{setBusy(false)}
 }
 async function askModel(){
  setBusy(true);setSuggestion(null);
  try{const r=await fetch(api+"/simulation/suggestions/"+selected,{method:"POST"});if(!r.ok)throw Error();setSuggestion(await r.json());}
  catch{setMessage("LLM unavailable. Enable the backend AI provider and load a model in LM Studio.");}
  finally{setBusy(false)}
 }
 async function decide(id:string,decision:"approve"|"reject"){
  if(!actor.trim())return;
  setBusy(true);
  try{
   const r=await fetch(api+"/approvals/"+id+"/"+decision,{method:"POST",
    headers:{"Content-Type":"application/json"},body:JSON.stringify({decidedBy:actor.trim()})});
   if(!r.ok)throw Error();
   const next:Approval=await r.json();
   setApprovals(old=>[next,...old.filter(a=>a.id!==next.id)]);
   setMessage(next.id+" "+next.status);
  }catch{setMessage("Decision failed or the request was already decided.");}
  finally{setBusy(false)}
 }
 const reading=readings[selected];
 const mapped=dept[5] as MapId|"";
 const mapValues={water:72,light:65,power:78,traffic:38,waste:68,air:70};
 const bases={water:72,light:100,power:78,traffic:38,waste:68,air:70};
 for(const key of Object.keys(mapValues) as MapId[]) mapValues[key]=Math.round(bases[key]*(targets[mapIds[key]]?.percent??100)/100);
 const series=history[selected+"|"+(reading?.unit??"")]??[];
 return <div className="city-app">
  <aside className="city-sidebar">
   <div className="city-brand"><div className="city-logo">A</div><div><b>AEGIS</b><small>City operations</small></div></div>
   <div className="side-caption">SIMULATION DEPARTMENTS</div>
   <nav className="connected-nav">{departments.map(d=><button key={d[0]} className={selected===d[0]?"dept-active":""} onClick={()=>setSelected(d[0])}><span className="code-chip" style={{color:d[3]}}>{d[0]}</span>{d[1]}</button>)}</nav>
   <div className="side-bottom"><div className="side-caption">BACKEND CONNECTION</div><div className="side-online"><i className="city-live"/>{online?"API connected":"API offline"}</div><small>{live?"WebSocket live":"Live stream disconnected"}</small></div>
  </aside>
  <main className="city-main">
   <header className="city-top"><div className="city-breadcrumb">Operations <span>/</span> <b>Connected city</b></div><span className="city-online"><i className="city-live"/>{live?"LIVE TELEMETRY":"WAITING FOR STREAM"}</span></header>
   <div className="city-body">
    <div className="city-title"><div><div className="city-kicker">VIRTUAL OPERATIONS / DISTRICT 01</div><h1>City control center</h1><p>Adjust synthetic department targets and follow persisted sensor events.</p></div></div>
    <div className="city-stats">
     {[["Departments","16","Synthetic systems"],["Selected",selected,dept[1]],["Target",target?Math.round(target.percent)+"%":"—","Output multiplier"],["Control mode",target?.mode==="ai"?"AI":"Manual",online?"API connected":"Offline"]].map(s=><div className="city-stat" key={s[0]}><div className="stat-top">{s[0]}</div><strong>{s[1]}</strong><small>{s[2]}</small></div>)}
    </div>
    <div className="city-workspace">
     <CityMap selected={mapped||"water"} select={id=>setSelected(mapIds[id])} values={mapValues} tick={series.length} paused={!live} expanded={false} readOnly
      extra={mapped?undefined:{name:dept[1],color:dept[3],index:departments.findIndex(d=>d[0]===selected)-6,percent:target?.percent??100}}/>
     <section className="city-control">
      <div className="control-heading"><div className="city-kicker">DEPARTMENT CONTROL</div><h2 style={{color:dept[3]}}>{dept[1]}</h2></div>
      <div className="control-divider"/>
      <div className="control-label">Control mode</div>
      <div className="city-segment">{(["manual","ai"] as const).map(m=><button key={m} disabled={!online||busy} className={target?.mode===m?"chosen":""} onClick={()=>void update(m,target?.percent??100)}>{m==="manual"?"Manual":"Adaptive AI"}</button>)}</div>
      <div className="slider-control"><div><label htmlFor="output">{dept[2]}</label><b>{Math.round(draft)}%</b></div>
       <input id="output" type="range" min="0" max="100" value={draft} disabled={!online||target?.mode==="ai"} onChange={e=>{draftDirty.current=true;setDraft(Number(e.target.value))}} style={{accentColor:dept[3]}}/>
       <div className="range-ends"><span>0% off</span><span>100%</span></div>
       <div className="control-buttons"><button disabled={!online||busy||target?.mode==="ai"} onClick={()=>void update("manual",0)}>Set zero</button><button disabled={!online||busy||target?.mode==="ai"} onClick={()=>void update("manual",draft)}>Apply</button></div>
      </div>
      <div className="control-divider"/>
      <div className="control-label">Latest sensor event <i className="city-live"/></div>
      <div className="reading-grid"><div><small>Reading</small><strong>{reading?reading.value.toFixed(2):"—"}</strong><span>{reading?.unit??"Awaiting data"}</span></div><div><small>State</small><strong className="state-text">{reading?.status??"—"}</strong><span>{reading?.assetId??"No asset"}</span></div></div>
      <div className="control-divider"/>
      <button className="city-action" disabled={!online||busy} onClick={()=>void askModel()}>Ask local LLM</button>
      {suggestion&&<div className="ai-control-note"><div><b>Suggested {suggestion.percent.toFixed(0)}%</b><small>{suggestion.reason}</small><button disabled={busy} onClick={()=>void update("manual",suggestion.percent)}>Apply suggestion</button></div></div>}
     </section>
     <section className="city-trend"><div className="trend-head"><div><div className="city-kicker">LIVE EVENT STREAM</div><h2>{dept[1]} readings</h2></div></div>
      {series.length>=2?<Trend history={series} color={dept[3]}/>:<p className="empty-chart">Waiting for sensor events. The chart fills as readings arrive.</p>}
      <div className="map-footer">{reading?reading.observedAt:"No persisted reading yet"} · {reading?.unit??"—"}</div>
     </section>
     <section className="city-events"><div className="city-kicker">CONTROLLER STATUS</div><h2>Activity</h2><div className="event-list"><div><i/><span>{message}</span></div><div><i/><span>Targets apply to synthetic readings on the next batch.</span></div><div><i/><span>Adaptive AI uses bounded feedback. LLM suggestions require a separate apply action.</span></div></div></section>
     <section className="city-sensors">
      <div className="city-kicker">OPERATIONS</div><h2>Command approvals</h2>
      <label className="decision-actor">Decision by <input value={actor} onChange={e=>setActor(e.target.value)} maxLength={120}/></label>
      {approvals.slice(0,20).map(a=><div className="approval-row" key={a.id}>
       <span><b>{a.command}</b><small>{a.id} · {a.asset} · {a.status}{a.decidedBy?" by "+a.decidedBy:""}</small></span>
       {a.status==="Pending"&&<><button className="city-action" disabled={!online||busy||!actor.trim()} onClick={()=>void decide(a.id,"approve")}>Approve</button><button className="city-action" disabled={!online||busy||!actor.trim()} onClick={()=>void decide(a.id,"reject")}>Reject</button></>}
      </div>)}
      {!approvals.length&&<p className="empty-chart">No approvals available.</p>}
     </section>
     <section className="city-sensors">
      <div className="city-kicker">TELEMETRY</div><h2>Operational alerts</h2>
      {alerts.slice(0,10).map(a=><div className="approval-row" key={a.id}>
       <span><b>{a.title}</b><small>{a.asset} · {a.severity} · {a.status} · {new Date(a.time).toLocaleString()}</small></span>
      </div>)}
      {!alerts.length&&<p className="empty-chart">No alerts available.</p>}
     </section>
    </div>
   </div>
  </main>
 </div>
}
