package com.example.sagemcompro

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val engine = RouterEngine(this)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF00E5FF),
                    background = Color(0xFF0F172A),
                    surface = Color(0xFF1E293B)
                )
            ) {
                MainAppScreen(engine)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppScreen(engine: RouterEngine) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val stats by engine.stats.collectAsState()
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Sagemcom 5866T Pro", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = { engine.rebootRouter() }) {
                        Icon(
                            Icons.Default.RestartAlt,
                            contentDescription = "Reboot",
                            tint = Color(0xFFFF5252)
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF1E293B)) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Speed, contentDescription = null) },
                    label = { Text("الإشارة", fontSize = 11.sp) }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.CellTower, contentDescription = null) },
                    label = { Text("الترددات", fontSize = 11.sp) }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Devices, contentDescription = null) },
                    label = { Text("الأجهزة", fontSize = 11.sp) }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.Dns, contentDescription = null) },
                    label = { Text("التحكم", fontSize = 11.sp) }
                )
                NavigationBarItem(
                    selected = selectedTab == 4,
                    onClick = { selectedTab = 4 },
                    icon = { Icon(Icons.Default.Code, contentDescription = null) },
                    label = { Text("الفحص", fontSize = 11.sp) }
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .background(Color(0xFF0F172A))
        ) {
            when (selectedTab) {
                0 -> DashboardTab(stats) {
                    scope.launch {
                        engine.measurePing()
                        engine.runSpeedTest()
                    }
                }
                1 -> BandsTab { lte, nr -> engine.lockBands(lte, nr) }
                2 -> DevicesTab { mac -> engine.blockDevice(mac) }
                3 -> SettingsTab(
                    onSaveDns = { p, s -> engine.setCustomDns(p, s) },
                    onLogin = { ip, u, p -> engine.connectAndLogin(ip, u, p) }
                )
                4 -> InspectorTab(engine)
            }
        }
    }
}

@Composable
fun DashboardTab(stats: RouterStats, onTestSpeed: () -> Unit) {
    LazyColumn(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp).fillMaxWidth()) {
                    Text(
                        "حالة الاتصال: ${stats.networkType}",
                        color = Color(0xFF00E5FF),
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        SignalMetric("RSRP", stats.rsrp)
                        SignalMetric("SINR", stats.sinr)
                        SignalMetric("RSRQ", stats.rsrq)
                        SignalMetric("PCI", stats.pci)
                    }
                }
            }
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("قياس السرعة والبنغ", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(16.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                "${stats.downloadMbps} Mbps",
                                fontSize = 24.sp,
                                color = Color(0xFF00E5FF),
                                fontWeight = FontWeight.Bold
                            )
                            Text("التحميل", color = Color.Gray)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                "${stats.pingMs} ms",
                                fontSize = 24.sp,
                                color = Color(0xFF69F0AE),
                                fontWeight = FontWeight.Bold
                            )
                            Text("البنغ", color = Color.Gray)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = onTestSpeed, modifier = Modifier.fillMaxWidth()) {
                        Text("بدء الفحص الآن")
                    }
                }
            }
        }
    }
}

@Composable
fun SignalMetric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.White)
        Text(label, fontSize = 12.sp, color = Color.Gray)
    }
}

@Composable
fun BandsTab(onApplyBands: (List<String>, List<String>) -> Unit) {
    val lteOptions = listOf("B1", "B3", "B7", "B8", "B20", "B28", "B38", "B40")
    val nrOptions = listOf("N78", "N41", "N1", "N28")
    val selectedLte = remember { mutableStateListOf("B3", "B20") }
    val selectedNr = remember { mutableStateListOf("N78") }

    Column(modifier = Modifier.padding(16.dp)) {
        Text("دمج ترددات 4G LTE", fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            lteOptions.take(4).forEach { band ->
                FilterChip(
                    selected = selectedLte.contains(band),
                    onClick = {
                        if (selectedLte.contains(band)) selectedLte.remove(band)
                        else selectedLte.add(band)
                    },
                    label = { Text(band) }
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            lteOptions.drop(4).forEach { band ->
                FilterChip(
                    selected = selectedLte.contains(band),
                    onClick = {
                        if (selectedLte.contains(band)) selectedLte.remove(band)
                        else selectedLte.add(band)
                    },
                    label = { Text(band) }
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("قفل ترددات 5G NR", fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
        Spacer(Modifier.height(8.dp))
