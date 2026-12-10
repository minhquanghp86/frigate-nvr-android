package com.minhquanghp86.frigatenvr.data

import okhttp3.Interceptor
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.Part
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.QueryMap
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import javax.net.ssl.HttpsURLConnection
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/** Thông tin cert HTTPS của server, dùng cho hộp thoại tin cậy. */
data class CertInfo(
    val fingerprint: String,
    val organization: String?,
    val commonName: String?,
    val selfSigned: Boolean,
)

/** Organization trong subject của cert HTTPS mặc định do Frigate tự sinh. */
const val FRIGATE_DEFAULT_CERT_ORG = "FRIGATE DEFAULT CERT"

/** Cấu hình kết nối (URL + chứng chỉ + token) — key để tái tạo client khi thay đổi. */
class NetConfig(
    val baseUrl: String,
    val token: String?,
    val trustSelfSigned: Boolean,
    /** SHA-256 fingerprint (hex, chữ thường) của các cert tự ký đã được chấp nhận. */
    val acceptedCertFingerprints: Set<String> = emptySet(),
    /** fingerprint -> organization (O) của cert đã pin, dùng nhận diện cert mặc định Frigate. */
    val acceptedCertOrgs: Map<String, String> = emptyMap(),
    /** Cho phép tự thay pin khi cert mới vẫn là cert mặc định của Frigate (add-on tạo lại). */
    val autoRotateDefaultCert: Boolean = false,
    /**
     * Gọi khi chấp nhận cert tự ký: (fingerprint, organization, replaceAll).
     * replaceAll = true khi xoay cert mặc định (thay pin cũ).
     */
    val onAcceptCertFingerprint: ((String, String?, Boolean) -> Unit)? = null,
) {
    // Callback không tham gia equals/hashCode: mỗi lần tạo lambda mới là một
    // object khác, nếu tính vào equals thì client sẽ bị build lại liên tục.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is NetConfig) return false
        return baseUrl == other.baseUrl &&
            token == other.token &&
            trustSelfSigned == other.trustSelfSigned &&
            autoRotateDefaultCert == other.autoRotateDefaultCert &&
            acceptedCertFingerprints.map { it.lowercase() }.toSet() ==
            other.acceptedCertFingerprints.map { it.lowercase() }.toSet()
    }

    override fun hashCode(): Int {
        var result = baseUrl.hashCode()
        result = 31 * result + (token?.hashCode() ?: 0)
        result = 31 * result + trustSelfSigned.hashCode()
        result = 31 * result + autoRotateDefaultCert.hashCode()
        result = 31 * result + acceptedCertFingerprints.map { it.lowercase() }.toSet().hashCode()
        return result
    }

    override fun toString(): String =
        "NetConfig(baseUrl=$baseUrl, trustSelfSigned=$trustSelfSigned, " +
            "fingerprints=${acceptedCertFingerprints.sorted()})"
}

interface FrigateApi {

    @GET("api/profile")
    suspend fun profile(): retrofit2.Response<Profile>

    @GET("api/auth")
    suspend fun refreshAuth(): retrofit2.Response<ResponseBody>

    @GET("api/config")
    suspend fun config(): FrigateConfig

    @GET("api/config")
    suspend fun configJson(): kotlinx.serialization.json.JsonElement

    @PUT("api/config/set")
    suspend fun configSet(@Body body: ConfigSetBody): retrofit2.Response<ResponseBody>

    @PUT("api/lpr/reprocess")
    suspend fun reprocessPlate(
        @Query("event_id") eventId: String,
    ): retrofit2.Response<ResponseBody>

    @GET("api/stats/history")
    suspend fun statsHistory(
        @Query("keys") keys: String? = null,
    ): kotlinx.serialization.json.JsonElement

    @GET("api/events")
    suspend fun events(
        @QueryMap params: Map<String, @JvmSuppressWildcards String>,
    ): List<FrigateEvent>

