#!/usr/bin/env python3
"""Potong jeda hening, ubah ke 9:16, ratakan volume. Pakai: auto_cut.py input output"""
import json, re, subprocess, sys

def run(args):
    return subprocess.run(args, capture_output=True, text=True, check=True, timeout=900)

def main(src, out, noise="-35dB", min_silence=0.6, pad=0.15):
    info = json.loads(run(["ffprobe", "-v", "error", "-show_format", "-show_streams", "-of", "json", src]).stdout)
    kinds = {s["codec_type"] for s in info["streams"]}
    if not {"video", "audio"} <= kinds:
        sys.exit("File harus punya video dan audio.")
    total = float(info["format"]["duration"])
    log = run(["ffmpeg", "-i", src, "-vn", "-af", f"silencedetect=n={noise}:d={min_silence}", "-f", "null", "-"]).stderr
    starts = [float(x) for x in re.findall(r"silence_start: (-?[\d.]+)", log)]
    ends = [float(x) for x in re.findall(r"silence_end: ([\d.]+)", log)]
    keep, pos = [], 0.0
    for i, start in enumerate(starts):
        cut = min(total, start + pad)
        if cut - pos > 0.3:
            keep.append((pos, cut))
        pos = max(cut, (ends[i] if i < len(ends) else total) - pad)
    if total - pos > 0.3:
        keep.append((pos, total))
    if not keep:
        sys.exit("Seluruh video terdeteksi hening.")
    parts, labels = [], ""
    for i, (a, b) in enumerate(keep):
        parts.append(f"[0:v]trim={a:.3f}:{b:.3f},setpts=PTS-STARTPTS[v{i}];[0:a]atrim={a:.3f}:{b:.3f},asetpts=PTS-STARTPTS[a{i}]")
        labels += f"[v{i}][a{i}]"
    graph = ";".join(parts) + f";{labels}concat=n={len(keep)}:v=1:a=1[vc][ac];" \
        "[vc]scale=1080:1920:force_original_aspect_ratio=increase,crop=1080:1920,setsar=1[v];[ac]loudnorm=I=-14:TP=-1.5[a]"
    run(["ffmpeg", "-y", "-i", src, "-filter_complex", graph, "-map", "[v]", "-map", "[a]", "-c:v", "libx264",
         "-preset", "veryfast", "-crf", "22", "-pix_fmt", "yuv420p", "-c:a", "aac", "-ar", "48000", "-movflags", "+faststart", out])
    print(json.dumps({"durasi_asal": round(total, 2), "segmen": len(keep), "perkiraan_hasil": round(sum(b - a for a, b in keep), 2)}))

if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2])
