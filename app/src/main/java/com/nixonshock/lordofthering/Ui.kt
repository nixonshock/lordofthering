package com.nixonshock.lordofthering

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun AppRoot(vm: MainVm, a: Actions) {
    var tab by remember { mutableIntStateOf(0) }
    val titles = listOf("Today", "Alerts", "Device", "Log")
    MaterialTheme {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.statusBarsPadding()) {
                Text(
                    "Ring",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
                TabRow(selectedTabIndex = tab) {
                    titles.forEachIndexed { i, t ->
                        Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
                    }
                }
                when (tab) {
                    0 -> TodayTab(vm)
                    1 -> AlertsTab(vm)
                    2 -> DeviceTab(vm, a)
                    else -> LogTab(a)
                }
            }
        }
    }
}

@Composable
fun StatCard(title: String, value: String, unit: String, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium)
            Text(value, style = MaterialTheme.typography.headlineSmall)
            Text(unit, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
fun LineChart(points: List<Pair<Long, Double>>, color: Color, lines: List<Double>, modifier: Modifier = Modifier) {
    if (points.size < 2) {
        Text("Not enough data yet", style = MaterialTheme.typography.bodySmall)
        return
    }
    Canvas(modifier.fillMaxWidth().height(150.dp)) {
        val x0 = points.first().first
        val x1 = points.last().first
        val all = points.map { it.second } + lines
        val ymin = all.min() - 3
        val ymax = all.max() + 3
        fun px(t: Long): Float = ((t - x0).toFloat() / maxOf(1L, x1 - x0).toFloat()) * size.width
        fun py(v: Double): Float = size.height - ((v - ymin) / (ymax - ymin)).toFloat() * size.height
        val path = Path()
        points.forEachIndexed { i, p ->
            if (i == 0) path.moveTo(px(p.first), py(p.second)) else path.lineTo(px(p.first), py(p.second))
        }
        drawPath(path, color, style = Stroke(width = 3f))
        lines.forEach {
            drawLine(
                Color.Red.copy(alpha = 0.6f),
                Offset(0f, py(it)),
                Offset(size.width, py(it)),
                strokeWidth = 2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 12f)),
            )
        }
    }
}

@Composable
fun Bars(values: List<Double>, color: Color, modifier: Modifier = Modifier) {
    if (values.isEmpty()) {
        Text("Not enough data yet", style = MaterialTheme.typography.bodySmall)
        return
    }
    Canvas(modifier.fillMaxWidth().height(110.dp)) {
        val max = maxOf(values.max(), 1.0)
        val w = size.width / values.size
        values.forEachIndexed { i, v ->
            val h = (v / max).toFloat() * size.height
            drawRect(color, Offset(i * w + 6f, size.height - h), Size(w - 12f, h))
        }
    }
}

@Composable
fun TodayTab(vm: MainVm) {
    val hr by vm.hr.collectAsState(emptyList())
    val spo2 by vm.spo2.collectAsState(emptyList())
    val steps by vm.steps.collectAsState(emptyList())
    val battery by vm.battery.collectAsState(emptyList())
    val syncing by vm.syncing.collectAsState()
    val today = startOfDay()
    val todaySteps = steps.firstOrNull()?.takeIf { it.ts == today }?.value?.toInt()
    val latest = listOfNotNull(hr.firstOrNull(), spo2.firstOrNull(), battery.firstOrNull()).maxOfOrNull { it.ts }

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Heart rate", hr.firstOrNull()?.value?.toInt()?.toString() ?: "-", "bpm", Modifier.weight(1f))
            StatCard("Blood oxygen", spo2.firstOrNull()?.value?.toInt()?.toString() ?: "-", "%", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Steps today", todaySteps?.toString() ?: "-", "steps", Modifier.weight(1f))
            StatCard("Ring battery", battery.firstOrNull()?.value?.toInt()?.toString() ?: "-", "%", Modifier.weight(1f))
        }
        Text(
            if (latest != null) "Latest reading: ${fmtTime(latest)}" else "No data yet - pair the ring on the Device tab, then sync.",
            style = MaterialTheme.typography.bodySmall,
        )
        Button(onClick = { vm.syncNow() }, enabled = !syncing) {
            Text(if (syncing) "Syncing... (up to ~2 min)" else "Sync now")
        }

        val p = vm.prefs
        Text("Heart rate (red = alert limits)", style = MaterialTheme.typography.titleSmall)
        LineChart(
            hr.reversed().map { it.ts to it.value },
            Color(0xFFD32F2F),
            listOfNotNull(if (p.hrHighOn) p.hrHigh.toDouble() else null, if (p.hrLowOn) p.hrLow.toDouble() else null),
        )
        Text("Blood oxygen", style = MaterialTheme.typography.titleSmall)
        LineChart(
            spo2.reversed().map { it.ts to it.value },
            Color(0xFF1976D2),
            listOfNotNull(if (p.spo2LowOn) p.spo2Low.toDouble() else null),
        )
        Text("Steps, last 7 days", style = MaterialTheme.typography.titleSmall)
        Bars(steps.reversed().map { it.value }, Color(0xFF388E3C))
    }
}

