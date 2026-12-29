const STORAGE_KEY = "clipflow.workspace.v1";
const initialState = { ideas: [], scripts: [], events: [], metrics: [] };
let legacyState = loadState();
let state = legacyState;
let storageKey = STORAGE_KEY;
const supabaseClient = window.clipflowSupabase;
let currentUser = null;
let cloudReady = false;
let authMode = "login";
let activeUserId = null;
const GUEST_ID_KEY = "clipflow.guest.id";
function guestWorkspaceId(){let id=localStorage.getItem(GUEST_ID_KEY);if(!id){id=crypto.randomUUID();localStorage.setItem(GUEST_ID_KEY,id)}return id}
const isGuest=()=>activeUserId==="guest";
const workspaceId=()=>currentUser?.id|| (isGuest()?guestWorkspaceId():null);
let editing = null;
let currentPage = "dashboard";
const content = document.getElementById("appContent");
const modal = document.getElementById("itemModal");
const form = document.getElementById("itemForm");
const toastEl = document.getElementById("toast");
const titles = {dashboard:"Beranda",ideas:"Ide",scripts:"Naskah",planner:"Jadwal",library:"Koleksi",analytics:"Performa",settings:"Profil",editor:"Auto Editor"};
const DELETE_QUEUE = "clipflow.pendingDeletes";
const TABLES = {ideas:"ideas",scripts:"scripts",events:"planner_events",metrics:"analytics_metrics"};
function loadState(){try{return {...initialState,...JSON.parse(localStorage.getItem(storageKey)||"{}")}}catch{return {...initialState}}}
function hasLocalData(value){return ["ideas","scripts","events","metrics"].some(key=>Array.isArray(value?.[key])&&value[key].length>0)}
function toCloudRows(snapshot,userId){
  return {
    ideas:snapshot.ideas.map(x=>({id:x.id,user_id:userId,title:x.title,platform:x.platform||"Semua platform",category:x.category||"",notes:x.notes||"",status:x.status||"Ide",created_at:x.createdAt||new Date().toISOString(),updated_at:x.updatedAt||x.createdAt||new Date().toISOString()})),
    scripts:snapshot.scripts.map(x=>({id:x.id,user_id:userId,title:x.title,platform:x.platform||"Semua platform",category:x.category||"Naskah",content:x.notes||x.content||"",status:x.status||"Dikerjakan",created_at:x.createdAt||new Date().toISOString(),updated_at:x.updatedAt||x.createdAt||new Date().toISOString()})),
    planner_events:snapshot.events.map(x=>({id:x.id,user_id:userId,title:x.title,platform:x.platform||"TikTok",scheduled_for:x.date,created_at:x.createdAt||new Date().toISOString()})),
    analytics_metrics:snapshot.metrics.map(x=>({id:x.id,user_id:userId,title:x.title,platform:x.platform||"TikTok",views:Number(x.views||0),likes:Number(x.likes||0),comments:Number(x.comments||0),created_at:x.createdAt||new Date().toISOString()}))
  };
}
async function uploadSnapshot(snapshot,userId){
  const rows=toCloudRows(snapshot,userId);
  for(const [table,items] of Object.entries(rows)){
    if(!items.length)continue;
    const {error}=await supabaseClient.from(table).upsert(items,{onConflict:"id"});
    if(error)throw error;
  }
}
async function syncStateToCloud(){
  if(!cloudReady||!currentUser)return;
  try{await uploadSnapshot(state,currentUser.id);document.getElementById("saveStatus").textContent="Tersinkron"}
  catch(error){document.getElementById("saveStatus").textContent="Belum tersinkron";console.error("ClipFlow sync:",error);toast("Data tersimpan di perangkat, tetapi sinkronisasi cloud gagal. Periksa koneksi.")}
}
function saveState(){localStorage.setItem(storageKey,JSON.stringify(state));document.getElementById("saveStatus").textContent=cloudReady?"Menyinkronkan...":"Tersimpan di perangkat";if(cloudReady)syncStateToCloud()}
async function loadCloudState(user){
  await flushDeletes(user.id);
  const cached=loadState();
  const legacyPending=!localStorage.getItem("clipflow.legacy.reviewed")&&hasLocalData(legacyState);
  if(legacyPending){
    const importLegacy=confirm("Ditemukan data ClipFlow lama di browser ini. Impor data tersebut ke akun "+user.email+"? Pilih Batal jika data itu bukan milikmu.");
    localStorage.setItem("clipflow.legacy.reviewed","1");
    if(importLegacy)await uploadSnapshot(legacyState,user.id);
  }
  if(hasLocalData(cached))await uploadSnapshot(cached,user.id);
  const [ideas,scripts,events,metrics]=await Promise.all([
    supabaseClient.from("ideas").select("*").order("created_at",{ascending:false}),
    supabaseClient.from("scripts").select("*").order("created_at",{ascending:false}),
    supabaseClient.from("planner_events").select("*").order("scheduled_for",{ascending:true}),
    supabaseClient.from("analytics_metrics").select("*").order("created_at",{ascending:false})
  ]);
  for(const result of [ideas,scripts,events,metrics])if(result.error)throw result.error;
  state={
    ideas:ideas.data.map(x=>({id:x.id,title:x.title,platform:x.platform,category:x.category,notes:x.notes,status:x.status,createdAt:x.created_at,updatedAt:x.updated_at})),
    scripts:scripts.data.map(x=>({id:x.id,title:x.title,platform:x.platform,category:x.category,notes:x.content,status:x.status,createdAt:x.created_at,updatedAt:x.updated_at,kind:"script"})),
    events:events.data.map(x=>({id:x.id,title:x.title,platform:x.platform,date:x.scheduled_for,createdAt:x.created_at})),
    metrics:metrics.data.map(x=>({id:x.id,title:x.title,platform:x.platform,views:x.views,likes:x.likes,comments:x.comments,createdAt:x.created_at}))
  };
  localStorage.setItem(storageKey,JSON.stringify(state));
}
async function activateUser(user){
  if(!user||activeUserId===user.id)return;
  const guestSnapshot=isGuest()?JSON.parse(JSON.stringify(state)):null;
  if(typeof VideoEditor!=="undefined")VideoEditor.reset();
  activeUserId=user.id;currentUser=user;cloudReady=false;
  storageKey=STORAGE_KEY+"."+user.id;state=loadState();
  document.getElementById("authScreen").hidden=true;document.getElementById("appShell").hidden=false;
  document.querySelector(".profile-row strong").textContent=user.email||"Kreator";
  document.querySelector(".avatar").textContent=(user.email||"C")[0].toUpperCase();
  render();
  try{
    await loadCloudState(user);
    if(guestSnapshot&&hasLocalData(guestSnapshot)&&confirm("Workspace tamu berisi data lokal. Impor ide, naskah, jadwal, dan catatan performa ke akun ini?")){
      try{
        await uploadSnapshot(guestSnapshot,user.id);
        for(const key of ["ideas","scripts","events","metrics"]){
          const merged=[...guestSnapshot[key],...state[key]];
          state[key]=merged.filter((item,index,all)=>all.findIndex(x=>x.id===item.id)===index);
        }
      }catch(importError){console.warn("Impor workspace tamu:",importError);toast("Workspace akun terbuka, tetapi data tamu belum berhasil diimpor. Data tamu tetap tersimpan di perangkat.")}
    }
    cloudReady=true;saveState();render();document.getElementById("saveStatus").textContent="Tersinkron"
  }
  catch(error){console.error("ClipFlow load:",error);
    // Offline: tetap buka aplikasi dengan salinan di perangkat, sinkron lagi saat online.
    if(!navigator.onLine){activeUserId=null;document.getElementById("saveStatus").textContent="Offline, tersimpan di perangkat";return}
    activeUserId=null;currentUser=null;cloudReady=false;document.getElementById("appShell").hidden=true;document.getElementById("authScreen").hidden=false;document.getElementById("authMessage").textContent="Gagal memuat data cloud: "+(error.message||"periksa koneksi");document.getElementById("authMessage").className="auth-message error"}
}
function activateGuest(){
  if(activeUserId==="guest")return;
  if(typeof VideoEditor!=="undefined")VideoEditor.reset();
  currentUser=null;activeUserId="guest";cloudReady=false;
  storageKey=STORAGE_KEY+".guest."+guestWorkspaceId();state=loadState();
  document.getElementById("authScreen").hidden=true;document.getElementById("appShell").hidden=false;
  document.querySelector(".profile-row strong").textContent="Mode tamu";
  document.querySelector(".avatar").textContent="T";
  document.getElementById("saveStatus").textContent="Tersimpan di perangkat";
  render();
}
function showSignedOut(){
  if(typeof VideoEditor!=="undefined")VideoEditor.reset();
  activeUserId=null;currentUser=null;cloudReady=false;state={...initialState};
  document.getElementById("appShell").hidden=true;document.getElementById("authScreen").hidden=false;
  document.getElementById("authMessage").textContent="";
}
async function initAuth(){
  if(!supabaseClient){document.getElementById("authMessage").textContent="Klien Supabase belum berhasil dimuat. Muat ulang halaman.";return}
  supabaseClient.auth.onAuthStateChange((event,session)=>{if(session?.user)queueMicrotask(()=>activateUser(session.user));else if(event==="SIGNED_OUT")showSignedOut()});
  const {data,error}=await supabaseClient.auth.getSession();
  if(error){document.getElementById("authMessage").textContent=error.message;return}
  if(data.session?.user)await activateUser(data.session.user);else showSignedOut();
}
const icon=name=>`<svg class="i" aria-hidden="true"><use href="#i-${name}"/></svg>`;
function toast(message){toastEl.textContent=message;toastEl.classList.add("show");clearTimeout(toast.timer);toast.timer=setTimeout(()=>toastEl.classList.remove("show"),2600)}
function escapeHTML(value=""){return String(value).replace(/[&<>"']/g,c=>({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]))}
function dateKey(date){const y=date.getFullYear(),m=String(date.getMonth()+1).padStart(2,"0"),d=String(date.getDate()).padStart(2,"0");return `${y}-${m}-${d}`}
function dateLabel(value){const d=/^\d{4}-\d{2}-\d{2}$/.test(value)?new Date(value+"T00:00:00"):new Date(value);return d.toLocaleDateString("id-ID",{day:"numeric",month:"short",year:"numeric"})}
const num=value=>Number(value||0).toLocaleString("id-ID");
const allContent=()=>[...state.ideas.map(x=>({...x,kind:"Ide"})),...state.scripts.map(x=>({...x,kind:"Naskah"}))];

function setPage(page,fromHistory=false){
  if(!fromHistory&&page!==currentPage)history.pushState({page},"");
  currentPage=page;
  document.querySelectorAll("[data-page].nav-item,[data-page].tab").forEach(b=>{const on=b.dataset.page===page;b.classList.toggle("active",on);on?b.setAttribute("aria-current","page"):b.removeAttribute("aria-current")});
  document.getElementById("pageCrumb").textContent=titles[page];
  closeMenu();render();window.scrollTo(0,0);Liquid.sync();
  content.classList.remove("enter");void content.offsetWidth;content.classList.add("enter");
}
function closeMenu(){document.getElementById("sidebar").classList.remove("open");document.getElementById("menuToggle").setAttribute("aria-expanded","false");if(typeof Liquid!=="undefined")Liquid.sync()}
const button=(action,label)=>`<button type="button" class="button primary" data-action="${action}">${icon("plus")}${label}</button>`;
const heading=(title,description,extra="")=>`<div class="page-heading"><div><h1>${title}</h1><p>${description}</p></div>${extra}</div>`;
const stat=(label,value,name)=>`<div class="stat glass">${icon(name)}<strong>${value}</strong><span>${label}</span></div>`;
const empty=(name,title,desc,extra="")=>`<div class="empty-state glass">${icon(name)}<strong>${title}</strong><p>${desc}</p>${extra}</div>`;
const statusClass=status=>status==="Selesai"?"done":status==="Dikerjakan"?"doing":"";
const iconButton=(attr,type,id,name,label)=>`<button type="button" class="icon-button" data-${attr}="${type}" data-id="${escapeHTML(id)}" aria-label="${label}" title="${label}">${icon(name)}</button>`;
function card(item,type){
  const status=item.status||"Ide";
  return `<article class="item-card glass"><div class="card-meta"><span class="pill ${statusClass(status)}">${escapeHTML(status)}</span><span>${escapeHTML(item.platform||"Semua platform")}</span></div><h3>${escapeHTML(item.title)}</h3><p>${escapeHTML(item.notes||"Belum ada catatan.")}</p><div class="card-meta"><span>${escapeHTML(item.category||"Tanpa kategori")}, ${dateLabel(item.updatedAt||item.createdAt)}</span><span class="card-actions">${iconButton("status",type,item.id,"cycle","Ubah status")}${iconButton("edit",type,item.id,"edit","Edit")}${iconButton("delete",type,item.id,"trash","Hapus")}</span></div></article>`;
}
function renderDashboard(){
  const recent=allContent().sort((a,b)=>(b.updatedAt||b.createdAt).localeCompare(a.updatedAt||a.createdAt)).slice(0,5);
  const today=dateKey(new Date());
  const next=state.events.filter(e=>e.date>=today).sort((a,b)=>a.date.localeCompare(b.date))[0];
  const done=allContent().filter(x=>x.status==="Selesai").length;
  return `<section class="hero glass"><div><h1>Mau bikin video apa hari ini?</h1><p>${next?`Jadwal terdekat: <b>${escapeHTML(next.title)}</b>, ${dateLabel(next.date)}.`:"Belum ada video yang dijadwalkan."}</p></div><div class="hero-actions">${button("new-idea","Catat ide")}<button type="button" class="button secondary" data-page="scripts">${icon("script")}Tulis naskah</button></div></section>
  <section class="stats-grid">${stat("Ide",state.ideas.length,"idea")}${stat("Naskah",state.scripts.length,"script")}${stat("Terjadwal",state.events.length,"plan")}${stat("Selesai",done,"check")}</section>
  <section class="panel glass"><div class="panel-head"><h2>Terakhir dikerjakan</h2><button type="button" class="text-button" data-page="library">Lihat semua</button></div>${recent.length?`<ul class="activity-list">${recent.map(x=>`<li>${icon(x.kind==="Naskah"?"script":"idea")}<div><strong>${escapeHTML(x.title)}</strong><small>${x.kind}, ${dateLabel(x.updatedAt||x.createdAt)}</small></div><span class="pill ${statusClass(x.status)}">${escapeHTML(x.status||"Ide")}</span></li>`).join("")}</ul>`:`<p class="muted">Ide dan naskah yang kamu simpan akan muncul di sini.</p>`}</section>`;
}
const toolbar=(prefix,placeholder,label,options)=>`<div class="toolbar"><label class="search">${icon("search")}<input id="${prefix}Search" type="search" placeholder="${placeholder}" aria-label="${placeholder}"></label><select id="${prefix}Filter" aria-label="${label}"><option value="">${label}</option>${options.map(o=>`<option>${o}</option>`).join("")}</select></div>`;
function renderIdeas(){return heading("Ide","Catat dulu, kembangkan nanti.",button("new-idea","Tambah ide"))+toolbar("idea","Cari judul atau catatan","Semua status",["Ide","Dikerjakan","Selesai"])+`<div class="item-grid" id="ideaGrid">${state.ideas.map(x=>card(x,"ideas")).join("")||empty("idea","Belum ada ide","Catat ide sekecil apa pun.",button("new-idea","Buat ide pertama"))}</div>`}
function renderScripts(){
  return heading("Naskah","Susun hook, isi, dan penutup.")+`<div class="script-layout"><section class="editor glass"><label for="scriptTitle">Judul</label><input id="scriptTitle" placeholder="Judul naskah" maxlength="100"><label for="scriptBody">Isi naskah</label><textarea id="scriptBody" placeholder="HOOK&#10;Kalimat yang membuat orang berhenti scroll&#10;&#10;ISI&#10;Satu pesan utama&#10;&#10;PENUTUP&#10;Ajak penonton melakukan sesuatu"></textarea><div class="editor-actions"><span class="muted" id="wordCount">0 kata</span><button type="button" class="button primary" id="saveScript">Simpan naskah</button></div></section><aside class="panel glass guide"><h2>Susunan naskah</h2><dl><dt>Hook</dt><dd>Buat penonton penasaran di detik pertama.</dd><dt>Isi</dt><dd>Sampaikan satu pesan secara runtut.</dd><dt>Penutup</dt><dd>Beri kesimpulan atau ajakan.</dd></dl></aside></div>`+`<div class="section-row"><h2>Naskah tersimpan</h2></div><div class="item-grid">${state.scripts.map(x=>card(x,"scripts")).join("")||empty("script","Belum ada naskah","Naskah yang disimpan muncul di sini.")}</div>`;
}
function renderPlanner(){
  const now=new Date(),year=now.getFullYear(),month=now.getMonth();
  const cells=Array.from({length:new Date(year,month,1).getDay()},()=>'<div class="day blank"></div>');
  for(let d=1;d<=new Date(year,month+1,0).getDate();d++){
    const events=state.events.filter(e=>e.date===dateKey(new Date(year,month,d)));
    cells.push(`<div class="day ${d===now.getDate()?"today":""} ${events.length?"has-event":""}"><b>${d}</b>${events.map(e=>`<span title="${escapeHTML(e.title)}">${escapeHTML(e.title)}</span>`).join("")}</div>`);
  }
  const list=[...state.events].sort((a,b)=>a.date.localeCompare(b.date));
  return heading("Jadwal","Atur kapan videomu tayang.",button("new-event","Jadwalkan"))+`<section class="panel glass"><div class="panel-head"><h2>${now.toLocaleDateString("id-ID",{month:"long",year:"numeric"})}</h2></div><div class="calendar">${["Min","Sen","Sel","Rab","Kam","Jum","Sab"].map(d=>`<div class="weekday">${d}</div>`).join("")}${cells.join("")}</div></section><div class="section-row"><h2>Daftar jadwal</h2></div><div class="item-grid">${list.map(e=>`<article class="item-card glass"><div class="card-meta"><span class="pill">${dateLabel(e.date)}</span><span>${escapeHTML(e.platform)}</span></div><h3>${escapeHTML(e.title)}</h3><div class="card-meta"><span></span>${iconButton("delete","events",e.id,"trash","Hapus jadwal")}</div></article>`).join("")||empty("plan","Belum ada jadwal","Tambahkan rencana tayang pertamamu.")}</div>`;
}
function renderLibrary(){return heading("Koleksi","Semua ide dan naskahmu.")+toolbar("library","Cari konten","Semua jenis",["Ide","Naskah"])+`<div class="item-grid" id="libraryGrid">${allContent().map(x=>card(x,x.kind==="Ide"?"ideas":"scripts")).join("")||empty("library","Koleksi masih kosong","Ide dan naskah yang disimpan muncul di sini.")}</div>`}
function renderAnalytics(){
  const sum=key=>state.metrics.reduce((s,m)=>s+Number(m[key]||0),0);
  const recent=state.metrics.slice(0,8).reverse();
  const max=Math.max(1,...recent.map(m=>Number(m.views||0)));
  return heading("Performa","Catat hasil videomu untuk melihat mana yang berhasil.",button("new-metric","Catat hasil"))+`<div class="stats-grid">${stat("Tayangan",num(sum("views")),"eye")}${stat("Video dicatat",state.metrics.length,"library")}${stat("Suka",num(sum("likes")),"check")}${stat("Komentar",num(sum("comments")),"script")}</div><section class="panel glass"><div class="panel-head"><h2>Tayangan per video</h2></div>${recent.length?`<div class="chart">${recent.map(m=>`<div title="${escapeHTML(m.title)}: ${num(m.views)}"><em>${Intl.NumberFormat("id-ID",{notation:"compact"}).format(m.views)}</em><i style="height:${Math.max(3,Number(m.views)/max*100)}%"></i><small>${escapeHTML(m.title)}</small></div>`).join("")}</div>`:'<p class="muted">Grafik muncul setelah ada hasil yang dicatat.</p>'}</section><div class="section-row"><h2>Riwayat</h2></div><div class="item-grid">${state.metrics.map(m=>`<article class="item-card glass"><h3>${escapeHTML(m.title)}</h3><p>${num(m.views)} tayangan, ${num(m.likes)} suka, ${num(m.comments)} komentar</p><div class="card-meta"><span>${escapeHTML(m.platform)}, ${dateLabel(m.createdAt)}</span>${iconButton("delete","metrics",m.id,"trash","Hapus")}</div></article>`).join("")}</div>`;
}
function renderSettings(){
  const row=(title,desc,extra)=>`<div class="settings-row"><div><strong>${title}</strong><p>${desc}</p></div>${extra}</div>`;
  return profileCard()+styleBox()+`<section class="panel glass account">${row("Akun",escapeHTML(currentUser?.email||(isGuest()?"Mode tamu · data hanya di perangkat":"")),`<button type="button" class="button secondary" data-logout>${isGuest()?"Keluar dari mode tamu":"Keluar"}</button>`)}${row("Aplikasi","Pasang di ponsel atau komputer.",isInstalled()?'<span class="pill done">Terpasang</span>':`<button type="button" class="button secondary" data-install>${icon("download")}Pasang</button>`)}${row("Ekspor data","Unduh salinan semua datamu.",'<button type="button" class="button secondary" id="exportData">Ekspor</button>')}${row("Bersihkan perangkat","Hapus salinan di perangkat ini. Data yang sudah tersinkron tetap ada di akun.",'<button type="button" class="button danger" id="clearData">Bersihkan</button>')}</section>`;
}
function render(){const pages={dashboard:renderDashboard,ideas:renderIdeas,scripts:renderScripts,planner:renderPlanner,library:renderLibrary,analytics:renderAnalytics,settings:renderSettings,editor:()=>VideoEditor.view()};content.innerHTML=pages[currentPage]();bindDynamic();bindProfile();if(currentPage==="editor")VideoEditor.bind()}

const modalNames={ideas:"Ide",scripts:"Naskah",events:"Jadwal",metrics:"Performa"};
function openModal(type,item=null){
  editing=item?{type,id:item.id}:null;form.reset();
  const $=id=>document.getElementById(id),show=(id,on)=>{$(id).closest(".form-field, .metric-fields").hidden=!on};
  $("modalEyebrow").textContent=modalNames[type];
  $("modalTitle").textContent=item?`Edit ${modalNames[type].toLowerCase()}`:({ideas:"Ide baru",scripts:"Naskah baru",events:"Jadwal baru",metrics:"Catat hasil video"}[type]);
  const isContent=type==="ideas"||type==="scripts";
  show("itemCategory",isContent);show("itemNotes",isContent);show("itemDate",type==="events");$("metricFields").hidden=type!=="metrics";
  $("itemDate").required=type==="events";$("itemDate").value=dateKey(new Date());
  if(item){$("itemTitle").value=item.title||"";$("itemPlatform").value=item.platform||"TikTok";$("itemCategory").value=item.category||"";$("itemNotes").value=item.notes||""}
  modal.dataset.type=type;modal.showModal();
}
const readQueue=()=>{try{return JSON.parse(localStorage.getItem(DELETE_QUEUE))||[]}catch{return []}};
const writeQueue=q=>localStorage.setItem(DELETE_QUEUE,JSON.stringify(q));
async function flushDeletes(userId){
  for(const job of readQueue().filter(j=>j.userId===userId)){
    const {error}=await supabaseClient.from(job.table).delete().eq("id",job.id).eq("user_id",userId);
    if(error)throw error;
    writeQueue(readQueue().filter(j=>j.id!==job.id));
  }
}
// Penghapusan diantrekan dulu supaya tidak hilang saat offline.
async function deleteCloudRecord(type,id){
  if(!currentUser||!TABLES[type])return;
  writeQueue([...readQueue(),{userId:currentUser.id,table:TABLES[type],id}]);
  if(!cloudReady)return;
  try{await flushDeletes(currentUser.id)}catch{toast("Terhapus di perangkat. Akan dihapus dari akun saat koneksi kembali.")}
}
function bindDynamic(){
  const on=(selector,handler)=>content.querySelectorAll(selector).forEach(el=>el.addEventListener("click",()=>handler(el)));
  on("[data-page]",b=>setPage(b.dataset.page));
  on("[data-action]",b=>openModal({"new-idea":"ideas","new-event":"events","new-metric":"metrics"}[b.dataset.action]));
  on("[data-logout]",logout);
  bindItems(content);
  const search=(prefix,source,match)=>{
    const input=document.getElementById(prefix+"Search");if(!input)return;
    const filter=document.getElementById(prefix+"Filter"),grid=document.getElementById(prefix+"Grid");
    const run=()=>{const q=input.value.toLowerCase();grid.innerHTML=source().filter(x=>(!filter.value||match(x)===filter.value)&&`${x.title} ${x.notes||""} ${x.category||""}`.toLowerCase().includes(q)).map(x=>card(x,x.kind==="Naskah"?"scripts":"ideas")).join("")||empty("search","Tidak ditemukan","Coba kata kunci atau filter lain.");bindItems(grid)};
    input.addEventListener("input",run);filter.addEventListener("change",run);
  };
  search("idea",()=>state.ideas,x=>x.status);
  search("library",allContent,x=>x.kind);
  const title=document.getElementById("scriptTitle"),body=document.getElementById("scriptBody");
  if(title&&body){
    body.addEventListener("input",()=>document.getElementById("wordCount").textContent=`${body.value.trim()?body.value.trim().split(/\s+/).length:0} kata`);
    document.getElementById("saveScript").addEventListener("click",()=>{
      if(!title.value.trim()){toast("Isi judul naskah dulu.");title.focus();return}
      const now=new Date().toISOString();
      state.scripts.unshift({id:crypto.randomUUID(),title:title.value.trim(),notes:body.value,platform:"Semua platform",category:"Naskah",status:"Dikerjakan",createdAt:now,updatedAt:now,kind:"script"});
      saveState();render();toast("Naskah disimpan.");
    });
  }
  document.getElementById("exportData")?.addEventListener("click",()=>{const url=URL.createObjectURL(new Blob([JSON.stringify(state,null,2)],{type:"application/json"})),a=document.createElement("a");a.href=url;a.download="clipflow-backup.json";a.click();URL.revokeObjectURL(url)});
  document.getElementById("clearData")?.addEventListener("click",()=>{if(!confirm("Hapus salinan data ClipFlow di perangkat ini?"))return;state={ideas:[],scripts:[],events:[],metrics:[]};localStorage.removeItem(storageKey);render();toast("Perangkat dibersihkan.")});
}
function bindItems(root){
  const on=(selector,handler)=>root.querySelectorAll(selector).forEach(el=>el.addEventListener("click",()=>handler(el)));
  on("[data-edit]",b=>{const item=state[b.dataset.edit].find(x=>x.id===b.dataset.id);if(item)openModal(b.dataset.edit,item)});
  on("[data-delete]",b=>{if(!confirm("Hapus item ini?"))return;state[b.dataset.delete]=state[b.dataset.delete].filter(x=>x.id!==b.dataset.id);saveState();deleteCloudRecord(b.dataset.delete,b.dataset.id);render();toast("Item dihapus.")});
  on("[data-status]",b=>{const item=state[b.dataset.status].find(x=>x.id===b.dataset.id);if(!item)return;item.status=({Ide:"Dikerjakan",Dikerjakan:"Selesai",Selesai:"Ide"})[item.status||"Ide"];item.updatedAt=new Date().toISOString();saveState();render();toast(`Status: ${item.status}`)});
}
form.addEventListener("submit",e=>{
  if(e.submitter?.value==="cancel")return;
  e.preventDefault();
  const value=id=>document.getElementById(id).value.trim();
  const type=modal.dataset.type,title=value("itemTitle"),now=new Date().toISOString(),platform=value("itemPlatform");
  if(!title){toast("Judul wajib diisi.");return}
  if(type==="metrics"){
    const [views,likes,comments]=["metricViews","metricLikes","metricComments"].map(id=>Number(value(id)));
    if([views,likes,comments].some(n=>!Number.isSafeInteger(n)||n<0)){toast("Angka harus bulat, nol atau lebih.");return}
    state.metrics.unshift({id:crypto.randomUUID(),title,platform,views,likes,comments,createdAt:now});
  }else if(type==="events"){
    state.events.push({id:crypto.randomUUID(),title,platform,date:value("itemDate"),createdAt:now});
  }else{
    const fields={title,platform,category:value("itemCategory"),notes:value("itemNotes"),updatedAt:now};
    const item=editing&&state[type].find(x=>x.id===editing.id);
    if(item)Object.assign(item,fields);
    else state[type].unshift({id:crypto.randomUUID(),...fields,status:type==="ideas"?"Ide":"Dikerjakan",createdAt:now});
  }
  saveState();modal.close();render();toast("Disimpan.");
});

document.getElementById("guestStart").addEventListener("click",activateGuest);
const authLabel=()=>authMode==="login"?"Masuk":"Buat akun";
document.getElementById("authToggle").addEventListener("click",()=>{
  authMode=authMode==="login"?"signup":"login";const login=authMode==="login";
  document.getElementById("authTitle").textContent=login?"Selamat datang kembali":"Buat akun gratis";
  document.getElementById("authDescription").textContent=login?"Masuk untuk melanjutkan kontenmu.":"Ide dan naskahmu tersimpan di akun.";
  document.getElementById("authSubmit").textContent=authLabel();
  document.getElementById("authToggle").textContent=login?"Belum punya akun? Daftar":"Sudah punya akun? Masuk";
  const password=document.getElementById("authPassword");password.value="";password.autocomplete=login?"current-password":"new-password";
  document.getElementById("authMessage").textContent="";
});
document.getElementById("togglePassword").addEventListener("click",e=>{
  const toggle=e.currentTarget,input=document.getElementById("authPassword"),show=input.type==="password";
  input.type=show?"text":"password";toggle.setAttribute("aria-pressed",String(show));toggle.setAttribute("aria-label",show?"Sembunyikan kata sandi":"Tampilkan kata sandi");toggle.innerHTML=icon(show?"eye-off":"eye");
});
document.getElementById("authForm").addEventListener("submit",async e=>{
  e.preventDefault();
  const email=document.getElementById("authEmail").value.trim(),password=document.getElementById("authPassword").value,submit=document.getElementById("authSubmit"),message=document.getElementById("authMessage");
  const say=(text,kind)=>{message.textContent=text;message.className="auth-message "+kind};
  submit.disabled=true;submit.textContent="Memproses...";
  try{
    const result=authMode==="login"?await supabaseClient.auth.signInWithPassword({email,password}):await supabaseClient.auth.signUp({email,password,options:{emailRedirectTo:"https://clipflow-affmstudio.vercel.app/"}});
    if(result.error)throw result.error;
    if(authMode==="signup"&&!result.data.session)say("Akun dibuat. Cek email untuk konfirmasi, lalu masuk.","success");
    else if(result.data.user){say("Berhasil. Menyiapkan workspace...","success");await activateUser(result.data.user)}
  }catch(error){
    const known={"Invalid login credentials":"Email atau kata sandi salah.","Email not confirmed":"Email belum dikonfirmasi. Cek kotak masukmu.","User already registered":"Email ini sudah terdaftar. Silakan masuk."};
    say(known[error.message]||(navigator.onLine?error.message:"Kamu sedang offline. Sambungkan internet untuk masuk."),"error");
  }finally{submit.disabled=false;submit.textContent=authLabel()}
});
async function logout(){if(isGuest()){closeMenu();showSignedOut();return}const {error}=await supabaseClient.auth.signOut();if(error)toast(error.message);else{closeMenu();showSignedOut()}}
document.getElementById("accountLogout").addEventListener("click",logout);
document.querySelectorAll(".sidebar [data-page],.tabbar [data-page]").forEach(b=>b.addEventListener("click",()=>setPage(b.dataset.page)));
document.getElementById("quickAdd").addEventListener("click",()=>openModal("ideas"));
document.getElementById("menuToggle").addEventListener("click",e=>{e.currentTarget.setAttribute("aria-expanded",String(document.getElementById("sidebar").classList.toggle("open")));Liquid.sync()});
// Tombol kembali di Android berpindah halaman, bukan menutup aplikasi.
history.replaceState({page:currentPage},"");
window.addEventListener("popstate",e=>{if(e.state?.page&&(currentUser||isGuest()))setPage(e.state.page,true)});
document.getElementById("scrim").addEventListener("click",closeMenu);
document.addEventListener("keydown",e=>{if(e.key==="Escape")closeMenu()});
const networkStatus=()=>document.getElementById("networkStatus").textContent=navigator.onLine?"Online":"Offline";
networkStatus();
window.addEventListener("online",()=>{networkStatus();if(cloudReady)syncStateToCloud();else if(currentUser)activateUser(currentUser)});
window.addEventListener("offline",networkStatus);
render();
initAuth();
