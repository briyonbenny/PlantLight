package ie.griffith.plantlight.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ie.griffith.plantlight.R
import ie.griffith.plantlight.data.LightLevel
import ie.griffith.plantlight.ui.theme.CardStroke
import ie.griffith.plantlight.ui.theme.Danger
import ie.griffith.plantlight.ui.theme.Forest
import ie.griffith.plantlight.ui.theme.ForestDark
import ie.griffith.plantlight.ui.theme.Mint
import ie.griffith.plantlight.ui.theme.PlantLightTheme
import ie.griffith.plantlight.ui.theme.Surface
import ie.griffith.plantlight.ui.theme.TextMain
import ie.griffith.plantlight.ui.theme.TextMuted
import ie.griffith.plantlight.ui.theme.levelColor

/** Values shown on the Track light screen. */
data class TrackingUi(
    val title: String = "",
    val noSensor: Boolean = false,
    val liveLux: String = "",
    val liveLevel: String = "",
    val showLevel: Boolean = false,
    val level: LightLevel? = null,
    val status: String = "",
    val livePlants: String = "",
    val points: List<Float> = emptyList(),
    val minText: String = "",
    val avgText: String = "",
    val maxText: String = "",
    val elapsed: String = "",
    val tracking: Boolean = false,
    val startEnabled: Boolean = true
)

/**
 * The Track light layout. State comes in as [ui], events go out as lambdas
 * (state flows down, events flow up, Lecture 5).
 */
@Composable
fun TrackingScreen(
    ui: TrackingUi,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onStartStop: () -> Unit,
    onSaveAndLeave: () -> Unit,
    onDiscardAndLeave: () -> Unit
) {
    // remember + mutableStateOf, read with .value, as in Lecture 5.
    val showLeaveDialog = remember { mutableStateOf(false) }

    // While tracking, back asks "save or discard?" instead of leaving.
    BackHandler(enabled = ui.tracking) {
        showLeaveDialog.value = true
    }

    PlantLightScaffold(
        title = ui.title,
        onBack = onBack,
        snackbarHostState = snackbarHostState
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
        ) {
            if (ui.noSensor) {
                Text(
                    text = stringResource(R.string.no_sensor_tracking),
                    color = ForestDark,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Mint, RoundedCornerShape(8.dp))
                        .padding(12.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Surface),
                shape = RoundedCornerShape(16.dp),
                elevation = CardDefaults.cardElevation(0.dp),
                border = BorderStroke(1.dp, CardStroke)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.live_now),
                        color = TextMuted,
                        style = MaterialTheme.typography.labelLarge
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = ui.liveLux,
                            color = TextMain,
                            style = MaterialTheme.typography.headlineMedium,
                            modifier = Modifier.weight(1f)
                        )
                        if (ui.showLevel) {
                            val badgeColor = ui.level?.let { levelColor(it) } ?: Forest
                            Text(
                                text = ui.liveLevel,
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(badgeColor)
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (ui.status.isNotEmpty()) {
                        Text(
                            text = ui.status,
                            color = ForestDark,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            }

            if (ui.points.isEmpty()) {
                // No readings yet (or no sensor): show text instead of an empty graph.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                        .height(180.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Surface)
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.live_graph_placeholder),
                        color = TextMuted,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LiveLightGraph(
                    points = ui.points,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                        .height(180.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Surface)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
            ) {
                Text(
                    text = ui.minText,
                    color = TextMain,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = ui.avgText,
                    color = TextMain,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = ui.maxText,
                    color = TextMain,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }

            Text(
                text = ui.elapsed,
                color = TextMuted,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            )

            if (ui.livePlants.isNotEmpty()) {
                Text(
                    text = ui.livePlants,
                    color = TextMain,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                )
            }

            Button(
                onClick = onStartStop,
                enabled = ui.startEnabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp)
                    .height(56.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Forest,
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = stringResource(
                        if (ui.tracking) R.string.stop_and_save else R.string.start_tracking
                    )
                )
            }

            Text(
                text = stringResource(R.string.track_hint),
                color = TextMuted,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 16.dp)
            )
        }
    }

    if (showLeaveDialog.value) {
        AlertDialog(
            onDismissRequest = { showLeaveDialog.value = false },
            title = { Text(stringResource(R.string.leave_tracking_title)) },
            text = { Text(stringResource(R.string.leave_tracking_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLeaveDialog.value = false
                        onSaveAndLeave()
                    }
                ) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            showLeaveDialog.value = false
                            onDiscardAndLeave()
                        }
                    ) { Text(stringResource(R.string.discard), color = Danger) }
                    TextButton(onClick = { showLeaveDialog.value = false }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            }
        )
    }
}

@Preview(showBackground = true)
@Composable
fun TrackingScreenPreview() {
    PlantLightTheme {
        TrackingScreen(
            ui = TrackingUi(
                title = "Track light: Kitchen",
                liveLux = "640 lux",
                liveLevel = "Medium light",
                showLevel = true,
                level = LightLevel.MEDIUM,
                status = "Good for Spider Plant",
                livePlants = "Right now this spot suits medium plants: Spider Plant, Monstera",
                points = listOf(300f, 420f, 380f, 640f, 700f, 650f, 900f),
                minText = "Min\n410 lux",
                avgText = "Average\n640 lux",
                maxText = "Max\n900 lux",
                elapsed = "Not tracking yet. The graph shows the live light."
            ),
            snackbarHostState = SnackbarHostState(),
            onBack = {},
            onStartStop = {},
            onSaveAndLeave = {},
            onDiscardAndLeave = {}
        )
    }
}