    @GET("api/events/summary")
    suspend fun eventsSummary(
        @Query("timezone") timezone: String,
    ): kotlinx.serialization.json.JsonElement

    @GET("api/events/search")
    suspend fun eventsSearch(
        @QueryMap params: Map<String, @JvmSuppressWildcards String>,
    ): List<FrigateEvent>

    @GET("api/events/{id}")
    suspend fun event(@Path("id") id: String): FrigateEvent

    @GET("api/review")
    suspend fun reviews(
        @QueryMap params: Map<String, @JvmSuppressWildcards String>,
    ): List<ReviewItem>

    @POST("api/reviews/viewed")
    suspend fun markViewed(@Body body: IdsBody): retrofit2.Response<ResponseBody>

    @GET("api/recordings/summary")
    suspend fun recordingsSummary(
        @Query("timezone") timezone: String,
        @Query("cameras") cameras: String = "all",
    ): Map<String, Boolean>

    @GET("api/{camera}/recordings")
    suspend fun recordings(
        @Path("camera") camera: String,
        @Query("after") after: Long,
        @Query("before") before: Long,
    ): kotlinx.serialization.json.JsonElement

    @GET("api/{camera}/recordings/summary")
    suspend fun cameraRecordingsSummary(
        @Path("camera") camera: String,
        @Query("timezone") timezone: String,
    ): List<DayRecordings>

    @DELETE("api/events/{id}")
    suspend fun deleteEvent(@Path("id") id: String): retrofit2.Response<ResponseBody>

    @POST("api/events/{id}/retain")
    suspend fun retainEvent(@Path("id") id: String): retrofit2.Response<ResponseBody>

    @DELETE("api/events/{id}/retain")
    suspend fun unretenEvent(@Path("id") id: String): retrofit2.Response<ResponseBody>

    @POST("api/export/{camera}/start/{start}/end/{end}")
    suspend fun createExport(
        @Path("camera") camera: String,
        @Path("start") start: String,
        @Path("end") end: String,
        @Body body: ExportBody,
    ): kotlinx.serialization.json.JsonElement

    @GET("api/jobs/export/{id}")
    suspend fun exportJob(@Path("id") id: String): kotlinx.serialization.json.JsonElement

    @GET("api/recognized_license_plates")
    suspend fun recognizedLicensePlates(
        @Query("split_joined") splitJoined: String? = null,
    ): kotlinx.serialization.json.JsonElement

    @POST("api/notices/{id}/acknowledge")
    suspend fun acknowledgeNotice(@Path("id") id: String): ResponseBody

    @POST("api/notices/{id}/mute")
    suspend fun muteNotice(@Path("id") id: String): ResponseBody

    @GET("api/profiles")
    suspend fun profiles(): kotlinx.serialization.json.JsonElement

    @POST("api/events/{id}/sub_label")
    suspend fun setSubLabel(
        @Path("id") id: String,
        @Body body: SubLabelBody,
    ): ResponseBody

    @POST("api/events/{id}/recognized_license_plate")
    suspend fun setPlate(
        @Path("id") id: String,
        @Body body: PlateBody,
    ): ResponseBody

    @POST("api/events/{id}/attributes")
    suspend fun setAttributes(
        @Path("id") id: String,
        @Body body: AttributesBody,
    ): ResponseBody

    @POST("api/events/{id}/false_positive")
    suspend fun falsePositive(@Path("id") id: String): ResponseBody

    @POST("api/faces/{old_name}/rename")
    suspend fun renameFace(
        @Path("old_name") oldName: String,
        @Body body: RenameFaceBody,
    ): ResponseBody

    @GET("api/users")
    suspend fun users(): List<FrigateUser>

    @POST("api/users")
    suspend fun createUser(@Body body: NewUserBody): ResponseBody

    @DELETE("api/users/{username}")
    suspend fun deleteUser(@Path("username") username: String): ResponseBody

    @PUT("api/users/{username}/role")
    suspend fun setUserRole(
        @Path("username") username: String,
        @Body body: RoleBody,
    ): ResponseBody

