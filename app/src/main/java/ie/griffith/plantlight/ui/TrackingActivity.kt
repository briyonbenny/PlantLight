package ie.griffith.plantlight.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.room.withTransaction
import ie.griffith.plantlight.PlantLightApp
import ie.griffith.plantlight.PlantLightIntents
import ie.griffith.plantlight.R
import ie.griffith.plantlight.data.LightClassifier
import ie.griffith.plantlight.data.LightLevel
import ie.griffith.plantlight.data.LightReading
import ie.griffith.plantlight.data.LightUnit
import ie.griffith.plantlight.data.LuxAverager
import ie.griffith.plantlight.data.Plant
import ie.griffith.plantlight.data.PlantAdvice
import ie.griffith.plantlight.data.PlantCatalog
import ie.griffith.plantlight.data.SettingsRepository
import ie.griffith.plantlight.data.Spot
import ie.griffith.plantlight.data.TrackingSession
import ie.griffith.plantlight.data.namesFor
import ie.griffith.plantlight.ui.theme.PlantLightTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Live tracking for one saved spot: samples the light sensor every 500 ms and saves the session to Room on Stop. */
class TrackingActivity : ComponentActivity(), SensorEventListener {

    private lateinit var app: PlantLightApp
    private val viewModel: TrackingViewModel by viewModels()

    private val uiState = mutableStateOf(TrackingUi())
    private val snackbarHostState = SnackbarHostState()

    private var sensorManager: SensorManager? = null
    private var lightSensor: Sensor? = null
    private var spotId: Long = -1L
    private var spot: Spot? = null
    private var targetPlant: Plant? = null
    private var unit: LightUnit = LightUnit.LUX

    private val averager = LuxAverager()
    private var latestLux: Float? = null

    // True while a save is running, so a second tap is ignored.
    private var saving = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Keep the toolbar below the status bar (Milestone 1 feedback).
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        app = application as PlantLightApp