@Composable
fun Rule(
    label: String,
    suffix: String,
    getOn: () -> Boolean,
    setOn: (Boolean) -> Unit,
    getV: () -> Int,
    setV: (Int) -> Unit,
    min: Int,
    max: Int,
) {
    var on by remember { mutableStateOf(getOn()) }
    var v by remember { mutableIntStateOf(getV()) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(checked = on, onCheckedChange = { on = it; setOn(it) })
        Text(label, Modifier.weight(1f).padding(start = 8.dp))
        TextButton(onClick = { if (v > min) { v -= 1; setV(v) } }) { Text("-") }
        Text("$v$suffix")
        TextButton(onClick = { if (v < max) { v += 1; setV(v) } }) { Text("+") }
    }
}

@Composable
fun AlertsTab(vm: MainVm) {
    val p = vm.prefs
    val history by vm.alerts.collectAsState(emptyList())
    LazyColumn(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Text("Alert rules", style = MaterialTheme.typography.titleMedium)
            Text(
                "Checked after each sync. These are your own limits, not medical advice.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        item { Rule("Heart rate above", " bpm", { p.hrHighOn }, { p.hrHighOn = it }, { p.hrHigh }, { p.hrHigh = it }, 80, 220) }
        item { Rule("Heart rate below", " bpm", { p.hrLowOn }, { p.hrLowOn = it }, { p.hrLow }, { p.hrLow = it }, 30, 80) }
        item { Rule("Blood oxygen below", "%", { p.spo2LowOn }, { p.spo2LowOn = it }, { p.spo2Low }, { p.spo2Low = it }, 80, 99) }
        item { Rule("Ring battery below", "%", { p.battLowOn }, { p.battLowOn = it }, { p.battLow }, { p.battLow = it }, 5, 50) }
        item { Text("History", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp)) }
        if (history.isEmpty()) {
            item { Text("No alerts yet.", style = MaterialTheme.typography.bodySmall) }
        }
        items(history) {
            Text("${fmtTime(it.ts)}  ${it.message}", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun DeviceTab(vm: MainVm, a: Actions) {
    val paired by vm.paired.collectAsState()
    val found by vm.found.collectAsState()
    val scanning by vm.scanning.collectAsState()
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Paired ring: ${paired ?: "none"}", style = MaterialTheme.typography.titleMedium)
        Text(
            "The ring only talks to one app at a time. Close the QRing app (or forget the ring in it) before scanning or syncing here.",
            style = MaterialTheme.typography.bodySmall,
        )
        Button(onClick = { a.requestPerms() }) { Text("Grant Bluetooth / notification permissions") }
        Button(onClick = { vm.scan() }, enabled = !scanning) { Text(if (scanning) "Scanning..." else "Scan for rings") }
        found.forEach { f ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${f.name}  (${f.address}, ${f.rssi} dBm)", Modifier.weight(1f))
                OutlinedButton(onClick = { vm.pair(f) }) { Text("Pair") }
            }
        }
        Text("Background sync", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
        Text(
            "Syncs about every 15 minutes in the background. Android may delay this to save battery, so allow the app to run unrestricted:",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedButton(onClick = { a.batteryOpt() }) { Text("Allow unrestricted battery use") }
        OutlinedButton(onClick = { a.appSettings() }) { Text("Open app settings (autostart etc.)") }
    }
}

@Composable
fun LogTab(a: Actions) {
    val lines by AppLog.flow.collectAsState()
    Column(Modifier.padding(16.dp)) {
        Button(onClick = { a.shareLog(lines.takeLast(300).joinToString("\n")) }) { Text("Share log") }
        LazyColumn(Modifier.padding(top = 8.dp)) {
            items(lines.reversed()) {
                Text(it, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
            }
        }
    }
}
