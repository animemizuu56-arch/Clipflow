package com.affm.clipflow

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import org.json.JSONArray
import org.json.JSONObject

/** Satu baris ide, naskah, jadwal, atau performa. */
data class Item(
    val id: String,
    val title: String,
    val platform: String,
    val category: String = "",
    val notes: String = "",
    val status: String = "Ide",
    val date: String = "",
    val views: Long = 0,
    val likes: Long = 0,
    val comments: Long = 0,
    val createdAt: String = nowIso(),
    val updatedAt: String = createdAt,
)

data class Workspace(
    val ideas: List<Item> = emptyList(),
    val scripts: List<Item> = emptyList(),
    val events: List<Item> = emptyList(),
    val metrics: List<Item> = emptyList(),
) {
    fun list(kind: Kind) = when (kind) {
        Kind.IDEAS -> ideas
        Kind.SCRIPTS -> scripts
        Kind.EVENTS -> events
        Kind.METRICS -> metrics
    }

    fun with(kind: Kind, items: List<Item>) = when (kind) {
        Kind.IDEAS -> copy(ideas = items)
        Kind.SCRIPTS -> copy(scripts = items)
        Kind.EVENTS -> copy(events = items)
        Kind.METRICS -> copy(metrics = items)
    }

    val isEmpty get() = Kind.entries.all { list(it).isEmpty() }
}

/** Nama kunci sama dengan penyimpanan web, supaya berkas ekspor cocok. */
enum class Kind(val key: String, val table: String, val label: String, val order: String) {
    IDEAS("ideas", "ideas", "Ide", "created_at.desc"),
    SCRIPTS("scripts", "scripts", "Naskah", "created_at.desc"),
    EVENTS("events", "planner_events", "Jadwal", "scheduled_for.asc"),
    METRICS("metrics", "analytics_metrics", "Performa", "created_at.desc"),
}

private fun utc(pattern: String) = SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }

fun nowIso(): String = utc("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").format(Date())

fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

fun dateLabel(value: String): String = runCatching {
    val day = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val date = if (value.length == 10) day.parse(value)!! else utc("yyyy-MM-dd'T'HH:mm:ss").parse(value.take(19))!!
    SimpleDateFormat("d MMM yyyy", Locale("id", "ID")).format(date)
}.getOrDefault(value)

private fun Item.toLocal() = JSONObject()
    .put("id", id).put("title", title).put("platform", platform).put("category", category)
    .put("notes", notes).put("status", status).put("date", date).put("views", views)
    .put("likes", likes).put("comments", comments).put("createdAt", createdAt).put("updatedAt", updatedAt)

fun Workspace.toJson(): JSONObject = JSONObject().also { root ->
    Kind.entries.forEach { kind -> root.put(kind.key, JSONArray(list(kind).map { it.toLocal() })) }
}

fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }

private fun JSONObject.text(key: String, fallback: String = "") = if (isNull(key)) fallback else optString(key, fallback)

fun workspaceFromJson(root: JSONObject): Workspace {
    var space = Workspace()
    Kind.entries.forEach { kind ->
        val rows = root.optJSONArray(kind.key)?.objects().orEmpty().map { x ->
            Item(
                x.text("id"), x.text("title"), x.text("platform"), x.text("category"), x.text("notes"),
                x.text("status", "Ide"), x.text("date"), x.optLong("views"), x.optLong("likes"), x.optLong("comments"),
                x.text("createdAt", nowIso()), x.text("updatedAt", x.text("createdAt", nowIso())),
            )
        }
        space = space.with(kind, rows)
    }
    return space
}

private fun Item.toCloud(kind: Kind, userId: String): JSONObject {
    val row = JSONObject().put("id", id).put("user_id", userId).put("title", title).put("platform", platform)
        .put("created_at", createdAt)
    when (kind) {
        Kind.IDEAS -> row.put("category", category).put("notes", notes).put("status", status).put("updated_at", updatedAt)
        Kind.SCRIPTS -> row.put("category", category.ifBlank { "Naskah" }).put("content", notes).put("status", status).put("updated_at", updatedAt)
        Kind.EVENTS -> row.put("scheduled_for", date)
        Kind.METRICS -> row.put("views", views).put("likes", likes).put("comments", comments)
    }
    return row
}

private fun fromCloud(kind: Kind, x: JSONObject) = Item(
    id = x.text("id"), title = x.text("title"), platform = x.text("platform"), category = x.text("category"),
    notes = x.text(if (kind == Kind.SCRIPTS) "content" else "notes"), status = x.text("status", "Ide"),
    date = x.text("scheduled_for"), views = x.optLong("views"), likes = x.optLong("likes"),
    comments = x.optLong("comments"), createdAt = x.text("created_at"),
    updatedAt = x.text("updated_at", x.text("created_at")),
)

