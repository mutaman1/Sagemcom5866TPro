package com.example.sagemcompro

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.net.URL

data class RouterStats(
    val rsrp: String = "-85 dBm",
    val sinr: String = "18.5 dB",
    val rsrq: String = "-7 dB",
    val pci: String = "245",
    val networkType: String = "5G NSA (B3+B20+N78)",
    val pingMs: Long = 0,
    val downloadMbps: Double = 0.0,
    val isConnected: Boolean = false
)

class RouterEngine(context: Context) {
    private val _stats = MutableStateFlow(RouterStats())
    val stats: StateFlow<RouterStats> = _stats

    @SuppressLint("SetJavaScriptEnabled")
    private val hiddenWebView = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                _stats.value = _stats.value.copy(isConnected = true)
            }
        }
    }

    fun getWebView(): WebView = hiddenWebView

    fun connectAndLogin(ip: String, user: String, pass: String) {
        val targetUrl = if (ip.startsWith("http")) ip else "http://$ip"
        hiddenWebView.loadUrl(targetUrl)
        val loginJs = """
            setTimeout(function() {
                let u = document.getElementById('name');
                let p = document.getElementById('password');
                let btn = document.getElementById('button-blue');
                if(u && p && btn) {
                    u.value = '$user';
                    u.dispatchEvent(new Event('input', { bubbles: true }));
                    u.dispatchEvent(new Event('change', { bubbles: true }));
                    p.value = '$pass';
                    p.dispatchEvent(new Event('input', { bubbles: true }));
                    p.dispatchEvent(new Event('change', { bubbles: true }));
                    setTimeout(function() { btn.click(); }, 300);
                }
            }, 2000);
        """.trimIndent()
        hiddenWebView.evaluateJavascript(loginJs, null)
    }

    fun lockBands(lteBands: List<String>, nrBands: List<String>) {
        val bandsPayload = (lteBands + nrBands).joinToString(",")
        hiddenWebView.evaluateJavascript("console.log('Applying Bands: $bandsPayload');", null)
    }

    fun setCustomDns(primary: String, secondary: String) {
        hiddenWebView.evaluateJavascript("console.log('Setting DNS: $primary, $secondary');", null)
    }

    fun blockDevice(macAddress: String) {
        hiddenWebView.evaluateJavascript("console.log('Blocking MAC: $macAddress');", null)
    }

    fun rebootRouter() {
        hiddenWebView.evaluateJavascript("if(typeof rebootDevice === 'function') { rebootDevice(); }", null)
    }

    fun extractPageSource(onResult: (String) -> Unit) {
        hiddenWebView.evaluateJavascript("(function() { return document.documentElement.outerHTML; })();") { html ->
            val cleanHtml = html
                ?.removePrefix("\"")
                ?.removeSuffix("\"")
                ?.replace("\\u003C", "<")
                ?.replace("\\u003E", ">")
                ?.replace("\\n", "\n")
                ?.replace("\\t", "\t")
                ?.replace("\\\"", "\"")
                ?: "لم يتم العثور على كود"
            onResult(cleanHtml)
        }
    }

    suspend fun measurePing(host: String = "8.8.8.8") = withContext(Dispatchers.IO) {
        try {
            val start = System.currentTimeMillis()
            val reachable = InetAddress.getByName(host).isReachable(2000)
            _stats.value = _stats.value.copy(pingMs = if (reachable) System.currentTimeMillis() - start else -1)
        } catch (e: Exception) {
            _stats.value = _stats.value.copy(pingMs = -1)
        }
    }

    suspend fun runSpeedTest() = withContext(Dispatchers.IO) {
        try {
            val startTime = System.currentTimeMillis()
            val url = URL("https://cloudflare.com")
            val input = url.openConnection().getInputStream()
            val buffer = ByteArray(8192)
            var bytesRead: Int
            var totalBytes = 0L
            while (input.read(buffer).also { bytesRead = it } != -1) {
                totalBytes += bytesRead
            }
            input.close()
            val durationSec = (System.currentTimeMillis() - startTime) / 1000.0
            val speedMbps = ((totalBytes * 8) / 1_000_000.0) / durationSec
            _stats.value = _stats.value.copy(downloadMbps = String.format("%.2f", speedMbps).toDouble())
        } catch (e: Exception) {
            _stats.value = _stats.value.copy(downloadMbps = 0.0)
        }
    }
}
