package dev.ktools.red

/** Lo que se escribe en "Dirección", que a menudo se pega entero: `https://nas.local:5006/fotos`, `\\nas\comun` o `192.168.1.20`. */
class Direccion(val host: String, val puerto: Int?, val carpeta: String, val cifrada: Boolean?) {
    companion object {
        fun de(texto: String): Direccion? {
            val t = texto.trim().replace('\\', '/')
            val esquema = if ("://" in t) t.substringBefore("://").lowercase() else null
            val resto = (if (esquema != null) t.substringAfter("://") else t).trimStart('/')
            val donde = resto.substringBefore('/').substringAfterLast('@')
            // Las direcciones IPv6 llevan ":" y van entre corchetes si además hay puerto.
            val ipv6 = donde.startsWith("[") || donde.count { it == ':' } > 1
            val host = if (ipv6) donde.removePrefix("[").substringBefore("]") else donde.substringBefore(':')
            val cola = if (ipv6) donde.substringAfter("]", "") else donde.removePrefix(host)
            val puerto = if (cola.isEmpty()) null else cola.removePrefix(":").toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            if (host.isEmpty() || host.any { it.isWhitespace() || it in "?#%<>\"" }) return null
            return Direccion(host, puerto, resto.substringAfter('/', "").trim('/'), when (esquema) { "https", "davs" -> true; "http", "dav" -> false; else -> null })
        }
    }
}
