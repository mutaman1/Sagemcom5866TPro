package com.example.sagemcompro

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.InetAddress
import java.net.URL

data class RouterStats(
    val rsrp: String = "-- dBm",
    val sinr: String = "-- dB",
    val rsrq: String = "-- dB",
    val pci: String = "--",
    val cellId: String = "--",
    val networkType: String = "في انتظار الاتصال...",
    val pingMs: Long = 0,
    val downloadMbps: Double = 0.0,
    val isConnected: Boolean = false
)

class RouterEngine(context: Context) {
    private val prefs = context.getSharedPreferences("sagemcom_prefs", Context.MODE_PRIVATE)
    private val _stats = MutableStateFlow(RouterStats())
    val stats: StateFlow<RouterStats> = _stats
    private val mainHandler = Handler(Looper.getMainLooper())

    @SuppressLint("SetJavaScriptEnabled")
    private val hiddenWebView = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                _stats.value = _stats.value.copy(isConnected = true)
                startAutoSignalReader()
            }
        }
    }

    fun getWebView(): WebView = hiddenWebView
    fun getSavedIp(): String = prefs.getString("ip", "192.168.1.1") ?: "192.168.1.1"
    fun getSavedUser(): String = prefs.getString("user", "admin") ?: "admin"
    fun getSavedPass(): String = prefs.getString("pass", "") ?: ""

    fun connectAndLogin(ip: String, user: String, pass: String) {
        prefs.edit().putString("ip", ip).putString("user", user).putString("pass", pass).apply()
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
                    p.value = '$pass';
                    p.dispatchEvent(new Event('input', { bubbles: true }));
                    setTimeout(function() { btn.click(); }, 400);
                }
            }, 2000);
        """.trimIndent()
        hiddenWebView.evaluateJavascript(loginJs, null)
    }

    private fun startAutoSignalReader() {
        mainHandler.postDelayed(object : Runnable {
            override fun run() {
                val readJs = """
                    (function() {
                        let txt = document.body ? document.body.innerText : '';
                        let rsrp = txt.match(/RSRP\s*[:\-]?\s*(-?\d+\s*dBm)/i);
                        let sinr = txt.match(/SINR\s*[:\-]?\s*(-?\d+(\.\d+)?\s*dB)/i);
                        let rsrq = txt.match(/RSRQ\s*[:\-]?\s*(-?\d+\s*dB)/i);
                        let pci = txt.match(/PCI\s*[:\-]?\s*(\d+)/i);
                        let cid = txt.match(/Cell\s*ID\s*[:\-]?\s*(\d+)/i);
                        let net = txt.match(/(5G\s*NSA|5G\s*SA|4G\+|LTE)/i);
                        return JSON.stringify({
                            rsrp: rsrp ? rsrp[1] : '',
                            sinr: sinr ? sinr[1] : '',
                            rsrq: rsrq ? rsrq[1] : '',
                            pci: pci ? pci[1] : '',
                            cid: cid ? cid[1] : '',
                            net: net ? net[1] : ''
                        });
                    })();
                """.trimIndent()
                hiddenWebView.evaluateJavascript(readJs) { json ->
                    try {
                        val clean = json?.removePrefix("\"")?.removeSuffix("\"")?.replace("\\\"", "\"")
                        if (!clean.isNullOrEmpty() && clean != "null") {
                            val obj = JSONObject(clean)
                            if (obj.optString("rsrp").isNotEmpty()) {
                                _stats.value = _stats.value.copy(
                                    rsrp = obj.optString("rsrp"),
                                    sinr = obj.optString("sinr").ifEmpty { _stats.value.sinr },
                                    rsrq = obj.optString("rsrq").ifEmpty { _stats.value.rsrq },
                                    pci = obj.optString("pci").ifEmpty { _stats.value.pci },
                                    cellId = obj.optString("cid").ifEmpty { _stats.value.cellId },
                                    networkType = obj.optString("net").ifEmpty { "متصل بالراوتر" }
                                )
                            }
                        }
                    } catch (_: Exception) {}
                }
                mainHandler.postDelayed(this, 3000)
            }
        }, 3000)
    }

    fun setNetworkMode(mode: String) {
        val js = "document.querySelectorAll('option,label,span,button').forEach(e=>{if(e.innerText&&e.innerText.toUpperCase().includes('$mode'))e.click();});"
        hiddenWebView.evaluateJavascript(js, null)
    }

    fun lockBands(lteBands: List<String>, nrBands: List<String>) {
        val allSelected = (lteBands + nrBands).joinToString("','", "['", "']")
        val js = "let t=$allSelected;document.querySelectorAll('label,span,td').forEach(e=>{let x=(e.innerText||'').trim().toUpperCase();if(t.includes(x))e.click();});"
        hiddenWebView.evaluateJavascript(js, null)
    }

    fun setCustomDns(primary: String, secondary: String) {
        val js = "let i=Array.from(document.querySelectorAll('input[type=\"text\"]')).filter(x=>(x.id+x.name).toLowerCase().includes('dns'));if(i[0])i[0].value='$primary';if(i[1])i[1].value='$secondary';"
        hiddenWebView.evaluateJavascript(js, null)
    }

    fun updateWifi(ssid: String, password: String) {
        val js = "document.querySelectorAll('input').forEach(i=>{let n=(i.id+i.name).toLowerCase();if(n.includes('ssid'))i.value='$ssid';if(n.includes('pass')||n.includes('key'))i.value='$password';});"
        hiddenWebView.evaluateJavascript(js, null)
    }

    fun blockDevice(macAddress: String) {
        val js = "document.querySelectorAll('tr,div').forEach(r=>{if(r.innerText&&r.innerText.toUpperCase().includes('${macAddress.uppercase()}')){let b=r.querySelector('button,input');if(b)b.click();}});"
        hiddenWebView.evaluateJavascript(js, null)
    }

    fun rebootRouter() {
        val js = "if(typeof SboxInterface!=='undefined'&&SboxInterface.reboot){SboxInterface.reboot();}else{document.querySelectorAll('button,a').forEach(b=>{if((b.innerText||'').toLowerCase().includes('reboot'))b.click();});}"
        hiddenWebView.evaluateJavascript(js, null)
    }

    fun extractPageSource(onResult: (String) -> Unit) {
        hiddenWebView.evaluateJavascript("(function(){return document.documentElement.outerHTML;})();") { html ->
            val clean = html?.removePrefix("\"")?.removeSuffix("\"")?.replace("\\u003C", "<")?.replace("\\u003E", ">")?.replace("\\n", "\n")?.replace("\\\"", "\"") ?: ""
            onResult(clean)
        }
    }

    suspend fun measurePing(host: String = "8.8.8.8") = withContext(Dispatchers.IO) {
        try {
            val start = System.currentTimeMillis()
            val ok = InetAddress.getByName(host).isReachable(2000)
            _stats.value = _stats.value.copy(pingMs = if (ok) System.currentTimeMillis() - start else -1)
        } catch (_: Exception) {
            _stats.value = _stats.value.copy(pingMs = -1)
        }
    }

    suspend fun runSpeedTest() = withContext(Dispatchers.IO) {
        try {
            val start = System.currentTimeMillis()
            val targetUrl = "https://cloudflare.com"
            val input = URL(targetUrl).openConnection().getInputStream()
            val buf = ByteArray(8192)
            var total = 0L
            var read: Int
            while (input.read(buf).also { read = it } != -1) total += read
            input.close()
            val sec = (System.currentTimeMillis() - start) / 1000.0
            val mbps = ((total * 8) / 1_000_000.0) / sec
            _stats.value = _stats.value.copy(downloadMbps = String.format("%.2f", mbps).toDouble())
        } catch (_: Exception) {
            _stats.value = _stats.value.copy(downloadMbps = 0.0)
        }
    }
}
