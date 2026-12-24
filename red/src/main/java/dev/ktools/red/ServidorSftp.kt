package dev.ktools.red

import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.Session
import com.jcraft.jsch.SftpException
import com.jcraft.jsch.UserInfo
import java.io.InputStream
import java.util.concurrent.ConcurrentLinkedDeque

/** Archivos por SSH: Linux, macOS, Raspberry Pi y muchos NAS. */
class ServidorSftp(d: Datos) : Servidor {
    private val sesion: Session
    private val libres = ConcurrentLinkedDeque<ChannelSftp>()
    private val base: String

    init {
        val llaves = Llaves(d.huella)
        try {
            sesion = JSch().apply { hostKeyRepository = llaves }.getSession(d.usuario, d.host, d.puerto).apply {
                setPassword(d.clave.toByteArray())
                userInfo = Contesta(d.clave)
                setConfig("StrictHostKeyChecking", "yes")
                setConfig("PreferredAuthentications", "password,keyboard-interactive")
                setConfig("MaxAuthTries", "2")
                serverAliveInterval = 20_000
                timeout = 30_000
                connect(15_000)
            }
        } catch (e: JSchException) {
            val vista = llaves.vista
            throw when {
                vista != null && vista != d.huella -> ErrorRed(if (d.huella == null) Fallo.DESCONOCIDO else Fallo.CAMBIADO, null, vista, e)
                e.message.orEmpty().startsWith("Auth ") || "Too many authentication" in e.message.orEmpty() -> ErrorRed(Fallo.CLAVE, e.message, causa = e)
                else -> deRed(e)
            }
        }
        // "/algo" es una ruta completa; lo demás, dentro de la carpeta personal.
        base = try {
            con { c -> if (d.carpeta.startsWith("/")) "/" + d.partes.joinToString("/") else (listOf(c.home.trimEnd('/')) + d.partes).joinToString("/") }
        } catch (e: Exception) {
            sesion.disconnect()
            throw e
        }
    }

    /** Solo se acepta el servidor de la huella guardada. Si no hay ninguna, se enseña la suya y decide la persona. */
    private class Llaves(private val esperada: String?) : HostKeyRepository {
        var vista: String? = null
        override fun check(host: String?, llave: ByteArray): Int {
            vista = huella(llave)
            return if (esperada == null) HostKeyRepository.NOT_INCLUDED else if (vista == esperada) HostKeyRepository.OK else HostKeyRepository.CHANGED
        }

        override fun add(k: HostKey?, u: UserInfo?) {}
        override fun remove(host: String?, tipo: String?) {}
        override fun remove(host: String?, tipo: String?, llave: ByteArray?) {}
        override fun getKnownHostsRepositoryID() = "alkoba"
        override fun getHostKey(): Array<HostKey> = emptyArray()
        override fun getHostKey(host: String?, tipo: String?): Array<HostKey> = emptyArray()
    }

    /** Algunos servidores piden la contraseña como si fuera una pregunta. */
    private class Contesta(private val clave: String) : UserInfo, com.jcraft.jsch.UIKeyboardInteractive {
        override fun promptKeyboardInteractive(destino: String?, nombre: String?, texto: String?, preguntas: Array<out String>, eco: BooleanArray?): Array<String>? =
            if (preguntas.size == 1) arrayOf(clave) else if (preguntas.isEmpty()) emptyArray() else null

        override fun getPassphrase(): String? = null
        override fun getPassword() = clave
        override fun promptPassword(m: String?) = false
        override fun promptPassphrase(m: String?) = false
        override fun promptYesNo(m: String?) = false
        override fun showMessage(m: String?) {}
    }

    private fun canal(): ChannelSftp {
        while (true) {
            val c = libres.pollFirst() ?: break
            if (c.isConnected) return c
        }
        return (sesion.openChannel("sftp") as ChannelSftp).apply { connect(15_000) }
    }

