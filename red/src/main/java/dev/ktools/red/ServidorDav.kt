package dev.ktools.red

import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.File
import java.io.InputStream
import java.io.StringReader
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import javax.xml.parsers.DocumentBuilderFactory

/** WebDAV: Nextcloud, ownCloud, Synology, QNAP… Con https se comprueba el certificado; si es propio, decide la persona la primera vez. */
class ServidorDav(d: Datos, private val temporales: File) : Servidor {
    private val base = HttpUrl.Builder().scheme(if (d.tipo == Datos.Tipo.DAVS) "https" else "http").host(d.host).port(d.puerto)
        .apply { d.partes.forEach(::addPathSegment) }.build()
    private val confianza = Confianza(d.huella)
    private val cliente = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).writeTimeout(60, TimeUnit.SECONDS)
        .followSslRedirects(false) // de https nunca se pasa a http
        .addNetworkInterceptor { c ->
            // Solo al servidor de la conexión: tras una redirección a otro, la contraseña no viaja.
            val r = c.request()
            val suyo = r.url.host == base.host && r.url.port == base.port
            c.proceed(if (d.usuario.isNotEmpty() && suyo) r.newBuilder().header("Authorization", Credentials.basic(d.usuario, d.clave, Charsets.UTF_8)).build() else r)
        }
        .apply {
            if (d.tipo == Datos.Tipo.DAVS) {
                val ssl = SSLContext.getInstance("TLS").apply { init(null, arrayOf(confianza), null) }
                sslSocketFactory(ssl.socketFactory, confianza)
                // Un certificado propio suele llevar otro nombre: vale si es exactamente el que se aceptó.
                val normal = okhttp3.internal.tls.OkHostnameVerifier
                hostnameVerifier { nombre, s -> normal.verify(nombre, s) || confianza.esElAceptado(s.peerCertificates.firstOrNull() as? X509Certificate) }
            }
        }.build()

    init {
        // Comprueba la dirección, la contraseña y que sea WebDAV.
        try {
            ficha("/") ?: throw ErrorRed(Fallo.NO_EXISTE)
        } catch (e: ErrorRed) {
            close()
            throw e
        }
    }

    private class Confianza(private val aceptada: String?) : X509TrustManager {
        private val sistema = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).run {
            init(null as KeyStore?)
            trustManagers.firstNotNullOf { it as? X509TrustManager }
        }

        fun esElAceptado(c: X509Certificate?) = c != null && aceptada != null && huella(c.encoded) == aceptada

        override fun checkServerTrusted(cadena: Array<out X509Certificate>, tipo: String) {
            if (esElAceptado(cadena[0])) return
            try {
                sistema.checkServerTrusted(cadena, tipo)
            } catch (e: CertificateException) {
                throw CertificateException(ErrorRed(if (aceptada == null) Fallo.DESCONOCIDO else Fallo.CAMBIADO, null, huella(cadena[0].encoded), e))
            }
        }

        override fun checkClientTrusted(cadena: Array<out X509Certificate>, tipo: String) = throw CertificateException()
        override fun getAcceptedIssuers(): Array<X509Certificate> = sistema.acceptedIssuers
    }

    private fun url(ruta: String, carpeta: Boolean = false): HttpUrl = base.newBuilder().apply {
        ruta.split('/').filter { it.isNotEmpty() }.forEach(::addPathSegment)
        if (carpeta) addPathSegment("")
    }.build()

    private fun pedir(r: Request, vararg aceptados: Int): Response {
        val s = try {
            cliente.newCall(r).execute()
        } catch (e: Exception) {
            throw deRed(e)
        }
        if (s.isSuccessful || s.code in aceptados) return s
        s.close()
        throw ErrorRed(
            when (s.code) {
                401 -> Fallo.CLAVE
                403, 423 -> Fallo.PERMISO
                404, 409 -> Fallo.NO_EXISTE // 409: no existe la carpeta de arriba
                405, 412 -> Fallo.YA_EXISTE
                else -> Fallo.OTRO
            },
            "HTTP ${s.code}",
        )
    }

    private class Hallado(val ruta: List<String>, val ficha: Ficha)

    private fun preguntar(ruta: String, hondo: Int, carpeta: Boolean): List<Hallado>? {
        val r = Request.Builder().url(url(ruta, carpeta)).header("Depth", hondo.toString()).method("PROPFIND", PREGUNTA.toRequestBody(XML)).build()
        return pedir(r, 404).use { s ->
            if (s.code == 404) return null
            if (s.code != 207) throw ErrorRed(Fallo.OTRO, "No es WebDAV: HTTP ${s.code}")
            // Un índice normal cabe de sobra. Sin límite, un servidor malicioso podría llenar la memoria.
            val f = s.body!!.source()
            if (f.request(MAXIMO + 1)) throw ErrorRed(Fallo.OTRO, "Respuesta demasiado grande")
            leer(f.readUtf8())
        }
    }

    private fun leer(texto: String): List<Hallado> {
        // Un índice normal no declara entidades. Rechazarlo evita que un servidor malicioso haga leer otras cosas. Se analiza este mismo
        // texto, y no los bytes, para que no se cuele en otra codificación.
        if ("<!DOCTYPE" in texto || "<!ENTITY" in texto) throw ErrorRed(Fallo.OTRO)
        val doc = try {
            DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(InputSource(StringReader(texto)))
        } catch (e: org.xml.sax.SAXException) {
            throw ErrorRed(Fallo.OTRO, causa = e)
        }
        fun Element.hijos(nombre: String) = getElementsByTagNameNS("DAV:", nombre).let { l -> (0 until l.length).map { l.item(it) as Element } }
        val fechas = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US)
        return doc.documentElement.hijos("response").mapNotNull { r ->
            val href = r.hijos("href").firstOrNull()?.textContent?.trim() ?: return@mapNotNull null
            val donde = base.resolve(href)?.pathSegments?.filter { it.isNotEmpty() } ?: return@mapNotNull null
            val carpeta = r.hijos("collection").isNotEmpty()
            val tamano = r.hijos("getcontentlength").firstNotNullOfOrNull { it.textContent.trim().toLongOrNull() } ?: 0
            val fecha = r.hijos("getlastmodified").firstNotNullOfOrNull { runCatching { fechas.parse(it.textContent.trim())?.time }.getOrNull() } ?: 0
            Hallado(donde, Ficha(donde.lastOrNull().orEmpty(), carpeta, tamano, fecha))
        }
    }

    override fun listar(ruta: String): List<Ficha> {
        val aqui = url(ruta).pathSegments.filter { it.isNotEmpty() }
        val todo = preguntar(ruta, 1, true) ?: throw ErrorRed(Fallo.NO_EXISTE)
        return todo.filter { it.ruta.size == aqui.size + 1 && '/' !in it.ficha.nombre }.map { it.ficha }
    }

    override fun ficha(ruta: String): Ficha? = preguntar(ruta, 0, ruta == "/")?.firstOrNull()?.ficha

    override fun abrir(ruta: String): Lector {
        val f = ficha(ruta) ?: throw ErrorRed(Fallo.NO_EXISTE)
        return LectorSeguido(f.tamano) { desde ->
            // Sin comprimir: las posiciones tienen que ser las del archivo.
            val r = Request.Builder().url(url(ruta)).header("Accept-Encoding", "identity").apply { if (desde > 0) header("Range", "bytes=$desde-") }.build()
            val s = pedir(r)
            val e = s.body!!.byteStream()
            if (desde > 0 && s.code != 206) {
                // No sabe empezar a la mitad.
                var quedan = desde
                while (quedan > 0) {
                    val k = e.skip(quedan)
                    if (k > 0) quedan -= k else if (e.read() >= 0) quedan-- else break
                }
            }
            e
        }
    }

    override fun guardar(ruta: String, datos: InputStream) {
        // Hay servidores que guardan un archivo vacío si no se les dice antes cuánto ocupa.
        val t = File.createTempFile(TEMPORAL, null, temporales)
        try {
            t.outputStream().use { datos.copyTo(it, 256 * 1024) }
            pedir(Request.Builder().url(url(ruta)).put(t.asRequestBody(BINARIO)).build()).close()
        } finally {
            t.delete()
        }
    }

    private fun simple(metodo: String, u: HttpUrl, preparar: Request.Builder.() -> Unit = {}) {
        val nada: RequestBody? = null
        pedir(Request.Builder().url(u).method(metodo, nada).apply(preparar).build()).use { s ->
            if (s.code == 207) throw ErrorRed(Fallo.PERMISO) // salió bien solo en parte
        }
    }

    override fun crearCarpeta(ruta: String) {
        if (ficha(ruta) != null) throw ErrorRed(Fallo.YA_EXISTE) // no todos los servidores se quejan
        simple("MKCOL", url(ruta, true))
    }

    override fun borrar(ruta: String) = simple("DELETE", url(ruta, ficha(ruta)?.esCarpeta ?: throw ErrorRed(Fallo.NO_EXISTE)))

    override fun mover(ruta: String, otra: String) {
        val carpeta = ficha(ruta)?.esCarpeta ?: throw ErrorRed(Fallo.NO_EXISTE)
        simple("MOVE", url(ruta, carpeta)) {
            header("Destination", url(otra, carpeta).toString())
            header("Overwrite", "F")
        }
    }

    override fun close() {
        cliente.dispatcher.executorService.shutdown()
        cliente.connectionPool.evictAll()
    }

    companion object {
        private const val TEMPORAL = "subir"

        /** Si Android cerró la app en mitad de un envío, su copia se quedó sin borrar. Solo al arrancar, cuando no hay ninguno. */
        fun limpiar(temporales: File) { temporales.listFiles()?.filter { it.name.startsWith(TEMPORAL) }?.forEach { it.delete() } }

        private val XML = "application/xml; charset=utf-8".toMediaType()
        private val BINARIO = "application/octet-stream".toMediaType()
        private const val MAXIMO = 32L * 1024 * 1024
        private const val PREGUNTA = """<?xml version="1.0" encoding="utf-8"?><propfind xmlns="DAV:"><prop><resourcetype/><getcontentlength/><getlastmodified/></prop></propfind>"""
    }
}
