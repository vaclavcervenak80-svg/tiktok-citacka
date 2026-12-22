package sk.tiktoklive.reader2026.datastore

import android.content.Context
import kotlinx.coroutines.flow.Flow
import sk.tiktoklive.reader2026.data.SettingsRepository
import sk.tiktoklive.reader2026.data.SettingsStore
import sk.tiktoklive.reader2026.model.AppSettings

/**
 * Vrstva DATASTORE: perzistentné nastavenia (AndroidX DataStore).
 * Implementáciu drží SettingsRepository, táto trieda je vstupný bod
 * vrstvy pre zvyšok aplikácie.
 */
class SettingsDataStore(context: Context) : SettingsStore {
    private val delegate = SettingsRepository(context.applicationContext)
    override val settings: Flow<AppSettings> = delegate.settings
    override suspend fun update(transform: (AppSettings) -> AppSettings) =
        delegate.update(transform)
}
