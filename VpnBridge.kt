package com.datanet.portal

import android.net.VpnService
import android.webkit.JavascriptInterface
import android.webkit.WebView
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import com.wireguard.config.Interface
import com.wireguard.config.Peer
import org.json.JSONObject

/**
 * نفق الألعاب: جسر JavaScript بين صفحة البوابة (templates/portal_games.html) وواجهة WireGuard الأصلية
 * بالتطبيق. صفحة البوابة بتجيب إعدادات النفق الجاهزة (مفتاح، IP، نهاية الراوتر، لستة الألعاب) من
 * /me/vpn/config، وبتمررها هون كـJSON، وهون منطبّقها فعلياً كنفق WireGuard حقيقي مقيّد بس بالألعاب
 * المحددة (كل تطبيق تاني عند المشترك بيضل على نته العادي، ما بيلمسه النفق أبداً).
 */
class VpnBridge(private val activity: MainActivity, private val webView: WebView) {

    private class SimpleTunnel(private val tunnelName: String) : Tunnel {
        @Volatile var state: Tunnel.State = Tunnel.State.DOWN
        override fun getName(): String = tunnelName
        override fun onStateChange(newState: Tunnel.State) {
            state = newState
        }
    }

    private val backend: GoBackend by lazy { GoBackend(activity.applicationContext) }
    private val tunnel = SimpleTunnel("gametun")
    private var pendingConfigJson: String? = null

    @JavascriptInterface
    fun connect(configJson: String) {
        activity.runOnUiThread {
            val intent = VpnService.prepare(activity)
            if (intent != null) {
                pendingConfigJson = configJson
                activity.requestVpnPermission(intent)
            } else {
                applyConfig(configJson)
            }
        }
    }

    /** تناديها MainActivity من onActivityResult بعد ما المستخدم يوافق (أو يرفض) صلاحية VPN النظامية. */
    fun onVpnPermissionResult(granted: Boolean) {
        val cfg = pendingConfigJson
        pendingConfigJson = null
        if (granted && cfg != null) applyConfig(cfg)
        else notifyJs("error", "لازم توافق على صلاحية VPN لحتى يشتغل نفق الألعاب")
    }

    @JavascriptInterface
    fun disconnect() {
        notifyJs("connecting", null)
        Thread {
            try {
                backend.setState(tunnel, Tunnel.State.DOWN, null)
                notifyJs("disconnected", null)
            } catch (e: Exception) {
                notifyJs("error", e.message ?: "تعذّر قطع الاتصال")
            }
        }.start()
    }

    @JavascriptInterface
    fun status() {
        notifyJs(if (tunnel.state == Tunnel.State.UP) "connected" else "disconnected", null)
    }

    private fun applyConfig(configJson: String) {
        notifyJs("connecting", null)
        Thread {
            try {
                val j = JSONObject(configJson)
                val ifaceBuilder = Interface.Builder()
                    .parsePrivateKey(j.getString("private_key"))
                    .parseAddresses(j.getString("address"))
                val dns = j.optString("dns", "")
                if (dns.isNotBlank() && dns != "null") ifaceBuilder.parseDnsServers(dns)

                val games = j.getJSONArray("games")
                val installedPkgs = mutableListOf<String>()
                for (i in 0 until games.length()) {
                    val pkg = games.getJSONObject(i).getString("pkg")
                    if (isInstalled(pkg)) installedPkgs.add(pkg)
                }
                // تقييد per-app: نفس أسلوب parseAddresses/parseDnsServers (لستة مفصولة بفاصلة) — مجرّب هالأسلوب
                // ونجح بنفس البناء، بعكس addIncludedApplication المفردة يلي ما كانت موجودة بالمكتبة.
                // لازم نوقف هون ولا نكمل بنفق بدون أي تقييد لو اللستة فاضية — هيك نفق بيسحب كل تطبيقات
                // الموبايل عبره (نفس الخطأ يلي صار: قطع نت باقي البرامج) بدل ما يقتصر على الألعاب المسموحة بس.
                if (installedPkgs.isEmpty()) {
                    notifyJs("error", "ما في أي لعبة من اللستة المسموحة مركّبة عندك على الموبايل — ثبّت لعبة من اللستة أولاً")
                } else {
                    ifaceBuilder.parseIncludedApplications(installedPkgs.joinToString(","))

                    val peerBuilder = Peer.Builder()
                        .parsePublicKey(j.getString("server_public_key"))
                        .parseAllowedIPs(j.getString("allowed_ips"))
                        .parseEndpoint(j.getString("endpoint"))
                        .setPersistentKeepalive(j.optInt("persistent_keepalive", 25))

                    val config = Config.Builder()
                        .setInterface(ifaceBuilder.build())
                        .addPeer(peerBuilder.build())
                        .build()

                    backend.setState(tunnel, Tunnel.State.UP, config)
                    notifyJs("connected", null)
                }
            } catch (e: Exception) {
                notifyJs("error", e.message ?: "تعذّر إنشاء النفق")
            }
        }.start()
    }

    private fun isInstalled(pkg: String): Boolean = try {
        activity.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (e: Exception) {
        false
    }

    private fun notifyJs(state: String, message: String?) {
        activity.runOnUiThread {
            val msgLiteral = if (message != null) JSONObject.quote(message) else "null"
            webView.evaluateJavascript(
                "(function(){ if (window.onDataNetVpnStatus) window.onDataNetVpnStatus(${JSONObject.quote(state)}, $msgLiteral); })();",
                null
            )
        }
    }
}
