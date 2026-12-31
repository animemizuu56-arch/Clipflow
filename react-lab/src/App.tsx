import { useMemo, useState } from "react";
type Effect = { id: string; name: string; category: string; detail: string; color: string; };
const effects: Effect[] = [
 {id:"glow",name:"Soft Glow",category:"Light",detail:"Cahaya lembut untuk highlight dan suasana dreamy.",color:"#f5c778"},
 {id:"rgb",name:"RGB Split",category:"Distortion",detail:"Pemisahan kanal warna untuk aksen glitch.",color:"#7bd8df"},
 {id:"shake",name:"Camera Shake",category:"Motion",detail:"Getaran kamera dengan kontrol intensitas.",color:"#b59aff"},
 {id:"blur",name:"Gaussian Blur",category:"Focus",detail:"Mengatur kelembutan dan fokus gambar.",color:"#9bb8ff"},
 {id:"vignette",name:"Vignette",category:"Light",detail:"Menggelapkan tepi frame secara halus.",color:"#d69acb"},
 {id:"pixel",name:"Pixelate",category:"Stylize",detail:"Membuat tampilan blok piksel artistik.",color:"#9ed6a2"},
];
const categories = ["All","Light","Motion","Focus","Distortion","Stylize"];
export default function App(){
 const [active,setActive] = useState("All");
 const [selected,setSelected] = useState("glow");
 const [strength,setStrength] = useState(65);
 const list = useMemo(()=>effects.filter(e=>active==="All"||e.category===active),[active]);
 const current = effects.find(e=>e.id===selected)!;
 return <main className="shell">
  <header><div className="brand"><span className="mark">C</span><div><b>CLIPFLOW</b><small>CREATIVE LAB / REACT MODULE</small></div></div><span className="tag">EXPERIMENTAL</span></header>
  <section className="intro"><p className="eyebrow">EFFECTS GALLERY</p><h1>Find your <em>visual style.</em></h1><p className="sub">Jelajahi efek, pahami karakter visualnya, lalu siapkan preset untuk editor ClipFlow.</p></section>
  <nav className="filters">{categories.map(c=><button className={active===c?"active":""} onClick={()=>setActive(c)} key={c}>{c}</button>)}</nav>
  <section className="layout"><div className="grid">{list.map(e=><button key={e.id} className={selected===e.id?"effect selected":"effect"} onClick={()=>setSelected(e.id)}>
   <div className={"art art-"+e.id} style={{"--accent":e.color} as React.CSSProperties}><span className="orb"/><span className="orb second"/><span className="cross">✳</span></div>
   <div className="effect-meta"><span>{e.category}</span><b>{e.name}</b><small>{e.detail}</small></div>
  </button>)}</div>
  <aside className="inspector"><p className="eyebrow">PRESET PREVIEW</p><div className={"preview preview-"+current.id} style={{"--accent":current.color} as React.CSSProperties}><span className="preview-orb"/><span className="preview-grid"/></div><h2>{current.name}</h2><p>{current.detail}</p><label>Intensity <b>{strength}%</b></label><input type="range" min="0" max="100" value={strength} onChange={e=>setStrength(+e.target.value)}/><button className="primary" onClick={()=>alert("Demo UI: preset akan dihubungkan ke format efek ClipFlow pada tahap integrasi.")}>Add to collection <span>↗</span></button><small className="notice">Preview ini masih visual demo React, belum memproses video atau mengubah renderer Android.</small></aside></section>
  <footer><span>CLIPFLOW / REACT LAB</span><span>ANDROID CORE REMAINS NATIVE</span></footer>
 </main>
}