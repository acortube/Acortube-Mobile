package io.github.formathyun.acortube

import android.content.Context
import android.net.ConnectivityManager
import android.util.Log
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.net.URLDecoder
import java.util.UUID

/**
 * 채널·재생목록 구독 (자동 백업). PC 판 tubegetapp/core/subscriptions.py 와 같은 규칙.
 *
 * 구독해 둔 채널/재생목록을 주기적으로 확인해서, 처음 보는 영상만 구독할 때 정한 설정으로 다운로드 목록에 넣는다.
 * 본 영상 ID(seen)를 구독마다 기억해서 같은 영상을 두 번 받지 않는다.
 */
data class Subscription(
    val url: String,
    val kind: String,                       // channel | playlist
    val title: String = "",
    val folder: String = "",                // 저장 폴더 안의 하위 폴더 이름 (비면 제목)
    val options: DownloadOptions = DownloadOptions(),
    val enabled: Boolean = true,
    val initial: String = SubCore.INITIAL_FUTURE,
    val initialized: Boolean = false,       // 첫 확인을 했는지
    val skipShorts: Boolean = true,
    val skipLive: Boolean = true,
    val seen: List<String> = emptyList(),
    val id: String = UUID.randomUUID().toString().replace("-", "").take(12),
    val created: Long = System.currentTimeMillis(),
    val lastChecked: Long = 0L,
    val lastNew: Int = 0,
    val lastError: String = "",
) {
    fun displayTitle() = title.ifBlank { url }

    /** 저장 폴더 안에 만들 하위 폴더 이름 */
    fun folderName() = sanitizeName(folder.ifBlank { title.ifBlank { "Subscription" } })

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("url", url); put("kind", kind); put("title", title); put("folder", folder)
        put("options", options.toJson()); put("enabled", enabled); put("initial", initial)
        put("initialized", initialized); put("skipShorts", skipShorts); put("skipLive", skipLive)
        put("seen", JSONArray(seen)); put("created", created); put("lastChecked", lastChecked)
        put("lastNew", lastNew); put("lastError", lastError)
    }

    companion object {
        fun fromJson(o: JSONObject): Subscription {
            val arr = o.optJSONArray("seen") ?: JSONArray()
            return Subscription(
                url = o.getString("url"),
                kind = o.optString("kind", "channel"),
                title = o.optString("title"),
                folder = o.optString("folder"),
                options = DownloadOptions.fromJson(o.optJSONObject("options")),
                enabled = o.optBoolean("enabled", true),
                initial = o.optString("initial", SubCore.INITIAL_FUTURE),
                initialized = o.optBoolean("initialized", false),
                skipShorts = o.optBoolean("skipShorts", true),
                skipLive = o.optBoolean("skipLive", true),
                seen = (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotEmpty() },
                id = o.optString("id").ifBlank { UUID.randomUUID().toString().replace("-", "").take(12) },
                created = o.optLong("created", System.currentTimeMillis()),
                lastChecked = o.optLong("lastChecked"),
                lastNew = o.optInt("lastNew"),
                lastError = o.optString("lastError"),
            )
        }
    }
}

/** 확인할 때 찾은 영상 하나 */
data class FoundEntry(
    val id: String,
    val url: String,
    val title: String,
    val duration: Double? = null,
    val thumbnail: String? = null,
    val liveStatus: String = "",
    val isShort: Boolean = false,
)

/** 안드로이드에 기대지 않는 구독 규칙 (단위 테스트 대상) */
object SubCore {
    const val CHANNEL_RECENT = 30          // 채널은 최근 영상 이만큼만 확인
    const val SEEN_LIMIT = 5000            // 구독마다 기억하는 영상 ID 최대 개수
    const val RECENT_COUNT = 5

    const val INITIAL_FUTURE = "future"    // 지금 있는 영상은 건너뛰고 앞으로 올라오는 것만
    const val INITIAL_RECENT = "recent"    // 최근 몇 개도 받기
    const val INITIAL_ALL = "all"          // 지금 있는 영상도 모두 받기

    private val CHANNEL_TABS = setOf("videos", "shorts", "streams")
    private val CHANNEL_RE = Regex("^/(@[^/]+|channel/[^/]+|c/[^/]+|user/[^/]+)(/.*)?$")
    private val TAB_SUFFIX = Regex("""\s+-\s+(Videos|Shorts|Live|Streams)$""")

