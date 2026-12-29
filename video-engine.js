// Mesin edit: FFmpeg (WebAssembly) berjalan di perangkat. Video tidak diunggah.
const VideoEngine=(()=>{
  const LIMITS={bytes:300*1024*1024,seconds:300,segments:60};
  const PRESETS={
    dynamic:{label:"Dynamic",desc:"Potongan cepat dan energik",noise:-32,silence:.35,pad:.08,fade:0,color:"eq=saturation=1.18:contrast=1.06"},
    cinematic:{label:"Cinematic",desc:"Warna film, transisi gelap",noise:-35,silence:.8,pad:.25,fade:.3,color:"eq=contrast=1.08:saturation=0.9:gamma_b=1.04"},
    podcast:{label:"Podcast",desc:"Suara bicara lebih jelas",noise:-35,silence:.9,pad:.2,fade:0,color:"",voice:"highpass=f=80,acompressor"},
    vlog:{label:"Vlog",desc:"Natural dan hangat",noise:-35,silence:.6,pad:.15,fade:0,color:"eq=saturation=1.05:gamma_r=1.04:gamma_b=0.97"},
    storytelling:{label:"Storytelling",desc:"Jeda napas tetap terasa",noise:-38,silence:1,pad:.3,fade:.25,color:"eq=contrast=1.04"},
    educational:{label:"Educational",desc:"Rapi dan tajam",noise:-35,silence:.7,pad:.2,fade:0,color:"unsharp=3:3:0.6"}
  };
  let ffmpeg=null,logs=[],onTime=null;
  const script=src=>new Promise((ok,fail)=>{const s=document.createElement("script");s.src=src;s.onload=ok;s.onerror=()=>{s.remove();fail(new Error("Mesin video gagal diunduh. Periksa koneksi."))};document.head.append(s)});
  async function load(){
    if(ffmpeg)return ffmpeg;
    if(!window.FFmpegWASM)await script("/vendor/ffmpeg/ffmpeg.js");
    const instance=new window.FFmpegWASM.FFmpeg();
    instance.on("log",({message})=>{logs.push(message);if(logs.length>4000)logs.shift()});
    instance.on("progress",({time})=>onTime?.(time/1e6));
    await instance.load({coreURL:location.origin+"/vendor/ffmpeg/ffmpeg-core.js",wasmURL:location.origin+"/vendor/ffmpeg/ffmpeg-core.wasm"});
    return ffmpeg=instance;
  }
  function stop(){ffmpeg?.terminate();ffmpeg=null}
  async function run(args){
    const code=await ffmpeg.exec(args);
    if(code!==0){console.error("FFmpeg:",logs.slice(-15).join("\n"));throw new Error("Video gagal diproses. Coba resolusi lebih rendah atau file lain.")}
  }
  const size=(ratio,res)=>{const long=Math.round(res*16/9/2)*2;return ratio==="9:16"?[res,long]:ratio==="16:9"?[long,res]:[res,res]};

  // Bagian bersuara = seluruh durasi dikurangi jeda, dengan sedikit bantalan.
  function segments(log,total,preset,cut,target){
    let keep=[[0,total]];
    if(cut){
      const starts=[...log.matchAll(/silence_start: (-?[\d.]+)/g)].map(m=>+m[1]);
      const ends=[...log.matchAll(/silence_end: ([\d.]+)/g)].map(m=>+m[1]);
      keep=[];let pos=0;
      starts.forEach((start,i)=>{
        const end=Math.min(total,start+preset.pad);
        if(end-pos>.3)keep.push([pos,end]);
        pos=Math.max(end,(ends[i]??total)-preset.pad);
      });
      if(total-pos>.3)keep.push([pos,total]);
    }
    while(keep.length>LIMITS.segments){
      let best=0;for(let i=1;i<keep.length-1;i++)if(keep[i+1][0]-keep[i][1]<keep[best+1][0]-keep[best][1])best=i;
      keep.splice(best,2,[keep[best][0],keep[best+1][1]]);
    }
    if(target>0){
      let used=0;const out=[];
      for(const [a,b] of keep){const len=Math.min(b-a,target-used);if(len<.3)break;out.push([a,a+len]);used+=len}
      keep=out;
    }
    return keep;
  }

  async function process({file,music,settings},report){
    const preset=PRESETS[settings.preset];
    report("menganalisis",0);
    await load();logs=[];
    const ext=name=>(name.match(/\.[a-z0-9]{2,5}$/i)?.[0]||"").toLowerCase();
    const made=[];
    try{
      await ffmpeg.createDir("/in").catch(()=>{});
      const inputs=[new File([file],"source"+ext(file.name))];
      if(music)inputs.push(new File([music],"music"+ext(music.name)));
      await ffmpeg.mount("WORKERFS",{files:inputs},"/in");
      const src="/in/"+inputs[0].name;
      await ffmpeg.exec(["-hide_banner","-i",src]); // hanya untuk membaca informasi file
      const info=logs.join("\n");
      const time=info.match(/Duration: (\d+):(\d+):([\d.]+)/);
      if(!time||!/Stream #.*Video:/.test(info))throw new Error("File ini bukan video yang bisa dibaca.");
      const total=+time[1]*3600+ +time[2]*60+ +time[3],hasAudio=/Stream #.*Audio:/.test(info);
      if(total>LIMITS.seconds+1)throw new Error("Durasi maksimal 5 menit untuk diproses di perangkat.");
      logs=[];
      const cut=settings.cutSilence&&hasAudio;
      if(cut){onTime=t=>report("menganalisis",Math.min(1,t/total)*.1,total);await run(["-i",src,"-vn","-af",`silencedetect=n=${preset.noise}dB:d=${preset.silence}`,"-f","null","-"])}
      const keep=segments(logs.join("\n"),total,preset,cut,settings.target);
      if(!keep.length)throw new Error("Seluruh video terdeteksi hening. Matikan opsi potong jeda.");
      const length=keep.reduce((s,[a,b])=>s+b-a,0);
      const [w,h]=size(settings.ratio,settings.resolution);
      // Potong dulu baru ubah ukuran, supaya piksel yang dibuang tidak ikut diproses.
      const frame="fps=30,"+(settings.fit==="pad"
        ?`scale=${w}:${h}:force_original_aspect_ratio=decrease:force_divisible_by=2:flags=fast_bilinear,pad=${w}:${h}:(ow-iw)/2:(oh-ih)/2`
        :`crop='min(iw,ih*${w}/${h})':'min(ih,iw*${h}/${w})',scale=${w}:${h}:flags=fast_bilinear`);
      let done=0;
      for(const [i,[a,b]] of keep.entries()){
        const len=b-a,fade=Math.min(preset.fade,len/3),soft=Math.max(fade,.03),name=`seg${i}.mp4`;
        const video=[frame,"setsar=1",preset.color,fade&&`fade=t=in:st=0:d=${fade}`,fade&&`fade=t=out:st=${(len-fade).toFixed(3)}:d=${fade}`].filter(Boolean).join(",");
        const audio=[preset.voice,`afade=t=in:st=0:d=${soft}`,`afade=t=out:st=${(len-soft).toFixed(3)}:d=${soft}`].filter(Boolean).join(",");
        onTime=t=>report("memotong",.1+.8*(done+Math.min(len,Math.max(0,t)))/length,total,`Klip ${i+1} dari ${keep.length}`);
        onTime(0);made.push(name);
        await run(["-ss",a.toFixed(3),"-t",len.toFixed(3),"-i",src,...(hasAudio?[]:["-f","lavfi","-t",len.toFixed(3),"-i","anullsrc=r=48000:cl=stereo"]),
          "-map","0:v:0","-map",hasAudio?"0:a:0":"1:a","-vf",video,...(hasAudio?["-af",audio]:[]),
          "-c:v","libx264","-preset","ultrafast","-crf","23","-pix_fmt","yuv420p","-c:a","aac","-ar","48000","-ac","2","-shortest",name]);
        done+=len;
      }
      onTime=t=>report("merender",.9+.1*Math.min(1,t/length),total,"Menggabungkan klip dan suara");
      onTime(0);
      await ffmpeg.writeFile("list.txt",made.map(n=>`file '${n}'`).join("\n"));made.push("list.txt","joined.mp4","out.mp4");
      await run(["-f","concat","-safe","0","-i","list.txt","-c","copy","joined.mp4"]);
      let final="joined.mp4";
      if(hasAudio||music){
        const mix=music?`[1:a]volume=${(settings.musicVolume/100).toFixed(2)}[m];[0:a][m]amix=inputs=2:duration=first:normalize=0,`:"[0:a]";
        await run(["-i","joined.mp4",...(music?["-stream_loop","-1","-i","/in/"+inputs[1].name]:[]),"-filter_complex",`${mix}loudnorm=I=-14:TP=-1.5[a]`,
          "-map","0:v","-map","[a]","-c:v","copy","-c:a","aac","-ar","48000","-t",length.toFixed(3),"-movflags","+faststart","out.mp4"]);
        final="out.mp4";
      }
      const data=await ffmpeg.readFile(final);
      return {blob:new Blob([data.buffer],{type:"video/mp4"}),duration:length,sourceDuration:total,segments:keep.length,cut};
    }finally{
      onTime=null;
      if(ffmpeg){
        for(const name of made)await ffmpeg.deleteFile(name).catch(()=>{});
        await ffmpeg.unmount("/in").catch(()=>{});
      }
    }
  }
  return {LIMITS,PRESETS,process,stop,segments};
})();
