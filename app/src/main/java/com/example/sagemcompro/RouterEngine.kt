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
