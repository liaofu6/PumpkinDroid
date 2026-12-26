package app.pumpkindroid

import android.app.Application
import app.pumpkindroid.data.AppearanceManager
import app.pumpkindroid.data.LanguageManager
import app.pumpkindroid.data.SourceSettings
import app.pumpkindroid.download.LinkDownloadManager
import app.pumpkindroid.engine.EngineManager
import app.pumpkindroid.engine.JavaManager
import app.pumpkindroid.server.ServerManager
import app.pumpkindroid.shizuku.ShizukuManager
import app.pumpkindroid.update.UpdateManager

class PumpkinApp : Application() {

    lateinit var engine: EngineManager
        private set

    lateinit var java: JavaManager
        private set

    lateinit var servers: ServerManager
        private set

    lateinit var appearance: AppearanceManager
        private set

    lateinit var updates: UpdateManager
        private set

    lateinit var sources: SourceSettings
        private set

    lateinit var language: LanguageManager
        private set

    lateinit var links: LinkDownloadManager
        private set

    lateinit var shizuku: ShizukuManager
        private set

    override fun onCreate() {
        super.onCreate()
        appearance = AppearanceManager(this)
        language = LanguageManager(this)
        sources = SourceSettings(this)
        engine = EngineManager(this, sources)
        java = JavaManager(this, sources)
        shizuku = ShizukuManager(this)
        servers = ServerManager(this, engine, java, shizuku)
        updates = UpdateManager(this, "liaofu6/PumpkinDroid", sources, shizuku)
        links = LinkDownloadManager(this, sources)
        engine.refresh()
        java.refreshVersions()
        updates.checkSilently()
    }
}
