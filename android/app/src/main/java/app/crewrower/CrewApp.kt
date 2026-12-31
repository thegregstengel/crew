package app.crewrower

import android.app.Application
import app.crewrower.data.CrewRepository
import app.crewrower.data.db.CrewDatabase
import app.crewrower.hr.HeartRateMonitor
import app.crewrower.update.UpdatePrefs
import app.crewrower.waterway.WaterwayPackImporter
import app.crewrower.waterway.WaterwayRepository

class CrewApp : Application() {
    lateinit var database: CrewDatabase
        private set
    lateinit var repository: CrewRepository
        private set
    lateinit var waterwayRepository: WaterwayRepository
        private set
    lateinit var waterwayImporter: WaterwayPackImporter
        private set
    lateinit var heartRateMonitor: HeartRateMonitor
        private set
    lateinit var updatePrefs: UpdatePrefs
        private set

    override fun onCreate() {
        super.onCreate()
        database = CrewDatabase.get(this)
        repository = CrewRepository(database)
        waterwayRepository = WaterwayRepository(this)
        waterwayImporter = WaterwayPackImporter(this, waterwayRepository)
        heartRateMonitor = HeartRateMonitor(this)
        updatePrefs = UpdatePrefs(this)
    }
}
