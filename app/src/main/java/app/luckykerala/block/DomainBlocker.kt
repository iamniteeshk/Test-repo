package app.luckykerala.block

object DomainBlocker {
    const val ROOT_DOMAIN = "luckykerala.in"

    fun normalize(host: String): String {
        return host.trim().trimEnd('.').lowercase()
    }

    fun isBlocked(host: String): Boolean {
        val name = normalize(host)
        if (name.isEmpty()) return false
        return name == ROOT_DOMAIN || name.endsWith(".$ROOT_DOMAIN")
    }
}
