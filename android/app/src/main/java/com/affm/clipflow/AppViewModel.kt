package com.affm.clipflow

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class Page(val title: String) {
    DASHBOARD("Beranda"), IDEAS("Ide"), SCRIPTS("Naskah"), PLANNER("Jadwal"),
    LIBRARY("Koleksi"), EDITOR("Auto Editor"), ANALYTICS("Performa"), SETTINGS("Profil"), ASK("Tanya ClipFlow"),
}

data class Prefs(
    val theme: String = "light",
    val accent: String = "#8b5cf6",
    val bg: String = "grid",
    val labels: String = "show",
    val alpha: Int = 7,
    val radius: Int = 24,
    val blur: Int = 22,
    val shine: Int = 55,
    val motion: String = "full",
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = app.getSharedPreferences("clipflow", Context.MODE_PRIVATE)
    val api = Supabase(Session.parse(store.getString("session", null))) { s ->
        store.edit().putString("session", s?.toJson()).apply()
    }
    private val syncLock = Mutex()

    var signedIn by mutableStateOf(api.session != null)
        private set
    var guest by mutableStateOf(store.getBoolean("guest", false))
        private set
    var space by mutableStateOf(Workspace())
        private set
    var page by mutableStateOf(Page.DASHBOARD)
        private set
    var saveStatus by mutableStateOf("Tersimpan")
        private set
    var online by mutableStateOf(true)
        private set
    var prefs by mutableStateOf(loadPrefs())
        private set
    var profileName by mutableStateOf("")
        private set
    var avatar by mutableStateOf("")
        private set
    var authMessage by mutableStateOf("")
    var authSuccess by mutableStateOf(false)
    var busy by mutableStateOf(false)
        private set

    /** Tanya sebelum mengimpor data tamu ke akun. */
    var guestImport by mutableStateOf<Workspace?>(null)

    var search by mutableStateOf("")
    var filter by mutableStateOf("")
    val editor = EditorState(this)
    val updater = Updater(this)
    val assistant = AssistantState()
    private val history = mutableListOf<Page>()

    val email get() = api.session?.email.orEmpty()
    val active get() = signedIn || guest
    val displayName get() = profileName.trim().ifBlank { email.substringBefore('@').ifBlank { "Kreator" } }

    fun workspaceId(): String = api.session?.userId ?: store.getString("guestId", null)
        ?: UUID.randomUUID().toString().also { store.edit().putString("guestId", it).apply() }

    private val network = app.getSystemService(ConnectivityManager::class.java)
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(n: Network) {
            viewModelScope.launch { online = true; if (signedIn) sync() }
        }

        override fun onLost(n: Network) {
            viewModelScope.launch { online = false }
        }
    }

    init {
        online = network.activeNetwork != null
        network.registerDefaultNetworkCallback(networkCallback)
        if (active) open()
        updater.check(quiet = true)
    }

    override fun onCleared() {
        network.unregisterNetworkCallback(networkCallback)
        editor.reset()
    }

    fun toast(message: String) = Toast.makeText(getApplication(), message, Toast.LENGTH_SHORT).show()

    fun go(next: Page) {
        if (next != page) history.add(page)
        search = ""
        filter = ""
        page = next
    }

    val canGoBack get() = page != Page.DASHBOARD
    fun back() {
        page = history.removeLastOrNull() ?: Page.DASHBOARD
    }

    private fun spaceKey() = "space." + workspaceId()

    private fun cached(key: String) = runCatching { workspaceFromJson(JSONObject(store.getString(key, "{}")!!)) }.getOrDefault(Workspace())

    private fun open() {
        space = cached(spaceKey())
        val profile = runCatching { JSONObject(store.getString("profile." + workspaceId(), "{}")!!) }.getOrDefault(JSONObject())
        profileName = profile.optString("name")
        avatar = profile.optString("avatar")
        saveStatus = "Tersimpan di perangkat"
        if (signedIn) viewModelScope.launch { sync() }
    }

    private fun persist(next: Workspace) {
        space = next
        store.edit().putString(spaceKey(), next.toJson().toString()).apply()
    }

    private fun deleteQueue(): List<JSONObject> = runCatching { JSONArray(store.getString("deletes", "[]")).objects() }.getOrDefault(emptyList())

    private fun writeQueue(rows: List<JSONObject>) = store.edit().putString("deletes", JSONArray(rows).toString()).apply()

    /** Kirim penghapusan tertunda, unggah data lokal, lalu ambil data akun. */
    suspend fun sync(): Unit = syncLock.withLock {
        val session = api.session ?: return@withLock
        saveStatus = "Menyinkronkan..."
        try {
            val before = space
            val queue = deleteQueue().filter { it.optString("userId") == session.userId }
            val remote = withContext(Dispatchers.IO) {
                queue.forEach { api.delete(it.getString("table"), it.getString("id")) }
                api.upload(before, session.userId)
                api.download()
            }
            val done = queue.map { it.getString("id") }.toSet()
            writeQueue(deleteQueue().filterNot { it.getString("id") in done })
            if (api.session?.userId != session.userId) return@withLock
            if (space == before) persist(remote) else viewModelScope.launch { sync() }
            saveStatus = "Tersinkron"
        } catch (e: ApiException) {
            if (e.status == 401 || e.message?.contains("Refresh Token") == true) {
                leave()
                authMessage = "Sesi berakhir. Masuk lagi."
            } else {
                saveStatus = "Belum tersinkron"
            }
        } catch (e: IOException) {
            saveStatus = "Offline, tersimpan di perangkat"
        }
    }

    private fun changed(next: Workspace) {
        persist(next)
        if (signedIn) viewModelScope.launch { sync() } else saveStatus = "Tersimpan di perangkat"
    }

    fun put(kind: Kind, item: Item) {
        val rows = space.list(kind)
        val next = if (rows.any { it.id == item.id }) rows.map { if (it.id == item.id) item else it }
        else if (kind == Kind.EVENTS) rows + item else listOf(item) + rows
        changed(space.with(kind, next))
    }

    fun remove(kind: Kind, id: String) {
        api.session?.let { writeQueue(deleteQueue() + JSONObject().put("userId", it.userId).put("table", kind.table).put("id", id)) }
        changed(space.with(kind, space.list(kind).filterNot { it.id == id }))
        toast("Item dihapus.")
    }

    fun cycleStatus(kind: Kind, item: Item) {
        val next = when (item.status) { "Ide" -> "Dikerjakan"; "Dikerjakan" -> "Selesai"; else -> "Ide" }
        put(kind, item.copy(status = next, updatedAt = nowIso()))
        toast("Status: $next")
    }

    fun clearDevice() {
        store.edit().remove(spaceKey()).apply()
        space = Workspace()
        toast("Perangkat dibersihkan.")
    }

    fun authenticate(mail: String, password: String, signup: Boolean) {
        if (busy) return
        if (!mail.contains('@') || password.length < 8) {
            authSuccess = false
            authMessage = "Isi email yang benar dan kata sandi minimal 8 karakter."
            return
        }
        busy = true
        authMessage = ""
        viewModelScope.launch {
            try {
                val guestData = if (guest) space else null
                val session = withContext(Dispatchers.IO) { if (signup) api.signUp(mail, password) else api.signIn(mail, password) }
                if (session == null) {
                    authSuccess = true
                    authMessage = "Akun dibuat. Cek email untuk konfirmasi, lalu masuk."
                } else {
                    editor.reset()
                    signedIn = true
                    guest = false
                    store.edit().putBoolean("guest", false).apply()
                    page = Page.DASHBOARD
                    open()
                    val pending = guestData ?: store.getString("guestId", null)?.let { cached("space.$it") }
                    if (pending != null && !pending.isEmpty) guestImport = pending
                }
            } catch (e: ApiException) {
                authSuccess = false
                authMessage = when (e.message) {
                    "Invalid login credentials" -> "Email atau kata sandi salah."
                    "Email not confirmed" -> "Email belum dikonfirmasi. Cek kotak masukmu."
                    "User already registered" -> "Email ini sudah terdaftar. Silakan masuk."
                    else -> e.message.orEmpty()
                }
            } catch (e: IOException) {
                authSuccess = false
                authMessage = "Kamu sedang offline. Sambungkan internet untuk masuk."
            } finally {
                busy = false
            }
        }
    }

    fun importGuest() {
        val data = guestImport ?: return
        guestImport = null
        var merged = space
        Kind.entries.forEach { merged = merged.with(it, (data.list(it) + merged.list(it)).distinctBy { x -> x.id }) }
        store.getString("guestId", null)?.let { store.edit().remove("space.$it").apply() }
        changed(merged)
    }

    fun startGuest() {
        guest = true
        store.edit().putBoolean("guest", true).apply()
        page = Page.DASHBOARD
        open()
    }

    private fun leave() {
        editor.reset()
        history.clear()
        guest = false
        signedIn = false
        store.edit().putBoolean("guest", false).apply()
        space = Workspace()
        authMessage = ""
    }

    fun logout() {
        val wasSignedIn = signedIn
        leave()
        if (wasSignedIn) viewModelScope.launch(Dispatchers.IO) { api.signOut() }
    }

    fun saveProfile(name: String = profileName, photo: String = avatar) {
        profileName = name.take(24)
        avatar = photo
        store.edit().putString("profile." + workspaceId(), JSONObject().put("name", profileName).put("avatar", photo).toString()).apply()
    }

    private fun loadPrefs(): Prefs {
        val d = Prefs()
        return runCatching {
            val x = JSONObject(store.getString("prefs", "{}")!!)
            Prefs(
                x.optString("theme", d.theme), x.optString("accent", d.accent), x.optString("bg", d.bg),
                x.optString("labels", d.labels), x.optInt("alpha", d.alpha), x.optInt("radius", d.radius),
                x.optInt("blur", d.blur), x.optInt("shine", d.shine), x.optString("motion", d.motion),
            )
        }.getOrDefault(d)
    }

    fun setStyle(next: Prefs) {
        prefs = next
        store.edit().putString(
            "prefs",
            JSONObject().put("theme", next.theme).put("accent", next.accent).put("bg", next.bg)
                .put("labels", next.labels).put("alpha", next.alpha).put("radius", next.radius)
                .put("blur", next.blur).put("shine", next.shine).put("motion", next.motion).toString(),
        ).apply()
    }
}
