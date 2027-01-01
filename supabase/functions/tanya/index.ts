// Perantara "Tanya ClipFlow" dan subtitle otomatis. Aplikasi memanggil fungsi ini (domain yang
// sama dengan unduhan update), lalu diteruskan ke Worker AI di Cloudflare. Tidak menyimpan apa pun.
const WORKER = "https://clipflow-tanya.clipflow-affm.workers.dev";

const encode = (t: string) => new TextEncoder().encode(t);
const hex = (b: ArrayBuffer) => [...new Uint8Array(b)].map((x) => x.toString(16).padStart(2, "0")).join("");

/** Kunci turunan: tidak membocorkan kunci layanan, dan tidak perlu diketik di mana pun. */
async function proxyKey() {
  const key = await crypto.subtle.importKey("raw", encode(Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return hex(await crypto.subtle.sign("HMAC", key, encode("clipflow-proxy")));
}

const reply = (body: unknown, status = 200) => Response.json(body, { status, headers: { "cache-control": "no-store" } });

Deno.serve(async (req) => {
  // Worker hanya perlu sidik kuncinya; sidik ini aman dilihat siapa pun.
  if (req.method === "GET") return reply({ hash: hex(await crypto.subtle.digest("SHA-256", encode(await proxyKey()))) });
  if (req.method !== "POST") return reply({ error: "Tidak ada." }, 405);
  const url = new URL(req.url);
  const subtitle = url.pathname.endsWith("/subtitle");
  const limit = subtitle ? 3_000_000 : 48_000;
  if (Number(req.headers.get("content-length") || 0) > limit) return reply({ error: "Kirimannya terlalu besar." }, 413);
  const body = await req.arrayBuffer();
  if (body.byteLength > limit) return reply({ error: "Kirimannya terlalu besar." }, 413);
  const ip = req.headers.get("cf-connecting-ip") || req.headers.get("x-forwarded-for")?.split(",")[0].trim() || "x";
  try {
    const res = await fetch(`${WORKER}/${subtitle ? "subtitle" : "tanya"}${url.search}`, {
      method: "POST",
      headers: { "content-type": req.headers.get("content-type") || "application/json", "x-proxy-key": await proxyKey(), "x-client-ip": ip },
      body,
      signal: AbortSignal.timeout(60_000),
    });
    return new Response(res.body, { status: res.status, headers: { "content-type": "application/json", "cache-control": "no-store" } });
  } catch (e) {
    console.error("worker gagal", String(e));
    return reply({ error: "Server AI tidak menjawab. Coba lagi sebentar." }, 502);
  }
});
