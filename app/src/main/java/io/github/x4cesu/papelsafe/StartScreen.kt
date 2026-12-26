package io.github.x4cesu.papelsafe

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import io.github.x4cesu.papelsafe.kit.*

@Composable
fun StartScreen() {
    val app = LocalApp.current
    val context = LocalContext.current
    var restoring by rememberSaveable { mutableStateOf(false) }
    val canLock = remember { canUseAppLock(context) }
    var lock by rememberSaveable { mutableStateOf(canLock) }
    BackHandler(restoring) { restoring = false }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 480.dp)) {
            if (restoring) {
                ScreenTitle("Restore a backup", onBack = { restoring = false })
                RestoreSteps()
                return@Column
            }
            Image(painterResource(R.drawable.logo), null, Modifier.size(88.dp))
            Text("Know before your papers expire", Modifier.padding(top = 20.dp, bottom = 12.dp), style = type.headlineMedium)
            Text("Keep photos of your IDs and important papers. ${Brand.NAME} encrypts them on this phone and reminds you in time to renew.")
            Text("There is no account and no cloud copy. If this phone is lost, only a backup file can bring your papers back.", Modifier.padding(vertical = 12.dp), color = colors.soft)
            SwitchRow(
                "Lock the app", if (canLock) "Asks for your fingerprint, face or device PIN" else "Set a screen lock on this device first", lock, enabled = canLock,
            ) { lock = it }
            MainButton("Start", Modifier.fillMaxWidth().padding(top = 20.dp)) {
                // The person who sets it up is already here, so the first lock comes later.
                app.container.lock.unlock()
                app.set { it.copy(started = true, appLock = lock) }
            }
            QuietButton("I have a backup", Modifier.fillMaxWidth().padding(top = 10.dp)) { restoring = true }
        }
    }
}