    /**
     * 구독할 수 있는 주소인지: ("channel" | "playlist" | null) to 정리된 주소.
     * 채널 주소는 업로드 영상 탭(/videos)으로 맞춘다 (쇼츠·라이브 탭은 그대로). 영상 하나짜리 주소는 null.
     */
    fun classify(raw: String?): Pair<String?, String> {
        var url = raw?.trim().orEmpty()
        if (url.isEmpty()) return null to url
        if (!Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(url)) url = "https://$url"
        val uri = runCatching { URI(url) }.getOrNull() ?: return null to url
        val host = uri.host?.lowercase().orEmpty()
        if (!(host == "youtube.com" || host.endsWith(".youtube.com"))) return null to url
        val path = uri.rawPath.orEmpty()
        val list = (uri.rawQuery ?: "").split('&')
            .map { it.split('=', limit = 2) }
            .firstOrNull { it[0] == "list" }
            ?.getOrNull(1)
            ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
            .orEmpty()
        if (list.isNotEmpty() && (path == "/playlist" || path == "/watch")) {
            // 믹스·업로드 자동 목록·좋아요·나중에 볼 동영상은 구독 대상이 아님
            if (listOf("RD", "UL", "LL", "WL").any { list.startsWith(it) }) return null to url
            return "playlist" to "https://www.youtube.com/playlist?list=$list"
        }
        val m = CHANNEL_RE.matchEntire(path.trimEnd('/').ifEmpty { "/" }) ?: return null to url
        val base = m.groupValues[1]
        var tab = m.groupValues[2].trim('/').substringBefore('/')
        if (tab !in CHANNEL_TABS) tab = "videos"
        return "channel" to "https://www.youtube.com/$base/$tab"
    }

    /** 채널 이름에 붙어 오는 탭 이름(" - Videos")을 뗀다 */
    fun cleanTitle(title: String) = title.replace(TAB_SUFFIX, "")

    /** yt-dlp -J --flat-playlist 결과 → (재생목록/채널 이름, 영상 목록). 비공개·삭제 영상은 뺀다. */
    fun parseEntries(o: JSONObject): Pair<String, List<FoundEntry>> {
        val title = cleanTitle(o.str("title") ?: o.str("channel") ?: o.str("uploader") ?: "")
        val arr = o.optJSONArray("entries") ?: JSONArray()
        val out = mutableListOf<FoundEntry>()
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            if (e.optString("_type") == "playlist") continue       // 탭 목록이 온 경우는 건너뜀
            val id = e.str("id") ?: continue
            val name = e.optString("title", "")
            if (name.trim().lowercase() in setOf("[private video]", "[deleted video]", "[unavailable video]")) continue
            if (e.optString("availability") in setOf("private", "needs_auth", "premium_only", "subscriber_only")) continue
            val url = e.str("url")?.takeIf { it.startsWith("http") }
                ?: e.str("webpage_url")
                ?: "https://www.youtube.com/watch?v=$id"
            out += FoundEntry(
                id = id, url = url, title = name.ifBlank { id },
                duration = e.num("duration"), thumbnail = thumbnailOf(e),
                liveStatus = e.optString("live_status", "").takeIf { it != "null" }.orEmpty(),
                isShort = "/shorts/" in url,
            )
        }
        return title to out
    }

    /**
     * 이번에 받을 영상을 고르고, 본 영상 ID 를 기록한 새 구독을 돌려준다.
     * entries 는 채널이면 최신순, 재생목록이면 재생목록 순서. 받을 영상은 오래된 것부터.
     */
    fun selectNew(sub: Subscription, entries: List<FoundEntry>): Pair<List<FoundEntry>, Subscription> {
        fun wanted(e: FoundEntry): Boolean = when {
            sub.skipShorts && e.isShort -> false
            e.liveStatus == "is_upcoming" || e.liveStatus == "is_live" -> false  // 아직 받을 수 없음 (다음에 다시 봄)
            sub.skipLive && (e.liveStatus == "was_live" || e.liveStatus == "post_live") -> false
            else -> true
        }

        val seen = sub.seen.toHashSet()
        val order = entries.withIndex().associate { (i, e) -> e.id to i }
        val fresh = entries.filter { it.id !in seen }.distinctBy { it.id }
        val picked = if (!sub.initialized) {
            when (sub.initial) {
                INITIAL_ALL -> fresh.filter(::wanted)
                // 재생목록은 끝이 최근
                INITIAL_RECENT -> (if (sub.kind == "channel") fresh else fresh.reversed()).filter(::wanted).take(RECENT_COUNT)
                else -> emptyList()
            }
        } else {
            fresh.filter(::wanted)
        }
        // 고르지 않은 것도 '본 것'으로 기록 (단, 아직 시작 안 한 라이브는 다음에 다시 본다)
        val newSeen = (sub.seen + fresh.filter { it.liveStatus != "is_upcoming" && it.liveStatus != "is_live" }.map { it.id })
            .takeLast(SEEN_LIMIT)
        // 오래된 것부터 받도록: 채널은 최신순으로 오니 거꾸로, 재생목록은 원래 순서대로
        val sorted = picked.sortedBy { order[it.id] ?: 0 }.let { if (sub.kind == "channel") it.reversed() else it }
        return sorted to sub.copy(initialized = true, seen = newSeen)
    }

    /** 확인용 yt-dlp 인자 (주소 제외) */
    fun checkArgs(sub: Subscription): List<String> {
        val a = mutableListOf(
            "--dump-single-json", "--flat-playlist", "--yes-playlist", "--ignore-errors",
            "--no-warnings", "--encoding", "utf-8",
        )
        if (sub.kind == "channel") a += listOf("--playlist-end", CHANNEL_RECENT.toString())
        return a
    }
}

