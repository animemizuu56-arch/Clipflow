// Gerak "liquid": penanda menu yang bisa digeser, kilau mengikuti jari, dan lensa mainan.
const Liquid=(()=>{
  const calm=()=>document.documentElement.dataset.motion==="reduced"||matchMedia("(prefers-reduced-motion: reduce)").matches;
  const clamp=(v,a,b)=>Math.max(a,Math.min(b,v));
  // Pegas sederhana untuk n sumbu; berhenti sendiri saat sudah diam.
  function spring(n,paint,stiffness=260,damping=24){
    const pos=Array(n).fill(0),vel=Array(n).fill(0),goal=Array(n).fill(0);
    let frame=0,last=0;
    function tick(now){
      const dt=Math.min(.032,(now-last)/1000);last=now;
      let moving=false;
      for(let i=0;i<n;i++){
        vel[i]+=((goal[i]-pos[i])*stiffness-vel[i]*damping)*dt;pos[i]+=vel[i]*dt;
        if(Math.abs(goal[i]-pos[i])>.001||Math.abs(vel[i])>.01)moving=true;else{pos[i]=goal[i];vel[i]=0}
      }
      paint(pos,vel);
      frame=moving?requestAnimationFrame(tick):0;
    }
    return {pos,to(...values){values.forEach((v,i)=>goal[i]=v);
      if(calm()){values.forEach((v,i)=>{pos[i]=v;vel[i]=0});paint(pos,vel);return}
      if(!frame){last=performance.now();frame=requestAnimationFrame(tick)}}};
  }

  const bar=document.getElementById("tabbar"),ind=bar.querySelector(".tab-ind"),tabs=[...bar.querySelectorAll(".tab")];
  let pressed=false;
  const dock=spring(2,([x,press],[speed])=>{
    const stretch=Math.min(.35,Math.abs(speed)*.05);
    ind.style.transform=`translateX(${x*100}%) scale(${1+stretch+press*.08},${1-stretch*.45+press*.12})`;
  },320,26);
  const current=()=>{
    if(document.getElementById("sidebar").classList.contains("open"))return tabs.length-1;
    const i=tabs.findIndex(t=>t.dataset.page===currentPage);
    return i<0?tabs.length-1:i;
  };
  const sync=()=>dock.to(current(),pressed?1:0);
  const indexAt=x=>{const r=bar.getBoundingClientRect();return clamp((x-r.left-6)/((r.width-12)/tabs.length)-.5,0,tabs.length-1)};
  let start=null,dragging=false,swallow=false;
  bar.addEventListener("pointerdown",e=>{start=e.clientX;dragging=false;pressed=true;sync()});
  bar.addEventListener("pointermove",e=>{
    if(start===null||(!dragging&&Math.abs(e.clientX-start)<8))return;
    if(!dragging){dragging=true;bar.setPointerCapture(e.pointerId)}
    dock.to(indexAt(e.clientX),1);
  });
  const release=e=>{
    if(start===null)return;
    start=null;pressed=false;
    if(dragging&&e.type==="pointerup"){
      const tab=tabs[Math.round(indexAt(e.clientX))];
      if(tab.dataset.page)setPage(tab.dataset.page);else if(!document.getElementById("sidebar").classList.contains("open"))tab.click();
      swallow=true;setTimeout(()=>swallow=false,60);
    }
    sync();
  };
  bar.addEventListener("pointerup",release);
  bar.addEventListener("pointercancel",release);
  // Klik bawaan setelah menggeser diabaikan.
  bar.addEventListener("click",e=>{if(swallow&&e.isTrusted){e.stopPropagation();e.preventDefault()}},true);

  // Kilau kaca mengikuti sentuhan.
  let lit=null,pending=null;
  const unlight=()=>{lit?.classList.remove("lit");lit=null};
  const light=e=>{
    pending=e;
    requestAnimationFrame(()=>{
      if(!pending)return;
      const {target,clientX,clientY}=pending;pending=null;
      const glass=target.closest?.(".glass");
      if(glass!==lit){unlight();lit=glass;lit?.classList.add("lit")}
      if(!glass)return;
      const r=glass.getBoundingClientRect();
      glass.style.setProperty("--mx",clientX-r.left+"px");glass.style.setProperty("--my",clientY-r.top+"px");
    });
  };
  document.addEventListener("pointerdown",light,{passive:true});
  document.addEventListener("pointermove",light,{passive:true});
  for(const type of ["pointerup","pointercancel"])document.addEventListener(type,e=>{if(e.pointerType!=="mouse")setTimeout(unlight,250)},{passive:true});

  // Lensa di "Atur gaya web": geser, lempar, dan memantul di tepi.
  function playground(root){
    const lens=root?.querySelector(".lens");if(!lens)return;
    const body=spring(2,([x,y],[vx,vy])=>{
      const sx=Math.min(.22,Math.abs(vx)/3500),sy=Math.min(.22,Math.abs(vy)/3500);
      lens.style.transform=`translate(${x}px,${y}px) scale(${1+sx-sy*.6},${1+sy-sx*.6})`;
    },180,13);
    const limit=()=>[(root.clientWidth-lens.offsetWidth)/2,(root.clientHeight-lens.offsetHeight)/2];
    const move=(x,y)=>{const [mx,my]=limit();body.to(clamp(x,-mx,mx),clamp(y,-my,my))};
    let grab=null,trail=[];
    lens.addEventListener("pointerdown",e=>{grab=[e.clientX-body.pos[0],e.clientY-body.pos[1]];trail=[e];lens.setPointerCapture(e.pointerId);lens.classList.add("held")});
    lens.addEventListener("pointermove",e=>{if(!grab)return;trail=[...trail.slice(-3),e];move(e.clientX-grab[0],e.clientY-grab[1])});
    const drop=e=>{
      if(!grab)return;
      const first=trail[0],time=Math.max(16,e.timeStamp-first.timeStamp);
      move(e.clientX-grab[0]+(e.clientX-first.clientX)/time*120,e.clientY-grab[1]+(e.clientY-first.clientY)/time*120);
      grab=null;lens.classList.remove("held");
    };
    lens.addEventListener("pointerup",drop);lens.addEventListener("pointercancel",drop);
    lens.addEventListener("keydown",e=>{
      const d={ArrowLeft:[-30,0],ArrowRight:[30,0],ArrowUp:[0,-30],ArrowDown:[0,30]}[e.key];
      if(d){e.preventDefault();move(body.pos[0]+d[0],body.pos[1]+d[1])}
    });
  }
  return {sync,playground};
})();
