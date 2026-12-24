package dev.ktools.red

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class Conexion(val id: String, val nombre: String, val datos: Datos)

/** Las conexiones guardadas. Las contraseñas se cifran con una llave que no sale del chip de seguridad del teléfono. */
class Conexiones(contexto: Context) {
    private val prefs = contexto.applicationContext.getSharedPreferences("conexiones", Context.MODE_PRIVATE)

    fun todas(): List<Conexion> = prefs.all.keys.mapNotNull(::una).sortedBy { it.nombre.lowercase() }

    fun una(id: String): Conexion? = prefs.getString(id, null)?.let { texto ->
        runCatching {
            val j = JSONObject(texto)
            val clave = runCatching { descifrar(j.getString("clave")) }.getOrDefault("") // sin la llave, se volverá a pedir
            Conexion(
                id, j.getString("nombre"),
                Datos(Datos.Tipo.valueOf(j.getString("tipo")), j.getString("host"), j.getInt("puerto"), j.getString("carpeta"), j.getString("usuario"), clave, j.optString("huella").ifEmpty { null }),
            )
        }.getOrNull()
    }

    fun guardar(id: String?, nombre: String, d: Datos): Conexion {
        val este = id ?: UUID.randomUUID().toString().take(8)
        val j = JSONObject().put("nombre", nombre).put("tipo", d.tipo.name).put("host", d.host).put("puerto", d.puerto).put("carpeta", d.carpeta)
            .put("usuario", d.usuario).put("clave", cifrar(d.clave)).put("huella", d.huella.orEmpty())
        prefs.edit().putString(este, j.toString()).apply()
        return Conexion(este, nombre, d)
    }

    fun quitar(id: String) = prefs.edit().remove(id).apply()

    private fun llave(): SecretKey {
        val almacen = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (almacen.getKey(LLAVE, null) as? SecretKey)?.let { return it }
        val uso = KeyGenParameterSpec.Builder(LLAVE, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run { init(uso); generateKey() }
    }

    private fun cifrar(t: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, llave()) }
        return Base64.encodeToString(c.iv + c.doFinal(t.toByteArray()), Base64.NO_WRAP)
    }

    private fun descifrar(t: String): String {
        val b = Base64.decode(t, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, llave(), GCMParameterSpec(128, b, 0, 12)) }
        return String(c.doFinal(b, 12, b.size - 12))
    }

    private companion object { const val LLAVE = "conexiones" }
}

/** Los servidores conectados. Cada uno se reutiliza mientras haga falta y se suelta al rato de no usarlo. */
object Sesiones {
    private class Sesion(val servidor: Servidor) {
        var usos = 0
        var ultimo = 0L
        var descartada = false
    }

    private val abiertas = HashMap<String, Sesion>()
    private val puertas = HashMap<String, Any>()
    private val limpieza = Executors.newSingleThreadScheduledExecutor { Thread(it, "limpieza").apply { isDaemon = true } }

    /** Devuelve también si ya estaba conectada: entonces puede haberse cortado sin que se sepa. */
    private fun tomar(contexto: Context, id: String): Pair<Sesion, Boolean> {
        val puerta = synchronized(this) { puertas.getOrPut(id) { Any() } }
        // Solo espera quien quiere la misma conexión.
        synchronized(puerta) {
            synchronized(this) { abiertas[id]?.also { it.usos++ } }?.let { return it to true }
            val c = Conexiones(contexto).una(id) ?: throw ErrorRed(Fallo.NO_EXISTE)
            val nueva = Sesion(conectar(c.datos, contexto.cacheDir)).apply { usos = 1 }
            synchronized(this) { abiertas[id] = nueva }
            return nueva to false
        }
    }

    @Synchronized
    private fun soltar(id: String, s: Sesion) {
        s.usos--
        s.ultimo = System.nanoTime()
        if (s.usos > 0) return
        if (s.descartada) cerrar(s) else limpieza.schedule({ siSobra(id, s) }, 90, TimeUnit.SECONDS)
    }

    @Synchronized
    private fun siSobra(id: String, s: Sesion) {
        if (s.usos == 0 && !s.descartada && System.nanoTime() - s.ultimo > TimeUnit.SECONDS.toNanos(85)) {
            abiertas.remove(id)
            s.descartada = true
            cerrar(s)
        }
    }

    private fun cerrar(s: Sesion) = limpieza.execute { runCatching { s.servidor.close() } }

    @Synchronized
    private fun descartar(id: String, s: Sesion) {
        if (abiertas[id] === s) abiertas.remove(id)
        s.descartada = true
    }

    /** Al cambiar o quitar una conexión. */
    @Synchronized
    fun olvidar(id: String) {
        val s = abiertas.remove(id) ?: return
        s.descartada = true
        if (s.usos == 0) cerrar(s)
    }

    /** Si la conexión de antes se había cortado, lo intenta otra vez con una nueva. No sirve para lo que solo puede hacerse una vez, como enviar un chorro de datos. */
    fun <T> usar(contexto: Context, id: String, otraVez: Boolean = true, accion: (Servidor) -> T): T {
        while (true) {
            val (s, usada) = tomar(contexto, id)
            try {
                return accion(s.servidor)
            } catch (e: Exception) {
                val r = deRed(e)
                if (r.fallo != Fallo.OTRO && r.fallo != Fallo.SIN_CONEXION) throw r
                descartar(id, s)
                if (!usada || !otraVez) throw r
            } finally {
                soltar(id, s)
            }
        }
    }

    /** Un archivo abierto, que mantiene viva su conexión hasta cerrarse. */
    fun abrir(contexto: Context, id: String, ruta: String): Lector {
        while (true) {
            val (s, usada) = tomar(contexto, id)
            try {
                val l = s.servidor.abrir(ruta)
                return object : Lector by l {
                    private var cerrado = false
                    override fun close() {
                        if (cerrado) return
                        cerrado = true
                        l.close()
                        soltar(id, s)
                    }
                }
            } catch (e: Exception) {
                val r = deRed(e)
                val reintentar = usada && (r.fallo == Fallo.OTRO || r.fallo == Fallo.SIN_CONEXION)
                if (reintentar) descartar(id, s)
                soltar(id, s)
                if (!reintentar) throw r
            }
        }
    }
}
