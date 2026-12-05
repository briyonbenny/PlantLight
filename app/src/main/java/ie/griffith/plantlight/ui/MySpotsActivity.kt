package ie.griffith.plantlight.ui

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ie.griffith.plantlight.PlantLightApp
import ie.griffith.plantlight.PlantLightIntents
import ie.griffith.plantlight.R
import ie.griffith.plantlight.data.LightLevel
import ie.griffith.plantlight.data.LightUnit
import ie.griffith.plantlight.data.PhotoStore
import ie.griffith.plantlight.data.SettingsRepository
import ie.griffith.plantlight.data.Spot
import ie.griffith.plantlight.ui.theme.PlantLightTheme
import ie.griffith.plantlight.ui.theme.levelColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/**
 * Second screen (Jetpack Compose): a list of saved spots.
 * Tapping a row opens Spot Details with an explicit Intent that carries the spot ID.
 *
 * Structure follows class: ComponentActivity + setContent { PlantLightTheme { Screen } }
 * (Tutorial One / Tutorial Six).
 */
class MySpotsActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Keep the toolbar below the status bar (Milestone 1 feedback).
        SystemBars.setUp(this)
        val app = application as PlantLightApp
        setContent {
            PlantLightTheme {
                MySpotsScreen(
                    app = app,
                    onOpen = { spot ->
                        // Explicit Intent, same pattern as Lecture 5.
                        startActivity(PlantLightIntents.spotDetails(this, spot.id))
                    },
                    onBack = { finish() }
                )
            }
        }
    }
}

@Composable
fun MySpotsScreen(
    app: PlantLightApp,
    onOpen: (Spot) -> Unit,
    onBack: () -> Unit
) {
    // Room Flow is the Compose equivalent of reading the database in onResume
    // (Tutorial Six used SQLite and mutableStateOf).
    val spots by app.database.spotDao().observeAll()
        .collectAsStateWithLifecycle(emptyList())
    val unit by app.settings.units
        .collectAsStateWithLifecycle(LightUnit.LUX)
    // remember + mutableStateOf, read with .value, as in Lecture 5.
    val pendingDelete = remember { mutableStateOf<Spot?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val deletedMessage = stringResource(R.string.spot_deleted)
    val deleteFailedMessage = stringResource(R.string.could_not_delete_spot)

    PlantLightScaffold(
        title = stringResource(R.string.my_spots),
        onBack = onBack,
        snackbarHostState = snackbarHostState
    ) { padding ->
        if (spots.isEmpty()) {
            EmptySpots(Modifier.fillMaxSize().padding(padding))
        } else {
            // LazyColumn only composes the rows on screen (Lecture 6).
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(12.dp)
            ) {
                items(spots, key = { it.id }) { spot ->
                    SpotRow(
                        spot = spot,
                        unit = unit,
                        onOpen = { onOpen(spot) },
                        onDelete = { pendingDelete.value = spot }
                    )
                }
            }
        }
    }

    val spotToDelete = pendingDelete.value
    if (spotToDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete.value = null },
            title = { Text(stringResource(R.string.delete_spot_title)) },
            text = { Text(stringResource(R.string.delete_spot_message, spotToDelete.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete.value = null
                        scope.launch {
                            try {
                                // Remove the row first, so it cannot point at a missing file.
                                app.database.spotDao().delete(spotToDelete)
                                app.photos.delete(spotToDelete.photoPath)
                                snackbarHostState.showSnackbar(deletedMessage)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Log.e("MySpotsActivity", "Deleting the spot failed", e)
                                snackbarHostState.showSnackbar(deleteFailedMessage)
                            }
                        }
                    }
                ) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete.value = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
fun EmptySpots(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier.padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_leaf),
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(72.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.empty_spots),
            color = colors.onSurfaceVariant
        )
    }
}

private val ThumbSize = 56.dp

/**
 * Loads a spot's thumbnail off the main thread.
 * The value is null while it loads, or if the photo is missing.
 */
@Composable
fun rememberThumbnail(path: String?, sizePx: Int): ImageBitmap? {
    val context = LocalContext.current.applicationContext
    val thumbnail = produceState<ImageBitmap?>(initialValue = null, path, sizePx) {
        value = if (path == null) {
            null
        } else {
            withContext(Dispatchers.IO) {
                PhotoStore(context).loadThumbnail(path, sizePx)?.asImageBitmap()
            }
        }
    }
    return thumbnail.value
}

@Composable
fun SpotRow(
    spot: Spot,
    unit: LightUnit,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val level = LightLevel.fromStorage(spot.lightLevel)
    val dateFormat = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    val reading = if (spot.isManual) {
        stringResource(R.string.reading_manual_short)
    } else {
        SettingsRepository.format(spot.averageLux, unit)
    }
    val meta = stringResource(R.string.spot_meta, reading, dateFormat.format(Date(spot.createdAt)))
    // The leaf icon shows while the thumbnail loads, or if the photo file is missing.
    val thumbPx = with(LocalDensity.current) { ThumbSize.roundToPx() }
    val photo = rememberThumbnail(spot.photoPath, thumbPx)
    val colors = MaterialTheme.colorScheme

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(6.dp)
            .clickable(onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(1.dp),
        border = BorderStroke(1.dp, colors.outline)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(ThumbSize)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.primaryContainer)
                    .border(1.dp, colors.outline, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (photo != null) {
                    Image(
                        bitmap = photo,
                        contentDescription = stringResource(R.string.photo_of_spot),
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(
                        painter = painterResource(R.drawable.ic_leaf),
                        contentDescription = stringResource(R.string.photo_of_spot),
                        tint = colors.onPrimaryContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(spot.name, color = colors.onSurface, style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.level_light, level.label),
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(levelColor(level))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(meta, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = onDelete) {
                Icon(
                    painter = painterResource(R.drawable.ic_delete),
                    contentDescription = stringResource(R.string.delete_content_description),
                    tint = colors.error
                )
            }
        }
    }
}

// Previews, as in Tutorial Two, so the Design / Split editor can show the UI
// without running the app.
@Preview(showBackground = true)
@Composable
fun EmptySpotsPreview() {
    PlantLightTheme {
        EmptySpots(modifier = Modifier.fillMaxWidth().height(300.dp))
    }
}

@Preview(showBackground = true)
@Composable
fun SpotRowPreview() {
    PlantLightTheme {
        SpotRow(
            spot = Spot(
                id = 1,
                name = "Kitchen windowsill",
                lightLevel = "MEDIUM",
                averageLux = 640f,
                isManual = false,
                createdAt = 1_762_000_000_000L,
                photoPath = null
            ),
            unit = LightUnit.LUX,
            onOpen = {},
            onDelete = {}
        )
    }
}
