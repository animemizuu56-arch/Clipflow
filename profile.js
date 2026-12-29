// Halaman Profil: foto, nama, dan pengaturan gaya (tersimpan di perangkat ini).
const profileKey=()=>"clipflow.profile."+(currentUser?.id||(typeof isGuest==="function"&&isGuest()?guestWorkspaceId():"tamu"));
function readProfile(){try{return {name:"",avatar:"",...JSON.parse(localStorage.getItem(profileKey()))}}catch{return {name:"",avatar:""}}}
function writeProfile(profile){try{localStorage.setItem(profileKey(),JSON.stringify(profile));return true}catch{return false}}
const displayName=()=>readProfile().name.trim()||currentUser?.email?.split("@")[0]||"Kreator";
function paintProfile(){
  const {avatar}=readProfile(),name=displayName();
  document.querySelectorAll(".avatar,.pavatar").forEach(el=>{
    if(/^data:image\/jpeg;base64,/.test(avatar)){const img=new Image();img.src=avatar;img.alt="";el.replaceChildren(img)}
    else el.textContent=[...name][0].toUpperCase();
  });
  document.querySelectorAll(".profile-row strong,[data-name]").forEach(el=>el.textContent=name);
}
function profileCard(){
  const tally=(page,count,label)=>`<button type="button" data-page="${page}"><b>${count}</b>${label}</button>`;
  return `<section class="profile glass"><div class="who"><label class="pavatar-wrap"><span class="pavatar"></span><input id="photo" type="file" accept="image/*" aria-label="Ganti foto profil"></label><div><h1 data-name></h1><p>Ketuk foto untuk menggantinya</p>${readProfile().avatar?'<button type="button" class="text-button" id="photoClear">Hapus foto</button>':""}</div></div><label class="pname">Nama profil<input id="pname" maxlength="24" autocomplete="off" placeholder="Tulis namamu" value="${escapeHTML(readProfile().name)}"></label><div class="tallies">${tally("ideas",state.ideas.length,"Ide")}${tally("scripts",state.scripts.length,"Naskah")}${tally("planner",state.events.length,"Jadwal")}</div></section>`;
}
const SWATCHES=["#8b5cf6","#7c5cff","#3b82ff","#06b6d4","#10b981","#f59e0b","#f43f5e","#ec4899"];
const PRESETS={subtle:{blur:10,alpha:4,shine:25},balanced:{blur:22,alpha:7,shine:55},strong:{blur:36,alpha:14,shine:90}};
function styleBox(){
  const seg=(setting,options)=>`<div class="seg" data-setting="${setting}">${options.map(([v,l])=>`<button type="button" value="${v}">${l}</button>`).join("")}</div>`;
  const slider=(key,label,min,max)=>`<label class="slider">${label}<output></output><input type="range" data-range="${key}" min="${min}" max="${max}"></label>`;
  return `<details class="style-box glass"><summary>Atur gaya web</summary><div class="style-body">
  <div class="playground"><i></i><i></i><i></i><strong>ClipFlow</strong><div class="lens" tabindex="0" role="button" aria-label="Geser kaca, bisa juga dengan tombol panah">Geser aku</div></div>
  <div><h2>Kaca</h2>${seg("preset",[["subtle","Halus"],["balanced","Seimbang"],["strong","Kuat"]])}${slider("blur","Blur",0,40)}${slider("alpha","Ketebalan kaca",2,22)}${slider("shine","Kilau",0,100)}${slider("radius","Kelengkungan",8,36)}</div>
  <div><h2>Warna</h2><div class="swatches">${SWATCHES.map(c=>`<button type="button" value="${c}" style="--sw:${c}" aria-label="Warna ${c}"></button>`).join("")}</div><div class="hexrow"><input type="color" id="picker" aria-label="Pemilih warna"><input id="hex" maxlength="7" spellcheck="false" aria-label="Kode HEX"></div></div>
  <div><h2>Tema dan latar</h2><p>Tema</p>${seg("theme",[["dark","Gelap"],["light","Terang"],["system","Sistem"]])}<p>Latar</p>${seg("bg",[["aurora","Aurora"],["grid","Grid"],["solid","Polos"]])}<p>Animasi</p>${seg("motion",[["full","Penuh"],["reduced","Minimal"]])}<p>Label menu bawah</p>${seg("labels",[["show","Tampil"],["hide","Sembunyi"]])}</div>
  <button type="button" class="button secondary" id="resetStyle">Kembalikan ke bawaan</button></div></details>`;
}
let styleOpen=false;
function syncStyleControls(){
  const prefs=Theme.get();
  content.querySelectorAll("[data-setting]").forEach(group=>group.querySelectorAll("button").forEach(b=>{
    const key=group.dataset.setting;
    b.setAttribute("aria-pressed",String(key==="preset"?Object.entries(PRESETS[b.value]).every(([k,v])=>prefs[k]===v):prefs[key]===b.value));
  }));
  content.querySelectorAll("[data-range]").forEach(input=>{input.value=prefs[input.dataset.range];input.previousElementSibling.textContent=input.value});
  content.querySelectorAll(".swatches button").forEach(b=>b.setAttribute("aria-pressed",String(b.value===prefs.accent)));
  const picker=document.getElementById("picker"),hex=document.getElementById("hex");
  if(picker){picker.value=prefs.accent;if(document.activeElement!==hex)hex.value=prefs.accent}
}
function bindProfile(){
  paintProfile();
  const box=content.querySelector(".style-box:not(.editor-options)");
  if(!box)return;
  box.open=styleOpen;box.addEventListener("toggle",()=>styleOpen=box.open);
  const set=(key,value)=>{Theme.set(key,value);syncStyleControls()};
  box.querySelectorAll("[data-setting] button").forEach(b=>b.addEventListener("click",()=>{
    const key=b.parentElement.dataset.setting;
    if(key==="preset")Object.entries(PRESETS[b.value]).forEach(([k,v])=>set(k,v));else set(key,b.value);
  }));
  box.querySelectorAll("[data-range]").forEach(i=>i.addEventListener("input",()=>set(i.dataset.range,Number(i.value))));
  box.querySelectorAll(".swatches button").forEach(b=>b.addEventListener("click",()=>set("accent",b.value)));
  document.getElementById("picker").addEventListener("input",e=>set("accent",e.target.value));
  document.getElementById("hex").addEventListener("input",e=>{if(/^#[0-9a-f]{6}$/i.test(e.target.value))set("accent",e.target.value.toLowerCase())});
  document.getElementById("resetStyle").addEventListener("click",()=>{Theme.reset();syncStyleControls()});
  syncStyleControls();
  Liquid.playground(box.querySelector(".playground"));
  document.getElementById("pname").addEventListener("input",e=>{writeProfile({...readProfile(),name:e.target.value});paintProfile()});
  document.getElementById("photoClear")?.addEventListener("click",()=>{writeProfile({...readProfile(),avatar:""});render()});
  document.getElementById("photo").addEventListener("change",e=>{
    const file=e.target.files[0];e.target.value="";if(!file)return;
    const url=URL.createObjectURL(file),img=new Image();
    img.onload=()=>{
      const canvas=document.createElement("canvas"),side=Math.min(img.width,img.height);
      canvas.width=canvas.height=192;
      canvas.getContext("2d").drawImage(img,(img.width-side)/2,(img.height-side)/2,side,side,0,0,192,192);
      URL.revokeObjectURL(url);
      if(!writeProfile({...readProfile(),avatar:canvas.toDataURL("image/jpeg",.82)}))toast("Penyimpanan penuh, foto tidak tersimpan.");
      render();
    };
    img.onerror=()=>{URL.revokeObjectURL(url);toast("Foto tidak bisa dibaca. Pilih file JPG atau PNG.")};
    img.src=url;
  });
}