    @PUT("api/users/{username}/password")
    suspend fun setUserPassword(
        @Path("username") username: String,
        @Body body: PasswordBody,
    ): ResponseBody

    @POST("api/faces/{name}/create")
    suspend fun createFace(@Path("name") name: String): ResponseBody

    @Multipart
    @POST("api/faces/{name}/register")
    suspend fun registerFace(
        @Path("name") name: String,
        @Part file: MultipartBody.Part,
    ): ResponseBody

    @POST("api/faces/reprocess")
    suspend fun reprocessFace(@Body body: FaceTrainBody): ResponseBody

    @POST("api/faces/train/{name}/classify")
    suspend fun trainFace(
        @Path("name") name: String,
        @Body body: FaceTrainBody,
    ): ResponseBody

    @POST("api/faces/{name}/delete")
    suspend fun deleteFaceImages(
        @Path("name") name: String,
        @Body body: FaceDeleteBody,
    ): ResponseBody

    @POST("api/faces/{name}/reclassify")
    suspend fun reclassifyFace(
        @Path("name") name: String,
        @Body body: FaceReclassifyBody,
    ): ResponseBody

    @GET("api/faces")
    suspend fun facesApi(): kotlinx.serialization.json.JsonElement

    @POST("api/exports/delete")
    suspend fun deleteExports(@Body body: ExportDeleteBody): ResponseBody

    @GET("api/exports")
    suspend fun exports(): kotlinx.serialization.json.JsonElement

    @GET("api/labels")
    suspend fun labels(): List<String>

    @GET("api/logs/{service}")
    suspend fun logs(@Path("service") service: String): ResponseBody

    @GET("api/recordings/storage")
    suspend fun storage(): kotlinx.serialization.json.JsonElement

    @GET("api/notices")
    suspend fun notices(): kotlinx.serialization.json.JsonElement

    // Frigate 0.18 trả PlainTextResponse (vd "0.18.2-cfa08c5"), không phải JSON object.
    @GET("api/version")
    suspend fun version(): ResponseBody

    @PUT("api/camera/{camera}/set/{feature}")
    suspend fun setCameraFeature(
        @Path("camera") camera: String,
        @Path("feature") feature: String,
        @Body body: CameraSetBody,
    ): retrofit2.Response<ResponseBody>

    @GET("api/stats")
    suspend fun stats(): ResponseBody
}

/**
 * Gắn JWT vào mọi request. KHÔNG xử lý 401 ở đây: việc đăng nhập lại và chạy lại
 * đúng lệnh do FrigateRepository.call() đảm nhiệm (có khoá single-flight), nhờ vậy
 * một lần token hết hạn không làm lỗi bắn lên giao diện khi vẫn tự khôi phục được.
 */
class AuthInterceptor(
    private val tokenProvider: () -> String?,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val builder = chain.request().newBuilder()
        tokenProvider()?.let { builder.header("Authorization", it) }
        return chain.proceed(builder.build())
    }
}

/**
 * Root CA công khai bổ sung. Android 6/7 (API 23-25) không có ISRG Root X1 của
 * Let's Encrypt trong trust store hệ thống, nên các server HTTPS công khai
 * (vd demo.frigate.video) báo "Trust anchor for certification path not found".
 * Đây là chứng chỉ công khai, không phải bí mật.
 */
