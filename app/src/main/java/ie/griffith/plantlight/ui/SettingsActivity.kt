package ie.griffith.plantlight.ui

import android.os.Bundle
import android.util.Log
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import ie.griffith.plantlight.PlantLightApp
import ie.griffith.plantlight.R
import ie.griffith.plantlight.data.LightUnit
import ie.griffith.plantlight.databinding.ActivitySettingsBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Optional settings: display units and a button to clear all saved data.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var app: PlantLightApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        // Milestone 2: keep the toolbar below the status bar (lecturer feedback).
        SystemBars.setUp(this, binding.root, binding.toolbar)
        app = application as PlantLightApp

        binding.toolbar.setNavigationOnClickListener { finish() }

        lifecycleScope.launch {
            when (app.settings.units.first()) {
                LightUnit.LUX -> binding.radioLux.isChecked = true
                LightUnit.FOOT_CANDLE -> binding.radioFc.isChecked = true
            }
        }

        binding.radioGroup.setOnCheckedChangeListener { _, checkedId ->
            val unit = if (checkedId == R.id.radio_fc) LightUnit.FOOT_CANDLE else LightUnit.LUX
            lifecycleScope.launch {
                try {
                    app.settings.setUnits(unit)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e("SettingsActivity", "Saving the setting failed", e)
                    Snackbar.make(binding.root, R.string.could_not_save_setting, Snackbar.LENGTH_SHORT).show()
                }
            }
        }

        binding.buttonClear.setOnClickListener { confirmClear() }
    }
    private fun confirmClear() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.clear_data_title)
            .setMessage(R.string.clear_data_message)
            .setPositiveButton(R.string.clear) { _, _ ->
                lifecycleScope.launch {
                    try {
                        // Remove the rows first, so they cannot point at a missing file.
                        app.database.spotDao().deleteAll()
                        app.database.readingDao().deleteAll()
                        app.photos.clearAll()
                        Snackbar.make(binding.root, R.string.data_cleared, Snackbar.LENGTH_SHORT).show()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e("SettingsActivity", "Clearing saved data failed", e)
                        Snackbar.make(binding.root, R.string.could_not_clear_data, Snackbar.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
