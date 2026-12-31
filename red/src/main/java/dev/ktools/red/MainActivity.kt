package dev.ktools.red

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.provider.DocumentsContract
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.ktools.core.Apariencia
import dev.ktools.core.KtoolsTema
import dev.ktools.core.colores
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Lo que se está escribiendo en el formulario. */
class Formulario(val anterior: Conexion?) {
    private val d = anterior?.datos
    var tipo by mutableStateOf(d?.tipo.let { if (it == Datos.Tipo.DAVS) Datos.Tipo.DAV else it } ?: Datos.Tipo.SMB)
    var cifrada by mutableStateOf(d?.tipo != Datos.Tipo.DAV)
    var nombre by mutableStateOf(anterior?.nombre.orEmpty())
    var direccion by mutableStateOf(d?.host.orEmpty())
    var puerto by mutableStateOf(d?.puerto?.toString().orEmpty())
    var carpeta by mutableStateOf(d?.carpeta.orEmpty())
    var usuario by mutableStateOf(d?.usuario.orEmpty())
    var clave by mutableStateOf("")

    /** Si se pega "http://" o "https://", el interruptor lo refleja. */
    fun escribirDireccion(t: String) {
        direccion = t
        Direccion.de(t)?.cifrada?.let { cifrada = it }
    }

    /** La contraseña guardada es de otro equipo: enviársela a uno distinto sería regalarla. */
    val faltaClave get() = clave.isEmpty() && !d?.clave.isNullOrEmpty() && Direccion.de(direccion)?.host.let { it != null && !it.equals(d?.host, true) }

    val tipoReal get() = if (tipo == Datos.Tipo.DAV && cifrada) Datos.Tipo.DAVS else tipo

    fun datos(): Datos? {
        val a = Direccion.de(direccion) ?: return null
        val real = tipoReal
        val puertoReal = a.puerto ?: if (puerto.isBlank()) real.puerto else puerto.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        val igual = d != null && d.tipo == real && d.host == a.host && d.puerto == puertoReal
        return Datos(
            real, a.host, puertoReal, listOf(a.carpeta, carpeta.trim()).filter { it.isNotEmpty() }.joinToString("/"),
            usuario.trim(), clave.ifEmpty { d?.clave.orEmpty() }, if (igual) d?.huella else null,
        )
    }
}

class RedViewModel(app: Application) : AndroidViewModel(app) {
    private val guardadas = Conexiones(app)
    var conexiones by mutableStateOf(guardadas.todas())
        private set
    var formulario by mutableStateOf<Formulario?>(null)
        private set
    var probando by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)

    /** El servidor que hay que confirmar, y si antes era otro. */
    var dudoso by mutableStateOf<Pair<Datos, ErrorRed>?>(null)
    private var trabajo: Job? = null

    fun editar(c: Conexion?) {
        formulario = Formulario(c)
        error = null
    }

    fun cerrarFormulario() {
        trabajo?.cancel()
        probando = false
        dudoso = null
        formulario = null
    }

    fun probar(alGuardar: (Conexion) -> Unit) {
        val d = formulario?.datos()
        when {
            d == null -> error = getApplication<Application>().getString(R.string.direccion_mala)
            formulario?.faltaClave == true -> error = getApplication<Application>().getString(R.string.clave_otra_vez)
            else -> probar(d, alGuardar)
        }
    }

    /** Solo se guarda lo que funciona. */
    private fun probar(d: Datos, alGuardar: (Conexion) -> Unit) {
        val f = formulario ?: return
        if (probando) return
        probando = true
        error = null
        trabajo = viewModelScope.launch {
            val app = getApplication<Application>()
            val fallo = withContext(Dispatchers.IO) {
                runCatching { conectar(d, app.cacheDir).use { it.listar("/") } }.exceptionOrNull()?.let(::deRed)
            }
            probando = false
            when {
                fallo == null -> {
                    val c = withContext(Dispatchers.IO) { guardadas.guardar(f.anterior?.id, f.nombre.trim().ifEmpty { d.host }, d).also { Sesiones.olvidar(it.id) } }
                    formulario = null
                    refrescar()
                    alGuardar(c)
                }
                fallo.huella != null -> dudoso = d to fallo
                else -> error = explicar(app, fallo) + if (fallo.fallo == Fallo.OTRO) "\n" + fallo.message.orEmpty().take(200) else ""
            }
        }
    }

    fun confiar(alGuardar: (Conexion) -> Unit) {
        val (d, e) = dudoso ?: return
        dudoso = null
        probar(Datos(d.tipo, d.host, d.puerto, d.carpeta, d.usuario, d.clave, e.huella), alGuardar)
    }

    fun quitar(c: Conexion) {
        guardadas.quitar(c.id)
        Sesiones.olvidar(c.id)
        refrescar()
    }

    private fun refrescar() {
        conexiones = guardadas.todas()
        Proveedor.avisarRaices(getApplication())
    }
}

class MainActivity : ComponentActivity() {
    private val vm: RedViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Solo las apps de Alkoba pueden pedir una conexión por aquí. Las demás pasan por el selector de Android.
        val quien = callingPackage
        val eligiendo = intent?.action == ELEGIR
        val deArchivos = eligiendo || intent?.action == GESTIONAR
        if (deArchivos && (quien == null || packageManager.checkSignatures(quien, packageName) != PackageManager.SIGNATURE_MATCH)) return finish()
        val apariencia = Apariencia(this)
        if (deArchivos) apariencia.tomarDe(intent)
        setContent {
            val oscura = apariencia.esOscura()
            val esquema = remember(apariencia.tema, oscura, apariencia.negroPuro) { colores(this, apariencia.tema, oscura, apariencia.negroPuro) }
            LaunchedEffect(esquema) {
                val nada = Color.Transparent.toArgb()
                enableEdgeToEdge(SystemBarStyle.auto(nada, nada) { oscura }, SystemBarStyle.auto(nada, nada) { oscura })
                window.setBackgroundDrawable(ColorDrawable(esquema.background.toArgb()))
            }
            KtoolsTema(esquema, apariencia.estilo, apariencia.letra) { Pantalla(vm, eligiendo) { if (eligiendo) entregar(it) else vm.editar(it) } }
        }
    }

    /** Da permiso a quien la pidió para usar esta conexión y ninguna otra. */
    private fun entregar(c: Conexion) {
        val arbol = DocumentsContract.buildTreeDocumentUri(Proveedor.autoridad(this), Proveedor.raizDe(c.id))
        setResult(
            RESULT_OK,
            Intent().setData(arbol).addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION,
            ),
        )
        finish()
    }

    private companion object {
        const val ELEGIR = "io.github.bolkan009.alkoba.red.ELEGIR"
        const val GESTIONAR = "io.github.bolkan009.alkoba.red.GESTIONAR"
    }
}
