package ie.griffith.plantlight.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.room.withTransaction
import com.google.android.material.chip.Chip
import com.google.android.material.snackbar.Snackbar
import ie.griffith.plantlight.PlantLightApp
import ie.griffith.plantlight.PlantLightIntents
import ie.griffith.plantlight.R
import ie.griffith.plantlight.data.LightClassifier
import ie.griffith.plantlight.data.LightLevel
import ie.griffith.plantlight.data.LightReading
import ie.griffith.plantlight.data.LightUnit
import ie.griffith.plantlight.data.LuxAverager
import ie.griffith.plantlight.data.PlantCatalog
import ie.griffith.plantlight.data.Spot
import ie.griffith.plantlight.data.namesFor
import ie.griffith.plantlight.databinding.ActivityMeasureBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * First screen: live light measurement (or a manual fallback),
 * a name field and a Save button.
 */
class MeasureActivity : AppCompatActivity(), SensorEventListener {

    private lateinit var binding: ActivityMeasureBinding
    private lateinit var app: PlantLightApp
    private var sensorManager: SensorManager? = null
    private var lightSensor: Sensor? = null
    private val averager = LuxAverager()
    private var latestAverage: Float? = null
    private var latestLevel: LightLevel = LightLevel.MEDIUM
    private var unit: LightUnit = LightUnit.LUX
    private var hasSensor: Boolean = false
    private var lastUiUpdate = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMeasureBinding.inflate(layoutInflater)
        setContentView(binding.root)
        // Milestone 2: keep the toolbar below the status bar (lecturer feedback).
        SystemBars.setUp(this, binding.root, binding.toolbar)
        app = application as PlantLightApp

        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_my_spots -> {
                    startActivity(android.content.Intent(this, MySpotsActivity::class.java))
                    true
                }
                R.id.action_settings -> {
                    startActivity(android.content.Intent(this, SettingsActivity::class.java))
                    true
                }
                else -> false
            }
        }

        binding.buttonMySpots.setOnClickListener {
            startActivity(android.content.Intent(this, MySpotsActivity::class.java))
        }
        binding.buttonSave.setOnClickListener { saveSpot() }

        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        lightSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_LIGHT)
        hasSensor = lightSensor != null

        if (hasSensor) {
            binding.manualGroup.visibility = View.GONE
        } else {
            // Proposal fallback: if the device has no ambient light sensor,
            // the user picks Low, Medium or Bright by hand.
            binding.manualGroup.visibility = View.VISIBLE
            binding.gauge.showUnavailable()
            binding.chipMedium.isChecked = true
            latestLevel = LightLevel.MEDIUM
        }

        lifecycleScope.launch {
            app.settings.units.collect { newUnit ->
                unit = newUnit
                latestAverage?.let { lux ->
                    binding.gauge.setReading(lux, latestLevel, hasSensor, unit)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (hasSensor) {
            averager.reset()
            latestAverage = null
            lastUiUpdate = 0L
            sensorManager?.registerListener(
                this,
                lightSensor,
                SensorManager.SENSOR_DELAY_UI
            )
        }
    }

    override fun onPause() {
        super.onPause()
        if (hasSensor) {
            sensorManager?.unregisterListener(this)
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || event.sensor.type != Sensor.TYPE_LIGHT) return
        val lux = event.values[0]
        val average = averager.add(lux)
        latestAverage = average
        latestLevel = LightClassifier.classify(average)

        // The sensor can report many times a second, so redraw at most every 200 ms.
        // The average above still uses every reading, so saving is not affected.
        val now = SystemClock.elapsedRealtime()
        if (now - lastUiUpdate < UI_UPDATE_MS) return
        lastUiUpdate = now
        binding.gauge.setReading(average, latestLevel, true, unit)

        // Milestone 2: tell the user to hold still until the reading settles,
        // and suggest plants for the live level as it changes.
        val stable = averager.isStable()
        binding.textStability.visibility = View.VISIBLE
        binding.textStability.setText(if (stable) R.string.reading_stable else R.string.hold_steady)
        binding.textStability.setTextColor(
            getColor(if (stable) R.color.forest else R.color.terracotta)
        )
        binding.textSuits.visibility = View.VISIBLE
        binding.textSuits.text = getString(
            R.string.measure_suits,
            PlantCatalog.namesFor(latestLevel).take(3).joinToString(", ")
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // Not used; the running average already smooths noisy readings.
    }

    private fun saveSpot() {
        val name = binding.inputName.text?.toString()?.trim().orEmpty()
        if (name.isEmpty()) {
            binding.inputNameLayout.error = getString(R.string.error_name_required)
            binding.inputName.requestFocus()
            return
        }
        binding.inputNameLayout.error = null

        val manual = !hasSensor
        val level = if (manual) selectedManualLevel() else latestLevel
        val lux = if (manual) null else latestAverage
        if (!manual && lux == null) {
            Snackbar.make(binding.root, R.string.error_wait_for_reading, Snackbar.LENGTH_SHORT)
                .show()
            return
        }

        hideKeyboard()
        lifecycleScope.launch {
            try {
                val now = System.currentTimeMillis()
                val db = app.database
                // One transaction: if a step fails, nothing is half saved.
                val id = db.withTransaction {
                    val spotId = db.spotDao().insert(
                        Spot(
                            name = name,
                            lightLevel = level.storageKey,
                            averageLux = lux,
                            isManual = manual,
                            createdAt = now
                        )
                    )
                    if (!manual && lux != null) {
                        db.readingDao().insert(
                            LightReading(spotId = spotId, lux = lux, timestamp = now)
                        )
                    }
                    spotId
                }
                binding.inputName.setText("")
                Snackbar.make(binding.root, getString(R.string.spot_saved, name), Snackbar.LENGTH_LONG)
                    .setAction(R.string.view) {
                        // Explicit intent: the new spot's ID is passed to Spot Details.
                        startActivity(PlantLightIntents.spotDetails(this@MeasureActivity, id))
                    }
                    .show()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("MeasureActivity", "Saving the spot failed", e)
                Snackbar.make(binding.root, R.string.could_not_save_spot, Snackbar.LENGTH_SHORT).show()
            }
        }
    }

    private fun selectedManualLevel(): LightLevel {
        val chipId = binding.chipGroup.checkedChipId
        val chip = binding.chipGroup.findViewById<Chip>(chipId)
        return when (chip?.tag) {
            LightLevel.LOW.storageKey -> LightLevel.LOW
            LightLevel.BRIGHT.storageKey -> LightLevel.BRIGHT
            else -> LightLevel.MEDIUM
        }
    }
    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.inputName.windowToken, 0)
    }

    companion object {
        private const val UI_UPDATE_MS = 200L
    }
}
