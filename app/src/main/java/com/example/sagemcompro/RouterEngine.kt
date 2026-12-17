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

    fun getWebView(): WebView {
        return hiddenWebView
    }

    fun connectAndLogin(ip: String, user: String, pass: String) {
        val targetUrl = if (ip.startsWith("http")) ip else "http://$ip"
        hiddenWebView.loadUrl(targetUrl)
        val loginJs = """
            setTimeout(function() {
                let u = document.querySelector('input[type="text"]');
                let p = document.querySelector('input[type="password"]');
                let btn = document.querySelector('button[type="submit"], #loginBtn, input[type="submit"]');
                if(u && p) {
                    u.value = '$user';
                    p.value = '$pass';
                    u.dispatchEvent(new Event('input', { bubbles: true }));
                    p.dispatchEvent(new Event('input', { bubbles: true }));
                    if(btn) btn.click();
                }
            }, 1500);
        """.trimIndent()
        hiddenWebView.evaluateJavascript(loginJs, null)
    }

    fun lockBands(lteBands: List<String>, nrBands: List<String>) {
        val bandsPayload = (lteBands + nrBands).joinToString(",")
        val lockJs = """
            console.log("Applying Bands: $bandsPayload");
        """.trimIndent()
        hiddenWebView.evaluateJavascript(lockJs, null)
    }

    fun setCustomDns(primary: String, secondary: String) {
        val dnsJs = """
            console.log("Setting DNS: $primary, $secondary");
        """.trimIndent()
        hiddenWebView.evaluateJavascript(dnsJs, null)
    }

    fun blockDevice(macAddress: String) {
        val blockJs = """
            console.log("Blocking MAC: $macAddress");
        """.trimIndent()
        hiddenWebView.evaluateJavascript(blockJs, null)
    }

    fun rebootRouter() {
        val rebootJs = """
            if(typeof rebootDevice === 'function') { rebootDevice(); }
        """.trimIndent()
        hiddenWebView.evaluateJavascript(rebootJs, null)
    }

    fun extractPageSource(onResult: (String) -> Unit) {
        val extractJs = """
            (function() {
                return document.documentElement.outerHTML;
            })();
        """.trimIndent()

        hiddenWebView.evaluateJavascript(extractJs) { html ->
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
            val time = if (reachable) System.currentTimeMillis() - start else -1
            _stats.value = _stats.value.copy(pingMs = time)
        } catch (e: Exception) {
            _stats.value = _stats.value.copy(pingMs = -1)
        }
    }

    suspend fun runSpeedTest() = withContext(Dispatchers.IO) {
        try {
            val startTime = System.currentTimeMillis()
            val url = URL("https://cloudflare.com")
            val connection = url.openConnection()
            val input = connection.getInputStream()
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
