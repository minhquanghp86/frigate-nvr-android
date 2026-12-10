package com.minhquanghp86.frigatenvr

import android.app.Application
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.minhquanghp86.frigatenvr.data.FrigateRepository

private val Context.sessionStore: DataStore<Preferences> by preferencesDataStore(name = "frigate_session")

class FrigateApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // Android 6/7 (API < 29) không hỗ trợ TLS 1.3. Frigate 0.18 dùng nginx cấu hình
        // Mozilla "modern" (chỉ TLSv1.3) nên máy cũ không bắt tay TLS được. Conscrypt
        // bundled cung cấp TLS 1.3 cho các máy này.
        runCatching {
            if (android.os.Build.VERSION.SDK_INT < 29) {
                java.security.Security.insertProviderAt(
                    org.conscrypt.Conscrypt.newProvider(),
                    1,
                )
            }
        }
        com.minhquanghp86.frigatenvr.notify.CrashLog.install(this)
        container = AppContainer(this)
    }
}

class AppContainer(context: Context) {
    val repository: FrigateRepository = FrigateRepository(context, context.sessionStore)
}