/** 구독 목록 저장과 확인. 화면과 백그라운드 작업(SubsWorker)이 함께 쓴다. */
object Subscriptions {
    private const val TAG = "Acortube"
    private const val TIMEOUT_MS = 120_000L
    private const val GAP_MS = 3_000L       // 구독 사이 간격 (유튜브 요청 과다 방지)
    const val HOUR_MS = 60L * 60 * 1000

    private val _items = MutableStateFlow<List<Subscription>>(emptyList())
    val items: StateFlow<List<Subscription>> get() = _items

    /** 지금 확인 중인 구독 id (없으면 null) */
    private val _checking = MutableStateFlow<String?>(null)
    val checking: StateFlow<String?> get() = _checking

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> get() = _busy

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private lateinit var app: Context
    private val storeFile by lazy { File(app.filesDir, "subscriptions.json") }

    fun init(context: Context) {
        app = context.applicationContext
        _items.value = load()
    }

    fun get(id: String) = _items.value.firstOrNull { it.id == id }

    fun findByUrl(url: String) = _items.value.firstOrNull { it.url == url }

    /** 지금 받기 화면(카드)의 설정으로 새 구독을 만들고 바로 한 번 확인한다. 이미 있으면 null */
    fun subscribe(
        url: String, kind: String, title: String,
        initial: String, skipShorts: Boolean, skipLive: Boolean,
    ): Subscription? {
        if (findByUrl(url) != null) return null
        val sub = Subscription(
            url = url, kind = kind, title = SubCore.cleanTitle(title),
            options = currentOptions(), initial = initial,
            skipShorts = skipShorts, skipLive = skipLive,
        )
        _items.update { it + sub }
        save()
        checkNow(listOf(sub.id))
        return sub
    }

    /** 구독에 저장할 받기 설정: 지금 카드에서 고른 값 */
    fun currentOptions(): DownloadOptions {
        val p = Settings.prefs.value
        return p.toOptions().copy(tagSmart = p.tags)
    }

    fun setEnabled(id: String, enabled: Boolean) = edit(id) { it.copy(enabled = enabled) }

    fun useCurrentSettings(id: String) = edit(id) { it.copy(options = currentOptions()) }

    fun remove(id: String) {
        _items.update { list -> list.filterNot { it.id == id } }
        save()
        if (_checking.value == id) YoutubeDL.getInstance().destroyProcessById(pid(id))
    }

    private fun edit(id: String, change: (Subscription) -> Subscription) {
        _items.update { list -> list.map { if (it.id == id) change(it) else it } }
        save()
    }

    // ---- 확인 -----------------------------------------------------------------

    /** 화면에서 [지금 확인]: 고른 구독(비면 켜진 구독 모두)을 확인한다. */
    fun checkNow(ids: List<String>? = null) {
        scope.launch { check(ids ?: _items.value.filter { it.enabled }.map { it.id }) }
    }

    /** 앱을 열었을 때: 자동 확인이 켜져 있고 확인한 지 오래됐으면 확인한다. */
    fun checkIfDue() {
        val p = Settings.prefs.value
        if (!p.subsAuto || _items.value.none { it.enabled }) return
        if (System.currentTimeMillis() - Settings.lastSubsCheck < p.subsInterval * HOUR_MS) return
        if (p.subsWifiOnly && isMetered()) return
        checkNow()
    }

