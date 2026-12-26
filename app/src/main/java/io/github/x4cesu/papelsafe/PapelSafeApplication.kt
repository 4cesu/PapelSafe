package io.github.x4cesu.papelsafe

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import io.github.x4cesu.papelsafe.data.PaperDatabase
import io.github.x4cesu.papelsafe.data.Papers
import io.github.x4cesu.papelsafe.data.Pictures
import io.github.x4cesu.papelsafe.kit.AppLock
import io.github.x4cesu.papelsafe.kit.Backups
import io.github.x4cesu.papelsafe.kit.DataKey
import io.github.x4cesu.papelsafe.kit.DeviceTime
import io.github.x4cesu.papelsafe.kit.EncryptedVault
import io.github.x4cesu.papelsafe.kit.KeyLostException
import io.github.x4cesu.papelsafe.kit.KeystoreSecretBox
import io.github.x4cesu.papelsafe.kit.Reminders
import io.github.x4cesu.papelsafe.kit.SecretBox
import io.github.x4cesu.papelsafe.kit.SettingsRepository
import io.github.x4cesu.papelsafe.update.AndroidApkInstaller
import io.github.x4cesu.papelsafe.update.UpdateClient
import io.github.x4cesu.papelsafe.update.Updater
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

open class PapelSafeApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this, secrets()) }

    protected open fun secrets(): SecretBox = KeystoreSecretBox()

    override fun onCreate() {
        super.onCreate()
        container.scope.launch(Dispatchers.IO) { container.cleanUp() }
    }
}

/** Creates each shared object once. */
class AppContainer(context: Context, secrets: SecretBox) {
    /** For work that must finish even when the screen closes. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val dataStore = PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
    ) { context.preferencesDataStoreFile("settings") }

    val time = DeviceTime
    val settings = SettingsRepository(dataStore)
    private val key = DataKey(File(context.filesDir, "data.key"), secrets)
    private val vault = EncryptedVault(File(context.filesDir, "pages"), key)
    val papers = Papers(PaperDatabase.create(context), vault, key, settings, time)
    val pictures = Pictures(context, vault)
    val backups = Backups(context, papers, settings, time, secrets)
    val lock = AppLock()
    val reminders = Reminders(context, papers, settings, time)
    val updater = Updater(
        UpdateClient(BuildConfig.UPDATE_URL, BuildConfig.DEBUG),
        AndroidApkInstaller(context),
        File(context.cacheDir, "updates"),
        BuildConfig.VERSION_NAME,
        dataStore,
        time,
        scope,
    )

    /** Null while loading. Shared, so that opening a page does not flicker. */
    val allPapers by lazy { papers.all.stateIn(scope, SharingStarted.WhileSubscribed(5_000), null) }

    /** Slow the first time, because Android's Keystore opens the key. */
    fun canOpenData(): Boolean = try {
        key.check()
        true
    } catch (e: KeyLostException) {
        Log.e("PapelSafe", "The data key cannot be opened", e)
        false
    }

    /** A new process means that no other app still reads a shared copy. */
    suspend fun cleanUp() = guarded("temporary files") {
        backups.deleteTemporaryFiles()
        pictures.deleteOldPhotos()
        papers.deleteUnusedFiles()
    }

    /** Runs when the app opens, after changes, and with every alarm. */
    suspend fun refresh() = guarded("reminders") { if (settings.current().started) reminders.refresh() }

    suspend fun deleteEverything() {
        papers.deleteAll()
        backups.deletePrivateCopies()
        pictures.deleteTemporaryFiles()
        key.reset()
        settings.clear()
        reminders.clear()
    }

    private suspend fun guarded(what: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("PapelSafe", "Could not update $what", e)
        }
    }
}

val Context.container: AppContainer get() = (applicationContext as PapelSafeApplication).container
