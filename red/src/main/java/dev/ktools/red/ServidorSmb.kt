package dev.ktools.red

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.mserref.NtStatus
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2CreateOptions
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.security.bc.BCSecurityProvider
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.session.SMB2GuestSigningRequiredException
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskEntry
import com.hierynomus.smbj.share.DiskShare
import com.rapid7.client.dcerpc.mssrvs.ServerService
import com.rapid7.client.dcerpc.transport.SMBTransportFactories
import java.io.InputStream
import java.util.EnumSet
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Carpetas compartidas de Windows, Samba, macOS y casi cualquier NAS. SMB 2 y 3: el 1, inseguro, no se admite. */
class ServidorSmb(d: Datos) : Servidor {
    /**
     * Con contraseña, todo mensaje va firmado, para que nadie en la red pueda cambiarlo, y cifrado si el servidor sabe (SMB 3).
     * Un invitado no tiene clave con la que firmar.
     */
    private val cliente = SMBClient(
        SmbConfig.builder().withSecurityProvider(BCSecurityProvider()).withTimeout(20, TimeUnit.SECONDS).withSoTimeout(0, TimeUnit.SECONDS)
            .withSigningEnabled(true).withSigningRequired(d.usuario.isNotEmpty()).withEncryptData(true).withBufferSize(BLOQUE).build(),
    )
    private val sesion: Session
    private val base = d.partes
    private val abiertos = ConcurrentHashMap<String, DiskShare>()

    init {
        try {
            val quien = d.usuario.substringAfter('\\')
            val dominio = d.usuario.substringBefore('\\', "").ifEmpty { null }
            sesion = cliente.connect(d.host, d.puerto)
                .authenticate(if (quien.isEmpty()) AuthenticationContext.guest() else AuthenticationContext(quien, d.clave.toCharArray(), dominio))
        } catch (e: Exception) {
            runCatching { cliente.close() }
            throw traducir(e)
        }
    }

    private fun traducir(e: Throwable): ErrorRed {
        // El servidor no reconoció al usuario y ofrece entrar como invitado: no es lo que se pidió.
        if (generateSequence(e) { it.cause }.take(12).any { it is SMB2GuestSigningRequiredException }) return ErrorRed(Fallo.CLAVE, causa = e)
        val api = generateSequence(e) { it.cause }.take(12).firstNotNullOfOrNull { it as? SMBApiException } ?: return deRed(e)
        val fallo = when (api.status) {
            NtStatus.STATUS_LOGON_FAILURE, NtStatus.STATUS_ACCOUNT_DISABLED, NtStatus.STATUS_PASSWORD_EXPIRED -> Fallo.CLAVE
            NtStatus.STATUS_ACCESS_DENIED, NtStatus.STATUS_SHARING_VIOLATION -> Fallo.PERMISO
            NtStatus.STATUS_OBJECT_NAME_COLLISION -> Fallo.YA_EXISTE
            in NO_ESTA -> Fallo.NO_EXISTE
            else -> Fallo.OTRO
        }
        return ErrorRed(fallo, api.toString(), causa = e)
    }

    private inline fun <T> pedir(accion: () -> T): T = try {
        accion()
    } catch (e: Exception) {
        throw traducir(e)
    }

    /** El recurso compartido y la ruta dentro de él. null: se está por encima, donde se ven los recursos. */
    private fun donde(ruta: String): Pair<DiskShare, String>? {
        val t = base + ruta.split('/').filter { it.isNotEmpty() }
        // En SMB, "\\" también separa carpetas: "..\\otra" saldría de la carpeta a la que se dio permiso.
        if (t.any { '\\' in it || it == ".." || it == "." }) throw ErrorRed(Fallo.NO_EXISTE)
        val recurso = t.firstOrNull() ?: return null
        val disco = synchronized(abiertos) {
            abiertos[recurso.lowercase()]?.takeIf { it.isConnected } ?: (sesion.connectShare(recurso) as? DiskShare ?: throw ErrorRed(Fallo.NO_EXISTE))
                .also { abiertos[recurso.lowercase()] = it }
        }
        return disco to t.drop(1).joinToString("\\")
    }

    private fun exigir(ruta: String) = (donde(ruta) ?: throw ErrorRed(Fallo.PERMISO)).also { if (it.second.isEmpty()) throw ErrorRed(Fallo.PERMISO) }

    override fun listar(ruta: String): List<Ficha> = pedir {
        val (disco, dentro) = donde(ruta) ?: return@pedir recursos()
        hijos(disco, dentro).map {
            Ficha(it.fileName, it.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value != 0L, it.endOfFile, it.lastWriteTime.toEpochMillis())
        }
    }

    /** No se usa disco.list(): guarda la lista y, con los Samba recientes, no se entera de lo que se acaba de crear o borrar. */
    private fun hijos(disco: DiskShare, dentro: String) = disco.openDirectory(
        dentro, EnumSet.of(AccessMask.FILE_LIST_DIRECTORY, AccessMask.FILE_READ_ATTRIBUTES), null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN, null,
    ).use { it.list() }.filter { it.fileName != "." && it.fileName != ".." }

