import { useEffect, useRef, useState } from "react";
import "./city.css";

const systems = [
  { id:"water", name:"Water supply", icon:"◉", control:"Pump output", unit:"ML/day", base:72, max:100, scale:3.4, metric:"Water flow", secondary:"Pressure", secondaryUnit:"bar", color:"#51c8f5", node:[660,310] },
  { id:"light", name:"Street lighting", icon:"☼", control:"Brightness", unit:"%", base:65, max:100, scale:1, metric:"Light output", secondary:"Power draw", secondaryUnit:"kW", color:"#ffc76a", node:[370,240] },
  { id:"power", name:"Electricity", icon:"ϟ", control:"Grid output", unit:"%", base:78, max:100, scale:1.8, metric:"Grid load", secondary:"Frequency", secondaryUnit:"Hz", color:"#bc9aff", node:[260,340] },
  { id:"traffic", name:"Traffic", icon:"⇄", control:"Signal green time", unit:"s", base:38, max:90, scale:1, metric:"Green phase", secondary:"Avg. speed", secondaryUnit:"km/h", color:"#70d9b3", node:[480,355] },
  { id:"waste", name:"Waste", icon:"▤", control:"Collection rate", unit:"%", base:68, max:100, scale:1, metric:"Collection rate", secondary:"Bin fill", secondaryUnit:"%", color:"#f39c79", node:[530,180] },
  { id:"air", name:"Air quality", icon:"≋", control:"Filter output", unit:"%", base:70, max:100, scale:1, metric:"Filter output", secondary:"Air quality index", secondaryUnit:"AQI", color:"#8ae0df", node:[345,140] },
] as const;
type SystemId = typeof systems[number]["id"];
type Values = Record<SystemId,number>;
const initial = Object.fromEntries(systems.map(s=>[s.id,s.base])) as Values;
const clamp=(n:number,min:number,max:number)=>Math.max(min,Math.min(max,n));
function Icon({id,size=18}:{id:string;size?:number}) {
 const paths:Record<string,string>={
  city:"M3 21V8l7-4v17M10 21V2l10 5v14M1 21h22M6 10v2m0 3v2m8-10v2m3-1v2m-3 3v2m3-1v2",
  layers:"m12 3 9 5-9 5-9-5zM3 12l9 5 9-5M3 16l9 5 9-5",
  pulse:"M2 12h5l3-8 4 16 3-8h5",
  sliders:"M4 5h16M4 12h16M4 19h16M8 2v6m8 1v6m-6 1v6",
  spark:"m12 2 2.5 7.5L22 12l-7.5 2.5L12 22l-2.5-7.5L2 12l7.5-2.5z",
  pause:"M8 5v14M16 5v14", play:"m8 4 12 8-12 8z", reset:"M3 12a9 9 0 1 1 3 7M3 5v7h7",
  settings:"M4 6h16M4 12h16M4 18h16M8 3v6m8 0v6m-6 0v6",
  drop:"M12 2s7 8 7 13a7 7 0 0 1-14 0c0-5 7-13 7-13z",
  expand:"M3 9V3h6m6 0h6v6m0 6v6h-6m-6 0H3v-6",
 };
 return <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden><path d={paths[id]||paths.pulse}/></svg>;
}
function project(x:number,y:number,z=0){return [420+(x-y)*.88,95+(x+y)*.43-z];}
function poly(coords:number[][]){return coords.map(([x,y,z])=>project(x,y,z).join(",")).join(" ")}
function block(x:number,y:number,w:number,d:number,h:number,shade:number,lit:boolean){
 const roof=poly([[x,y,h],[x+w,y,h],[x+w,y+d,h],[x,y+d,h]]);
 const left=poly([[x,y+d,0],[x+w,y+d,0],[x+w,y+d,h],[x,y+d,h]]);
 const right=poly([[x+w,y,0],[x+w,y+d,0],[x+w,y+d,h],[x+w,y,h]]);
 const windows=[];
 for(let level=8;level<h-3;level+=8){
  for(let k=5;k<w-2;k+=7) windows.push(<polygon key={`a${level}-${k}`} points={poly([[x+k,y+d+.1,level],[x+k+3,y+d+.1,level],[x+k+3,y+d+.1,level+3],[x+k,y+d+.1,level+3]])} fill={lit&&(level+k+shade)%4!==0?"#e4b36c":"#304b64"} opacity=".9"/>);
  for(let k=5;k<d-2;k+=7) windows.push(<polygon key={`b${level}-${k}`} points={poly([[x+w+.1,y+k,level],[x+w+.1,y+k+3,level],[x+w+.1,y+k+3,level+3],[x+w+.1,y+k,level+3]])} fill={lit&&(level+k+shade)%3!==0?"#81b8d4":"#293f57"} opacity=".85"/>);
 }
 return <g><polygon points={left} fill="#23394e" stroke="#3a5369" strokeWidth=".6"/><polygon points={right} fill="#172b40" stroke="#34485c" strokeWidth=".6"/>{windows}<polygon points={roof} fill="#42586b" stroke="#65788a" strokeWidth=".7"/><polygon points={poly([[x+4,y+4,h+1],[x+w-4,y+4,h+1],[x+w-4,y+d-4,h+1],[x+4,y+d-4,h+1]])} fill="#314659"/></g>
}
const buildings=Array.from({length:36},(_,i)=>{const x=(i%6)*53+9,y=Math.floor(i/6)*48+8;return {x,y,w:27+(i*7%12),d:24+(i*3%11),h:20+(i*17%49)+(i===8||i===15?36:0),i}}).sort((a,b)=>(a.x+a.y)-(b.x+b.y));
export function CityMap({selected,select,values,tick,paused,expanded,extra,readOnly=false}:{selected:SystemId;select:(id:SystemId)=>void;values:Values;tick:number;paused:boolean;expanded:boolean;extra?:{name:string;color:string;index:number;percent:number};readOnly?:boolean}){
 const [layers,setLayers]=useState(true);
 const [showLayers,setShowLayers]=useState(false);
 const [labels,setLabels]=useState(true);
 const routes:Record<SystemId,string>={
  water:"M689 245 L590 294 502 251 414 294 325 250 236 294 M502 251 L414 208 325 250",
  light:"M164 252 418 126 668 250 420 380 164 252 M420 380 420 220 540 160",
  power:"M260 340 350 296 438 338 526 295 614 338 M350 296 440 253 350 210",
  traffic:"M164 252 420 380 700 240 M240 214 494 340 M330 170 580 294",
  waste:"M530 180 440 224 352 267 264 310 M440 224 528 267 616 224",
  air:"M345 140 430 182 518 225 606 268 M430 182 342 225 254 268"
 };
 return <section className={`city-map-panel ${expanded?"map-expanded":""}`}>
  <div className="map-heading"><div><div className="city-kicker">DIGITAL TWIN / 01</div><h2>City overview</h2></div><div className="map-tools"><button onClick={()=>setShowLayers(!showLayers)} aria-expanded={showLayers}><Icon id="layers" size={15}/> Layers</button></div></div>
  {showLayers&&<div className="layer-menu"><label><input type="checkbox" checked={layers} onChange={e=>setLayers(e.target.checked)}/> Network flow</label><label><input type="checkbox" checked={labels} onChange={e=>setLabels(e.target.checked)}/> Sensor labels</label></div>}
  <div className="map-art">
  <svg viewBox="0 0 840 470" role="img" aria-label="Interactive isometric simulation of the city">
   <defs>
    <pattern id="citygrid" width="24" height="24" patternUnits="userSpaceOnUse"><path d="M24 0H0V24" fill="none" stroke="#294054" strokeWidth=".6"/></pattern>
    <radialGradient id="mapglow"><stop stopColor="#203b50"/><stop offset="1" stopColor="#0b1828"/></radialGradient>
    <linearGradient id="river" x2="1" y2="1"><stop stopColor="#174660"/><stop offset="1" stopColor="#11607c"/></linearGradient>
    <filter id="glow"><feGaussianBlur stdDeviation="3"/></filter>
   </defs>
   <rect width="840" height="470" fill="url(#mapglow)"/><rect width="840" height="470" fill="url(#citygrid)" opacity=".6"/>
   <path d="M65 238 414 65 788 249 432 430Z" fill="#142b3b" stroke="#3a5668"/>
   <path d="M65 238 432 420 432 430 65 248Z" fill="#1e3444"/><path d="m432 420 356-181v10L432 430Z" fill="#102333"/>
   <path d="M610 161 783 246 686 296 514 209Z" fill="url(#river)" stroke="#287491"/>
   {Array.from({length:9},(_,i)=><path key={i} d={`M${550+i*19} ${211+i*9}l25 -12`} stroke="#56a1bb" opacity=".35"/>)}
   {Array.from({length:7},(_,i)=><g key={i}><polyline points={poly([[i*53,0],[i*53,288]])} stroke="#263c50" strokeWidth="10" fill="none"/><polyline points={poly([[0,i*48],[318,i*48]])} stroke="#263c50" strokeWidth="10" fill="none"/><polyline points={poly([[i*53,0],[i*53,288]])} stroke="#617185" strokeWidth=".8" strokeDasharray="3 5" fill="none"/><polyline points={poly([[0,i*48],[318,i*48]])} stroke="#617185" strokeWidth=".8" strokeDasharray="3 5" fill="none"/></g>)}
   {buildings.map(b=><g key={b.i}>{b.i%9===0?<><polygon points={poly([[b.x,b.y],[b.x+b.w,b.y],[b.x+b.w,b.y+b.d],[b.x,b.y+b.d]])} fill="#214d49"/>{[0,1,2].map(j=>{const [x,y]=project(b.x+6+j*8,b.y+12);return <g key={j}><path d={`M${x} ${y}v-10`} stroke="#55736b" strokeWidth="2"/><circle cx={x} cy={y-12} r="6" fill="#34705c" stroke="#508674"/></g>})}</>:block(b.x,b.y,b.w,b.d,b.h,b.i,values.light>20)}</g>)}
   <g><polygon points="655,240 700,218 733,234 689,257" fill="#325b70" stroke="#5f8b9b"/><path d="M655 240v16l34 17 44-22v-17l-44 23Z" fill="#244258"/><ellipse cx="689" cy="237" rx="18" ry="8" fill="#2f91b4" stroke="#66c5e0"/></g>
   {layers&&<g fill="none" stroke={extra?.color??systems.find(s=>s.id===selected)!.color} strokeWidth={1.4+(extra?.percent??values[selected])/65} opacity={.35+(extra?.percent??values[selected])/160}><path d={extra?"M164 252 418 126 668 250 420 380 164 252":routes[selected]} strokeDasharray="6 6" className={paused?"":"flow-dash"}/></g>}
   {Array.from({length:15},(_,i)=>{const [x,y]=project((i%5)*53+3,Math.floor(i/5)*90+4);return <g key={i}><circle cx={x} cy={y} r={values.light/12} fill="#ffbf59" opacity=".35" filter="url(#glow)"/><circle cx={x} cy={y} r="1.9" fill={values.light>15?"#ffd388":"#687887"}/></g>})}
   {systems.map((s,i)=>{const [x,y]=s.node;const active=!extra&&s.id===selected;return <g key={s.id} role={readOnly?undefined:"button"} tabIndex={readOnly?undefined:0} aria-label={s.name} onClick={readOnly?undefined:()=>select(s.id)} onKeyDown={readOnly?undefined:e=>{if(e.key==="Enter"||e.key===" "){e.preventDefault();select(s.id)}}} className={readOnly?"":"sensor-pin"}>
    {active&&<circle cx={x} cy={y} r="17" fill={s.color} opacity=".16"/>}<circle cx={x} cy={y} r={active?9:6} fill="#102333" stroke={s.color} strokeWidth="2"/><circle cx={x} cy={y} r="3" fill={s.color}/>
    {labels&&active&&<g><rect x={x-57} y={y-37} width="114" height="23" rx="5" fill="#102334" stroke={s.color}/><text x={x} y={y-22} textAnchor="middle" fill={s.color} fontSize="11" fontWeight="600">{s.name}</text></g>}
   </g>})}
   {extra&&(()=>{const x=270+(extra.index%4)*65,y=185+Math.floor(extra.index/4)*48;return <g><circle cx={x} cy={y} r="17" fill={extra.color} opacity=".2"/><circle cx={x} cy={y} r="8" fill="#102333" stroke={extra.color} strokeWidth="2"/><rect x={x-65} y={y-37} width="130" height="23" rx="5" fill="#102334" stroke={extra.color}/><text x={x} y={y-22} textAnchor="middle" fill={extra.color} fontSize="10">{extra.name}</text></g>})()}
  </svg>
  <div className="map-compass">N <span>↑</span></div><div className="map-scale">━━━ 100 m</div>
  </div>
  <div className="map-footer"><span><i className="city-live"/> {paused?"Simulation paused":"Simulation running"}</span><span>Cycle {String(tick).padStart(4,"0")} · 6 zones</span></div>
 </section>
}
export function Trend({history,color}:{history:number[];color:string}){
 const min=Math.min(...history)-3,max=Math.max(...history)+3;
 const points=history.map((n,i)=>[40+i* (580/Math.max(1,history.length-1)),124-(n-min)/(max-min)*100]);
 const line=points.map(p=>p.join(",")).join(" ");
 return <svg className="trend-svg" viewBox="0 0 640 150" preserveAspectRatio="none" aria-label="Recent sensor readings">
  <defs><linearGradient id="trendfill" x2="0" y2="1"><stop stopColor={color} stopOpacity=".28"/><stop offset="1" stopColor={color} stopOpacity="0"/></linearGradient></defs>
  {[24,57,90,124].map((y,i)=><g key={y}><path d={`M40 ${y}H620`} stroke="#293c50" strokeDasharray="3 4"/><text x="2" y={y+4} fill="#8293a8" fontSize="11">{(max-(max-min)*i/3).toFixed(0)}</text></g>)}
  <polygon points={`40,124 ${line} 620,124`} fill="url(#trendfill)"/><polyline points={line} stroke={color} strokeWidth="2.5" fill="none" strokeLinejoin="round"/>
  {["Earlier","Recent","Now"].map((s,i)=><text key={s} x={40+i*290} y="145" textAnchor={i===2?"end":"start"} fill="#8293a8" fontSize="11">{s}</text>)}
 </svg>
}
function reading(id:SystemId,v:Values,t:number){
 const jitter=Math.sin(t*1.7+systems.findIndex(s=>s.id===id))*1.4;
 const n=v[id];
 switch(id){
 case "water": return {main:Math.max(0,n*3.4+jitter),secondary:Math.max(0,n*.052+jitter*.08)};
 case "light": return {main:clamp(n+jitter*.3,0,100),secondary:n*.48+jitter*.2};
 case "power": return {main:n*1.8+jitter,secondary:50+(n-78)*.012+jitter*.015};
 case "traffic": return {main:n+jitter*.15,secondary:clamp(42-Math.abs(n-42)*.45+jitter,0,60)};
 case "waste": return {main:clamp(n+jitter,0,100),secondary:clamp(85-n*.65+jitter,0,100)};
 case "air": return {main:clamp(n+jitter,0,100),secondary:clamp(135-n*.95+jitter,0,300)};
 }
}
const zones=["Central","North","Riverside","Industrial"];
function zoneReading(id:SystemId,v:Values,t:number,zone:number){
 const index=systems.findIndex(s=>s.id===id);
 const offset=(zone-1.5)*.8+Math.sin(t*.73+zone*2+index)*.6;
 const r=reading(id,v,t);
 return {main:Math.max(0,r.main+offset),secondary:Math.max(0,r.secondary+offset*.04)};
}
export default function CitySimulation(){
 const [selected,setSelected]=useState<SystemId>("water");
 const [values,setValues]=useState<Values>(initial);
 const [observed,setObserved]=useState<Values>(initial);
 const [tick,setTick]=useState(0),[paused,setPaused]=useState(false);
 const [mode,setMode]=useState<"manual"|"ai">("manual");
 const [history,setHistory]=useState<Record<SystemId,number[]>>(()=>Object.fromEntries(systems.map(s=>[s.id,Array.from({length:24},(_,i)=>reading(s.id,initial,i).main)])) as Record<SystemId,number[]>);
 const [events,setEvents]=useState<string[]>(["City simulation initialized"]);
 const [local,setLocal]=useState(false),[endpoint,setEndpoint]=useState("http://localhost:1234/v1"),[model,setModel]=useState("local-model"),[aiStatus,setAiStatus]=useState("Local model not connected"),[busy,setBusy]=useState(false);
 const [settings,setSettings]=useState(false),[expanded,setExpanded]=useState(false);
 const [speed,setSpeed]=useState(2);
 const [proposal,setProposal]=useState("");
 const requestVersion=useRef(0);
 const system=systems.find(s=>s.id===selected)!;
 const current=reading(selected,observed,tick);
 const log=(s:string)=>setEvents(e=>[s,...e].slice(0,8));
 useEffect(()=>{if(paused)return;const timer=setInterval(()=>setTick(t=>t+1),speed*1000);return()=>clearInterval(timer)},[paused,speed]);
 useEffect(()=>{if(tick===0)return;
  // Sensors approach their setpoints over several cycles. Electricity
  // availability also limits the water pumps in this virtual district.
  const nextObserved=Object.fromEntries(systems.map((s,i)=>{
   const target=s.id==="water"?values.water*Math.min(1,values.power/55):values[s.id];
   const lag=observed[s.id]+(target-observed[s.id])*(.22+i*.025);
   return [s.id,clamp(lag,0,s.max)];
  })) as Values;
  setObserved(nextObserved);
  setHistory(h=>Object.fromEntries(systems.map(s=>[s.id,[...h[s.id].slice(-59),reading(s.id,nextObserved,tick).main]])) as Record<SystemId,number[]>);
  if(mode==="ai"&&!local&&tick%4===0){
   setValues(v=>{const next={...v};systems.forEach(s=>{const demand=s.base+Math.sin(tick/9+systems.indexOf(s))*(s.max*.09);next[s.id]=Math.round(clamp(v[s.id]+clamp(demand-v[s.id],-3,3),0,s.max))});return next});
   setEvents(e=>["AI controller adjusted city targets",...e].slice(0,8));
  }
 },[tick]);
 function change(n:number){setValues(v=>({...v,[selected]:n}));log(`${system.name}: ${system.control} set to ${n} ${system.unit}`)}
 function switchMode(m:"manual"|"ai"){requestVersion.current++;setMode(m);log(m==="ai"?"AI control enabled":"Manual control enabled")}
 async function consult(){
  const version=++requestVersion.current;
  setBusy(true);setProposal("");
  try{
   const base=endpoint.replace(/\/$/,"");
   const response=await fetch(base+"/chat/completions",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({model,messages:[{role:"system",content:'You control a fictional city simulation. Return only JSON with keys "targets" (object with water, light, power, traffic, waste, air numeric values) and "reason" (short string). Values range 0 to 100 except traffic 0 to 90.'},{role:"user",content:JSON.stringify({settings:values,readings:Object.fromEntries(systems.map(s=>[s.id,reading(s.id,values,tick)]))})}],temperature:0.2}) ,signal:AbortSignal.timeout(20000)});
   if(!response.ok)throw Error("Model request failed");
   const data=await response.json();const content=String(data.choices?.[0]?.message?.content??"");
   const parsed=JSON.parse(content.replace(/^```(?:json)?\s*|\s*```$/g,"").trim());
   if(!parsed.targets||!systems.every(s=>typeof parsed.targets[s.id]==="number"&&Number.isFinite(parsed.targets[s.id])))throw Error("Invalid model response");
   const next=Object.fromEntries(systems.map(s=>[s.id,Math.round(clamp(parsed.targets[s.id],0,s.max))])) as Values;
   if(version!==requestVersion.current)return;
   setValues(next);setProposal(String(parsed.reason??"Local model targets applied"));setAiStatus("Local model connected");log("Local AI targets applied");
  }catch{setAiStatus("Local model unavailable or invalid response");setProposal("Check the model name, endpoint and browser access. Built-in control remains available.");setLocal(false)}
  finally{setBusy(false)}
 }
 useEffect(()=>{if(mode==="ai"&&local&&!paused&&tick>0&&tick%8===0&&!busy)void consult()},[tick]);
 const health=Math.round(100-systems.reduce((sum,s)=>sum+Math.abs(values[s.id]-s.base)/s.max*12,0));
 return <div className="city-app">
  <aside className="city-sidebar"><div className="city-brand"><div className="city-logo"><Icon id="city" size={25}/></div><div><b>AEGIS</b><small>City operations</small></div></div>
   <div className="side-caption">WORKSPACE</div>
   <button className="side-main active" onClick={()=>{setSelected("water");setExpanded(false)}}><Icon id="city"/> City simulator</button>
   <div className="side-caption">DEPARTMENTS</div>
   <nav>{systems.map(s=><button key={s.id} className={selected===s.id?"dept-active":""} onClick={()=>{setSelected(s.id);setExpanded(false)}}><span className="dept-symbol" style={{color:s.color}}>{s.icon}</span>{s.name}<i style={{background:s.color}}/></button>)}</nav>
   <div className="side-bottom"><div className="side-caption">SIMULATION ENVIRONMENT</div><div className="side-online"><i className="city-live"/> Local simulation</div><small>Isolated virtual city</small></div>
  </aside>
  <main className="city-main">
   <header className="city-top"><div className="city-breadcrumb">Operations <span>/</span> <b>City simulator</b></div><div className="city-top-actions"><span className="city-online"><i className="city-live"/> SIMULATION {paused?"PAUSED":"LIVE"}</span><button onClick={()=>setPaused(!paused)}><Icon id={paused?"play":"pause"} size={15}/>{paused?"Resume":"Pause"}</button></div></header>
   <div className="city-body">
    <div className="city-title"><div><div className="city-kicker">VIRTUAL OPERATIONS / DISTRICT 01</div><h1>City control center</h1><p>Monitor the virtual city and manage its live infrastructure.</p></div><button className="city-icon-button" onClick={()=>setSettings(true)} aria-label="Simulation settings"><Icon id="settings"/></button></div>
    <div className="city-stats">
     {[["City health",health+"/100","Composite score"],["Active systems","6 / 6","Departments online"],["Sensor nodes","24","Simulated telemetry"],["Control mode",mode==="manual"?"Manual":"AI","Controller active"]].map(([label,value,sub],i)=><div className="city-stat" key={label}><div className="stat-top"><span>{label}</span><Icon id={["pulse","layers","drop","spark"][i]} size={17}/></div><strong>{value}</strong><small>{sub}</small></div>)}
    </div>
    <div className="city-workspace">
     <CityMap selected={selected} select={setSelected} values={values} tick={tick} paused={paused} expanded={expanded}/>
     <section className="city-control">
      <div className="control-heading"><div className="city-kicker">DEPARTMENT CONTROL</div><h2><span style={{color:system.color}}>{system.icon}</span> {system.name}</h2></div>
      <div className="dept-select"><label htmlFor="department">Department</label><select id="department" value={selected} onChange={e=>setSelected(e.target.value as SystemId)}>{systems.map(s=><option key={s.id} value={s.id}>{s.name}</option>)}</select></div>
      <div className="control-divider"/>
      <div className="control-label">Control mode</div><div className="city-segment"><button className={mode==="manual"?"chosen":""} onClick={()=>switchMode("manual")}><Icon id="sliders" size={15}/> Manual</button><button className={mode==="ai"?"chosen":""} onClick={()=>switchMode("ai")}><Icon id="spark" size={15}/> AI mode</button></div>
      {mode==="manual"?<div className="slider-control"><div><label htmlFor="target">{system.control}</label><b style={{color:system.color}}>{values[selected]} {system.unit}</b></div><input id="target" type="range" min="0" max={system.max} value={values[selected]} onChange={e=>change(Number(e.target.value))} style={{accentColor:system.color}}/><div className="range-ends"><span>0</span><span>{system.max} {system.unit}</span></div></div>:<div className="ai-control-note"><Icon id="spark" size={17}/><div><b>{local?"Local model control":"Adaptive controller"}</b><small>{local?"Model updates every 8 cycles":"Targets adjust every 4 cycles"}</small></div></div>}
      <div className="control-divider"/>
      <div className="control-label">Live sensor readings <i className="city-live"/></div>
      <div className="reading-grid"><div><small>{system.metric}</small><strong>{current.main.toFixed(1)}</strong><span>{selected==="water"?"ML/day":selected==="power"?"MW":selected==="traffic"?"s":"%"}</span></div><div><small>{system.secondary}</small><strong>{current.secondary.toFixed(selected==="power"?2:1)}</strong><span>{system.secondaryUnit}</span></div></div>
     </section>
     <section className="city-trend"><div className="trend-head"><div><div className="city-kicker">SENSOR TELEMETRY</div><h2>{system.metric} trend</h2></div><span className="trend-live"><i className="city-live"/> Live</span></div><Trend history={history[selected]} color={system.color}/></section>
     <section className="city-events"><div className="city-kicker">ACTIVITY</div><h2>Recent changes</h2><div className="event-list">{events.slice(0,3).map((e,i)=><div key={i}><i/><span>{e}</span></div>)}</div></section>
     <section className="city-sensors"><div className="city-kicker">DISTRIBUTED TELEMETRY</div><h2>{system.name} sensors</h2><div className="sensor-table">{zones.map((zone,i)=>{const r=zoneReading(selected,observed,tick,i);return <div key={zone}><span><i className="city-live"/> {zone}</span><b>{r.main.toFixed(1)} <small>{selected==="water"?"ML/day":selected==="power"?"MW":selected==="traffic"?"s":"%"}</small></b><small>Node {String(i+1).padStart(2,"0")}</small></div>})}</div></section>
    </div>
   </div>
  </main>
  {settings&&<div className="city-modal-bg" onMouseDown={e=>e.target===e.currentTarget&&setSettings(false)}><section className="city-modal" role="dialog" aria-modal="true" aria-label="Simulation settings"><div className="trend-head"><h2>Simulation settings</h2><button onClick={()=>setSettings(false)}>Close</button></div>
   <label>Sensor refresh interval<select value={speed} onChange={e=>setSpeed(Number(e.target.value))}><option value={1}>1 second</option><option value={2}>2 seconds</option><option value={5}>5 seconds</option></select></label>
   <div className="control-divider"/><h3>Local AI · LM Studio</h3><p>Start the local model server in LM Studio and enter its OpenAI-compatible base URL and model name.</p>
   <label>Base URL<input value={endpoint} onChange={e=>setEndpoint(e.target.value)}/></label><label>Model name<input value={model} onChange={e=>setModel(e.target.value)}/></label>
   <label className="local-check"><input type="checkbox" checked={local} onChange={e=>setLocal(e.target.checked)}/> Use local model in AI mode</label>
   <button disabled={busy} onClick={()=>void consult()}>{busy?"Connecting…":"Test model and apply targets"}</button><small>{aiStatus}</small>{proposal&&<p>{proposal}</p>}
   <div className="control-divider"/><button onClick={()=>{requestVersion.current++;setValues(initial);setObserved(initial);setMode("manual");setTick(0);setHistory(Object.fromEntries(systems.map(s=>[s.id,Array.from({length:24},(_,i)=>reading(s.id,initial,i).main)])) as Record<SystemId,number[]>);log("Simulation settings reset");setSettings(false)}}><Icon id="reset" size={15}/> Reset simulation</button>
  </section></div>}
 </div>
}
