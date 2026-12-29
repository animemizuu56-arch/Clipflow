// Pemasangan aplikasi (PWA) dan service worker.
let installPrompt=null;
const isInstalled=()=>matchMedia("(display-mode: standalone)").matches||navigator.standalone===true;
const syncInstallButtons=()=>document.documentElement.classList.toggle("installed",isInstalled());
window.addEventListener("beforeinstallprompt",e=>{e.preventDefault();installPrompt=e});
window.addEventListener("appinstalled",()=>{installPrompt=null;document.documentElement.classList.add("installed")});
document.addEventListener("click",async e=>{
  if(!e.target.closest("[data-install]"))return;
  if(installPrompt){const prompt=installPrompt;installPrompt=null;await prompt.prompt();return}
  // Browser tanpa tombol pasang otomatis (misalnya Safari di iPhone): tampilkan langkahnya.
  const ios=/iphone|ipad|ipod/i.test(navigator.userAgent)||(navigator.platform==="MacIntel"&&navigator.maxTouchPoints>1);
  const steps=ios?["Buka halaman ini di Safari.","Ketuk tombol Bagikan.","Pilih \u201cTambah ke Layar Utama\u201d, lalu ketuk Tambah."]:["Buka halaman ini di Chrome atau Edge.","Buka menu browser (ikon titik tiga).","Pilih \u201cInstal aplikasi\u201d atau \u201cTambahkan ke layar utama\u201d."];
  document.getElementById("installSteps").innerHTML=steps.map(s=>`<li>${s}</li>`).join("");
  document.getElementById("installModal").showModal();
});
syncInstallButtons();
if("serviceWorker" in navigator)window.addEventListener("load",()=>navigator.serviceWorker.register("/sw.js").catch(()=>{}));
