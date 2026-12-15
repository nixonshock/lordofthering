package com.nixonshock.lordofthering

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainVm(app: Application) : AndroidViewModel(app) {
    private val dao = AppDb.get(app).dao()
    val prefs = Prefs(app)

    val hr = dao.recent("hr", 288)
    val spo2 = dao.recent("spo2", 60)
    val steps = dao.recent("steps_day", 7)
    val battery = dao.recent("battery", 1)
    val alerts = dao.alerts()

    val syncing = MutableStateFlow(false)
    val scanning = MutableStateFlow(false)
    val found = MutableStateFlow<List<Found>>(emptyList())
    val paired = MutableStateFlow(prefs.deviceName ?: prefs.deviceAddress)

    fun syncNow() {
        if (syncing.value) return
        viewModelScope.launch {
            syncing.value = true
            Syncer.run(getApplication(), forceSpot = true)
            syncing.value = false
        }
    }

    fun scan() {
        if (scanning.value) return
        viewModelScope.launch {
            scanning.value = true
            found.value = try {
                scanDevices(getApplication())
            } catch (e: Exception) {
                AppLog.d("scan error: ${e.message}")
                emptyList()
            }
            scanning.value = false
        }
    }

    fun pair(f: Found) {
        prefs.deviceAddress = f.address
        prefs.deviceName = f.name
        paired.value = f.name
        AppLog.d("paired with ${f.name} ${f.address}")
        Scheduler.schedule(getApplication())
    }
}

class Actions(
    val requestPerms: () -> Unit,
    val batteryOpt: () -> Unit,
    val appSettings: () -> Unit,
    val shareLog: (String) -> Unit,
)

class MainActivity : ComponentActivity() {
    private val vm: MainVm by viewModels()
    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Perms.hasAll(this)) permLauncher.launch(Perms.required())
        val actions = Actions(
            requestPerms = { permLauncher.launch(Perms.required()) },
            batteryOpt = {
                startActivity(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
                )
            },
            appSettings = {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            },
            shareLog = { text ->
                val i = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                startActivity(Intent.createChooser(i, "Share log"))
            },
        )
        setContent { AppRoot(vm, actions) }
    }
}
