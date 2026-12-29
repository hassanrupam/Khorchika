package com.khorchika.app

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.khorchika.app.data.AppDatabase

val Context.settings by preferencesDataStore("settings")

val currencyKey = stringPreferencesKey("currency")
val Preferences.currency: Currency get() = Currency.entries.find { it.name == this[currencyKey] } ?: Currency.BDT

class KhorchikaApp : Application() {
    val database by lazy { AppDatabase.create(this) }
}
