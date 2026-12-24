package io.macmedia.app

import android.app.Application
import io.macmedia.app.data.RemoteRepository

class MacMediaApplication : Application() {
    lateinit var repository: RemoteRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = RemoteRepository(this)
    }
}
