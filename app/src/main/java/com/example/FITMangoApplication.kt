package com.example

import android.app.Application
import androidx.work.Configuration
import com.example.ai.SecureKeyStorage

/** WorkManager can initialize on demand even when Startup providers are not run. */
open class FITMangoApplication : Application(), Configuration.Provider {
    override fun onCreate() {
        super.onCreate()
        SecureKeyStorage.init(this)
        runCatching { SmallMangoWidgets.observeInstalledWidgets(this) }
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()
}