private const val ISRG_ROOT_X1_PEM = """-----BEGIN CERTIFICATE-----
MIIFazCCA1OgAwIBAgIRAIIQz7DSQONZRGPgu2OCiwAwDQYJKoZIhvcNAQELBQAw
TzELMAkGA1UEBhMCVVMxKTAnBgNVBAoTIEludGVybmV0IFNlY3VyaXR5IFJlc2Vh
cmNoIEdyb3VwMRUwEwYDVQQDEwxJU1JHIFJvb3QgWDEwHhcNMTUwNjA0MTEwNDM4
WhcNMzUwNjA0MTEwNDM4WjBPMQswCQYDVQQGEwJVUzEpMCcGA1UEChMgSW50ZXJu
ZXQgU2VjdXJpdHkgUmVzZWFyY2ggR3JvdXAxFTATBgNVBAMTDElTUkcgUm9vdCBY
MTCCAiIwDQYJKoZIhvcNAQEBBQADggIPADCCAgoCggIBAK3oJHP0FDfzm54rVygc
h77ct984kIxuPOZXoHj3dcKi/vVqbvYATyjb3miGbESTtrFj/RQSa78f0uoxmyF+
0TM8ukj13Xnfs7j/EvEhmkvBioZxaUpmZmyPfjxwv60pIgbz5MDmgK7iS4+3mX6U
A5/TR5d8mUgjU+g4rk8Kb4Mu0UlXjIB0ttov0DiNewNwIRt18jA8+o+u3dpjq+sW
T8KOEUt+zwvo/7V3LvSye0rgTBIlDHCNAymg4VMk7BPZ7hm/ELNKjD+Jo2FR3qyH
B5T0Y3HsLuJvW5iB4YlcNHlsdu87kGJ55tukmi8mxdAQ4Q7e2RCOFvu396j3x+UC
B5iPNgiV5+I3lg02dZ77DnKxHZu8A/lJBdiB3QW0KtZB6awBdpUKD9jf1b0SHzUv
KBds0pjBqAlkd25HN7rOrFleaJ1/ctaJxQZBKT5ZPt0m9STJEadao0xAH0ahmbWn
OlFuhjuefXKnEgV4We0+UXgVCwOPjdAvBbI+e0ocS3MFEvzG6uBQE3xDk3SzynTn
jh8BCNAw1FtxNrQHusEwMFxIt4I7mKZ9YIqioymCzLq9gwQbooMDQaHWBfEbwrbw
qHyGO0aoSCqI3Haadr8faqU9GY/rOPNk3sgrDQoo//fb4hVC1CLQJ13hef4Y53CI
rU7m2Ys6xt0nUW7/vGT1M0NPAgMBAAGjQjBAMA4GA1UdDwEB/wQEAwIBBjAPBgNV
HRMBAf8EBTADAQH/MB0GA1UdDgQWBBR5tFnme7bl5AFzgAiIyBpY9umbbjANBgkq
hkiG9w0BAQsFAAOCAgEAVR9YqbyyqFDQDLHYGmkgJykIrGF1XIpu+ILlaS/V9lZL
ubhzEFnTIZd+50xx+7LSYK05qAvqFyFWhfFQDlnrzuBZ6brJFe+GnY+EgPbk6ZGQ
3BebYhtF8GaV0nxvwuo77x/Py9auJ/GpsMiu/X1+mvoiBOv/2X/qkSsisRcOj/KK
NFtY2PwByVS5uCbMiogziUwthDyC3+6WVwW6LLv3xLfHTjuCvjHIInNzktHCgKQ5
ORAzI4JMPJ+GslWYHb4phowim57iaztXOoJwTdwJx4nLCgdNbOhdjsnvzqvHu7Ur
TkXWStAmzOVyyghqpZXjFaH3pO3JLF+l+/+sKAIuvtd7u+Nxe5AW0wdeRlN8NwdC
jNPElpzVmbUq4JUagEiuTDkHzsxHpFKVK7q4+63SM1N95R1NbdWhscdCb+ZAJzVc
oyi3B43njTOQ5yOf+1CceWxG1bQVs5ZufpsMljq4Ui0/1lvh+wjChP4kqKOJ2qxq
4RgqsahDYVvTH9w7jXbyLeiNdd8XM2w9U/t7y0Ff/9yi0GE44Za4rF2LN9d11TPA
mRGunUHBcnWEvgJBQl9nJEiU0Zsnvgc/ubhPgXRR4Xq37Z0j4r7g1SgEEzwxA57d
emyPxgcYxn/eR44/KJ4EBs+lVDR3veyJm+kXQ99b21/+jh5Xos1AnX5iItreGCc=
-----END CERTIFICATE-----"""

