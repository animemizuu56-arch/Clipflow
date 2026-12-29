// Halaman Auto Video Editor: antrean, status, pratinjau, dan riwayat.
const VideoEditor=(()=>{
  const DEFAULTS={preset:"vlog",ratio:"9:16",resolution:720,fit:"crop",cutSilence:true,target:0,musicVolume:20};
  const STATUS={antre:"Menunggu antrean",menganalisis:"Menganalisis video",memotong:"Memotong dan menyusun klip",merender:"Merender hasil akhir",selesai:"Selesai",gagal:"Gagal",dibatalkan:"Dibatalkan"};
  let form={file:null,music:null,settings:{...DEFAULTS},error:""};
  let jobs=[],history=null,historyError="",running=false,selected=null;
  const mb=bytes=>(bytes/1048576).toFixed(1).replace(".",",")+" MB";
  const clock=s=>`${Math.floor(s/60)}:${String(Math.round(s%60)).padStart(2,"0")}`;
  const refresh=()=>{if(currentPage==="editor")render()};
  const workspace=()=>typeof workspaceId==="function"?workspaceId():currentUser?.id;
  const localHistoryKey=()=> "clipflow.video.history."+workspace();
  const readLocalHistory=()=>{try{return JSON.parse(localStorage.getItem(localHistoryKey())||"[]")}catch{return []}};
  const writeLocalHistory=rows=>localStorage.setItem(localHistoryKey(),JSON.stringify(rows));

  // Hasil video disimpan di perangkat (maksimal 5); hanya metadata yang ke Supabase.
  const db=()=>new Promise((ok,fail)=>{const r=indexedDB.open("clipflow-video",1);r.onupgradeneeded=()=>r.result.createObjectStore("hasil");r.onsuccess=()=>ok(r.result);r.onerror=()=>fail(r.error)});
  async function store(mode,action){const d=await db();try{return await new Promise((ok,fail)=>{const tx=d.transaction("hasil",mode),r=action(tx.objectStore("hasil"));tx.oncomplete=()=>ok(r.result);tx.onerror=tx.onabort=()=>fail(tx.error)})}finally{d.close()}}
  async function saveResult(id,blob){
    try{
      await store("readwrite",s=>s.put({blob,at:Date.now(),user:workspace()},id));
      const keys=await store("readonly",s=>s.getAllKeys()),values=await store("readonly",s=>s.getAll());
      const old=keys.map((k,i)=>[k,values[i].at]).sort((a,b)=>b[1]-a[1]).slice(5);
      for(const [key] of old)await store("readwrite",s=>s.delete(key));
    }catch(error){console.warn("Simpan hasil:",error);toast("Hasil tidak bisa disimpan di perangkat. Unduh sekarang.")}
  }

  const table=()=>supabaseClient.from("video_projects");
  async function record(job,values){
    if(!job.saved)return;
    if(!currentUser){
      const rows=readLocalHistory(),now=new Date().toISOString();
      const previous=rows.find(row=>row.id===job.id)||{};
      const next={...previous,id:job.id,title:job.file?.name?.slice(0,120)||job.title||"Video",preset:job.settings.preset,settings:{...job.settings,music:!!job.music},source_name:job.file?.name||previous.source_name||"",source_size:job.file?.size||previous.source_size||0,created_at:previous.created_at||now,updated_at:now,...values};
      writeLocalHistory([next,...rows.filter(row=>row.id!==job.id)].slice(0,30));history=readLocalHistory();return;
    }
    const {error}=await table().update({...values,updated_at:new Date().toISOString()}).eq("id",job.id);
    if(error)console.warn("Riwayat:",error.message);
  }
  async function loadHistory(){
    if(!currentUser){history=readLocalHistory();historyError="";refresh();return}
    try{
      const {data,error}=await table().select("*").order("created_at",{ascending:false});
      if(error)throw error;
      history=data;historyError="";
    }catch{history=[];historyError="Riwayat belum bisa dimuat. Periksa koneksi."}
    refresh();
  }

  function pick(file){
    form.error="";
    if(!file)return;
    if(!(file.type.startsWith("video/")||/\.(mp4|mov|webm|mkv|m4v|3gp)$/i.test(file.name)))form.error="Pilih file video, misalnya MP4 atau MOV.";
    else if(file.size>VideoEngine.LIMITS.bytes)form.error=`Ukuran ${mb(file.size)} melebihi batas 300 MB.`;
    else form.file=file;
    render();
  }
  async function enqueue(){
    if(!form.file)return;
    const job={id:crypto.randomUUID(),user:workspace(),file:form.file,music:form.music,settings:{...form.settings},status:"antre",progress:0,detail:"",saved:false};
    jobs.unshift(job);selected=job.id;render();
    if(currentUser){
      const {error}=await table().insert({id:job.id,title:job.file.name.slice(0,120)||"Video",preset:job.settings.preset,settings:{...job.settings,music:!!job.music},source_name:job.file.name.slice(0,200),source_size:job.file.size});
      job.saved=!error;
      if(error)toast("Video tetap diproses, tetapi riwayat cloud tidak tersimpan.");
    }else{job.saved=true;await record(job,{status:"antre"});}
    job.ready=true;pump();
  }
  async function pump(){
    if(running)return;
    const job=[...jobs].reverse().find(j=>j.status==="antre"&&j.ready);
    if(!job)return;
    running=true;
    let lock;try{lock=await navigator.wakeLock?.request("screen")}catch{}
    try{
      const result=await VideoEngine.process(job,(status,progress,total,detail="")=>{
        if(job.status==="dibatalkan")return;
        const changed=job.status!==status;
        Object.assign(job,{status,progress,detail});
        if(changed){record(job,{status,source_duration:total??null});refresh()}else paintProgress(job);
      });
      if(job.status!=="dibatalkan"){
        Object.assign(job,{status:"selesai",progress:1,result,url:URL.createObjectURL(result.blob)});
        await saveResult(job.id,result.blob);
        await record(job,{status:"selesai",source_duration:result.sourceDuration,output_duration:result.duration,output_size:result.blob.size,segment_count:result.segments});
        toast("Video selesai diedit.");
      }
    }catch(error){
      if(job.status!=="dibatalkan"){
        console.error("Editor:",error);
        const message=error?.message&&!/memory|abort/i.test(error.message)?error.message:"Perangkat kehabisan memori. Coba video lebih pendek atau resolusi 480p.";
        Object.assign(job,{status:"gagal",error:message});VideoEngine.stop();
        await record(job,{status:"gagal",error_message:message.slice(0,500)});
      }
    }finally{
      lock?.release().catch(()=>{});running=false;
      if(job.user===workspace()){await loadHistory();pump()}
    }
  }
  function cancel(id){
    const job=jobs.find(j=>j.id===id);if(!job)return;
    const active=!["antre","selesai","gagal","dibatalkan"].includes(job.status);
    job.status="dibatalkan";record(job,{status:"dibatalkan"});
    if(active)VideoEngine.stop();
    render();
  }
  function paintProgress(job){
    const box=content.querySelector(`[data-job="${job.id}"]`);if(!box)return;
    const percent=Math.round(job.progress*100);
    box.querySelector("progress").value=percent;box.querySelector("output").textContent=percent+"%";
    box.querySelector("small").textContent=job.detail;
  }

  async function show(id){
    let job=jobs.find(j=>j.id===id);
    if(!job?.url){
      const saved=await store("readonly",s=>s.get(id)).catch(()=>null);
      if(!saved||saved.user!==workspace())return toast("File hasil hanya ada di perangkat tempat video diproses.");
      const row=history.find(r=>r.id===id);
      job={id,user:workspace(),status:"selesai",saved:true,settings:{...DEFAULTS,...row.settings},url:URL.createObjectURL(saved.blob),result:{blob:saved.blob,duration:Number(row.output_duration),sourceDuration:Number(row.source_duration),segments:row.segment_count},title:row.title};
      jobs.push(job);
    }
    selected=id;render();content.querySelector(".editor-result")?.scrollIntoView({behavior:"smooth"});
  }
  async function remove(id){
    if(!confirm("Hapus proyek ini dan file hasilnya?"))return;
    if(currentUser){const {error}=await table().delete().eq("id",id);if(error)return toast("Belum bisa dihapus. Periksa koneksi.");}
    else writeLocalHistory(readLocalHistory().filter(row=>row.id!==id));
    await store("readwrite",s=>s.delete(id)).catch(()=>{});
    const job=jobs.find(j=>j.id===id);if(job?.url)URL.revokeObjectURL(job.url);
    jobs=jobs.filter(j=>j.id!==id);history=history.filter(r=>r.id!==id);render();toast("Proyek dihapus.");
  }

  const seg=(key,options)=>`<div class="seg" data-key="${key}">${options.map(([v,l])=>`<button type="button" value="${v}" aria-pressed="${String(form.settings[key])===String(v)}">${l}</button>`).join("")}</div>`;
  function jobView(job){
    if(job.status==="selesai"){
      const r=job.result,name=(job.title||job.file?.name||"video").replace(/\.\w+$/,"")+"-clipflow.mp4";
      return `<section class="panel glass editor-result"><h2>Hasil editing</h2><video controls playsinline src="${job.url}"></video><p class="muted">${clock(r.sourceDuration)} menjadi ${clock(r.duration)}, ${r.segments} klip, ${mb(r.blob.size)}</p><div class="row-actions"><a class="button primary" href="${job.url}" download="${escapeHTML(name)}">${icon("download")}Download MP4</a><button type="button" class="button secondary" data-again="${job.id}">Edit ulang</button><button type="button" class="button secondary" data-variant="${job.id}">Buat versi lain</button></div></section>`;
    }
    if(job.status==="gagal")return `<section class="panel glass editor-result"><h2>Proses gagal</h2><p>${escapeHTML(job.error)}</p><div class="row-actions"><button type="button" class="button secondary" data-again="${job.id}">Ubah pengaturan</button></div></section>`;
    if(job.status==="dibatalkan")return "";
    const percent=Math.round(job.progress*100);
    return `<section class="panel glass editor-result" data-job="${job.id}" aria-live="polite"><div class="panel-head"><h2>${STATUS[job.status]}</h2><output>${percent}%</output></div><progress max="100" value="${percent}"></progress><small class="muted">${escapeHTML(job.detail||"")}</small><p class="muted">Biarkan aplikasi tetap terbuka sampai selesai.</p><div class="row-actions"><button type="button" class="button secondary" data-cancel="${job.id}">Batalkan</button></div></section>`;
  }
  function historyView(){
    if(history===null)return '<p class="muted">Memuat riwayat...</p>';
    if(historyError)return `<p class="muted">${historyError}</p>`;
    if(!history.length)return empty("film","Belum ada proyek video","Video yang kamu edit akan tercatat di sini.");
    return `<div class="item-grid">${history.map(row=>{
      const live=jobs.find(j=>j.id===row.id),status=live?.status||row.status;
      const stale=!live&&!["selesai","gagal","dibatalkan"].includes(status);
      return `<article class="item-card glass"><div class="card-meta"><span class="pill ${status==="selesai"?"done":""}">${stale?"Terputus":STATUS[status]}</span><span>${VideoEngine.PRESETS[row.preset]?.label||""}</span></div><h3>${escapeHTML(row.title)}</h3><p>${row.output_duration?`${clock(row.output_duration)}, ${mb(row.output_size)}, ${escapeHTML(row.settings.ratio||"")}`:escapeHTML(row.error_message||"")}</p><div class="card-meta"><span>${dateLabel(row.created_at)}</span><span class="card-actions">${status==="selesai"?iconButton("open","video",row.id,"eye","Lihat hasil"):""}${!live||["selesai","gagal","dibatalkan"].includes(status)?iconButton("remove","video",row.id,"trash","Hapus"):""}</span></div></article>`;
    }).join("")}</div>`;
  }
  function view(){
    const s=form.settings,job=jobs.find(j=>j.id===selected);
    const waiting=jobs.filter(j=>j.status==="antre").length;
    return heading("Auto Video Editor","Potong jeda dan ubah format otomatis, langsung di perangkatmu.")+
    `<div class="editor-page">${job?jobView(job):""}${waiting>1||(waiting&&job?.status!=="antre")?`<p class="muted">${waiting} video menunggu antrean.</p>`:""}
    <section class="panel glass"><h2>1. Pilih video</h2><label class="drop" id="drop">${icon("upload")}<strong>${form.file?escapeHTML(form.file.name):"Pilih dari galeri atau komputer"}</strong><span id="fileInfo">${form.file?mb(form.file.size):"MP4, MOV, WebM. Maksimal 300 MB dan 5 menit."}</span><input type="file" id="videoFile" accept="video/*,.mkv,.mov"></label>${form.error?`<p class="auth-message" role="alert">${form.error}</p>`:""}${form.file?'<button type="button" class="text-button" id="clearVideo">Hapus video</button>':""}<p class="muted">Video tidak diunggah. Pemrosesan pertama mengunduh mesin video sekitar 31 MB.</p></section>
    <section class="panel glass"><h2>2. Pilih preset</h2><div class="preset-grid" data-key="preset">${Object.entries(VideoEngine.PRESETS).map(([key,p])=>`<button type="button" value="${key}" aria-pressed="${s.preset===key}"><strong>${p.label}</strong><span>${p.desc}</span></button>`).join("")}</div></section>
    <details class="style-box glass editor-options"><summary>Pengaturan lain</summary><div class="style-body">
      <div><p>Rasio</p>${seg("ratio",[["9:16","9:16"],["1:1","1:1"],["16:9","16:9"]])}<p>Resolusi</p>${seg("resolution",[[480,"480p"],[720,"720p"],[1080,"1080p"]])}<p>Bingkai</p>${seg("fit",[["crop","Potong tengah"],["pad","Muat utuh"]])}<p>Jeda hening</p>${seg("cutSilence",[[true,"Potong"],[false,"Biarkan"]])}<p>Durasi maksimal (diambil dari awal)</p>${seg("target",[[0,"Penuh"],[15,"15 dtk"],[30,"30 dtk"],[60,"60 dtk"]])}</div>
      <div><p>Musik latar (file milikmu atau berlisensi)</p><input type="file" id="musicFile" accept="audio/*">${form.music?`<p>${escapeHTML(form.music.name)} <button type="button" class="text-button" id="clearMusic">Hapus musik</button></p><label class="slider">Volume musik<output>${s.musicVolume}%</output><input type="range" id="musicVolume" min="5" max="100" value="${s.musicVolume}"></label>`:""}</div>
      <p>Subtitle otomatis belum tersedia.</p>
    </div></details>
    <button type="button" class="button primary" id="startEdit" ${form.file?"":"disabled"}>${icon("film")}Mulai auto edit</button>
    <div class="section-row"><h2>Riwayat editing</h2></div>${historyView()}</div>`;
  }
  let optionsOpen=false;
  function bind(){
    const $=id=>document.getElementById(id);
    if(history===null&&!bind.loading){bind.loading=true;loadHistory().finally(()=>bind.loading=false)}
    $("videoFile").addEventListener("change",e=>pick(e.target.files[0]));
    const drop=$("drop");
    drop.addEventListener("dragover",e=>e.preventDefault());
    drop.addEventListener("drop",e=>{e.preventDefault();pick(e.dataTransfer.files[0])});
    $("clearVideo")?.addEventListener("click",()=>{form.file=null;render()});
    content.querySelectorAll("[data-key] button").forEach(b=>b.addEventListener("click",()=>{
      const key=b.parentElement.dataset.key,raw=b.value;
      form.settings[key]=key==="cutSilence"?raw==="true":["resolution","target"].includes(key)?Number(raw):raw;
      b.parentElement.querySelectorAll("button").forEach(x=>x.setAttribute("aria-pressed",String(x===b)));
    }));
    const options=content.querySelector(".editor-options");options.open=optionsOpen;options.addEventListener("toggle",()=>optionsOpen=options.open);
    $("musicFile").addEventListener("change",e=>{const f=e.target.files[0];if(!f)return;if(f.size>30*1048576)return toast("Musik maksimal 30 MB.");form.music=f;render()});
    $("clearMusic")?.addEventListener("click",()=>{form.music=null;render()});
    $("musicVolume")?.addEventListener("input",e=>{form.settings.musicVolume=Number(e.target.value);e.target.previousElementSibling.textContent=e.target.value+"%"});
    $("startEdit").addEventListener("click",enqueue);
    const on=(attr,fn)=>content.querySelectorAll(`[data-${attr}]`).forEach(b=>b.addEventListener("click",()=>fn(b.dataset[attr]==="video"?b.dataset.id:b.dataset[attr])));
    on("cancel",cancel);on("open",show);on("remove",remove);
    const reuse=(id,keepSettings)=>{
      const old=jobs.find(j=>j.id===id);if(!old)return;
      if(old.file){form.file=old.file;form.music=old.music}
      if(keepSettings){form.settings={...old.settings};optionsOpen=true}
      selected=null;render();
      content.querySelector(keepSettings?".editor-options":".preset-grid").scrollIntoView({behavior:"smooth",block:"center"});
      if(!old.file)toast("Pilih lagi video aslinya.");
    };
    on("again",id=>reuse(id,true));on("variant",id=>reuse(id,false));
  }
  function reset(){
    if(running)VideoEngine.stop();
    jobs.forEach(j=>{j.status="dibatalkan";if(j.url)URL.revokeObjectURL(j.url)});
    jobs=[];history=null;selected=null;form={file:null,music:null,settings:{...DEFAULTS},error:""};
  }
  window.addEventListener("beforeunload",e=>{if(running)e.preventDefault()});
  return {view,bind,reset};
})();
