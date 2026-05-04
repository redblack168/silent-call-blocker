package com.cola.callblock

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking

enum class SimMode { OFF, UNKNOWN, ALL;
    companion object {
        fun parse(s: String?): SimMode = entries.firstOrNull { it.name == s } ?: UNKNOWN
    }
}

private val Context.dataStore by preferencesDataStore(name = "blocker")

object Settings {
    private val MASTER = booleanPreferencesKey("master_block_all")
    private fun simKey(subId: Int) = stringPreferencesKey("sim_mode_$subId")

    fun masterFlow(ctx: Context): Flow<Boolean> =
        ctx.dataStore.data.map { it[MASTER] ?: false }

    fun simModeFlow(ctx: Context, subId: Int): Flow<SimMode> =
        ctx.dataStore.data.map { SimMode.parse(it[simKey(subId)]) }

    suspend fun setMaster(ctx: Context, on: Boolean) {
        ctx.dataStore.edit { it[MASTER] = on }
    }

    suspend fun setSimMode(ctx: Context, subId: Int, mode: SimMode) {
        ctx.dataStore.edit { it[simKey(subId)] = mode.name }
    }

    // Synchronous read for the screening service — must answer in <5s, no suspend.
    fun readBlocking(ctx: Context, subId: Int): Pair<Boolean, SimMode> = runBlocking {
        val prefs: Preferences = ctx.dataStore.data.first()
        (prefs[MASTER] ?: false) to SimMode.parse(prefs[simKey(subId)])
    }
}
