package com.minhquanghp86.frigatenvr.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException

/** Lỗi API đã được dịch sang tiếng Việt cho người dùng. */
class FrigateApiException(message: String) : Exception(message)

class FrigateRepository(
    private val context: Context,
    private val store: DataStore<Preferences>,
) {

    /** Bí mật (mật khẩu / JWT / token HA) chỉ nằm trong EncryptedSharedPreferences. */
    private val secureStorage = SecureStorage(context)

    private fun netConfigFor(baseUrl: String, token: String?, trustSelfSigned: Boolean): NetConfig {
        val pins = secureStorage.getAcceptedCertFingerprints()
        val orgs = secureStorage.getAcceptedCertOrgs()
        val allDefaultOrUnknown = pins.all { pin ->
            val org = orgs[pin.lowercase()] ?: return@all true
            org == FRIGATE_DEFAULT_CERT_ORG
        }
        return NetConfig(
            baseUrl = baseUrl,
            token = token,
            trustSelfSigned = trustSelfSigned,
            acceptedCertFingerprints = pins,
            acceptedCertOrgs = orgs,
            autoRotateDefaultCert = allDefaultOrUnknown,
            onAcceptCertFingerprint = { fp, org, replaceAll ->
                if (replaceAll) {
                    secureStorage.replaceAcceptedCert(fp, org)
                    _notice.value =
                        "Frigate đã tạo chứng chỉ HTTPS mới (bình thường khi cập nhật add-on) — đã cập nhật."
                } else {
                    secureStorage.addAcceptedCertFingerprint(fp, org)
                }
                client = null
                clientKey = null
                api = null
                apiKey = null
            },
        )
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<SessionState>(SessionState.Loading)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    /** Thông báo toàn cục (đăng nhập thất bại, phiên hết hạn...) để UI hiển thị. */
    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    /** Khoá single-flight: nhiều request cùng 401 chỉ đăng nhập lại một lần. */
    private val reauthMutex = Mutex()

    @Volatile
    private var client: OkHttpClient? = null

    @Volatile
    private var clientKey: String? = null

    @Volatile
    private var api: FrigateApi? = null

    @Volatile
    private var apiKey: String? = null

    /** Cache /api/config để màn live mở tức thì (khỏi chờ roundtrip). */
    @Volatile
    private var cfgCache: Pair<Long, FrigateConfig>? = null
    private val cfgTtlMs = 60_000L

    private val _notifyEnabled = MutableStateFlow(false)
    val notifyEnabled: StateFlow<Boolean> = _notifyEnabled.asStateFlow()

    private val _notifyCameras = MutableStateFlow<Set<String>>(emptySet())
    val notifyCameras: StateFlow<Set<String>> = _notifyCameras.asStateFlow()

    data class Integrations(
        val haUrl: String = "",
        val haToken: String = "",
    )

    private val _integrations = MutableStateFlow(Integrations())
    val integrations: StateFlow<Integrations> = _integrations.asStateFlow()

    private val _notifyLabels = MutableStateFlow<Set<String>>(emptySet())
    val notifyLabels: StateFlow<Set<String>> = _notifyLabels.asStateFlow()

    /** Tăng mỗi khi dữ liệu sự kiện thay đổi (xoá...) để các danh sách tự làm mới. */
    private val _dataVersion = MutableStateFlow(0)
    val dataVersion: StateFlow<Int> = _dataVersion.asStateFlow()

    private val current: ServerSession?
        get() = (state.value as? SessionState.Ready)?.session

    // ------------------------------------------------------------------ phiên

    init {
        scope.launch { loadStoredSession() }
    }

    suspend fun configCached(): FrigateConfig {
        val now = System.currentTimeMillis()
        cfgCache?.let { (at, cfg) -> if (now - at < cfgTtlMs) return cfg }
        val cfg = call { config() }
        cfgCache = now to cfg
        return cfg
    }

    suspend fun deleteEvent(id: String) {
        call { deleteEvent(id) }
        _dataVersion.value = _dataVersion.value + 1
    }

    suspend fun setRetained(id: String, retained: Boolean) {
        call { if (retained) retainEvent(id) else unretenEvent(id) }
    }

    suspend fun labels(): List<String> = call { labels() }

    suspend fun logs(service: String): String = call { logs(service) }.string()

    suspend fun storage(): kotlinx.serialization.json.JsonElement = call { storage() }

    suspend fun notices(): kotlinx.serialization.json.JsonElement = call { notices() }

    suspend fun versionText(): String = call { version() }.string().trim()

    suspend fun earliestRecordingDay(): String? = runCatching {
        call { recordingsSummary(java.util.TimeZone.getDefault().id) }.keys.minOrNull()
    }.getOrNull()

    suspend fun statsJson(): kotlinx.serialization.json.JsonObject? =
        runCatching {
            val body = call { stats() }.string()
            kotlinx.serialization.json.Json.parseToJsonElement(body)
                as? kotlinx.serialization.json.JsonObject
        }.getOrNull()

    suspend fun setNotifyEnabled(enabled: Boolean) {
        store.edit { it[KEY_NOTIFY] = enabled }
        _notifyEnabled.value = enabled
    }

    suspend fun setNotifyLabels(labels: Set<String>) {
        store.edit { it[KEY_NOTIFY_LABELS] = labels.joinToString(",") }
        _notifyLabels.value = labels
    }

    suspend fun setNotifyCameras(cameras: Set<String>) {
        store.edit { it[KEY_NOTIFY_CAMS] = cameras.joinToString(",") }
        _notifyCameras.value = cameras
    }

    /** Làm mới profile — role có thể đã đổi sau lần đăng nhập trước. */
    fun refreshProfile() {
        val session = current ?: return
        if (session.token.isNullOrBlank()) return
        scope.launch {
            val profile = runCatching { apiFor(session).profile().body() }.getOrNull() ?: return@launch
            val updated = session.copy(profile = profile)
            runCatching { persist(updated) }
            _state.value = SessionState.Ready(updated)
        }
    }

    private suspend fun loadStoredSession() {
        val prefs = store.data.first()
        _notifyEnabled.value = prefs[KEY_NOTIFY] ?: false
        _notifyCameras.value = prefs[KEY_NOTIFY_CAMS]
            ?.split(",")
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?: emptySet()
        // Migration một lần: chuyển mật khẩu / token / token HA từ DataStore
        // plaintext sang SecureStorage đã mã hóa, rồi xóa key cũ.
        val legacyPass = prefs[KEY_PASS]
        val legacyToken = prefs[KEY_TOKEN]
        val legacyHaToken = prefs[KEY_HA_TOKEN]
        if (legacyPass != null || legacyToken != null || legacyHaToken != null) {
            if (!legacyPass.isNullOrBlank()) secureStorage.putPassword(legacyPass)
            if (!legacyToken.isNullOrBlank()) secureStorage.putToken(legacyToken)
            if (!legacyHaToken.isNullOrBlank()) secureStorage.putHaToken(legacyHaToken)
            store.edit { it.remove(KEY_PASS); it.remove(KEY_TOKEN); it.remove(KEY_HA_TOKEN) }
        }
        _integrations.value = Integrations(
            haUrl = prefs[KEY_HA_URL].orEmpty(),
            haToken = secureStorage.getHaToken(),
        )
        _notifyLabels.value = prefs[KEY_NOTIFY_LABELS]
            ?.split(",")
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?: emptySet()
        val base = prefs[KEY_BASE].orEmpty()
        if (base.isBlank()) {
            _state.value = SessionState.Anonymous
            return
        }
        val session = ServerSession(
            baseUrl = base,
            username = prefs[KEY_USER] ?: "",
            password = secureStorage.getPassword(),
            rememberPassword = prefs[KEY_REMEMBER] ?: false,
            trustSelfSigned = prefs[KEY_TRUST] ?: false,
            token = secureStorage.getToken(),
            authDisabled = prefs[KEY_AUTH_OFF] ?: false,
            go2rtcUrl = prefs[KEY_GO2RTC]?.takeIf { it.isNotBlank() },
        )
        _state.value = if (session.loggedIn) SessionState.Ready(session) else SessionState.Anonymous
        if (session.loggedIn) refreshProfile()
    }

    private suspend fun persist(s: ServerSession) {
        // Bí mật chỉ vào SecureStorage (mã hóa bằng Android Keystore).
        if (s.rememberPassword) secureStorage.putPassword(s.password) else secureStorage.putPassword("")
        secureStorage.putToken(s.token)
        store.edit { p ->
            p[KEY_BASE] = s.baseUrl
            p[KEY_USER] = s.username
            p.remove(KEY_PASS)
            p[KEY_REMEMBER] = s.rememberPassword
            p[KEY_TRUST] = s.trustSelfSigned
            p.remove(KEY_TOKEN)
            p[KEY_AUTH_OFF] = s.authDisabled
            if (s.go2rtcUrl.isNullOrBlank()) p.remove(KEY_GO2RTC) else p[KEY_GO2RTC] = s.go2rtcUrl
        }
    }

    fun noticeShown() {
        _notice.value = null
    }

    // ---------------------------------------------------------------- đăng nhập

    /** Kết quả một lần đăng nhập; [error] = null nghĩa là thành công. */
    private class LoginOutcome(val error: String? = null, val transient: Boolean = false)

    /**
     * Đăng nhập Frigate: POST /api/login rồi lấy JWT từ Set-Cookie (body rỗng).
     * Trả về null nếu thành công, ngược lại là thông báo lỗi tiếng Việt.
     */
    suspend fun signIn(
        baseUrlRaw: String,
        username: String,
        password: String,
        remember: Boolean,
        trustSelfSigned: Boolean,
    ): String? =
        authenticate(baseUrlRaw, username, password, remember, trustSelfSigned).error

    private suspend fun authenticate(
        baseUrlRaw: String,
        username: String,
        password: String,
        remember: Boolean,
        trustSelfSigned: Boolean,
    ): LoginOutcome = withContext(Dispatchers.IO) {
        val base = FrigateNet.normalizeBaseUrl(baseUrlRaw)
        if (base.isBlank()) return@withContext LoginOutcome("Chưa nhập địa chỉ server Frigate.")

        _busy.value = true
        try {
            val client = FrigateNet.client(netConfigFor(base, null, trustSelfSigned)) { null }
            val body = Json.encodeToString(LoginRequest(username.trim(), password))
                .toRequestBody("application/json".toMediaType())
            val request = Request.Builder().url("$base/api/login").post(body).build()

            val (code, text, token) = client.newCall(request).execute().use { resp ->
                val content = resp.body?.string().orEmpty()
                Triple(resp.code, content, tokenFrom(resp.headers.values("Set-Cookie"), content))
            }

            when {
                code == 401 || (code == 403) ->
                    LoginOutcome("Sai tài khoản hoặc mật khẩu (Frigate trả ${code}).")

                code == 404 && text.contains("Authentication is disabled", ignoreCase = true) -> {
                    // Frigate tắt xác thực -> dùng ẩn danh (port 5000 hoặc auth.enabled=false)
                    val session = ServerSession(
                        baseUrl = base,
                        username = username.trim().ifBlank { "Ẩn danh" },
                        password = password,
                        rememberPassword = remember,
                        trustSelfSigned = trustSelfSigned,
                        token = null,
                        authDisabled = true,
                        go2rtcUrl = current?.go2rtcUrl,
                    )
                    persist(session)
                    _state.value = SessionState.Ready(session)
                    LoginOutcome()
                }

                !resp2xx(code) -> LoginOutcome(
                    "Server trả lỗi HTTP $code khi đăng nhập.",
                    transient = code >= 500,
                )

                token == null -> LoginOutcome(
                    "Đăng nhập thành công nhưng không lấy được JWT — kiểm tra lại địa chỉ server.",
                )

                else -> {
                    val cfg = netConfigFor(base, token, trustSelfSigned)
                    val api = FrigateNet.api(FrigateNet.client(cfg) { token }, base)
                    val profile = runCatching { api.profile().body() }.getOrNull()
                    val session = ServerSession(
                        baseUrl = base,
                        username = username.trim(),
                        password = password,
                        rememberPassword = remember,
                        trustSelfSigned = trustSelfSigned,
                        token = token,
                        authDisabled = false,
                        profile = profile,
                        go2rtcUrl = current?.go2rtcUrl,
                    )
                    persist(session)
                    _state.value = SessionState.Ready(session)
                    LoginOutcome()
                }
            }
        } catch (e: javax.net.ssl.SSLException) {
            LoginOutcome(
                "Không kết nối được $base: lỗi chứng chỉ HTTPS (${e.message ?: "handshake"}). " +
                    "Nếu server dùng chứng chỉ tự ký, hãy bật “Tin chứng chỉ tự ký” " +
                    "hoặc bấm Đăng nhập lại để app hỏi tin chứng chỉ.",
                transient = true,
            )
        } catch (e: IOException) {
            LoginOutcome(
                "Không kết nối được $base: ${e.message ?: "lỗi mạng"}.",
                transient = true,
            )
        } catch (e: Exception) {
            LoginOutcome(
                "Lỗi đăng nhập: ${e.message ?: e.javaClass.simpleName}",
                transient = true,
            )
        } finally {
            _busy.value = false
        }
    }

    private fun resp2xx(code: Int) = code in 200..299

    private fun tokenFrom(cookies: List<String>, body: String): String? {
        var fallback: String? = null
        for (cookie in cookies) {
            val pair = cookie.substringBefore(';')
            val name = pair.substringBefore('=').trim()
            val value = pair.substringAfter('=', "").trim()
            if (value.isBlank()) continue
            if (name == "frigate_token" || name.endsWith("_token")) return value
            if (fallback == null && name.isNotBlank()) fallback = value
        }
        // Một số reverse-proxy đặt token vào body JSON.
        return fallback ?: runCatching {
            Json.decodeFromString<LoginBody>(body).access_token
        }.getOrNull()
    }

    suspend fun signOut() {
        val session = current ?: return
        withContext(Dispatchers.IO) {
            runCatching {
                val c = clientFor(session)
                c.newCall(Request.Builder().url("${session.baseUrl}/api/logout").build())
                    .execute().close()
            }
        }
        store.edit { it.clear() }
        secureStorage.clearSecrets()
        client = null
        clientKey = null
        api = null
        apiKey = null
        _state.value = SessionState.Anonymous
    }

    /** Cập nhật cài đặt server mà không cần đăng nhập lại (tín hiệu, mật khẩu...). */
    suspend fun updateSettings(
        baseUrlRaw: String? = null,
        username: String? = null,
        password: String? = null,
        remember: Boolean? = null,
        trustSelfSigned: Boolean? = null,
        go2rtcUrl: String? = null,
    ): String? {
        val session = current ?: return "Chưa đăng nhập."
        val base = baseUrlRaw?.let { FrigateNet.normalizeBaseUrl(it) } ?: session.baseUrl
        if (base.isBlank()) return "Địa chỉ server không được rỗng."
        val changed = base != session.baseUrl
        val updated = session.copy(
            baseUrl = base,
            username = username ?: session.username,
            password = password ?: session.password,
            rememberPassword = remember ?: session.rememberPassword,
            trustSelfSigned = trustSelfSigned ?: session.trustSelfSigned,
            go2rtcUrl = go2rtcUrl?.trim()?.ifBlank { null } ?: session.go2rtcUrl,
        )
        persist(updated)
        client = null
        clientKey = null
        api = null
        apiKey = null
        _state.value = SessionState.Ready(updated)
        return null
    }

    // ---------------------------------------------------------------- mạng API

    private fun clientFor(session: ServerSession): OkHttpClient {
        val cfg = netConfigFor(session.baseUrl, session.authHeader, session.trustSelfSigned)
        val key = "$cfg|${secureStorage.getAcceptedCertFingerprints().sorted()}"
        if (client != null && clientKey == key) return client!!
        val built = FrigateNet.client(cfg) { current?.authHeader }
        client = built
        clientKey = key
        return built
    }

    /**
     * Kiểm tra cert trước khi đăng nhập. Trả về prompt nếu cần người dùng xác nhận
     * (cert tự ký lần đầu, hoặc cert đổi khác cert mặc định của Frigate).
     * Cert mặc định của Frigate bị xoay (add-on recreate) được tự động cập nhật.
     */
    suspend fun certPromptFor(baseUrlRaw: String, trustSelfSigned: Boolean): CertPrompt? {
        if (!trustSelfSigned) return null
        val base = FrigateNet.normalizeBaseUrl(baseUrlRaw)
        if (base.isBlank()) return null
        val info = withContext(Dispatchers.IO) { FrigateNet.inspectCertificate(base) } ?: return null
        if (!info.selfSigned) return null
        val fp = info.fingerprint.lowercase()
        val pins = secureStorage.getAcceptedCertFingerprints().map { it.lowercase() }.toSet()
        if (fp in pins) return null

        if (pins.isEmpty()) {
            return CertPrompt(fp, info.organization, info.commonName, replacing = false)
        }

        val orgs = secureStorage.getAcceptedCertOrgs()
        val allDefault = pins.all { pin ->
            (orgs[pin] ?: FRIGATE_DEFAULT_CERT_ORG) == FRIGATE_DEFAULT_CERT_ORG
        }
        if (allDefault && info.organization == FRIGATE_DEFAULT_CERT_ORG) {
            acceptCertificate(CertPrompt(fp, info.organization, info.commonName, replacing = true))
            return null
        }
        return CertPrompt(fp, info.organization, info.commonName, replacing = true)
    }

    fun acceptCertificate(prompt: CertPrompt) {
        if (prompt.replacing) {
            secureStorage.replaceAcceptedCert(prompt.fingerprint, prompt.organization)
        } else {
            secureStorage.addAcceptedCertFingerprint(prompt.fingerprint, prompt.organization)
        }
        client = null
        clientKey = null
        api = null
        apiKey = null
    }

    data class CertPrompt(
        val fingerprint: String,
        val organization: String?,
        val commonName: String?,
        val replacing: Boolean,
    )

    /** Xoá các fingerprint cert tự ký đã tin (dùng khi Frigate đổi cert). */
    fun clearTrustedCertificates() {
        secureStorage.clearAcceptedCertFingerprints()
        client = null
        clientKey = null
        api = null
        apiKey = null
    }

    fun okhttp(): OkHttpClient {
        val session = current ?: throw FrigateApiException("Chưa đăng nhập server Frigate.")
        return clientFor(session)
    }

    fun session(): ServerSession? = current

    private fun apiFor(session: ServerSession): FrigateApi {
        val pinsKey = secureStorage.getAcceptedCertFingerprints().sorted().joinToString(",")
        val key = "${session.baseUrl}|${session.authHeader}|${session.trustSelfSigned}|$pinsKey"
        if (api != null && apiKey == key) return api!!
        val built = FrigateNet.api(clientFor(session), session.baseUrl)
        api = built
        apiKey = key
        return built
    }

    /** Nội dung lỗi FastAPI (field nào sai...) để hiển thị thay vì chỉ mã HTTP. */
    private fun errorDetail(e: HttpException): String {
        val body = runCatching { e.response()?.errorBody()?.string() }.getOrNull() ?: return ""
        val compact = body.replace(Regex("\\s+"), " ").trim()
        if (compact.isBlank()) return ""
        val message = runCatching {
            val obj = kotlinx.serialization.json.Json.parseToJsonElement(compact)
                as? kotlinx.serialization.json.JsonObject
            (obj?.get("message") ?: obj?.get("detail"))
                ?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
        }.getOrNull()
        return " — " + (message?.takeIf { it.isNotBlank() } ?: compact.take(240))
    }

    /** Kết quả một lần thử đăng nhập lại ngầm khi token hết hạn. */
    private enum class Reauth {
        /** Đã có token mới — chạy lại lệnh được. */
        Renewed,

        /** Không thể tự đăng nhập nữa — đã chuyển về màn hình đăng nhập. */
        NeedLogin,

        /** Lỗi mạng/tạm thời — giữ nguyên phiên cũ, chưa đăng xuất người dùng. */
        Transient,
    }

    /** Dịch HttpException sang thông báo tiếng Việt cho người dùng. */
    private fun httpError(e: HttpException): FrigateApiException {
        val detail = errorDetail(e)
        return when (e.code()) {
            401 -> FrigateApiException("Phiên đăng nhập hết hạn — đăng nhập lại.")
            403 -> FrigateApiException(
                "Tài khoản không có quyền trên camera này (403).$detail",
            )
            404 -> FrigateApiException("Không tìm thấy dữ liệu (404).$detail")
            400 -> FrigateApiException("Yêu cầu không hợp lệ (400).$detail")
            422 -> FrigateApiException("Server từ chối tham số (422).$detail")
            else -> FrigateApiException("Server trả lỗi HTTP ${e.code()}.$detail")
        }
    }

    /**
     * Chạy một lệnh API với phiên hiện tại. Nếu token đã hết hạn (401) thì đăng nhập
     * lại ngầm rồi chạy lại đúng lệnh đó — người dùng không thấy màn hình lỗi
     * "Phiên đăng nhập hết hạn" oan uổng chỉ vì mở app sau một thời gian dài.
     */
    suspend fun <T> call(block: suspend FrigateApi.() -> T): T {
        val session = current ?: throw FrigateApiException("Chưa đăng nhập server Frigate.")
        try {
            return apiFor(session).block()
        } catch (e: HttpException) {
            if (e.code() == 401) {
                when (reauthenticate(session.token)) {
                    Reauth.Renewed -> {
                        val renewed = current
                        if (renewed != null) {
                            try {
                                return apiFor(renewed).block()
                            } catch (retry: HttpException) {
                                throw httpError(retry)
                            } catch (retry: FrigateApiException) {
                                throw retry
                            } catch (retry: Exception) {
                                throw FrigateApiException(
                                    retry.message ?: "Lỗi kết nối tới Frigate.",
                                )
                            }
                        }
                    }

                    Reauth.Transient -> throw FrigateApiException(
                        "Phiên đăng nhập đã hết hạn nhưng chưa kết nối được tới Frigate " +
                            "để đăng nhập lại. Kiểm tra mạng rồi thử lại.",
                    )

                    Reauth.NeedLogin -> Unit
                }
            }
            throw httpError(e)
        } catch (e: FrigateApiException) {
            throw e
        } catch (e: Exception) {
            throw FrigateApiException(e.message ?: "Lỗi kết nối tới Frigate.")
        }
    }

    /**
     * Token không còn hợp lệ (401): đăng nhập lại âm thầm bằng mật khẩu đã lưu.
     *
     * - Single-flight bằng [reauthMutex]: khi mở app, nhiều request có thể cùng nhận
     *   401 nhưng chỉ một lần POST /api/login; các request còn lại thấy token đã đổi
     *   nên chạy lại ngay.
     * - [Reauth.Transient] giữ nguyên phiên để lần sau thử lại, không xoá token.
     *
     * Vì sao cần: Frigate chỉ tự gia hạn JWT khi token đi qua cookie (`frigate_token`).
     * App gửi header Authorization nên token hết hạn cứng sau `auth.session_length`
     * (mặc định 24 giờ). Trước đây request lỗi 401 bị đẩy thẳng lên UI, còn việc đăng
     * nhập lại diễn ra song song nên phải bấm "tải lại" mới xem được.
     */
    private suspend fun reauthenticate(failedToken: String?): Reauth {
        val quick = current
        if (quick != null && quick.loggedIn && quick.token != failedToken) return Reauth.Renewed

        return reauthMutex.withLock {
            val session = current ?: return@withLock Reauth.NeedLogin
            if (session.authDisabled) return@withLock Reauth.Renewed
            if (session.loggedIn && session.token != failedToken) return@withLock Reauth.Renewed

            if (session.rememberPassword && session.password.isNotBlank()) {
                val outcome = authenticate(
                    session.baseUrl,
                    session.username,
                    session.password,
                    true,
                    session.trustSelfSigned,
                )
                if (outcome.error == null) {
                    _notice.value = "Đã tự động đăng nhập lại."
                    return@withLock Reauth.Renewed
                }
                // Lỗi mạng: giữ token cũ để lần sau thử lại, không bắt nhập mật khẩu.
                if (outcome.transient) return@withLock Reauth.Transient
            }

            val cleared = session.copy(token = null)
            persist(cleared)
            _state.value = SessionState.Anonymous
            _notice.value = "Phiên đăng nhập hết hạn — vui lòng đăng nhập lại."
            Reauth.NeedLogin
        }
    }

    // --------------------------------------------------------------- media URL

    fun url(path: String): String {
        val session = current ?: throw FrigateApiException("Chưa đăng nhập server Frigate.")
        return session.baseUrl.trimEnd('/') + path
    }

    fun eventThumbnail(id: String) = url("/api/events/$id/thumbnail.jpg")

    /** Ảnh đẹp nhất gần đây của một nhãn trên camera (dùng làm ảnh dự phòng). */
    fun bestSnapshot(camera: String, label: String) = url("/api/$camera/$label/best.jpg")

    /** Ảnh chụp từ bản ghi tại thời điểm bất kỳ (dùng để xem trước khi tua timeline). */
    /** Segment ghi hình (epoch giây) trong khoảng [after, before) — dùng để map offset HLS <-> giờ thực. */
    suspend fun recordingSegments(camera: String, after: Long, before: Long): List<Pair<Double, Double>> =
        call { recordings(camera, after, before) }.let { el ->
            val arr = el as? kotlinx.serialization.json.JsonArray ?: return@let emptyList()
            arr.mapNotNull { row ->
                val obj = row as? kotlinx.serialization.json.JsonObject ?: return@mapNotNull null
                fun num(key: String) = (obj[key] as? kotlinx.serialization.json.JsonPrimitive)
                    ?.content?.toDoubleOrNull()
                val start = num("start_time") ?: return@mapNotNull null
                val end = num("end_time") ?: return@mapNotNull null
                start to end
            }
        }

    fun recordingSnapshot(camera: String, epoch: Double, height: Int = 180) =
        url("/api/$camera/recordings/$epoch/snapshot.jpg?height=$height")

    suspend fun reviewsList(
        limit: Int = 80,
        reviewed: Boolean? = null,
        severity: String? = null,
    ): List<ReviewItem> {
        val params = mutableMapOf("limit" to limit.toString())
        reviewed?.let { params["reviewed"] = if (it) "1" else "0" }
        severity?.let { params["severity"] = it }
        return call { reviews(params) }
    }

    suspend fun markReviewsViewed(ids: List<String>, reviewed: Boolean = true) {
        call { markViewed(IdsBody(ids, reviewed)) }
    }
    fun eventSnapshot(id: String) = url("/api/events/$id/snapshot.jpg?bbox=1")

    /** Snapshot gốc, không vẽ box (dùng để train khuôn mặt). */
    fun eventSnapshotRaw(id: String) = url("/api/events/$id/snapshot.jpg")
    fun eventClip(id: String) = url("/api/events/$id/clip.mp4")
    fun cameraLatest(camera: String) = url("/api/$camera/latest.jpg")
    fun cameraMjpeg(camera: String, fps: Int, height: Int, boxes: Boolean = false) =
        url("/api/$camera?fps=$fps&height=$height" + if (boxes) "&bbox=1" else "")
    fun reviewClip(id: String) = url("/api/review/$id/clip.mp4")

    /** mp4 của một khoảng thời gian (dùng để tải 1 khung giờ ghi hình). */
    fun clipRange(camera: String, startSec: Long, endSec: Long): String =
        url("/api/$camera/start/$startSec/end/$endSec/clip.mp4")

    /**
     * HLS của một khung giờ ghi hình. Frigate phục vụ HLS qua nginx-vod ở /vod/...
     * (KHÔNG phải /api/vod/... — đường đó chỉ trả JSON mapping nên player báo
     * ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED). Kèm timezone để khớp giờ app hiển thị.
     */
    fun vodHour(day: String, hour: String, camera: String): String {
        val (y, m, d) = day.split("-")
        val tz = java.util.TimeZone.getDefault().id.replace("/", ",")
        return url("/vod/$y-$m/$d/$hour/$camera/$tz/master.m3u8")
    }

    // ------------------------------------------------------------ advanced search

    /** Tìm các sự kiện có ảnh giống sự kiện đã cho (thumbnail search của Frigate). */
    suspend fun similarEvents(eventId: String, limit: Int = 12): List<FrigateEvent> =
        call {
            eventsSearch(
                mapOf(
                    "event_id" to eventId,
                    "search_type" to "thumbnail",
                    "limit" to limit.toString(),
                    "include_thumbnails" to "0",
                ),
            )
        }

    /** Danh sách biển số đã nhận diện (LPR), đã tách các biển ghép. */
    suspend fun licensePlates(): List<String> {
        val element = call { recognizedLicensePlates("1") }
        return (element as? kotlinx.serialization.json.JsonArray)
            ?.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
            ?.filter { it.isNotBlank() }
            ?: emptyList()
    }

    suspend fun configJson(): kotlinx.serialization.json.JsonElement = call { configJson() }

    /** Bật/tắt một tính năng AI (lpr | face_recognition) cho 1 camera — áp dụng ngay, không restart. */
    suspend fun setCameraAi(camera: String, feature: String, enabled: Boolean) {
        val data = kotlinx.serialization.json.buildJsonObject {
            putJsonObject("cameras") {
                putJsonObject(camera) {
                    putJsonObject(feature) { put("enabled", enabled) }
                }
            }
        }
        call {
            configSet(
                ConfigSetBody(
                    requiresRestart = 0,
                    updateTopic = "config/cameras/$camera/$feature",
                    configData = data,
                ),
            )
        }
    }

    /** Bật/tắt tính năng AI ở cấp global (lpr | face_recognition). */
    suspend fun setGlobalAi(feature: String, enabled: Boolean) {
        val data = kotlinx.serialization.json.buildJsonObject {
            putJsonObject(feature) { put("enabled", enabled) }
        }
        call {
            configSet(
                ConfigSetBody(
                    requiresRestart = 0,
                    updateTopic = "config/$feature",
                    configData = data,
                ),
            )
        }
    }

    /** OCR lại biển số cho một sự kiện xe (PUT /api/lpr/reprocess?event_id=…). */
    suspend fun reprocessPlate(eventId: String) {
        call { reprocessPlate(eventId) }
    }

    /** Lịch sử stats của server (dùng để nạp sẵn biểu đồ). */
    suspend fun statsHistory(): kotlinx.serialization.json.JsonElement = call { statsHistory(null) }

    /**
     * Số sự kiện hôm nay theo từng camera.
     *
     * KHÔNG dùng /api/events/summary: endpoint đó trả danh sách sự kiện đầy đủ
     * (~10 MB với nhiều camera) và không có trường count -> vừa sai vừa OOM trên
     * box RAM thấp. Dùng /api/events giới hạn 500, không thumbnail, cache 60 giây.
     */
    @Volatile
    private var eventsTodayCache: Pair<Long, Map<String, Int>>? = null

    suspend fun eventsToday(force: Boolean = false): Map<String, Int> {
        val now = System.currentTimeMillis()
        eventsTodayCache?.let { (at, value) ->
            if (!force && now - at < 60_000) return value
        }
        return runCatching {
            val startOfDay = java.time.LocalDate.now()
                .atStartOfDay(java.time.ZoneId.systemDefault())
                .toEpochSecond()
            val list = call {
                events(
                    mapOf(
                        "after" to startOfDay.toString(),
                        "limit" to "500",
                        "include_thumbnails" to "0",
                    ),
                )
            }
            val counts = list.groupingBy { it.camera }.eachCount()
            eventsTodayCache = System.currentTimeMillis() to counts
            counts
        }.getOrDefault(emptyMap())
    }

    suspend fun users(): List<FrigateUser> = runCatching { call { users() } }
        .getOrDefault(emptyList())

    suspend fun createUser(username: String, password: String, role: String) {
        call { createUser(NewUserBody(username, password, role)) }
    }

    suspend fun deleteUser(username: String) {
        call { deleteUser(username) }
    }

    suspend fun acknowledgeNotice(id: String) {
        call { acknowledgeNotice(id) }
    }

    suspend fun muteNotice(id: String) {
        call { muteNotice(id) }
    }

    data class ProfileState(val profiles: List<String>, val active: String?)

    suspend fun profiles(): ProfileState = runCatching {
        val obj = call { profiles() } as? kotlinx.serialization.json.JsonObject
        val list = (obj?.get("profiles") as? kotlinx.serialization.json.JsonArray)
            ?.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
            ?: emptyList()
        val active = (obj?.get("active_profile")
                as? kotlinx.serialization.json.JsonPrimitive)?.content
        ProfileState(list, active?.takeIf { it != "none" })
    }.getOrDefault(ProfileState(emptyList(), null))

    /** Kích hoạt profile cấu hình (null = tắt profile). */
    suspend fun setProfile(name: String?) {
        call { setCameraFeature("*", "profile", CameraSetBody(name ?: "none")) }
    }

    suspend fun setEventSubLabel(eventId: String, subLabel: String) {
        call { setSubLabel(eventId, SubLabelBody(subLabel)) }
    }

    suspend fun setEventPlate(eventId: String, plate: String) {
        call { setPlate(eventId, PlateBody(plate)) }
    }

    suspend fun setEventAttributes(eventId: String, attributes: List<String>) {
        call { setAttributes(eventId, AttributesBody(attributes)) }
    }

    suspend fun markFalsePositive(eventId: String) {
        call { falsePositive(eventId) }
    }

    suspend fun renameFace(oldName: String, newName: String) {
        call { renameFace(oldName, RenameFaceBody(newName)) }
    }

    suspend fun setUserRole(username: String, role: String) {
        call { setUserRole(username, RoleBody(role)) }
    }

    suspend fun setUserPassword(username: String, password: String) {
        call { setUserPassword(username, PasswordBody(password)) }
    }

    // ------------------------------------------------------- cast ngoài LAN

    suspend fun setIntegrations(haUrl: String, haToken: String) {
        val trimmedUrl = haUrl.trim().trimEnd('/')
        if (trimmedUrl.isNotBlank()) FrigateNet.requireHttpsForPublicHost(trimmedUrl)
        val clean = Integrations(
            haUrl = haUrl.trim().trimEnd('/'),
            haToken = haToken.trim(),
        )
        secureStorage.putHaToken(clean.haToken)
        store.edit {
            it[KEY_HA_URL] = clean.haUrl
            it.remove(KEY_HA_TOKEN)
        }
        _integrations.value = clean
    }

    // Client riêng cho HA: không interceptor, timeout rõ ràng để lỗi dễ đọc.
    private val castClient: okhttp3.OkHttpClient by lazy {
        okhttp3.OkHttpClient.Builder()
            .connectTimeout(6, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .callTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }

    private fun plainClient(): okhttp3.OkHttpClient = castClient

    private fun plainCall(request: okhttp3.Request): String =
        plainClient().newCall(request).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw FrigateApiException("HTTP ${resp.code}: ${body.take(200)}")
            }
            body
        }

    data class CastCheck(val label: String, val ok: Boolean, val detail: String)

    private suspend fun haService(domain: String, service: String, body: String) {
        val cfg = _integrations.value
        if (cfg.haUrl.isBlank() || cfg.haToken.isBlank()) {
            throw FrigateApiException("Chưa cấu hình Home Assistant URL + token.")
        }
        plainCall(
            okhttp3.Request.Builder()
                .url("${cfg.haUrl}/api/services/$domain/$service")
                .header("Authorization", "Bearer ${cfg.haToken}")
                .post(body.toRequestBody("application/json".toMediaType()))
                .build(),
        )
    }

    /** Danh sách media_player của HA (kèm entity_id để chọn đúng giao thức). */
    suspend fun haMediaPlayers(): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        val cfg = _integrations.value
        if (cfg.haUrl.isBlank() || cfg.haToken.isBlank()) {
            throw FrigateApiException("Chưa cấu hình Home Assistant URL + token.")
        }
        val body = plainCall(
            okhttp3.Request.Builder()
                .url("${cfg.haUrl}/api/states")
                .header("Authorization", "Bearer ${cfg.haToken}")
                .build(),
        )
        val arr = kotlinx.serialization.json.Json.parseToJsonElement(body)
            as? kotlinx.serialization.json.JsonArray ?: return@withContext emptyList()
        arr.mapNotNull { it as? kotlinx.serialization.json.JsonObject }
            .filter {
                (it["entity_id"] as? kotlinx.serialization.json.JsonPrimitive)
                    ?.content?.startsWith("media_player.") == true
            }
            .mapNotNull { obj ->
                val id = (obj["entity_id"] as? kotlinx.serialization.json.JsonPrimitive)
                    ?.content ?: return@mapNotNull null
                val attrs = obj["attributes"] as? kotlinx.serialization.json.JsonObject
                val name = (attrs?.get("friendly_name")
                        as? kotlinx.serialization.json.JsonPrimitive)?.content ?: id
                val state = (obj["state"] as? kotlinx.serialization.json.JsonPrimitive)
                    ?.content.orEmpty()
                if (state == "unavailable") null else id to name
            }
    }

    /**
     * Cast HLS/MP4 tới một thiết bị qua Home Assistant, thử lần lượt:
     * 1) media_player.play_media (HLS) 2) play_media (MP4) 3) webOS media.viewer 4) Android TV adb VIEW.
     * Trả về mô tả cách đã thành công.
     */
    suspend fun haCast(entityId: String, hlsUrl: String, mp4Url: String): String =
        withContext(Dispatchers.IO) {
            val problems = mutableListOf<String>()
            val idJson = kotlinx.serialization.json.JsonPrimitive(entityId)

            suspend fun tryPlay(url: String, type: String, label: String): String? = try {
                haService(
                    "media_player",
                    "play_media",
                    kotlinx.serialization.json.buildJsonObject {
                        put("entity_id", idJson)
                        put("media_content_id", kotlinx.serialization.json.JsonPrimitive(url))
                        put("media_content_type", kotlinx.serialization.json.JsonPrimitive(type))
                    }.toString(),
                )
                label
            } catch (e: Exception) {
                problems += "$label: ${e.message}"
                null
            }

            tryPlay(hlsUrl, "video", "play_media HLS")?.let { return@withContext it }
            tryPlay(mp4Url, "video/mp4", "play_media MP4")?.let { return@withContext it }

            val isWebOs = entityId.contains("webos")
            val isAndroidTv = entityId.contains("androidtv") || entityId.contains("android_tv") ||
                entityId.contains("atv") || entityId.contains("box")

            if (isWebOs) {
                try {
                    haService(
                        "webostv",
                        "command",
                        """
                        {"entity_id":"$entityId","command":"ssap://media.viewer/open","payload":{"target":"$hlsUrl","title":"FriCam"}}
                        """.trimIndent(),
                    )
                    return@withContext "webOS media.viewer (HLS)"
                } catch (e: Exception) {
                    problems += "webOS media.viewer: ${e.message}"
                }
                try {
                    haService(
                        "webostv",
                        "command",
                        """
                        {"entity_id":"$entityId","command":"ssap://system.launcher/launch",
                         "payload":{"id":"com.webos.app.browser","params":{"target":"$hlsUrl"}}}
                        """.trimIndent(),
                    )
                    return@withContext "webOS mở trình duyệt (HLS)"
                } catch (e: Exception) {
                    problems += "webOS browser: ${e.message}"
                }
            }

            if (isAndroidTv) {
                try {
                    haService(
                        "androidtv",
                        "adb_command",
                        kotlinx.serialization.json.buildJsonObject {
                            put("entity_id", idJson)
                            put(
                                "command",
                                kotlinx.serialization.json.JsonPrimitive(
                                    "am start -a android.intent.action.VIEW " +
                                        "-d \"$mp4Url\" -t \"video/*\"",
                                ),
                            )
                        }.toString(),
                    )
                    return@withContext "Android TV adb VIEW (MP4)"
                } catch (e: Exception) {
                    problems += "Android TV adb: ${e.message}"
                }
            }

            throw FrigateApiException(
                "Không cast được tới $entityId — " + problems.joinToString("; "),
            )
        }

    /** Kiểm tra cấu hình HA: token + số media_player. */
    suspend fun testHomeAssistant(): CastCheck = runCatching {
        val cfg = _integrations.value
        if (cfg.haUrl.isBlank() || cfg.haToken.isBlank()) {
            return@runCatching CastCheck(
                "Home Assistant",
                false,
                "Chưa nhập HA URL hoặc token (Cài đặt → Phát lên màn hình khác).",
            )
        }
        val players = haMediaPlayers()
        CastCheck(
            "Home Assistant",
            true,
            "${cfg.haUrl}/api/states → ${players.size} media_player" +
                if (players.isNotEmpty()) {
                    " (${players.take(5).joinToString(", ") { it.second }})"
                } else {
                    " — chưa có media_player nào trong HA"
                },
        )
    }.getOrElse { e ->
        val cfg = _integrations.value
        CastCheck(
            "Home Assistant",
            false,
            "${cfg.haUrl}/api/states · ${e.javaClass.simpleName}: " +
                (e.message ?: "không có mô tả"),
        )
    }

    // ------------------------------------------------------------ khuôn mặt

    /**
     * Sự kiện có khuôn mặt: person events có sub_label ("unknown" hoặc tên đã đăng ký).
     * after = epoch giây (null = lấy gần nhất).
     */
    suspend fun faceEvents(after: Long? = null, limit: Int = 80): List<FrigateEvent> {
        val params = mutableMapOf(
            "label" to "person",
            "has_snapshot" to "1",
            "limit" to limit.toString(),
            "include_thumbnails" to "1",
        )
        after?.let { params["after"] = it.toString() }
        return call { events(params) }.filter { it.isFaceEvent }
    }

    /** Sự kiện xe đã có biển số nhận diện (LPR), mới nhất trước. */
    suspend fun plateEvents(after: Long? = null, limit: Int = 120): List<FrigateEvent> {
        val params = mutableMapOf(
            // chỉ các nhãn xe mới có thể mang biển số -> giảm dữ liệu tải về
            "labels" to "car,motorcycle,truck,bus,license_plate",
            "has_snapshot" to "1",
            "limit" to limit.toString(),
            "include_thumbnails" to "1",
        )
        after?.let { params["after"] = it.toString() }
        return call { events(params) }.filter { it.recognizedPlate != null }
    }

    suspend fun createFace(name: String) {
        call { createFace(name) }
    }

    suspend fun registerFace(name: String, bytes: ByteArray, fileName: String, mime: String) {
        val body = bytes.toRequestBody(mime.toMediaTypeOrNull())
        val part = okhttp3.MultipartBody.Part.createFormData("file", fileName, body)
        call { registerFace(name, part) }
    }

    suspend fun deleteFaceImages(name: String, ids: List<String>) {
        call { deleteFaceImages(name, FaceDeleteBody(ids)) }
    }

    suspend fun reclassifyFace(name: String, imageId: String, newName: String) {
        call { reclassifyFace(name, FaceReclassifyBody(imageId, newName)) }
    }

    /**
     * Train khuôn mặt từ một sự kiện.
     *
     * Frigate 0.18.2 có lỗi: `train_face(event_id=...)` đọc `event.data["attributes"][0]["box"]`,
     * nhưng nhiều event (kể cả event có sub_label) có `attributes: []` → IndexError → HTTP 500.
     * Fallback: lấy ảnh snapshot sạch của event rồi POST /api/faces/{name}/register để Frigate
     * tự detect & cắt khuôn mặt từ ảnh đó.
     */
    suspend fun trainFaceFromEvent(name: String, eventId: String) {
        try {
            call { trainFace(name, FaceTrainBody(event_id = eventId)) }
            return
        } catch (e: Exception) {
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    okhttp().newCall(
                        okhttp3.Request.Builder().url(eventSnapshotRaw(eventId)).build(),
                    ).execute().use { r ->
                        if (!r.isSuccessful) throw e
                        r.body?.bytes() ?: throw e
                    }
                }.getOrNull()
            } ?: throw e
            try {
                registerFace(name, bytes, "$eventId.jpg", "image/jpeg")
            } catch (_: Exception) {
                throw e
            }
        }
    }

    /**
     * Ảnh nhận diện gần đây (Frigate lưu ở `faces/train/`, trả về trong key "train").
     * Tên file: `<event_id>-<timestamp>-<tên đoán>-<điểm>.webp`.
     */
    suspend fun faceAttempts(limit: Int = 60): List<FaceAttempt> {
        val train = faces()["train"].orEmpty()
        return train.mapNotNull { file ->
            val parts = file.substringBeforeLast('.').split('-')
            if (parts.size < 5) return@mapNotNull null
            val name = parts[3].replace('_', ' ')
            FaceAttempt(
                file = file,
                eventId = parts[0] + "-" + parts[1],
                timestamp = parts[2].toDoubleOrNull() ?: 0.0,
                name = name,
                score = parts[4].toDoubleOrNull() ?: 0.0,
            )
        }.sortedByDescending { it.timestamp }.take(limit)
    }

    /** Gán một ảnh trong faces/train cho tên người (huấn luyện). */
    suspend fun trainFaceFromTrainingFile(name: String, fileName: String) {
        call { trainFace(name, FaceTrainBody(training_file = fileName)) }
    }

    /** Nhận diện lại một ảnh train (Frigate trả tên/điểm mới và đổi tên file). */
    suspend fun reprocessFace(fileName: String): Pair<String, Double>? {
        val res = call { reprocessFace(FaceTrainBody(training_file = fileName)) }.string()
        val obj = kotlinx.serialization.json.Json.parseToJsonElement(res)
            as? kotlinx.serialization.json.JsonObject ?: return null
        val name = (obj["face_name"] as? kotlinx.serialization.json.JsonPrimitive)?.content
            ?: return null
        val score = (obj["score"] as? kotlinx.serialization.json.JsonPrimitive)
            ?.content?.toDoubleOrNull() ?: 0.0
        return name to score
    }

    fun faceAttemptUrl(file: String) = url("/clips/faces/train/$file")

    /** Khuôn mặt đã đăng ký: tên -> danh sách file ảnh. */
    suspend fun faces(): Map<String, List<String>> {
        val element = call { facesApi() }
        val obj = element as? kotlinx.serialization.json.JsonObject ?: return emptyMap()
        return obj.mapValues { (_, value) ->
            (value as? kotlinx.serialization.json.JsonArray)
                ?.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
                ?: emptyList()
        }
    }

    // ------------------------------------------------------------------ export

    data class ExportProgress(val status: String, val step: String, val percent: Double)

    /** Tạo job export; trả về export id. */
    suspend fun createExport(camera: String, startSec: Long, endSec: Long): String? {
        val res = call {
            createExport(camera, startSec.toString(), endSec.toString(), ExportBody())
        }
        val obj = res as? kotlinx.serialization.json.JsonObject ?: return null
        val ok = obj.str("success")?.toBooleanStrictOrNull() ?: true
        if (!ok) return null
        return obj.str("export_id")
    }

    suspend fun exportProgress(exportId: String): ExportProgress? {
        val obj = call { exportJob(exportId) } as? kotlinx.serialization.json.JsonObject
            ?: return null
        return ExportProgress(
            status = obj.str("status") ?: "unknown",
            step = obj.str("current_step") ?: "",
            percent = obj.num("progress_percent") ?: 0.0,
        )
    }

    /** URL tải file export đã hoàn tất (nginx phục vụ /exports/<tên file>). */
    suspend fun exportDownloadUrl(exportId: String): String? {
        val arr = call { exports() } as? kotlinx.serialization.json.JsonArray ?: return null
        val row = arr.mapNotNull { it as? kotlinx.serialization.json.JsonObject }
            .firstOrNull { it.str("id") == exportId } ?: return null
        val path = row.str("video_path") ?: return null
        return url("/exports/" + path.substringAfterLast('/'))
    }

    suspend fun deleteExport(exportId: String) {
        call { deleteExports(ExportDeleteBody(listOf(exportId))) }
    }

    suspend fun exportsList(): List<kotlinx.serialization.json.JsonObject> {
        val arr = call { exports() } as? kotlinx.serialization.json.JsonArray ?: return emptyList()
        return arr.mapNotNull { it as? kotlinx.serialization.json.JsonObject }
    }

    // ------------------------------------------------------------------ go2rtc

    /** go2rtc (mặc định http://<host-frigate>:1984) — luồng gốc, fps đầy đủ. */
    fun go2rtcBase(): String {
        val session = current ?: throw FrigateApiException("Chưa đăng nhập server Frigate.")
        session.go2rtcUrl?.takeIf { it.isNotBlank() }?.let {
            val url = FrigateNet.normalizeBaseUrl(it)
            FrigateNet.requireHttpsForPublicHost(url)
            return url
        }
        val host = runCatching { java.net.URI(session.baseUrl).host }.getOrNull()
            ?: return FrigateNet.normalizeBaseUrl(session.baseUrl)
        if (!FrigateNet.isPrivateHost(host)) {
            throw FrigateApiException(
                "go2rtc (cổng 1984) chỉ dùng trong LAN. Server công khai hãy dùng WHEP.",
            )
        }
        return "http://$host:1984"
    }

    /** WHEP qua proxy có xác thực của Frigate (không cần mở port 1984). */
    fun webRtcEndpoint(stream: String) = url("/api/go2rtc/webrtc?src=$stream")

    /** Bật/tắt tính năng camera (API yêu cầu role admin). */
    suspend fun setCameraFeature(camera: String, feature: String, on: Boolean) {
        call { setCameraFeature(camera, feature, CameraSetBody(if (on) "ON" else "OFF")) }
    }

    fun go2rtcHls(stream: String) = "${go2rtcBase()}/api/stream.m3u8?src=$stream"

    fun go2rtcMp4(stream: String) = "${go2rtcBase()}/api/stream.mp4?src=$stream"

    /**
     * Làm nóng producer của go2rtc trước khi mở live: go2rtc chỉ khởi động luồng khi có consumer,
     * nên mở sớm (rồi hủy sau ~400ms) giúp camera bắt đầu kết nối RTSP trong lúc điều hướng.
     */
    fun warmStream(stream: String) {
        scope.launch {
            runCatching {
                val client = clientFor(current ?: return@launch)
                val call = client.newCall(
                    okhttp3.Request.Builder().url(go2rtcMp4(stream)).build(),
                )
                val job = launch {
                    runCatching { call.execute().use { it.body?.byteStream()?.read() } }
                }
                // Giữ consumer ~6s: đủ để WebRTC nối vào và dùng chung producer,
                // sau đó nhả để không tốn băng thông.
                kotlinx.coroutines.delay(6_000)
                call.cancel()
                job.cancel()
            }
        }
    }

    companion object {
        private val KEY_BASE = stringPreferencesKey("base_url")
        private val KEY_USER = stringPreferencesKey("username")
        // Legacy — chỉ để migration một lần từ plaintext sang SecureStorage.
        private val KEY_PASS = stringPreferencesKey("password")
        private val KEY_TOKEN = stringPreferencesKey("token")
        private val KEY_REMEMBER = booleanPreferencesKey("remember_password")
        private val KEY_TRUST = booleanPreferencesKey("trust_self_signed")
        private val KEY_AUTH_OFF = booleanPreferencesKey("auth_disabled")
        private val KEY_GO2RTC = stringPreferencesKey("go2rtc_url")
        private val KEY_NOTIFY = booleanPreferencesKey("notify_enabled")
        private val KEY_NOTIFY_CAMS = stringPreferencesKey("notify_cameras")
        private val KEY_NOTIFY_LABELS = stringPreferencesKey("notify_labels")
        private val KEY_HA_URL = stringPreferencesKey("ha_url")
        private val KEY_HA_TOKEN = stringPreferencesKey("ha_token")
    }
}
