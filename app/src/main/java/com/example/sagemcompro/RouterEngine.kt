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
    val temp: String = "42°C",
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
                    u.dispatchEvent(new Event('change', { bubbles: true }));
                    p.value = '$pass';
                    p.dispatchEvent(new Event('input', { bubbles: true }));
                    p.dispatchEvent(new Event('change', { bubbles: true }));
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
        val js = """
            (function() {
                let els = document.querySelectorAll('option, label, span, button');
                els.forEach(el => {
                    if (el.innerText && el.innerText.toUpperCase().includes('$mode')) {
                        el.click();
                        if(el.tagName === 'OPTION') el.selected = true;
                    }
                });
            })();
        """.trimIndent()
        hiddenWebView.evaluateJavascript(js, null)
    }

    fun lockBands(lteBands: List<String>, nrBands: List<String>) {
        val allSelected = (lteBands + nrBands).joinToString("','", "['", "']")
        val lockJs = """
            (function() {
                let targets = $allSelected;
                document.querySelectorAll('label, span, td').forEach(el => {
                    let t = el.innerText ? el.innerText.trim().toUpperCase() : '';
                    if (targets.includes(t) || targets.includes('B' + t) || targets.includes('N' + t)) {
                        let cb = el.querySelector('input[type="checkbox"]') || el.previousElementSibling;
                        if (cb && cb.type === 'checkbox' && !cb.checked) cb.click(); else el.click();
                    }
                });
                setTimeout(() => {
                    document.querySelectorAll('button, input[type="button"]').forEach(b => {
                        let bt = (b.innerText || b.value || '').toLowerCase();
                        if (bt.includes('apply') || bt.includes('save') || bt.includes('حفظ')) b.click();
                    });
                }, 800);
            })();
        """.trimIndent()
        hiddenWebView.evaluateJavascript(lockJs, null)
    }

    fun setCustomDns(primary: String, secondary: String) {
        val dnsJs = """
            (function() {
                let inputs = Array.from(document.querySelectorAll('input[type="text"]')).filter(i => 
                    (i.id + i.name + i.placeholder).toLowerCase().includes('dns')
                );
                if (inputs[0]) { inputs[0].value = '$primary'; inputs[0].dispatchEvent(new Event('input', { bubbles: true })); }
                if (inputs[1]) { inputs[1].value = '$secondary'; inputs[1].dispatchEvent(new Event('input', { bubbles: true })); }
                setTimeout(() => {
                    document.querySelectorAll('button, input[type="button"]').forEach(b => {
                        let bt = (b.innerText || b.value || '').toLowerCase();
                        if (bt.includes('apply') || bt.includes('save') || bt.includes('حفظ')) b.click();
                    });
                }, 600);
            })();
        """.trimIndent()
        hiddenWebView.evaluateJavascript(dnsJs, null)
    }

    fun updateWifi(ssid: String, password: String) {
        val wifiJs = """
            (function() {
                let inputs = document.querySelectorAll('input[type="text"], input[type="password"]');
                inputs.forEach(i => {
                    let id = (i.id + i.name).toLowerCase();
                    if (id.includes('ssid')) { i.value = '$ssid'; i.dispatchEvent(new Event('input', { bubbles: true })); }
                    if (id.includes('key') || id.includes('pass')) { i.value = '$password'; i.dispatchEvent(new Event('input', { bubbles: true })); }
                });
            })();
        """.trimIndent()
        hiddenWebView.evaluateJavascript(wifiJs, null)
    }

    fun blockDevice(macAddress: String) {
        val blockJs = """
            (function() {
                document.querySelectorAll('tr, div').forEach(row => {
                    if (row.innerText && row.innerText.toUpperCase().includes('${macAddress.uppercase()}')) {
                        let btn = row.querySelector('button, input[type="checkbox"]');
                        if (btn) btn.click();
                    }
                });
            })();
        """.trimIndent()
        hiddenWebView.evaluateJavascript(blockJs, null)
    }

    fun rebootRouter() {
        val rebootJs = """
            (function() {
                if (typeof SboxInterface !== 'undefined' && SboxInterface.reboot) { SboxInterface.reboot(); return; }
                document.querySelectorAll('button, a, span').forEach(b => {
                    let t = (b.innerText || '').toLowerCase();
                    if (t.includes('reboot') || t.includes('restart')) b.click();
                });