        spotId = intent.getLongExtra(PlantLightIntents.EXTRA_SPOT_ID, -1L)
        if (spotId <= 0L) {
            Toast.makeText(this, R.string.error_missing_spot, Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        // Title until the spot name is loaded, and the graph again after a rotation.
        uiState.value = uiState.value.copy(
            title = getString(R.string.track_light),
            points = viewModel.graphPoints.toList()
        )

        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        lightSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_LIGHT)
        if (lightSensor == null) {
            // No sensor: explain and disable tracking instead of crashing.
            uiState.value = uiState.value.copy(
                noSensor = true,
                startEnabled = false,
                liveLux = "—",
                showLevel = false
            )
        } else {
            uiState.value = uiState.value.copy(
                liveLux = getString(R.string.waiting_for_sensor)
            )
        }

        updateButton()
        updateStats()

        setContent {
            PlantLightTheme {
                TrackingScreen(
                    ui = uiState.value,
                    snackbarHostState = snackbarHostState,
                    onBack = { onBackPressedDispatcher.onBackPressed() },
                    onStartStop = {
                        if (viewModel.isTracking) stopAndSave() else startTracking()
                    },
                    onSaveAndLeave = { stopAndSave(finishAfter = true) },
                    onDiscardAndLeave = { discardAndLeave() }
                )
            }
        }

        lifecycleScope.launch {
            val loaded = app.database.spotDao().getById(spotId)
            if (loaded == null) {
                // The spot was deleted or the ID is wrong: tell the user and leave.
                Toast.makeText(this@TrackingActivity, R.string.error_missing_spot, Toast.LENGTH_SHORT).show()
                finish()
                return@launch
            }
            spot = loaded
            uiState.value = uiState.value.copy(
                title = getString(R.string.track_title, loaded.name)
            )
            targetPlant = app.database.plantDao().getByLightNeed(loaded.lightLevel).firstOrNull()
        }
        lifecycleScope.launch {
            app.settings.units.collect { unit = it; updateStats() }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    delay(SAMPLE_EVERY_MS)
                    tick()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Register the sensor only while the screen is visible (saves battery).
        lightSensor?.let {
            sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    override fun onPause() {
        super.onPause()
        sensorManager?.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || event.sensor.type != Sensor.TYPE_LIGHT) return
        val lux = event.values[0]
        latestLux = lux
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // Not needed for the light sensor.
    }

    /** Runs every 500 ms. The sensor only reports on change, so a timer gives evenly spaced points. */
    private fun tick() {
        val lux = latestLux ?: return
        viewModel.graphPoints.addLast(lux)
        while (viewModel.graphPoints.size > MAX_GRAPH_POINTS) viewModel.graphPoints.removeFirst()
        uiState.value = uiState.value.copy(points = viewModel.graphPoints.toList())

        if (viewModel.isTracking) {
            viewModel.recorder.add(lux)
            updateStats()
        }
        showLive(averager.add(lux))
    }

    private fun showLive(averageLux: Float) {
        val level = LightClassifier.classify(averageLux)
        val status = targetPlant?.let { plant ->
            val need = LightLevel.fromStorage(plant.lightNeed)
            when (PlantAdvice.fit(level, need)) {
                PlantAdvice.Fit.GOOD -> getString(R.string.status_good, plant.name)
                PlantAdvice.Fit.TOO_DARK ->
                    getString(R.string.status_too_dark, plant.name, need.label.lowercase())
                PlantAdvice.Fit.TOO_BRIGHT ->
                    getString(R.string.status_too_bright, plant.name, need.label.lowercase())
            }
        } ?: uiState.value.status
        uiState.value = uiState.value.copy(
            liveLux = SettingsRepository.format(averageLux, unit),
            showLevel = true,
            liveLevel = getString(R.string.level_light, level.label),
            level = level,
            status = status,
            livePlants = getString(
                R.string.live_suits,
                level.label.lowercase(),
                PlantCatalog.namesFor(level).take(3).joinToString(", ")
            )
        )
    }

    private fun startTracking() {
        viewModel.recorder.start()
        viewModel.isTracking = true
        updateButton()
        updateStats()
    }

    /** Saves the session and its readings to Room, then updates the spot's light level. */
    private fun stopAndSave(finishAfter: Boolean = false) {
        if (saving) return
        val recorder = viewModel.recorder
        val currentSpot = spot
        if (currentSpot == null) {
            showMessage(R.string.track_save_failed)
            return
        }
        if (recorder.count < MIN_SAMPLES) {
            showMessage(R.string.track_too_short)
            return
        }

        // Copy the values now, the recorder keeps running until the save works.
        val average = recorder.averageLux
        val level = LightClassifier.classify(average)
        val session = TrackingSession(
            spotId = currentSpot.id,
            startedAt = recorder.startedAt,
            durationMs = recorder.durationMs,
            minLux = recorder.minLux,
            avgLux = average,
            maxLux = recorder.maxLux,
            sampleCount = recorder.count,
            lightLevel = level.storageKey
        )
        val samples = recorder.savedSamples.toList()
        val updated = currentSpot.copy(
            averageLux = average,
            lightLevel = level.storageKey,
            isManual = false
        )

        saving = true
        lifecycleScope.launch {
            val newTarget = try {
                val db = app.database
                // One transaction: if a step fails, nothing is half saved.
                db.withTransaction {
                    val sessionId = db.sessionDao().insert(session)
                    db.readingDao().insertAll(samples.map { (time, lux) ->
                        LightReading(spotId = currentSpot.id, lux = lux, timestamp = time, sessionId = sessionId)
                    })
                    db.spotDao().update(updated)
                    // Reload the target plant so the live Good / Too dark / Too bright
                    // status matches the light level that was just saved.
                    db.plantDao().getByLightNeed(updated.lightLevel).firstOrNull()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("TrackingActivity", "Saving the session failed", e)
                showMessage(R.string.track_save_failed)
                return@launch
            } finally {
                saving = false
            }

            // The save worked, so it is safe to clear the session now.
            spot = updated
            targetPlant = newTarget
            viewModel.isTracking = false
            viewModel.recorder.reset()
            updateButton()
            updateStats()

            val message = getString(
                R.string.track_saved, SettingsRepository.format(average, unit), level.label
            )
            if (finishAfter) {
                // Toast, not Snackbar: the screen closes right away, so a Snackbar would vanish.
                Toast.makeText(this@TrackingActivity, message, Toast.LENGTH_LONG).show()
                finish()
            } else {
                snackbarHostState.showSnackbar(message)
            }
        }
    }

    private fun discardAndLeave() {
        viewModel.isTracking = false
        viewModel.recorder.reset()
        finish()
    }

    private fun showMessage(messageRes: Int) {
        lifecycleScope.launch {
            snackbarHostState.showSnackbar(getString(messageRes))
        }
    }

    private fun updateButton() {
        val tracking = viewModel.isTracking
        uiState.value = uiState.value.copy(tracking = tracking)
        if (tracking) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun updateStats() {
        val r = viewModel.recorder
        val min = if (r.hasData) r.minLux else null
        val avg = if (r.hasData) r.averageLux else null
        val max = if (r.hasData) r.maxLux else null
        uiState.value = uiState.value.copy(
            minText = getString(R.string.stat_min, SettingsRepository.format(min, unit)),
            avgText = getString(R.string.stat_avg, SettingsRepository.format(avg, unit)),
            maxText = getString(R.string.stat_max, SettingsRepository.format(max, unit)),
            elapsed = if (viewModel.isTracking) {
                val seconds = r.durationMs / 1000
                getString(R.string.elapsed, "%d:%02d".format(seconds / 60, seconds % 60), r.count)
            } else {
                getString(R.string.not_tracking)
            }
        )
    }

    companion object {
        private const val SAMPLE_EVERY_MS = 500L
        /** 10 samples x 0.5 s = at least 5 seconds of data before saving. */
        private const val MIN_SAMPLES = 10
    }
}
