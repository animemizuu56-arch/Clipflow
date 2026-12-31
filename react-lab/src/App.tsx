import { useLayoutEffect, useMemo, useState } from "react";
import { sendEffectStack } from "./bridge";

type Param = { id: string; label: string; min: number; max: number; step: number; value: number };
type Definition = { id: string; name: string; category: string; detail: string; accent: string; params: Omit<Param,"value">[]; defaults: number[] };
type Layer = { id: string; type: string; enabled: boolean; params: Record<string,number>; start: number; end: number | null; keyframes: { time: number; values: Record<string,number> }[] };

const catalog: Definition[] = [
 {id:"blur",name:"Blur",category:"Blur & Focus",detail:"Melembutkan detail gambar untuk menciptakan fokus.",accent:"#9bb8ff",params:[{id:"radius",label:"Radius",min:0,max:40,step:1},{id:"quality",label:"Kualitas",min:1,max:3,step:1}],defaults:[12,2]},
 {id:"glow",name:"Glow",category:"Light",detail:"Cahaya lembut pada area terang.",accent:"#f5c778",params:[{id:"intensity",label:"Intensitas",min:0,max:1,step:.01},{id:"radius",label:"Radius",min:0,max:40,step:1},{id:"threshold",label:"Ambang",min:0,max:1,step:.01}],defaults:[.5,18,.65]},
 {id:"shake",name:"Shake",category:"Motion",detail:"Getaran kamera yang dapat dianimasikan.",accent:"#b59aff",params:[{id:"intensity",label:"Intensitas",min:0,max:1,step:.01},{id:"frequency",label:"Frekuensi",min:1,max:30,step:1},{id:"rotation",label:"Rotasi",min:0,max:20,step:.1}],defaults:[.35,12,4]},
 {id:"glitch",name:"Glitch",category:"Stylize",detail:"Distorsi digital dengan pemisahan kanal warna.",accent:"#7bd8df",params:[{id:"strength",label:"Kekuatan",min:0,max:1,step:.01},{id:"speed",label:"Kecepatan",min:0,max:20,step:.5},{id:"rgbOffset",label:"RGB Offset",min:0,max:30,step:1}],defaults:[.4,8,8]},
 {id:"motion_blur",name:"Motion Blur",category:"Blur & Focus",detail:"Jejak gerak untuk gerakan yang cepat.",accent:"#8fc9d8",params:[{id:"intensity",label:"Intensitas",min:0,max:1,step:.01},{id:"samples",label:"Sampel",min:2,max:16,step:1}],defaults:[.4,8]},
 {id:"rgb_split",name:"RGB Split",category:"Stylize",detail:"Memisahkan kanal merah, hijau, dan biru.",accent:"#e79acb",params:[{id:"distance",label:"Jarak",min:0,max:30,step:1},{id:"angle",label:"Sudut",min:0,max:360,step:1}],defaults:[8,0]},
 {id:"vignette",name:"Vignette",category:"Light",detail:"Menggelapkan tepi bingkai secara halus.",accent:"#d69acb",params:[{id:"strength",label:"Kekuatan",min:0,max:1,step:.01},{id:"size",label:"Ukuran",min:0,max:1,step:.01},{id:"feather",label:"Feather",min:0,max:1,step:.01}],defaults:[.45,.65,.7]},
 {id:"pixelate",name:"Pixelate",category:"Stylize",detail:"Membuat tampilan piksel kotak.",accent:"#9ed6a2",params:[{id:"blockSize",label:"Ukuran piksel",min:2,max:64,step:1}],defaults:[12]},
];
const categories = ["All","Light","Motion","Blur & Focus","Stylize"];
const makeLayer = (d:Definition):Layer => ({id:crypto.randomUUID(),type:d.id,enabled:true,start:0,end:null,keyframes:[],params:Object.fromEntries(d.params.map((p,i)=>[p.id,d.defaults[i]]))});

