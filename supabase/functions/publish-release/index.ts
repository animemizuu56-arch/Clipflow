// Menerima rilis APK dari GitHub Actions dan menaruhnya di bucket publik "releases".
// Tidak memakai kata sandi: GitHub menandatangani token OIDC untuk tiap job, dan hanya
// token dari repo serta branch di bawah ini yang diterima.
import { createClient } from "npm:@supabase/supabase-js@2";
import { createRemoteJWKSet, jwtVerify } from "npm:jose@5";

const ISSUER = "https://token.actions.githubusercontent.com";
const AUDIENCE = "clipflow-release";
const REPOSITORY_ID = "1515850735"; // animemizuu56-arch/Clipflow
const REFS = ["refs/heads/main", "refs/heads/editor-v2"];
const keys = createRemoteJWKSet(new URL(ISSUER + "/.well-known/jwks"));

const reply = (status: number, body: Record<string, unknown>) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

Deno.serve(async (req: Request) => {
  if (req.method !== "POST") return reply(405, { error: "method" });
  try {
    const token = (req.headers.get("authorization") ?? "").replace(/^Bearer /i, "");
    const { payload } = await jwtVerify(token, keys, { issuer: ISSUER, audience: AUDIENCE });
    if (payload.repository_id !== REPOSITORY_ID || !REFS.includes(String(payload.ref))) throw new Error("source");
  } catch {
    return reply(401, { error: "unauthorized" });
  }

  const form = await req.formData();
  const apk = form.get("apk");
  const versionCode = Number(form.get("versionCode"));
  const versionName = String(form.get("versionName") ?? "");
  const releaseNotes = String(form.get("releaseNotes") ?? "Perbaikan stabilitas dan peningkatan performa.").slice(0, 1200);
  if (!(apk instanceof File) || !Number.isInteger(versionCode) || !/^\d+\.\d+\.\d+$/.test(versionName)) {
    return reply(400, { error: "input" });
  }
  const bytes = new Uint8Array(await apk.arrayBuffer());
  // APK adalah berkas zip.
  if (bytes.length < 1000 || bytes[0] !== 0x50 || bytes[1] !== 0x4b) return reply(400, { error: "not an apk" });

  const bucket = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!).storage.from("releases");

  // Jangan pernah menimpa rilis dengan versi yang lebih lama.
  const current = await bucket.download("latest.json");
  if (current.data) {
    const info = JSON.parse(await current.data.text());
    if (versionCode <= Number(info.versionCode)) return reply(409, { error: "older version", published: info.versionCode });
  }

  const sha256 = Array.from(new Uint8Array(await crypto.subtle.digest("SHA-256", bytes)))
    .map((b) => b.toString(16).padStart(2, "0")).join("");
  const file = await bucket.upload("ClipFlow.apk", bytes, { upsert: true, contentType: "application/vnd.android.package-archive", cacheControl: "60" });
  if (file.error) return reply(500, { error: file.error.message });
  const info = { versionCode, versionName, sha256, releaseNotes };
  const meta = await bucket.upload("latest.json", new TextEncoder().encode(JSON.stringify(info)), { upsert: true, contentType: "application/json", cacheControl: "0" });
  if (meta.error) return reply(500, { error: meta.error.message });
  return reply(200, info);
});
