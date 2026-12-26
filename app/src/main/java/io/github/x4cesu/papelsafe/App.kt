package io.github.x4cesu.papelsafe

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.x4cesu.papelsafe.data.NAMES_IN_REMINDERS
import io.github.x4cesu.papelsafe.kit.AppIcons
import io.github.x4cesu.papelsafe.kit.ConfirmDialog
import io.github.x4cesu.papelsafe.kit.Line
import io.github.x4cesu.papelsafe.kit.LocalApp
import io.github.x4cesu.papelsafe.kit.LocalSettings
import io.github.x4cesu.papelsafe.kit.MainButton
import io.github.x4cesu.papelsafe.kit.Notice
import io.github.x4cesu.papelsafe.kit.Page
import io.github.x4cesu.papelsafe.kit.Section
import io.github.x4cesu.papelsafe.kit.SwitchRow
import io.github.x4cesu.papelsafe.kit.Tab
import io.github.x4cesu.papelsafe.kit.TabPage
import io.github.x4cesu.papelsafe.kit.TimeRow
import io.github.x4cesu.papelsafe.kit.askToUnlock
import io.github.x4cesu.papelsafe.kit.canUseAppLock
import io.github.x4cesu.papelsafe.ui.AllScreen
import io.github.x4cesu.papelsafe.ui.EditPage
import io.github.x4cesu.papelsafe.ui.OwnersScreen
import io.github.x4cesu.papelsafe.ui.PaperPage
import io.github.x4cesu.papelsafe.ui.RenewPage
import io.github.x4cesu.papelsafe.ui.RoadScreen
import io.github.x4cesu.papelsafe.ui.SharePage
import io.github.x4cesu.papelsafe.ui.ViewerPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val TABS = listOf(
    Tab("road", "Expiring", AppIcons.Bell, "edit", "Add paper"),
    Tab("all", "All papers", AppIcons.Folder, "edit", "Add paper"),
    Tab("owners", "Owners", AppIcons.People, "edit", "Add paper"),
    Tab("more", "More", AppIcons.More),
)

/** Pages a notification may open. */
val LINKABLE = setOf("paper", "road")

/** Only a test build made for pictures of the app may be captured. */
val SECURE_SCREEN = !BuildConfig.ALLOW_SCREENSHOTS
const val BACKUP_NEEDS_PASSWORD = true
const val DELETE_WARNING = "This removes every paper and picture from this device."

@Composable
fun AppPage(page: Page) {
    val app = LocalApp.current
    val canOpen by produceState<Boolean?>(null) { value = withContext(Dispatchers.IO) { app.container.canOpenData() } }
    if (canOpen == false) KeyLostPage()
    if (canOpen != true) return
    val papers by app.container.allPapers.collectAsStateWithLifecycle()
    val loaded = papers ?: return
    val paper = loaded.firstOrNull { it.id == page.id }
    when (page.route) {
        "road" -> RoadScreen(loaded)
        "all" -> AllScreen(loaded)
        "owners" -> OwnersScreen(loaded)
        "edit" -> EditPage(paper, loaded)
        "renew" -> if (paper != null) RenewPage(paper)
        "share" -> if (paper != null) SharePage(paper)
        "view" -> if (paper != null) ViewerPage(paper)
        else -> PaperPage(paper)
    }
}

@Composable
private fun KeyLostPage() {
    val app = LocalApp.current
    var deleting by remember { mutableStateOf(false) }
    TabPage("Your papers cannot be opened") {
        Notice("Android lost the key that protects your papers. This can happen after a system repair. Your papers can only come back from a backup file.") {
            MainButton("Start over") { deleting = true }
        }
    }
    if (deleting) {
        ConfirmDialog("Start over?", "The unreadable papers are deleted. After that you can restore a backup.", "Start over", true, { deleting = false }) {
            app.change(onDone = app::home) { app.container.deleteEverything() }
        }
    }
}

@Composable
fun MoreExtras() {
    val app = LocalApp.current
    val settings = LocalSettings.current
    val activity = LocalActivity.current as? FragmentActivity
    fun setLock(on: Boolean) {
        if (activity == null) return
        if (!canUseAppLock(activity)) {
            app.say("Set a screen lock in your device settings first, such as a PIN or fingerprint.")
            return
        }
        // Asked for turning off too, so someone holding the phone cannot remove the lock.
        askToUnlock(activity, if (on) "Turn on app lock" else "Turn off app lock", app::say) {
            app.container.lock.unlock()
            app.set { it.copy(appLock = on) }
        }
    }
    Section("Privacy and reminders") {
        SwitchRow("App lock", "Fingerprint, face or device PIN", settings.appLock, onChange = ::setLock)
        Line()
        SwitchRow("Show names in reminders", "Off: \"A paper expires in 7 days\"", settings.isOn(NAMES_IN_REMINDERS)) { on ->
            app.set { it.with(NAMES_IN_REMINDERS, on) }
        }
        Line()
        TimeRow("Reminder time", settings.reminderTime) { time -> app.set { it.copy(reminderMinute = time.hour * 60 + time.minute) } }
    }
}