data class Session(val userId: String, val email: String, val access: String, val refresh: String, val expiresAt: Long) {
    fun toJson() = JSONObject().put("userId", userId).put("email", email).put("access", access)
        .put("refresh", refresh).put("expiresAt", expiresAt).toString()

    companion object {
        fun parse(raw: String?): Session? = runCatching {
            val x = JSONObject(raw!!)
            Session(x.getString("userId"), x.getString("email"), x.getString("access"), x.getString("refresh"), x.getLong("expiresAt"))
        }.getOrNull()
    }
}

class ApiException(val status: Int, message: String) : Exception(message)

/** Klien REST Supabase. Hanya memakai publishable key; akses data dijaga RLS. */
class Supabase(initial: Session?, private val onSession: (Session?) -> Unit) {
    var session: Session? = initial
        private set

    private fun request(method: String, path: String, body: String? = null, token: String? = null, prefer: String? = null): String {
        val connection = URL(BASE + path).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("apikey", KEY)
            connection.setRequestProperty("Authorization", "Bearer " + (token ?: KEY))
            connection.setRequestProperty("Content-Type", "application/json")
            if (prefer != null) connection.setRequestProperty("Prefer", prefer)
            if (body != null) {
                connection.doOutput = true
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val error = runCatching { JSONObject(text) }.getOrNull()
                val message = listOf("error_description", "msg", "message").firstNotNullOfOrNull { error?.optString(it)?.ifBlank { null } }
                throw ApiException(code, message ?: "Permintaan gagal ($code)")
            }
            return text
        } finally {
            connection.disconnect()
        }
    }

    private fun store(response: JSONObject): Session? {
        val access = response.optString("access_token").ifBlank { return null }
        val user = response.getJSONObject("user")
        val next = Session(
            user.getString("id"), user.optString("email"), access, response.getString("refresh_token"),
            System.currentTimeMillis() + response.optLong("expires_in", 3600) * 1000,
        )
        session = next
        onSession(next)
        return next
    }

    fun signIn(email: String, password: String): Session? =
        store(JSONObject(request("POST", "/auth/v1/token?grant_type=password", JSONObject().put("email", email).put("password", password).toString())))

    /** Mengembalikan null bila email masih harus dikonfirmasi. */
    fun signUp(email: String, password: String): Session? = store(
        JSONObject(
            request(
                "POST", "/auth/v1/signup?redirect_to=" + URLEncoder.encode(SITE, "UTF-8"),
                JSONObject().put("email", email).put("password", password).toString(),
            )
        )
    )

    fun signOut() {
        val token = session?.access
        session = null
        onSession(null)
        if (token != null) runCatching { request("POST", "/auth/v1/logout?scope=local", "{}", token) }
    }

    @Synchronized
    private fun token(): String {
        val current = session ?: throw ApiException(401, "Sesi berakhir. Masuk lagi.")
        if (current.expiresAt - System.currentTimeMillis() > 60_000) return current.access
        val body = JSONObject().put("refresh_token", current.refresh).toString()
        return store(JSONObject(request("POST", "/auth/v1/token?grant_type=refresh_token", body)))?.access
            ?: throw ApiException(401, "Sesi berakhir. Masuk lagi.")
    }

    fun upload(space: Workspace, userId: String) {
        Kind.entries.forEach { kind ->
            val rows = space.list(kind)
            if (rows.isNotEmpty()) {
                val body = JSONArray(rows.map { it.toCloud(kind, userId) }).toString()
                request("POST", "/rest/v1/${kind.table}?on_conflict=id", body, token(), "resolution=merge-duplicates,return=minimal")
            }
        }
    }

    fun download(): Workspace {
        var space = Workspace()
        Kind.entries.forEach { kind ->
            val text = request("GET", "/rest/v1/${kind.table}?select=*&order=${kind.order}", token = token())
            space = space.with(kind, JSONArray(text).objects().map { fromCloud(kind, it) })
        }
        return space
    }

    fun delete(table: String, id: String) {
        request("DELETE", "/rest/v1/$table?id=eq." + URLEncoder.encode(id, "UTF-8"), token = token())
    }

    fun videoInsert(row: JSONObject) {
        request("POST", "/rest/v1/video_projects", row.toString(), token(), "return=minimal")
    }

    fun videoUpdate(id: String, row: JSONObject) {
        request("PATCH", "/rest/v1/video_projects?id=eq.$id", row.toString(), token(), "return=minimal")
    }

    fun videoList(): List<JSONObject> =
        JSONArray(request("GET", "/rest/v1/video_projects?select=*&order=created_at.desc", token = token())).objects()

    private companion object {
        const val BASE = "https://ywntfkkkghdzkgzpswch.supabase.co"
        const val KEY = "sb_publishable_1yhaonpIetTL3A8z7Qs6lg_IyXC3T-e"
        const val SITE = "https://clipflow-roan-five.vercel.app/"
    }
}
