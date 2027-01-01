package app.teledrive

import android.content.Context
import android.net.Uri
import org.drinkless.tdlib.TdApi

object ProxyManager {
    private const val PREF = "proxy_prefs"

    data class Config(
        val type: String, // "mtproto", "socks5", "http"
        val server: String,
        val port: Int,
        val secret: String = "",
        val user: String = "",
        val pass: String = ""
    ) {
        fun toTdType(): TdApi.ProxyType = when (type) {
            "mtproto" -> TdApi.ProxyTypeMtproto(secret)
            "http" -> TdApi.ProxyTypeHttp(user, pass, false)
            else -> TdApi.ProxyTypeSocks5(user, pass)
        }
        fun summary(): String = "${type.uppercase()} • $server:$port"
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun load(ctx: Context): Config? {
        val p = prefs(ctx)
        if (!p.getBoolean("enabled", false)) return null
        val server = p.getString("server", "")?.trim().orEmpty()
        val port = p.getInt("port", 0)
        if (server.isEmpty() || port <= 0) return null
        return Config(
            type = p.getString("type", "mtproto") ?: "mtproto",
            server = server,
            port = port,
            secret = p.getString("secret", "") ?: "",
            user = p.getString("user", "") ?: "",
            pass = p.getString("pass", "") ?: ""
        )
    }

    fun saveAndApply(ctx: Context, cfg: Config) {
        prefs(ctx).edit()
            .putBoolean("enabled", true)
            .putString("type", cfg.type)
            .putString("server", cfg.server)
            .putInt("port", cfg.port)
            .putString("secret", cfg.secret)
            .putString("user", cfg.user)
            .putString("pass", cfg.pass)
            .commit()
        Tg.send(TdApi.AddProxy(cfg.server, cfg.port, true, cfg.toTdType()))
    }

    fun disable(ctx: Context) {
        prefs(ctx).edit().putBoolean("enabled", false).commit()
        Tg.send(TdApi.DisableProxy())
    }

    /**
     * يحلّل روابط بروكسي تيليغرام تلقائياً:
     * tg://proxy?server=...&port=...&secret=...
     * https://t.me/proxy?server=...&port=...&secret=...
     * https://t.me/socks?server=...&port=...&user=...&pass=...
     */
    fun parseLink(raw: String): Config? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val normalized = if (trimmed.startsWith("t.me/")) "https://$trimmed" else trimmed
        return try {
            val uri = Uri.parse(normalized)
            val server = uri.getQueryParameter("server")?.trim().orEmpty()
            val port = uri.getQueryParameter("port")?.toIntOrNull() ?: return null
            if (server.isEmpty() || port <= 0 || port > 65535) return null
            val secret = uri.getQueryParameter("secret")?.trim().orEmpty()
            val user = uri.getQueryParameter("user")?.trim().orEmpty()
            val pass = uri.getQueryParameter("pass")?.trim().orEmpty()
            val isSocks = normalized.contains("socks", ignoreCase = true) || secret.isEmpty()
            Config(
                type = if (isSocks) "socks5" else "mtproto",
                server = server,
                port = port,
                secret = secret,
                user = user,
                pass = pass
            )
        } catch (_: Exception) {
            null
        }
    }
}
