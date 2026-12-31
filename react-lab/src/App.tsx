import { useLayoutEffect, useMemo, useState } from "react";
import { sendEffectStack } from "./bridge";

type Param = { id:string; label:string; min:number; max:number; step:number; value:number };
type Definition = { id:string; name:string; category:string; detail:string; accent:string; params:Omit<Param,"value">[]; defaults:number[]; rendererReady:boolean; animationReady:boolean };
type Keyframe = { time:number; values:Record<string,number> };
type Layer = { id:string; type:string; enabled:boolean; params:Record<string,number>; start:number; end:number|null; keyframes:Keyframe[] };
declare global { interface Window { ClipFlowBridge?: { postMessage:(message:string)=>void; seekTo:(time:number)=>void }; ClipFlowReact?: { setInitialEffects:(layers:any[],time:number,duration:number,projectName:string,clipLabel:string,nativeCatalog:any[])=>void; setPlayhead:(time:number)=>void }; } }

const fallbackCatalog:Definition[] = [
 {id:"blur",name:"Blur",category:"Blur & Focus",detail:"Melembutkan detail gambar untuk menciptakan fokus.",accent:"#91aaff",params:[{id:"radius",label:"Radius",min:0,max:40,step:1},{id:"quality",label:"Kualitas",min:1,max:3,step:1}],defaults:[12,2],rendererReady:true,animationReady:false},
 {id:"glow",name:"Glow",category:"Light",detail:"Cahaya lembut pada area terang.",accent:"#ffc56e",params:[{id:"intensity",label:"Intensitas",min:0,max:1,step:.01},{id:"radius",label:"Radius",min:0,max:40,step:1},{id:"threshold",label:"Ambang",min:0,max:1,step:.01}],defaults:[.5,18,.65],rendererReady:false,animationReady:false},
 {id:"shake",name:"Shake",category:"Motion",detail:"Getaran kamera yang dapat dianimasikan.",accent:"#b69aff",params:[{id:"intensity",label:"Intensitas",min:0,max:1,step:.01},{id:"frequency",label:"Frekuensi",min:1,max:30,step:1},{id:"rotation",label:"Rotasi",min:0,max:20,step:.1}],defaults:[.35,12,4],rendererReady:true,animationReady:true},
 {id:"glitch",name:"Glitch",category:"Stylize",detail:"Distorsi digital dengan pemisahan kanal warna.",accent:"#62dce1",params:[{id:"strength",label:"Kekuatan",min:0,max:1,step:.01},{id:"speed",label:"Kecepatan",min:0,max:20,step:.5},{id:"rgbOffset",label:"RGB Offset",min:0,max:30,step:1}],defaults:[.4,8,8],rendererReady:false,animationReady:false},
 {id:"motion_blur",name:"Motion Blur",category:"Blur & Focus",detail:"Jejak gerak untuk gerakan yang cepat.",accent:"#79c9dc",params:[{id:"intensity",label:"Intensitas",min:0,max:1,step:.01},{id:"samples",label:"Sampel",min:2,max:16,step:1}],defaults:[.4,8],rendererReady:false,animationReady:false},
 {id:"rgb_split",name:"RGB Split",category:"Stylize",detail:"Memisahkan kanal merah, hijau, dan biru.",accent:"#ec8fc6",params:[{id:"distance",label:"Jarak",min:0,max:30,step:1},{id:"angle",label:"Sudut",min:0,max:360,step:1}],defaults:[8,0],rendererReady:false,animationReady:false},
 {id:"vignette",name:"Vignette",category:"Light",detail:"Menggelapkan tepi bingkai secara halus.",accent:"#d59bdf",params:[{id:"strength",label:"Kekuatan",min:0,max:1,step:.01},{id:"size",label:"Ukuran",min:0,max:1,step:.01},{id:"feather",label:"Feather",min:0,max:1,step:.01}],defaults:[.45,.65,.7],rendererReady:false,animationReady:false},
 {id:"pixelate",name:"Pixelate",category:"Stylize",detail:"Membuat tampilan piksel kotak.",accent:"#a3d98c",params:[{id:"blockSize",label:"Ukuran piksel",min:2,max:64,step:1}],defaults:[12],rendererReady:false,animationReady:false},
];
const categories=["All","Light","Motion","Blur & Focus","Stylize"];
const makeId=()=>"fx-"+Date.now().toString(36)+"-"+Math.random().toString(36).slice(2,8);
const makeLayer=(d:Definition,start:number,duration:number):Layer=>({id:makeId(),type:d.id,enabled:true,start,end:Math.max(start,duration),keyframes:[],params:Object.fromEntries(d.params.map((p,i)=>[p.id,d.defaults[i]]))});
const clamp=(n:number,min:number,max:number)=>Math.min(max,Math.max(min,n));
const timeLabel=(n:number)=>Math.floor(n/60)+":"+((n%60).toFixed(2).padStart(5,"0"));
function valuesAt(layer:Layer,time:number){if(time<layer.start||time>(layer.end??Infinity))return layer.params;const frames=[...layer.keyframes].sort((a,b)=>a.time-b.time);if(!frames.length)return layer.params;const before=[...frames].reverse().find(k=>k.time<=time),after=frames.find(k=>k.time>=time);if(!before)return {...layer.params,...frames[0].values};if(!after||after.time===before.time)return {...layer.params,...before.values};const t=clamp((time-before.time)/(after.time-before.time),0,1);const keys=new Set([...Object.keys(layer.params),...Object.keys(before.values),...Object.keys(after.values)]);return Object.fromEntries([...keys].map(k=>{const a=before.values[k]??layer.params[k]??0,b=after.values[k]??a;return [k,a+(b-a)*t]}));}

