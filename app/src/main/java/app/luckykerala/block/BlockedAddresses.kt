package app.luckykerala.block

import android.content.Context
import java.net.InetAddress

object BlockedAddresses {
    private const val PREFS = "blocked_addresses"
    private const val KEY = "ips"

    val seedHosts = listOf(
        "luckykerala.in",
        "www.luckykerala.in",
        "mail.luckykerala.in",
        "wildcard-probe.luckykerala.in"
    )

    val fallbackIpv4 = listOf(
        "88.198.111.188",
        "185.151.28.68",
        "185.151.28.84",
        "185.151.28.85"
    )

    fun load(context: Context): Set<InetAddress> {
        val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY, emptySet())
            .orEmpty()
        val values = if (stored.isEmpty()) fallbackIpv4 else stored.toList()
        return values.mapNotNull { runCatching { InetAddress.getByName(it) }.getOrNull() }.toSet()
    }

    fun save(context: Context, addresses: Set<InetAddress>) {
        val values = addresses.mapNotNull { it.hostAddress }.toSet()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY, values)
            .apply()
    }

    fun fallback(): Set<InetAddress> {
        return fallbackIpv4.map { InetAddress.getByName(it) }.toSet()
    }
}