    /** 켜진 구독을 모두 확인 (백그라운드 작업용). 끝날 때까지 기다린다. */
    suspend fun checkEnabled(): Int = check(_items.value.filter { it.enabled }.map { it.id })

    private fun isMetered(): Boolean = runCatching {
        app.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered
    }.getOrDefault(false)

    /** 차례로 확인. 새로 찾아 목록에 넣은 영상 수를 돌려준다. */
    private suspend fun check(ids: List<String>): Int {
        if (ids.isEmpty()) return 0
        return mutex.withLock {
            _busy.value = true
            var total = 0
            try {
                Engine.awaitReady()
                ids.forEachIndexed { i, id ->
                    if (i > 0) delay(GAP_MS)
                    total += checkOne(id)
                }
                Settings.lastSubsCheck = System.currentTimeMillis()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "subscription check failed", e)
            } finally {
                _checking.value = null
                _busy.value = false
            }
            total
        }
    }

    private fun pid(id: String) = "sub-$id"

    private suspend fun checkOne(id: String): Int {
        val sub = get(id) ?: return 0
        _checking.value = id
        return try {
            val out = run(sub)
            val (title, entries) = SubCore.parseEntries(JSONObject(out))
            val cur = get(id) ?: return 0                      // 확인하는 동안 구독을 취소함
            val (picked, updated) = SubCore.selectNew(cur.copy(title = cur.title.ifBlank { title }), entries)
            val fresh = enqueue(updated, picked)
            replace(updated.copy(lastChecked = System.currentTimeMillis(), lastNew = fresh, lastError = ""))
            if (fresh > 0) Notifier.subsFound(app, updated, fresh)
            fresh
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (get(id) == null) return 0
            val msg = when (e) {
                is YoutubeDL.CanceledException -> app.getString(R.string.subs_timeout)
                is org.json.JSONException -> app.getString(R.string.err_unknown)
                else -> Errors.explain(app, e.message)
            }
            Log.w(TAG, "check ${sub.url} failed: ${e.message}")
            edit(id) { it.copy(lastChecked = System.currentTimeMillis(), lastNew = 0, lastError = msg) }
            0
        }
    }

    private fun replace(sub: Subscription) = edit(sub.id) { sub }

    /** yt-dlp 로 목록만 빠르게 읽는다. 너무 오래 걸리면 멈춘다. */
    private suspend fun run(sub: Subscription): String = withContext(Dispatchers.IO) {
        val req = YoutubeDLRequest(sub.url)
        req.addOption("--cache-dir", Engine.ytdlpCacheDir())
        req.addCommands(SubCore.checkArgs(sub))
        val watchdog = scope.launch {
            delay(TIMEOUT_MS)
            YoutubeDL.getInstance().destroyProcessById(pid(sub.id))
        }
        try {
            YoutubeDL.getInstance().execute(req, pid(sub.id), null).out
        } finally {
            watchdog.cancel()
        }
    }

    /** 찾은 영상을 다운로드 목록에 넣는다 (이미 받는 중인 주소는 건너뜀). 넣은 개수 */
    private fun enqueue(sub: Subscription, picked: List<FoundEntry>): Int {
        if (picked.isEmpty()) return 0
        val active = Downloads.items.value.filter { it.active }.map { it.url }.toHashSet()
        val opts = sub.options.copy(playlistTitle = sub.folderName(), index = null)
        var n = 0
        for (e in picked) {
            if (e.url in active) continue
            Downloads.add(e.url, e.title, e.thumbnail, opts)
            n++
        }
        return n
    }

    // ---- 저장 -----------------------------------------------------------------

    private fun load(): List<Subscription> = try {
        if (!storeFile.exists()) emptyList() else {
            val arr = JSONArray(storeFile.readText())
            (0 until arr.length()).mapNotNull { i ->
                runCatching { Subscription.fromJson(arr.getJSONObject(i)) }.getOrNull()
            }
        }
    } catch (e: Exception) {
        Log.w(TAG, "subscriptions load failed", e); emptyList()
    }

    @Synchronized
    private fun save() {
        try {
            val arr = JSONArray()
            _items.value.forEach { arr.put(it.toJson()) }
            val tmp = File(storeFile.parentFile, storeFile.name + ".tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(storeFile)) {
                storeFile.writeText(arr.toString()); tmp.delete()
            }
        } catch (e: Exception) {
            Log.w(TAG, "subscriptions save failed", e)
        }
    }
}