export default function App(){
 const [active,setActive]=useState("All"),[selected,setSelected]=useState("blur"),[layers,setLayers]=useState<Layer[]>([]),[selectedLayer,setSelectedLayer]=useState<string|null>(null);
 const [sent,setSent]=useState("Menghubungkan ke editor…"),[currentTime,setCurrentTime]=useState(0),[duration,setDuration]=useState(10),[projectName,setProjectName]=useState("Proyek ClipFlow"),[clipLabel,setClipLabel]=useState("Klip aktif"),[catalog,setCatalog]=useState<Definition[]>(fallbackCatalog);
 useLayoutEffect(()=>{window.ClipFlowReact={
  setInitialEffects:(nativeLayers,time,clipDuration,name,label,nativeCatalog)=>{
   const next:Layer[]=nativeLayers.map((l:any)=>({id:String(l.id),type:String(l.type),enabled:l.enabled!==false,start:Number(l.start??0),end:l.end==null?clipDuration:Number(l.end),params:l.parameters??{},keyframes:Array.isArray(l.keyframes)?l.keyframes.map((k:any)=>({time:Number(k.time),values:k.values??{}})):[]}));
   setLayers(next);setSelectedLayer(old=>old&&next.some(l=>l.id===old)?old:(next[0]?.id??null));setCurrentTime(clamp(Number(time??0),0,Math.max(.01,clipDuration)));setDuration(Math.max(.01,Number(clipDuration)||10));setProjectName(name||"Proyek ClipFlow");setClipLabel(label||"Klip aktif");
   if(Array.isArray(nativeCatalog)&&nativeCatalog.length)setCatalog(nativeCatalog as Definition[]);
   setSent("Terhubung · data klip asli ClipFlow");
  },
  setPlayhead:(time)=>setCurrentTime(t=>Math.abs(t-time)>.015?time:t)
 };return()=>{delete window.ClipFlowReact}},[]);
 const list=useMemo(()=>catalog.filter(e=>active==="All"||e.category===active),[active,catalog]);
 const current=catalog.find(e=>e.id===(layers.find(l=>l.id===selectedLayer)?.type??selected))??catalog[0];
 const editing=layers.find(l=>l.id===selectedLayer)??null;
 const definition=editing?catalog.find(e=>e.id===editing.type):undefined;
 const shownValues=editing?valuesAt(editing,currentTime):{};
 const accent=definition?.accent??current?.accent??"#d9f36a";
 const send=(next:Layer[])=>{setLayers(next);setSent(sendEffectStack(next)?"Tersimpan ke proyek ClipFlow":"Mode demo · Android belum terhubung")};
 const updateLayer=(id:string,fn:(l:Layer)=>Layer)=>send(layers.map(l=>l.id===id?fn(l):l));
 const add=()=>{if(!current)return;const layer=makeLayer(current,currentTime,duration);send([...layers,layer]);setSelectedLayer(layer.id)};
 const remove=(id:string)=>{const next=layers.filter(l=>l.id!==id);send(next);if(selectedLayer===id){setSelectedLayer(next[0]?.id??null);if(next[0])setSelected(next[0].type)}};
 const seek=(time:number)=>{const t=clamp(time,0,duration);setCurrentTime(t);window.ClipFlowBridge?.seekTo(t)};
 const addKeyframe=()=>{if(!editing||currentTime<editing.start||currentTime>(editing.end??duration))return;const frame={time:currentTime,values:{...shownValues}};updateLayer(editing.id,l=>({...l,keyframes:[...l.keyframes.filter(k=>Math.abs(k.time-currentTime)>.025),frame].sort((a,b)=>a.time-b.time)}))};
 const deleteKeyframe=(id:string,time:number)=>updateLayer(id,l=>({...l,keyframes:l.keyframes.filter(k=>Math.abs(k.time-time)>.025)}));
 const changeParam=(key:string,value:number)=>{if(!editing||!definition)return;const hasFrames=editing.keyframes.length>0;if(hasFrames){const nextValues={...shownValues,[key]:value};updateLayer(editing.id,l=>({...l,keyframes:[...l.keyframes.filter(k=>Math.abs(k.time-currentTime)>.025),{time:currentTime,values:nextValues}].sort((a,b)=>a.time-b.time)}))}else updateLayer(editing.id,l=>({...l,params:{...l.params,[key]:value}}))};
 const move=(id:string,delta:number)=>{const i=layers.findIndex(l=>l.id===id),j=i+delta;if(i<0||j<0||j>=layers.length)return;const next=[...layers];[next[i],next[j]]=[next[j],next[i]];send(next)};
 const markerPosition=(t:number)=>((clamp((t/duration)*100,0,100))+"%");
 const ruler=[0,.25,.5,.75,1].map(v=>v*duration);
 return <main className="shell">
  <header className="topbar"><div className="brand"><span className="mark">C</span><div><b>CLIPFLOW</b><small>EDITOR / EFFECT STUDIO</small></div></div><div className="connection"><i/> {sent}</div></header>
  <section className="context"><div><span className="eyebrow">PROJECT</span><b>{projectName}</b><small>{clipLabel} · {timeLabel(duration)}</small></div><div className="playhead-readout"><small>PLAYHEAD</small><b>{timeLabel(currentTime)}</b></div></section>
  <nav className="filters">{categories.map(c=><button className={active===c?"active":""} onClick={()=>setActive(c)} key={c}>{c==="All"?"Semua":c}</button>)}</nav>
  <section className="library"><div className="section-head"><div><span className="eyebrow">EFFECT LIBRARY</span><b>Pilih efek</b></div><small>{list.length} efek</small></div><div className="effect-rail">{list.map(e=><button key={e.id} className={"effect-tile "+((layers.find(l=>l.id===selectedLayer)?.type??selected)===e.id?"selected":"")} style={{"--fx":e.accent} as React.CSSProperties} onClick={()=>{setSelected(e.id);setSelectedLayer(null)}}><span className={"effect-glyph glyph-"+e.id}><i/></span><b>{e.name}</b><small>{e.rendererReady?"Renderer aktif":"Siap dikonfigurasi"}</small></button>)}</div></section>
  <section className="workspace">
   <div className="inspector" style={{"--fx":accent} as React.CSSProperties}>
    <div className="inspector-head"><div><span className="eyebrow">SELECTED EFFECT</span><h2>{definition?.name??current?.name??"Pilih efek"}</h2><p>{definition?.detail??current?.detail}</p></div><span className={definition?.rendererReady?"status ready":"status pending"}>{definition?.rendererReady?(definition.animationReady?"RENDER + KEYFRAME":"RENDER AKTIF"):"RENDER MENYUSUL"}</span></div>
    {editing&&definition?<>
     <div className="timing"><label>Mulai <b>{timeLabel(editing.start)}</b><input aria-label="Waktu mulai efek" type="range" min="0" max={duration} step=".01" value={editing.start} onChange={e=>updateLayer(editing.id,l=>({...l,start:Math.min(+e.target.value,l.end??duration)}))}/></label><label>Akhir <b>{timeLabel(editing.end??duration)}</b><input aria-label="Waktu akhir efek" type="range" min={editing.start} max={duration} step=".01" value={editing.end??duration} onChange={e=>updateLayer(editing.id,l=>({...l,end:+e.target.value}))}/></label></div>
     <div className="param-head"><b>Parameter</b><small>{editing.keyframes.length?"Mode animasi · nilai mengikuti playhead":"Nilai dasar"}</small></div>
     <div className="params">{definition.params.map(p=><label className="param" key={p.id}><span>{p.label}<b>{Number(shownValues[p.id]??editing.params[p.id]??p.min).toFixed(p.step<1?2:0)}</b></span><input aria-label={p.label} type="range" min={p.min} max={p.max} step={p.step} value={clamp(Number(shownValues[p.id]??editing.params[p.id]??p.min),p.min,p.max)} onChange={e=>changeParam(p.id,+e.target.value)}/></label>)}</div>
     <div className="keyframe-tools"><div><span className="eyebrow">ANIMATION</span><b>{editing.keyframes.length} keyframe</b></div><button className="key-add" disabled={!editing||currentTime<editing.start||currentTime>(editing.end??duration)} onClick={addKeyframe}>◆ Tambah di playhead</button></div>
     {editing.keyframes.length>0&&!definition.animationReady&&<p className="render-warning">Keyframe tersimpan dan bisa diedit, tetapi renderer animasi untuk efek ini belum aktif.</p>}\n     <div className="keyframe-list">{editing.keyframes.length?editing.keyframes.map(k=><div className={"key-item "+(Math.abs(k.time-currentTime)<.04?"at-playhead":"")} key={editing.id+"-"+k.time}><button className="key-jump" onClick={()=>seek(k.time)}><i style={{"--fx":accent} as React.CSSProperties}/> {timeLabel(k.time)}</button><button className="key-delete" aria-label="Hapus keyframe" onClick={()=>deleteKeyframe(editing.id,k.time)}>Hapus</button></div>):<p className="empty-note">Belum ada titik animasi. Geser playhead, atur parameter, lalu tambahkan keyframe.</p>}</div>
    </>:<p className="empty-note">Pilih efek dari library, lalu tambahkan ke klip untuk mengatur parameter dan animasinya.</p>}
   </div>
   <div className="stack-panel"><div className="section-head"><div><span className="eyebrow">ACTIVE CLIP</span><b>Daftar efek <em>{layers.length}</em></b></div><small>Urutan dari atas ke bawah</small></div>
    {layers.length===0?<div className="empty-stack">Belum ada efek di klip ini.</div>:<div className="stack-list">{layers.map((l,i)=>{const d=catalog.find(e=>e.id===l.type);return <div className={"stack-row "+(selectedLayer===l.id?"chosen":"")} key={l.id} style={{"--fx":d?.accent??"#d9f36a"} as React.CSSProperties}><button className="stack-select" onClick={()=>{setSelectedLayer(l.id);setSelected(l.type)}}><i/><span><b>{d?.name??l.type}</b><small>{l.keyframes.length} keyframe · {l.enabled?"Aktif":"Nonaktif"}</small></span></button><button className={"tiny-toggle "+(l.enabled?"on":"")} onClick={()=>updateLayer(l.id,x=>({...x,enabled:!x.enabled}))}>{l.enabled?"ON":"OFF"}</button><button className="tiny" aria-label="Naikkan efek" onClick={()=>move(l.id,-1)}>↑</button><button className="tiny" aria-label="Turunkan efek" onClick={()=>move(l.id,1)}>↓</button><button className="tiny danger" aria-label="Hapus efek" onClick={()=>remove(l.id)}>×</button></div>})}</div>}
    {current&&<button className="add-effect" onClick={add}>＋ Tambahkan {current.name}</button>}
   </div>
  </section>
  <section className="timeline-panel">
   <div className="section-head"><div><span className="eyebrow">KEYFRAME TIMELINE</span><b>Timeline efek</b></div><small>Ketuk jalur untuk pindah playhead</small></div>
   <div className="ruler">{ruler.map((t,i)=><button key={i} style={{left:markerPosition(t)}} onClick={()=>seek(t)}>{timeLabel(t)}</button>)}</div>
   <div className="effect-lanes">{layers.map((l,i)=>{const d=catalog.find(e=>e.id===l.type);const color=d?.accent??"#d9f36a";return <div className={"effect-lane "+(selectedLayer===l.id?"lane-selected":"")} key={l.id} style={{"--fx":color} as React.CSSProperties}><button className="lane-name" onClick={()=>{setSelectedLayer(l.id);setSelected(l.type)}}>{d?.name??l.type}</button><div className="lane-track" onClick={e=>{const rect=e.currentTarget.getBoundingClientRect();seek(((e.clientX-rect.left)/rect.width)*duration)}}><span className="lane-range" style={{left:markerPosition(l.start),width:Math.max(0,((l.end??duration)-l.start)/duration*100)+"%"}}/>{l.keyframes.map(k=><button key={k.time} className={"diamond "+(Math.abs(k.time-currentTime)<.04?"diamond-current":"")} style={{left:markerPosition(k.time)}} aria-label={"Geser keyframe "+timeLabel(k.time)} onPointerDown={e=>{e.stopPropagation();e.currentTarget.setPointerCapture(e.pointerId)}} onPointerUp={e=>{e.stopPropagation();const rect=e.currentTarget.parentElement?.getBoundingClientRect();if(!rect)return;const nextTime=clamp(((e.clientX-rect.left)/rect.width)*duration,0,duration);updateLayer(l.id,x=>({...x,keyframes:[...x.keyframes.filter(frame=>Math.abs(frame.time-k.time)>.025&&Math.abs(frame.time-nextTime)>.025),{...k,time:nextTime}].sort((a,b)=>a.time-b.time)}));seek(nextTime);setSelectedLayer(l.id);setSelected(l.type)}}/> )}</div><button className="lane-add" aria-label="Tambah keyframe di playhead" onClick={()=>{setSelectedLayer(l.id);setSelected(l.type);if(currentTime>=l.start&&currentTime<=(l.end??duration)){const frame={time:currentTime,values:valuesAt(l,currentTime)};updateLayer(l.id,x=>({...x,keyframes:[...x.keyframes.filter(k=>Math.abs(k.time-currentTime)>.025),frame].sort((a,b)=>a.time-b.time)}))}}}>＋◆</button></div>})}
    {!layers.length&&<div className="empty-stack">Tambahkan efek untuk membuat jalur timeline dan penanda keyframe.</div>}
    <div className="playhead-line" style={{"--playhead-x":markerPosition(currentTime)} as React.CSSProperties}><span/></div>
   </div>
   <div className="scrub"><input aria-label="Geser playhead" type="range" min="0" max={duration} step=".01" value={currentTime} onChange={e=>seek(+e.target.value)}/><span>{timeLabel(currentTime)} / {timeLabel(duration)}</span></div>
  </section>
  <footer><span>CLIPFLOW · EFFECT STUDIO</span><span>{sent}</span></footer>
 </main>;
}