object FrigateNet {

    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    fun normalizeBaseUrl(raw: String): String {
        var url = raw.trim().trimEnd('/')
        if (url.isEmpty()) return url
        if (!url.contains("://")) url = "http://$url"
        return url
    }

    /**
     * Lấy thông tin cert HTTPS của server (chỉ để hiển thị/TOFU trước khi đăng nhập).
     * Dùng OkHttp + trust-all cho bước dò cert; KHÔNG dùng cho request dữ liệu.
     *
     * Không dùng SSLSocket thô: trên Android 6/7 handshake thô tới Frigate hay hỏng
     * ("Handshake failed") do thiếu cấu hình protocol/SNI, trong khi OkHttp kết nối được.
     */
    fun inspectCertificate(baseUrl: String, timeoutMs: Int = 5_000): CertInfo? {
        val url = baseUrl.trim().toHttpUrlOrNull() ?: return null
        if (url.scheme != "https") return null
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        return try {
            val ctx = SSLContext.getInstance("TLS").apply {
                init(null, arrayOf<TrustManager>(trustAll), java.security.SecureRandom())
            }
            val probe = OkHttpClient.Builder()
                .connectTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
                .readTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
                .sslSocketFactory(ctx.socketFactory, trustAll)
                .hostnameVerifier { _, _ -> true }
                .build()
            val request = Request.Builder()
                .url(baseUrl.trimEnd('/') + "/api/version")
                .head()
                .build()
            probe.newCall(request).execute().use { resp ->
                val cert = resp.handshake?.peerCertificates?.firstOrNull() as? X509Certificate
                cert?.let { c ->
                CertInfo(
                    fingerprint = sha256Hex(c),
                    organization = organizationOf(c),
                    commonName = commonNameOf(c),
                        selfSigned = isSelfSigned(c),
                    )
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun organizationOf(cert: X509Certificate): String? =
        cert.subjectX500Principal.name.split(",")
            .firstOrNull { it.trim().startsWith("O=") }
            ?.substringAfter("O=")?.trim()

    fun commonNameOf(cert: X509Certificate): String? =
        cert.subjectX500Principal.name.split(",")
            .firstOrNull { it.trim().startsWith("CN=") }
            ?.substringAfter("CN=")?.trim()

    /** Chỉ cho phép HTTP (không mã hóa) với host LAN riêng tư / localhost. */
    fun isPrivateHost(host: String): Boolean {
        val h = host.trim().lowercase().removeSuffix(".")
        if (h == "localhost" || h.endsWith(".local") || h.endsWith(".lan") ||
            h.endsWith(".ts.net")
        ) {
            return true
        }
        if (h.startsWith("10.") || h.startsWith("192.168.")) return true
        if (h.startsWith("172.")) {
            val second = h.removePrefix("172.").substringBefore('.').toIntOrNull()
            if (second != null && second in 16..31) return true
        }
        // Tailscale CGNAT 100.64.0.0/10 (100.64.x.x – 100.127.x.x)
        if (h.startsWith("100.")) {
            val second = h.removePrefix("100.").substringBefore('.').toIntOrNull()
            if (second != null && second in 64..127) return true
        }
        // IPv6 loopback / link-local / ULA fc00::/7
        if (h == "::1" || h.startsWith("fe80:")) return true
        if (h.contains(":") && (h.startsWith("fc") || h.startsWith("fd"))) return true
        return false
    }

    /** Từ chối HTTP tới host công khai — mật khẩu/token không được đi qua HTTP công khai. */
    fun requireHttpsForPublicHost(baseUrl: String) {
        val parsed = baseUrl.toHttpUrlOrNull() ?: return
        if (parsed.scheme == "http" && !isPrivateHost(parsed.host)) {
            throw IllegalArgumentException(
                "Chỉ cho phép HTTP với địa chỉ LAN riêng tư. " +
                    "Server công khai phải dùng HTTPS.",
            )
        }
    }

    private fun sha256Hex(cert: X509Certificate): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun isSelfSigned(cert: X509Certificate): Boolean {
        return try {
            if (cert.issuerX500Principal != cert.subjectX500Principal) return false
            cert.verify(cert.publicKey)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun systemTrustManager(): X509TrustManager {
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(null as java.security.KeyStore?)
        return factory.trustManagers.filterIsInstance<X509TrustManager>().first()
    }

    /** Trust manager chỉ chứa các root CA bổ sung (nếu parse được). */
    private fun bundledRootTrustManager(): X509TrustManager? = runCatching {
        val factory = java.security.cert.CertificateFactory.getInstance("X.509")
        val cert = factory.generateCertificate(
            ISRG_ROOT_X1_PEM.byteInputStream(),
        ) as X509Certificate
        val store = java.security.KeyStore.getInstance(
            java.security.KeyStore.getDefaultType(),
        ).apply {
            load(null, null)
            setCertificateEntry("isrg-root-x1", cert)
        }
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        tmf.init(store)
        tmf.trustManagers.filterIsInstance<X509TrustManager>().first()
    }.getOrNull()

    private fun combinedTrustManager(vararg managers: X509TrustManager): X509TrustManager {
        val all = managers.toList()
        return object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                var last: CertificateException? = null
                for (tm in all) {
                    try {
                        tm.checkClientTrusted(chain, authType)
                        return
                    } catch (e: CertificateException) {
                        last = e
                    }
                }
                throw last ?: CertificateException("Không có trust manager nào chấp nhận cert.")
            }

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                var last: CertificateException? = null
                for (tm in all) {
                    try {
                        tm.checkServerTrusted(chain, authType)
                        return
                    } catch (e: CertificateException) {
                        last = e
                    }
                }
                throw last ?: CertificateException("Không có trust manager nào chấp nhận cert.")
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> =
                all.flatMap { it.acceptedIssuers.toList() }.toTypedArray()
        }
    }

    /** Trust hệ thống + các root CA bổ sung cho Android cũ. */
    private fun defaultTrustManager(): X509TrustManager {
        val system = systemTrustManager()
        val extra = bundledRootTrustManager() ?: return system
        return combinedTrustManager(system, extra)
    }

    /**
     * Thay thế trust-all cũ.
     *
     * Trước đây: bất kỳ cert nào, bất kỳ host nào cũng được tin, và
     * hostnameVerifier luôn trả true — kẻ tấn công MITM chỉ cần một cert
     * tự ký bất kỳ là đọc được mật khẩu/token.
     *
     * Từ nay: thử trust hệ thống trước. Chỉ khi người dùng đã bật
     * "Tin chứng chỉ tự ký" VÀ cert là self-signed duy nhất, còn hạn,
     * thì mới chấp nhận theo cơ chế TOFU: lần đầu ghi lại fingerprint
     * SHA-256, các lần sau bắt buộc fingerprint phải khớp. Hostname vẫn
     * được kiểm tra bằng verifier mặc định, trừ khi fingerprint đã pin.
     */
    private fun scopedTrustManager(
        config: NetConfig,
        accepted: MutableSet<String>,
    ): Pair<javax.net.ssl.SSLSocketFactory, X509TrustManager> {
        val defaultTm = defaultTrustManager()
        val trustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                defaultTm.checkClientTrusted(chain, authType)
            }

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                try {
                    defaultTm.checkServerTrusted(chain, authType)
                    return
                } catch (e: CertificateException) {
                    if (!config.trustSelfSigned) throw e
                    val certs = chain ?: throw e
                    if (certs.size != 1) throw e
                    val cert = certs[0]
                    if (!isSelfSigned(cert)) throw e
                    cert.checkValidity() // hết hạn thì từ chối
                    val fingerprint = sha256Hex(cert)
                    if (fingerprint in accepted) return

                    // TOFU chỉ áp dụng khi CHƯA pin cert nào. Nếu đã có pin mà cert
                    // khác xuất hiện, từ chối (có thể cert bị đổi hoặc bị MITM);
                    // người dùng có thể xoá pin trong Cài đặt để chấp nhận cert mới.
                    val onAccept = config.onAcceptCertFingerprint
                    val org = organizationOf(cert)

                    if (accepted.isEmpty() && onAccept != null) {
                        onAccept(fingerprint, org, false)
                        accepted.add(fingerprint)
                        return
                    }

                    // Frigate tạo lại cert mặc định mỗi khi add-on bị recreate/update.
                    // Nếu cert mới vẫn là cert mặc định của Frigate và pin cũ cũng vậy thì
                    // tự xoay pin (không bắt người dùng làm gì).
                    if (onAccept != null &&
                        config.autoRotateDefaultCert &&
                        org == FRIGATE_DEFAULT_CERT_ORG
                    ) {
                        onAccept(fingerprint, org, true)
                        accepted.clear()
                        accepted.add(fingerprint)
                        return
                    }

                    throw CertificateException(
                        "Chứng chỉ HTTPS đã thay đổi hoặc chưa được tin " +
                            "(SHA-256: $fingerprint). " +
                            if (accepted.isEmpty()) {
                                "Bật 'Tin chứng chỉ tự ký' rồi đăng nhập lại."
                            } else {
                                "Mở Cài đặt → Kết nối → 'Xoá chứng chỉ đã tin' rồi đăng nhập lại."
                            },
                        e,
                    )
                }
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = defaultTm.acceptedIssuers
        }
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(trustManager), null)
        }
        return sslContext.socketFactory to trustManager
    }

