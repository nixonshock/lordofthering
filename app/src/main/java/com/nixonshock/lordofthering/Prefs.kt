package com.nixonshock.lordofthering

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("ring", Context.MODE_PRIVATE)

    var deviceAddress: String?
        get() = sp.getString("addr", null)
        set(v) = sp.edit().putString("addr", v).apply()

    var deviceName: String?
        get() = sp.getString("name", null)
        set(v) = sp.edit().putString("name", v).apply()

    var hrHighOn: Boolean
        get() = sp.getBoolean("hrHighOn", true)
        set(v) = sp.edit().putBoolean("hrHighOn", v).apply()
    var hrHigh: Int
        get() = sp.getInt("hrHigh", 120)
        set(v) = sp.edit().putInt("hrHigh", v).apply()

    var hrLowOn: Boolean
        get() = sp.getBoolean("hrLowOn", true)
        set(v) = sp.edit().putBoolean("hrLowOn", v).apply()
    var hrLow: Int
        get() = sp.getInt("hrLow", 45)
        set(v) = sp.edit().putInt("hrLow", v).apply()

    var spo2LowOn: Boolean
        get() = sp.getBoolean("spo2LowOn", true)
        set(v) = sp.edit().putBoolean("spo2LowOn", v).apply()
    var spo2Low: Int
        get() = sp.getInt("spo2Low", 92)
        set(v) = sp.edit().putInt("spo2Low", v).apply()

    var battLowOn: Boolean
        get() = sp.getBoolean("battLowOn", true)
        set(v) = sp.edit().putBoolean("battLowOn", v).apply()
    var battLow: Int
        get() = sp.getInt("battLow", 15)
        set(v) = sp.edit().putInt("battLow", v).apply()

    var lastSyncTs: Long
        get() = sp.getLong("lastSync", 0L)
        set(v) = sp.edit().putLong("lastSync", v).apply()

    var lastSpotTs: Long
        get() = sp.getLong("lastSpot", 0L)
        set(v) = sp.edit().putLong("lastSpot", v).apply()

    fun getLong(key: String): Long = sp.getLong(key, 0L)
    fun putLong(key: String, v: Long) = sp.edit().putLong(key, v).apply()
}