export default function App(){
 const [active,setActive]=useState("All");
 const [selected,setSelected]=useState("glow");
 const [layers,setLayers]=useState<Layer[]>([]);
 const [selectedLayer,setSelectedLayer]=useState<string|null>(null);
 const [sent,setSent]=useState("Menyiapkan koneksi Android…");
 const [currentTime,setCurrentTime]=useState(0);
 useLayoutEffect(()=>{ window.ClipFlowReact={setInitialEffects:(nativeLayers: any[], time:number)=>{const next:Layer[]=nativeLayers.map((layer)=>({id:layer.id,type:layer.type,enabled:layer.enabled!==false,start:Number(layer.start??0),end:layer.end==null?null:Number(layer.end),params:layer.parameters??{},keyframes:layer.keyframes??[]}));setLayers(next);setSelectedLayer(next[0]?.id??null);setCurrentTime(Number(time??0));setSent("Stack disinkronkan dari klip Android");}};return()=>{delete window.ClipFlowReact;};},[]);
 const list=useMemo(()=>catalog.filter(e=>active==="All"||e.category===active),[active]);
 const current=catalog.find(e=>e.id===selected)!;
 const editing=layers.find(l=>l.id===selectedLayer);
 const editingDefinition=editing?catalog.find(e=>e.id===editing.type):undefined;
 const update=(next:Layer[])=>{setLayers(next);const connected=sendEffectStack(next);setSent(connected?"Terkirim ke ClipFlow Android":"Mode browser: Android belum terhubung");};
 const add=()=>{const d=catalog.find(e=>e.id===selected)!;const layer=makeLayer(d);update([...layers,layer]);setSelectedLayer(layer.id);};
 const changeParam=(key:string,value:number)=>{if(!editing)return;update(layers.map(l=>l.id===editing.id?{...l,params:{...l.params,[key]:value}}:l));};
 const move=(id:string,delta:number)=>{const i=layers.findIndex(l=>l.id===id),j=i+delta;if(j<0||j>=layers.length)return;const next=[...layers];[next[i],next[j]]=[next[j],next[i]];update(next);};
 const previewClass=editing?.type??selected;
 return <main className="shell">
  <header><div className="brand"><span className="mark">C</span><div><b>CLIPFLOW</b><small>CREATIVE LAB / EFFECT STUDIO</small></div></div><span className="tag">REACT MODULE</span></header>
  <section className="intro"><p className="eyebrow">EFFECT STUDIO</p><h1>Shape your <em>visual style.</em></h1><p className="sub">Pilih efek, atur parameternya, lalu susun beberapa efek dalam satu stack.</p></section>
  <nav className="filters">{categories.map(c=><button className={active===c?"active":""} onClick={()=>setActive(c)} key={c}>{c}</button>)}</nav>
  <section className="layout">
   <div className="catalog"><div className="section-head"><h2>Effect Library</h2><span>{list.length} efek</span></div><div className="grid">{list.map(e=><button key={e.id} className={selected===e.id?"effect selected":"effect"} onClick={()=>setSelected(e.id)}>
    <div className={"art art-"+e.id} style={{"--accent":e.accent} as React.CSSProperties}><span className="orb"/><span className="orb second"/><span className="cross">✳</span></div><div className="effect-meta"><span>{e.category}</span><b>{e.name}</b><small>{e.detail}</small></div>
   </button>)}</div></div>
   <aside className="inspector"><p className="eyebrow">LIVE CONFIGURATION</p><div className={"preview preview-"+previewClass} style={{"--accent":editingDefinition?catalog.find(e=>e.id===editing?.type)!.accent:current.accent} as React.CSSProperties}><span className="preview-orb"/><span className="preview-grid"/></div>
    <h2>{editingDefinition?editingDefinition.name:current.name}</h2><p>{editingDefinition?editingDefinition.detail:current.detail}</p>
    {editing&&editingDefinition?<div className="params">{editingDefinition.params.map(p=><label className="param" key={p.id}><span>{p.label}<b>{Number(editing.params[p.id]).toFixed(p.step<1?2:0)}</b></span><input aria-label={p.label} type="range" min={p.min} max={p.max} step={p.step} value={editing.params[p.id]} onChange={e=>changeParam(p.id,+e.target.value)}/></label>)}</div>:<p className="hint">Pilih efek lalu tekan “Tambah ke stack” untuk mulai mengatur parameternya.</p>}
    {editing?.type==="shake"&&<div className="keyframes"><div className="keyframe-head"><span>KEYFRAME / PLAYHEAD {currentTime.toFixed(2)}s</span><b>{editing.keyframes.length} titik</b></div><button className="keyframe-add" onClick={()=>{const frame={time:currentTime,values:{...editing.params}};update(layers.map(l=>l.id===editing.id?{...l,keyframes:[...l.keyframes.filter(k=>Math.abs(k.time-currentTime)>.05),frame].sort((a,b)=>a.time-b.time)}:l))}}>Tambah keyframe di playhead</button>{editing.keyframes.length>0&&<div className="keyframe-list">{editing.keyframes.map(k=><button key={k.time} onClick={()=>update(layers.map(l=>l.id===editing.id?{...l,keyframes:l.keyframes.filter(frame=>frame.time!==k.time)}:l))}>◆ {k.time.toFixed(2)}s ×</button>)}</div>}</div>}
    <button className="primary" onClick={add}>Tambah ke stack <span>＋</span></button>
    <small className="notice">Preview kartu adalah ilustrasi UI. Saat ini Android merender Blur dan Shake; efek lain tersimpan tetapi renderer-nya belum selesai.</small>
   </aside>
  </section>
  <section className="stack"><div className="section-head"><div><p className="eyebrow">CLIP EFFECTS</p><h2>Effect Stack <span>{layers.length}</span></h2></div><small>{sent}</small></div>
   {layers.length===0?<div className="empty">Belum ada efek. Tambahkan efek dari Effect Library.</div>:<div className="layer-list">{layers.map((layer,index)=>{const d=catalog.find(e=>e.id===layer.type)!;return <div className={selectedLayer===layer.id?"layer active-layer":"layer"} key={layer.id}>
    <button className="layer-main" onClick={()=>{setSelectedLayer(layer.id);setSelected(layer.type)}}><span className="layer-index">{String(index+1).padStart(2,"0")}</span><span><b>{d.name}</b><small>{d.category}</small></span></button>
    <button className={layer.enabled?"toggle on":"toggle"} onClick={()=>update(layers.map(l=>l.id===layer.id?{...l,enabled:!l.enabled}:l))}>{layer.enabled?"ON":"OFF"}</button>
    <button className="mini" aria-label="Naikkan" onClick={()=>move(layer.id,-1)}>↑</button><button className="mini" aria-label="Turunkan" onClick={()=>move(layer.id,1)}>↓</button>
    <button className="mini remove" aria-label="Hapus efek" onClick={()=>{const next=layers.filter(l=>l.id!==layer.id);update(next);if(selectedLayer===layer.id)setSelectedLayer(null)}}>×</button>
   </div>})}</div>}
  </section>
  <footer><span>CLIPFLOW / EFFECT STUDIO</span><span>ANDROID CORE REMAINS NATIVE</span></footer>
 </main>
}