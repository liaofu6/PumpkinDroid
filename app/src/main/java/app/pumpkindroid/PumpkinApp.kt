package app.pumpkindroid

import android.app.Application
import app.pumpkindroid.data.AppearanceManager
import app.pumpkindroid.engine.EngineManager
import app.pumpkindroid.engine.JavaManager
import app.pumpkindroid.server.ServerManager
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

    override fun onCreate() {
        super.onCreate()
        appearance = AppearanceManager(this)
        engine = EngineManager(this)
        java = JavaManager(this)
        servers = ServerManager(this, engine, java)
        updates = UpdateManager(this, "liaofu6/PumpkinDroid")
        engine.refresh()
        java.refreshVersions()
        updates.checkSilently()
    }
}
