package com.regimen.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.regimen.app.data.model.Glp1Compound
import com.regimen.app.data.model.InjectionSite
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.glp1DataStore: DataStore<Preferences> by preferencesDataStore(
    name = "regimen_glp1_prefs"
)

data class Glp1Settings(
    val glp1TabEnabled: Boolean = false,
    val linkedMedicationId: Long? = null,
    val activeCompound: Glp1Compound = Glp1Compound.TIRZEPATIDE,
    val targetIntervalDays: Int = DEFAULT_INTERVAL_DAYS,
    val weightSourcePackage: String? = null,
    val rotationSites: List<InjectionSite> = InjectionSite.DEFAULT_ROTATION
) {
    companion object {
        const val DEFAULT_INTERVAL_DAYS = 7
    }
}

class Glp1Preferences(context: Context) {
    private val dataStore = context.applicationContext.glp1DataStore

    val settingsFlow: Flow<Glp1Settings> = dataStore.data.map { prefs ->
        val rawSites = prefs[KEY_ROTATION_SITES]
        val rotation = if (rawSites.isNullOrBlank()) {
            InjectionSite.DEFAULT_ROTATION
        } else {
            rawSites.split(',')
                .mapNotNull { token -> InjectionSite.fromRaw(token) }
                .distinct()
                .ifEmpty { InjectionSite.DEFAULT_ROTATION }
        }
        Glp1Settings(
            glp1TabEnabled = prefs[KEY_GLP1_TAB_ENABLED] ?: false,
            linkedMedicationId = prefs[KEY_LINKED_MEDICATION_ID]?.takeIf { it > 0L },
            activeCompound = prefs[KEY_ACTIVE_COMPOUND]?.let { Glp1Compound.fromRaw(it) }
                ?: Glp1Compound.TIRZEPATIDE,
            targetIntervalDays = (prefs[KEY_TARGET_INTERVAL_DAYS] ?: Glp1Settings.DEFAULT_INTERVAL_DAYS)
                .coerceIn(1, 30),
            weightSourcePackage = prefs[KEY_WEIGHT_SOURCE_PACKAGE]?.trim()?.takeIf { it.isNotEmpty() },
            rotationSites = rotation
        )
    }

    suspend fun getSettings(): Glp1Settings = settingsFlow.first()

    suspend fun setGlp1TabEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_GLP1_TAB_ENABLED] = enabled
        }
    }

    suspend fun setLinkedMedicationId(medId: Long?) {
        dataStore.edit { prefs ->
            if (medId == null || medId <= 0L) {
                prefs.remove(KEY_LINKED_MEDICATION_ID)
            } else {
                prefs[KEY_LINKED_MEDICATION_ID] = medId
            }
        }
    }

    suspend fun setActiveCompound(compound: Glp1Compound) {
        dataStore.edit { prefs ->
            prefs[KEY_ACTIVE_COMPOUND] = compound.name
        }
    }

    suspend fun setTargetIntervalDays(days: Int) {
        dataStore.edit { prefs ->
            prefs[KEY_TARGET_INTERVAL_DAYS] = days.coerceIn(1, 30)
        }
    }

    suspend fun setWeightSourcePackage(packageName: String?) {
        dataStore.edit { prefs ->
            val cleaned = packageName?.trim()?.takeIf { it.isNotEmpty() }
            if (cleaned == null) {
                prefs.remove(KEY_WEIGHT_SOURCE_PACKAGE)
            } else {
                prefs[KEY_WEIGHT_SOURCE_PACKAGE] = cleaned
            }
        }
    }

    suspend fun setRotationSites(sites: List<InjectionSite>) {
        val cleaned = sites.distinct().ifEmpty { InjectionSite.DEFAULT_ROTATION }
        dataStore.edit { prefs ->
            prefs[KEY_ROTATION_SITES] = cleaned.joinToString(",") { it.name }
        }
    }

    companion object {
        private val KEY_GLP1_TAB_ENABLED = booleanPreferencesKey("glp1_tab_enabled")
        private val KEY_LINKED_MEDICATION_ID = longPreferencesKey("linked_medication_id")
        private val KEY_ACTIVE_COMPOUND = stringPreferencesKey("active_compound")
        private val KEY_TARGET_INTERVAL_DAYS = intPreferencesKey("target_interval_days")
        private val KEY_WEIGHT_SOURCE_PACKAGE = stringPreferencesKey("weight_source_package")
        private val KEY_ROTATION_SITES = stringPreferencesKey("rotation_sites")
    }
}