    /** Un canal solo puede hacer una cosa a la vez: cada operación toma uno. */
    private fun <T> con(accion: (ChannelSftp) -> T): T {
        val c = try { canal() } catch (e: JSchException) { throw traducir(e) }
        var sano = false
        try {
            return accion(c).also { sano = true }
        } catch (e: SftpException) {
            sano = e.id in setOf(ChannelSftp.SSH_FX_NO_SUCH_FILE, ChannelSftp.SSH_FX_PERMISSION_DENIED, ChannelSftp.SSH_FX_FAILURE)
            throw traducir(e)
        } finally {
            if (sano && libres.size < 3) libres.offerFirst(c) else c.disconnect()
        }
    }

    private fun traducir(e: Exception): ErrorRed = when ((e as? SftpException)?.id) {
        ChannelSftp.SSH_FX_NO_SUCH_FILE -> ErrorRed(Fallo.NO_EXISTE, e.message, causa = e)
        ChannelSftp.SSH_FX_PERMISSION_DENIED -> ErrorRed(Fallo.PERMISO, e.message, causa = e)
        else -> deRed(e)
    }

    private fun real(ruta: String) = (base.trimEnd('/') + "/" + ruta.trim('/')).let { if (it.length > 1) it.trimEnd('/') else it }

    override fun listar(ruta: String): List<Ficha> = con { c ->
        val aqui = real(ruta)
        c.ls(comillas(aqui)).filter { it.filename != "." && it.filename != ".." }.mapNotNull { e ->
            // De un enlace interesa a dónde lleva. Si está roto, no se enseña.
            val a = if (e.attrs.isLink) runCatching { c.stat(comillas("${aqui.trimEnd('/')}/${e.filename}")) }.getOrNull() ?: return@mapNotNull null else e.attrs
            Ficha(e.filename, a.isDir, a.size, a.mTime.toLong() * 1000)
        }
    }

    override fun ficha(ruta: String): Ficha? = con { c ->
        try {
            c.stat(comillas(real(ruta))).let { Ficha(nombreDe(ruta), it.isDir, it.size, it.mTime.toLong() * 1000) }
        } catch (e: SftpException) {
            if (e.id == ChannelSftp.SSH_FX_NO_SUCH_FILE) null else throw e
        }
    }

    override fun abrir(ruta: String): Lector {
        val f = ficha(ruta) ?: throw ErrorRed(Fallo.NO_EXISTE)
        val c = try { canal() } catch (e: JSchException) { throw traducir(e) }
        val seguido = LectorSeguido(f.tamano) { desde ->
            try {
                c.get(comillas(real(ruta)), null, desde)
            } catch (e: SftpException) {
                throw traducir(e)
            }
        }
        return object : Lector by seguido {
            override fun close() {
                seguido.close()
                c.disconnect()
            }
        }
    }

    override fun guardar(ruta: String, datos: InputStream) = con { c -> c.put(datos, comillas(real(ruta)), ChannelSftp.OVERWRITE) }

    override fun crearCarpeta(ruta: String) {
        if (ficha(ruta) != null) throw ErrorRed(Fallo.YA_EXISTE)
        con { c -> c.mkdir(comillas(real(ruta))) }
    }

    override fun borrar(ruta: String) = con { c -> borrar(c, real(ruta), 0) }

    private fun borrar(c: ChannelSftp, ruta: String, nivel: Int) {
        if (nivel > 100) throw ErrorRed(Fallo.OTRO)
        // lstat no sigue los enlaces: se borra el enlace y no lo que hay al otro lado.
        if (c.lstat(comillas(ruta)).isDir) {
            c.ls(comillas(ruta)).filter { it.filename != "." && it.filename != ".." }.forEach { borrar(c, "$ruta/${it.filename}", nivel + 1) }
            c.rmdir(comillas(ruta))
        } else {
            c.rm(comillas(ruta))
        }
    }

    override fun mover(ruta: String, otra: String) {
        if (ficha(otra) != null) throw ErrorRed(Fallo.YA_EXISTE)
        con { c -> c.rename(comillas(real(ruta)), comillas(real(otra))) }
    }

    override fun close() = sesion.disconnect()

    /** La biblioteca toma estos signos por comodines. */
    private fun comillas(ruta: String) = ruta.replace(Regex("[\\\\*?]")) { "\\" + it.value }
}