    fun client(
        config: NetConfig,
        tokenProvider: () -> String?,
    ): OkHttpClient {
        requireHttpsForPublicHost(config.baseUrl)
        val builder = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .addInterceptor(AuthInterceptor(tokenProvider))

        if (config.trustSelfSigned) {
            // Tập pin dùng chung cho trust manager + hostname verifier trong cùng
            // handshake: cert vừa được TOFU chấp nhận phải pass luôn bước kiểm tra
            // hostname (Frigate default cert có CN=* và không có SAN).
            val accepted = java.util.concurrent.CopyOnWriteArraySet<String>()
            accepted.addAll(config.acceptedCertFingerprints.map { it.lowercase() })
            val (ssl, tm) = scopedTrustManager(config, accepted)
            builder.sslSocketFactory(ssl, tm)
            // Không dùng hostnameVerifier luôn-true nữa. Dùng verifier mặc định,
            // nhưng cho phép lệch hostname khi cert đã được pin bằng fingerprint.
            val defaultVerifier = HttpsURLConnection.getDefaultHostnameVerifier()
            builder.hostnameVerifier { hostname, session ->
                if (defaultVerifier.verify(hostname, session)) return@hostnameVerifier true
                return@hostnameVerifier try {
                    val cert = session.peerCertificates.firstOrNull() as? X509Certificate
                        ?: return@hostnameVerifier false
                    if (!isSelfSigned(cert)) return@hostnameVerifier false
                    sha256Hex(cert) in accepted
                } catch (_: Exception) {
                    false
                }
            }
        } else {
            // Trust hệ thống + ISRG Root X1 (Android 6/7 thiếu root này).
            val tm = defaultTrustManager()
            val sslContext = SSLContext.getInstance("TLS").apply {
                init(null, arrayOf<TrustManager>(tm), null)
            }
            builder.sslSocketFactory(sslContext.socketFactory, tm)
        }

        if (com.minhquanghp86.frigatenvr.BuildConfig.DEBUG) {
            builder.addInterceptor(
                HttpLoggingInterceptor().apply {
                    level = HttpLoggingInterceptor.Level.BASIC
                },
            )
        }
        return builder.build()
    }

    fun api(client: OkHttpClient, baseUrl: String): FrigateApi =
        Retrofit.Builder()
            .baseUrl(baseUrl.trimEnd('/') + "/")
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(FrigateApi::class.java)
}