    /** Los que se pueden abrir como carpeta, sin impresoras ni los administrativos (C$…). */
    private fun recursos(): List<Ficha> = try {
        ServerService(SMBTransportFactories.SRVSVC.getTransport(sesion)).shares1
            .filter { it.type == 0 && !it.netName.endsWith("$") }.map { Ficha(it.netName, true, 0, 0) }
    } catch (e: LinkageError) {
        // Ante una respuesta rara, la biblioteca quiere lanzar una excepción de java.rmi, que Android no tiene.
        throw ErrorRed(Fallo.OTRO, "El servidor respondió algo inesperado", causa = e)
    }

    override fun ficha(ruta: String): Ficha? = pedir {
        val (disco, dentro) = donde(ruta) ?: return@pedir Ficha("", true, 0, 0)
        if (dentro.isEmpty()) return@pedir Ficha(disco.smbPath.shareName, true, 0, 0)
        try {
            val i = disco.getFileInformation(dentro)
            Ficha(nombreDe(ruta), i.standardInformation.isDirectory, i.standardInformation.endOfFile, i.basicInformation.lastWriteTime.toEpochMillis())
        } catch (e: SMBApiException) {
            if (e.status in NO_ESTA) null else throw e
        }
    }

    override fun abrir(ruta: String): Lector = pedir {
        val (disco, dentro) = exigir(ruta)
        val f = disco.openFile(
            dentro, EnumSet.of(AccessMask.GENERIC_READ), null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN,
            EnumSet.of(SMB2CreateOptions.FILE_NON_DIRECTORY_FILE),
        )
        object : Lector {
            override val tamano = f.getFileInformation(com.hierynomus.msfscc.fileinformation.FileStandardInformation::class.java).endOfFile
            private val b = ByteArray(BLOQUE)
            private var inicio = 0L
            private var hay = 0

            override fun leer(pos: Long, b: ByteArray, desde: Int, n: Int): Int {
                if (pos >= tamano) return -1
                if (pos < inicio || pos >= inicio + hay) {
                    hay = 0
                    val k = pedir { f.read(this.b, pos) }
                    if (k <= 0) return -1
                    inicio = pos
                    hay = k
                }
                val k = minOf(n, (inicio + hay - pos).toInt())
                this.b.copyInto(b, desde, (pos - inicio).toInt(), (pos - inicio).toInt() + k)
                return k
            }

            override fun close() { runCatching { f.close() } }
        }
    }

    override fun guardar(ruta: String, datos: InputStream) = pedir {
        val (disco, dentro) = exigir(ruta)
        disco.openFile(
            dentro, EnumSet.of(AccessMask.GENERIC_WRITE), null, EnumSet.of(SMB2ShareAccess.FILE_SHARE_READ), SMB2CreateDisposition.FILE_OVERWRITE_IF,
            EnumSet.of(SMB2CreateOptions.FILE_NON_DIRECTORY_FILE),
        ).use { f ->
            val b = ByteArray(BLOQUE)
            var pos = 0L
            while (true) {
                var n = 0
                while (n < b.size) {
                    val k = datos.read(b, n, b.size - n)
                    if (k < 0) break
                    n += k
                }
                if (n == 0) break
                var hechos = 0
                while (hechos < n) hechos += f.write(b, pos + hechos, hechos, n - hechos).toInt()
                pos += n
            }
            f.flush()
        }
    }

    override fun crearCarpeta(ruta: String) = pedir { exigir(ruta).let { (disco, dentro) -> disco.mkdir(dentro) } }

    override fun borrar(ruta: String) = pedir {
        val (disco, dentro) = exigir(ruta)
        // Se mira en la lista de su carpeta porque solo ahí se distingue un enlace de lo que hay detrás.
        val h = hijos(disco, dentro.substringBeforeLast('\\', "")).find { it.fileName.equals(dentro.substringAfterLast('\\'), true) } ?: throw ErrorRed(Fallo.NO_EXISTE)
        quitar(disco, dentro, h.fileAttributes)
    }

    private fun quitar(disco: DiskShare, ruta: String, atributos: Long) {
        fun es(a: FileAttributes) = atributos and a.value != 0L
        if (!es(FileAttributes.FILE_ATTRIBUTE_DIRECTORY)) return disco.rm(ruta)
        // De un enlace a otra carpeta se quita solo el enlace.
        if (!es(FileAttributes.FILE_ATTRIBUTE_REPARSE_POINT)) hijos(disco, ruta).forEach { quitar(disco, "$ruta\\${it.fileName}", it.fileAttributes) }
        disco.rmdir(ruta, false)
    }

    override fun mover(ruta: String, otra: String) = pedir {
        val (disco, dentro) = exigir(ruta)
        val (disco2, destino) = exigir(otra)
        if (disco !== disco2) throw ErrorRed(Fallo.OTRO)
        val entrada: DiskEntry = disco.open(
            dentro, EnumSet.of(AccessMask.DELETE, AccessMask.FILE_READ_ATTRIBUTES), null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN, null,
        )
        entrada.use { it.rename(destino, false) }
    }

    override fun close() {
        abiertos.values.forEach { runCatching { it.close() } }
        runCatching { sesion.close() }
        runCatching { cliente.close() }
    }

    private companion object {
        const val BLOQUE = 1024 * 1024
        val NO_ESTA = setOf(
            NtStatus.STATUS_OBJECT_NAME_NOT_FOUND, NtStatus.STATUS_OBJECT_PATH_NOT_FOUND, NtStatus.STATUS_NO_SUCH_FILE, NtStatus.STATUS_BAD_NETWORK_NAME,
            NtStatus.STATUS_DELETE_PENDING, NtStatus.STATUS_NOT_FOUND,
        )
    }
}
