package com.example.sagemcompro

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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

@Composable
fun BandsTab(onApplyBands: (List<String>, List<String>) -> Unit) {
    val lteOptions = listOf("B1", "B3", "B7", "B8", "B20", "B28", "B38", "B40")
    val nrOptions = listOf("N78", "N41", "N1", "N28")
    val selectedLte = remember { mutableStateListOf("B3", "B20") }
    val selectedNr = remember { mutableStateListOf("N78") }

    Column(modifier = Modifier.padding(16.dp)) {
        Text("دمج ترددات 4G LTE", fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            lteOptions.take(4).forEach { band ->
                FilterChip(
                    selected = selectedLte.contains(band),
                    onClick = { if (selectedLte.contains(band)) selectedLte.remove(band) else selectedLte.add(band) },
                    label = { Text(band) }
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            lteOptions.drop(4).forEach { band ->
                FilterChip(
                    selected = selectedLte.contains(band),
                    onClick = { if (selectedLte.contains(band)) selectedLte.remove(band) else selectedLte.add(band) },
                    label = { Text(band) }
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("قفل ترددات 5G NR", fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            nrOptions.forEach { band ->
                FilterChip(
                    selected = selectedNr.contains(band),
                    onClick = { if (selectedNr.contains(band)) selectedNr.remove(band) else selectedNr.add(band) },
                    label = { Text(band) }
                )
            }
        }
        Spacer(Modifier.height(24.dp))
        Button(onClick = { onApplyBands(selectedLte.toList(), selectedNr.toList()) }, modifier = Modifier.fillMaxWidth()) {
            Text("تثبيت الترددات")
        }
    }
}

@Composable
fun DevicesTab(onBlockMac: (String) -> Unit) {
    val devices = listOf("iPhone 15" to "AA:BB:CC:11:22:33", "Smart TV" to "DD:EE:FF:44:55:66")
    LazyColumn(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(devices.size) { i ->
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))) {
                Row(Modifier.padding(16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text(devices[i].first, fontWeight = FontWeight.Bold)
                        Text(devices[i].second, fontSize = 12.sp, color = Color.Gray)
                    }
                    Button(onClick = { onBlockMac(devices[i].second) }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF5252))) {
                        Text("حظر")
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsTab(onSaveDns: (String, String) -> Unit, onLogin: (String, String, String) -> Unit) {
    var ip by remember { mutableStateOf("192.168.1.1") }
    var user by remember { mutableStateOf("admin") }
    var pass by remember { mutableStateOf("") }
    var dns1 by remember { mutableStateOf("1.1.1.1") }
    var dns2 by remember { mutableStateOf("8.8.8.8") }

    LazyColumn(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            OutlinedTextField(value = ip, onValueChange = { ip = it }, label = { Text("IP الراوتر") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = user, onValueChange = { user = it }, label = { Text("المستخدم") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = pass, onValueChange = { pass = it }, label = { Text("كلمة المرور") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = { onLogin(ip, user, pass) }, modifier = Modifier.fillMaxWidth()) { Text("اتصال") }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            OutlinedTextField(value = dns1, onValueChange = { dns1 = it }, label = { Text("DNS 1") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = dns2, onValueChange = { dns2 = it }, label = { Text("DNS 2") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = { onSaveDns(dns1, dns2) }, modifier = Modifier.fillMaxWidth()) { Text("حفظ DNS") }
        }
    }
}

@Composable
fun InspectorTab(engine: RouterEngine) {
    val context = LocalContext.current
    var urlInput by remember { mutableStateOf("http://192.168.1.1") }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = urlInput, onValueChange = { urlInput = it }, modifier = Modifier.weight(1f), singleLine = true)
            Button(onClick = { engine.getWebView().loadUrl(if (urlInput.startsWith("http")) urlInput else "http://$urlInput") }) { Text("ذهاب") }
        }
        Button(
            onClick = {
                engine.extractPageSource { html ->
                    val name = "sagemcom_${System.currentTimeMillis()}.txt"
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val values = ContentValues().apply {
                            put(MediaStore.Downloads.DISPLAY_NAME, name)
                            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                        }
                        context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)?.let { uri ->
                            context.contentResolver.openOutputStream(uri)?.use { it.write(html.toByteArray()) }
                            Toast.makeText(context, "تم الحفظ في التنزيلات: $name", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF))
        ) {
            Text("حفظ كود الصفحة (.txt)", color = Color.Black, fontWeight = FontWeight.Bold)
        }
        AndroidView(factory = { engine.getWebView().apply { layoutParams = ViewGroup.LayoutParams(-1, -1) } }, modifier = Modifier.weight(1f))
    }
}
