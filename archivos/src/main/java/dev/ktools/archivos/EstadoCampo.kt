package dev.ktools.archivos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.viewModelScope
import dev.ktools.core.Letra
import dev.ktools.core.TemaCampo
import java.io.File
import java.lang.ref.WeakReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Los colores del campo para el tema elegido en la app. El de Puntos en oscuro lleva los del prototipo. */
fun temaDelCampo(id: String, c: ColorScheme): TemaCampo = when {
    id == "PUNTOS-oscuro" -> TemaPropio(id, id, 0xFF000000.toInt(), -1, 0xFF000000.toInt(), 0xFF1B1B1D.toInt(), 0xFFB4B4B4.toInt(), 0xFFFF2B2B.toInt(), 0xFFFF6B66.toInt())
    else -> TemaPropio(
        id, id, c.background.toArgb(), c.onBackground.toArgb(), c.background.toArgb(), c.surfaceVariant.toArgb(), c.onSurfaceVariant.toArgb(),
        c.secondary.toArgb(), c.tertiary.toArgb(),
    )
}

/** Dibuja el campo en el lienzo de Android. Todo llega en dp: la escala la pone quien dibuja. */
class PintorAndroid(contexto: Context) : Lienzo {
    lateinit var canvas: Canvas
    var letra = Letra.PUNTOS
    var dibujos: Map<String, List<Bitmap>> = emptyMap()
    private val relleno = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trazo = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val granos = Paint().apply { strokeCap = Paint.Cap.SQUARE }
    private val doto = runCatching { ResourcesCompat.getFont(contexto, dev.ktools.core.R.font.doto) }.getOrNull() ?: Typeface.MONOSPACE
    private val deTitulo = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val deTexto = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val mapa = Paint(Paint.FILTER_BITMAP_FLAG)
    private val hueco = RectF()

    /** Quien usa letra grande en el teléfono también la ve aquí, hasta donde caben los nombres. */
    private val escala = contexto.resources.configuration.fontScale.coerceIn(.9f, 1.3f)

    override fun circulo(x: Float, y: Float, r: Float, color: Int) { relleno.color = color; canvas.drawCircle(x, y, r, relleno) }
    override fun anillo(x: Float, y: Float, r: Float, grosor: Float, color: Int) { trazo.color = color; trazo.strokeWidth = grosor; canvas.drawCircle(x, y, r, trazo) }
    override fun cuadro(x: Float, y: Float, ancho: Float, alto: Float, color: Int) { relleno.color = color; canvas.drawRect(x, y, x + ancho, y + alto, relleno) }
    override fun cuadros(xy: FloatArray, n: Int, lado: Float, color: Int) { granos.color = color; granos.strokeWidth = lado; canvas.drawPoints(xy, 0, n, granos) }

    private fun pincel(puntos: Boolean, tamano: Float): Paint {
        if (!puntos) return deTexto.also { it.textSize = tamano * escala }
        return deTitulo.also {
            it.textSize = tamano * escala
            val quiere = if (letra == Letra.PUNTOS) doto else Typeface.DEFAULT_BOLD
            if (it.typeface !== quiere) {
                it.typeface = quiere
                if (quiere === doto) it.fontVariationSettings = "'wght' 900"
            }
        }
    }

    override fun texto(t: String, x: Float, y: Float, tamano: Float, color: Int, puntos: Boolean, centrado: Boolean) {
        val p = pincel(puntos, tamano)
        p.color = color
        p.textAlign = if (centrado) Paint.Align.CENTER else Paint.Align.LEFT
        canvas.drawText(t, x, y - (p.ascent() + p.descent()) / 2, p)
    }

    override fun ancho(t: String, tamano: Float, puntos: Boolean) = pincel(puntos, tamano).measureText(t)

    override fun pieza(cual: String, x: Float, y: Float, lado: Float, version: Int, color: Int): Boolean {
        val l = dibujos[cual].orEmpty()
        if (l.isEmpty()) return false
        mapa.colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
        hueco.set(x - lado / 2, y - lado / 2, x + lado / 2, y + lado / 2)
        canvas.drawBitmap(l[version % l.size], null, hueco, mapa)
        return true
    }

    /** Pide la miniatura de un punto que se está viendo. */
    var pedir: (Punto) -> Unit = {}
    private val dePapel = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val moldes = HashMap<String, Pair<Bitmap, Bitmap>>()

    override fun ficha(x: Float, y: Float, medio: Float, color: Int, grosor: Float) {
        val p = if (grosor > 0) trazo.also { it.strokeWidth = grosor } else relleno
        p.color = color
        hueco.set(x - medio, y - medio, x + medio, y + medio)
        canvas.drawRoundRect(hueco, medio * CURVA, medio * CURVA, p)
    }

    override fun cara(p: Punto, x: Float, y: Float, medio: Float, alfa: Float, tinta: Int, vivo: Int, fondo: Int) {
        val hora = SystemClock.uptimeMillis()
        p.visto = hora
        if (p.mini == null && !p.pedida && medio > 11 && Miniaturas.tiene(p.e)) pedir(p)
        val m = p.mini as? Bitmap
        val sale = if (m == null) 0f else ((hora - p.miniDesde) / 220f).coerceIn(0f, 1f)
        if (sale < 1) {
            ficha(x, y, medio, conAlfa(fondo, alfa), 0f)
            val siglas = siglas(p.e)
            val cual = dibujoDe(p.e)
            val (claro, acento) = moldes.getOrPut("$cual|$siglas") { molde(cual, siglas) }
            dePapel.color = conAlfa(tinta, alfa)
            canvas.drawBitmap(claro, null, hueco, dePapel)
            dePapel.color = conAlfa(vivo, alfa)
            canvas.drawBitmap(acento, null, hueco, dePapel)
        }
        hueco.set(x - medio, y - medio, x + medio, y + medio)
        if (m != null) {
            dePapel.color = conAlfa(0, alfa * sale)
            canvas.drawBitmap(m, null, hueco, dePapel)
            if (p.e.tipo == Tipo.VIDEO && medio > 14) {
                relleno.color = conAlfa(0, .62f * alfa * sale)
                canvas.drawCircle(x, y, medio * .4f, relleno)
                relleno.color = conAlfa(0xFFFFFF, alfa * sale)
                val g = medio * .075f
                for (i in 0..2) for (j in -(2 - i)..(2 - i)) canvas.drawCircle(x + (i - .7f) * g * 2.1f, y + j * g * 2.1f, g, relleno)
            }
        }
        // Un filo del color del archivo: separa del fondo las fotos oscuras, y lleva el tema.
        ficha(x, y, medio - .5f, conAlfa(tinta, alfa * .38f), 1f)
    }

    /** El icono de puntos con la extensión debajo, como máscaras que luego se tiñen: una para la tinta y otra para el acento. */
    private fun molde(cual: String, siglas: String): Pair<Bitmap, Bitmap> {
        val n = LADO_CARA.toFloat()
        val paso = n * if (siglas.isEmpty()) .066f else .054f
        val alto = n * if (siglas.isEmpty()) .5f else .37f
        val pincel = Paint(Paint.ANTI_ALIAS_FLAG)
        fun hoja(acento: Boolean) = Bitmap.createBitmap(LADO_CARA, LADO_CARA, Bitmap.Config.ALPHA_8).also { b ->
            val c = Canvas(b)
            for (o in dev.ktools.archivos.trazo(cual).puntos) if (o.third == acento) c.drawCircle(n / 2 + o.first * paso, alto + o.second * paso, paso * .43f, pincel)
            if (!acento && siglas.isNotEmpty()) {
                pincel.typeface = Typeface.DEFAULT_BOLD
                pincel.textAlign = Paint.Align.CENTER
                pincel.textSize = n * .25f
                val cabe = n * .84f
                val mide = pincel.measureText(siglas)
                if (mide > cabe) pincel.textSize *= cabe / mide
                c.drawText(siglas, n / 2, n * .79f - (pincel.ascent() + pincel.descent()) / 2, pincel)
            }
        }
        return hoja(false) to hoja(true)
    }

    companion object {
        const val LADO_CARA = 160
        private const val CURVA = .36f

        /** Recorta la miniatura en un cuadro redondeado, ya del tamaño en que se va a ver. */
        fun preparar(b: Bitmap, entero: Boolean): Bitmap {
            val s = if (Build.VERSION.SDK_INT >= 26 && b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b
            val n = LADO_CARA.toFloat()
            val sale = Bitmap.createBitmap(LADO_CARA, LADO_CARA, Bitmap.Config.ARGB_8888)
            val c = Canvas(sale)
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val todo = RectF(0f, 0f, n, n)
            val curva = n / 2 * CURVA
            p.color = if (entero) 0xFF1B1B1D.toInt() else -1
            c.drawRoundRect(todo, curva, curva, p)
            p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            p.color = -1
            // Una foto llena el cuadro; el icono de una app se ve entero.
            val k = if (entero) n * .74f / maxOf(s.width, s.height) else n / minOf(s.width, s.height)
            val w = s.width * k / 2
            val h = s.height * k / 2
            c.drawBitmap(s, null, RectF(n / 2 - w, n / 2 - h, n / 2 + w, n / 2 + h), p)
            return sale
        }
    }
}

/** Une el campo, que no sabe de archivos, con el resto de la app. Vive mientras la app está abierta: al volver, todo sigue donde estaba. */
class EstadoCampo(contexto: Context, private val vm: ArchivosViewModel, tema: TemaCampo) : Anfitrion {
    private val app = contexto.applicationContext
    var alAbrir: (Entrada) -> Unit = {}
    var alPedir: (Hoja) -> Unit = {}

    /** Sube cada vez que cambia algo que la interfaz de alrededor tiene que enseñar. */
    var version by mutableIntStateOf(0)
        private set
    var frase by mutableStateOf("")
    var conMarea by mutableStateOf(false)
    var bolsilloAbierto by mutableStateOf(false)
    var pista by mutableStateOf<Int?>(null)
    var estrenado = false
    val pintor = PintorAndroid(contexto)
    val campo = Campo(
        this, tema,
        Palabras(
            contexto.getString(R.string.compartir), contexto.getString(R.string.bolsillo), contexto.getString(R.string.fijar),
            contexto.getString(R.string.al_bolsillo), contexto.getString(R.string.copia), contexto.getString(R.string.devolver),
        ),
    ).also { c ->
        c.calma = Settings.Global.getFloat(contexto.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        c.detalle = { p -> (if (p.esCarpeta) p.e.ruta.substringBeforeLast('/').substringAfterLast('/') else tamanoTexto(app, p.e.tamano)) + " · " + fechaTexto(app, p.e.fecha) }
        c.alTocarGrupo = { g -> if (g.clase == Clase.PC) vm.ubicaciones.firstOrNull { it.arbol.toString() == g.clave }?.let(vm::entrarUbicacion) else c.abrir(g) }
    }

    // --- Miniaturas: solo las de lo que se ve, y al cabo de un rato se sueltan las que ya no.
    private val turnos = Semaphore(4)
    private val cargadas = ArrayDeque<WeakReference<Punto>>()

    init {
        pintor.pedir = { p ->
            p.pedida = true
            vm.viewModelScope.launch {
                turnos.withPermit {
                    // Pasó de largo mientras esperaba su turno.
                    if (campo.vivo && SystemClock.uptimeMillis() - p.visto > 700) { p.pedida = false; return@withPermit }
                    val b = Miniaturas.cargar(app, p.e) ?: return@withPermit
                    val lista = withContext(Dispatchers.Default) { runCatching { PintorAndroid.preparar(b, p.e.tipo == Tipo.APK) }.getOrNull() } ?: return@withPermit
                    p.mini = lista
                    p.miniDesde = SystemClock.uptimeMillis()
                    cargadas += WeakReference(p)
                    aligerar()
                    campo.despertar()
                }
            }
        }
    }

    private fun aligerar() {
        repeat((cargadas.size - MINIATURAS).coerceAtLeast(0)) {
            val r = cargadas.removeFirst()
            val p = r.get() ?: return@repeat
            if (SystemClock.uptimeMillis() - p.visto < 1500) cargadas += r else { p.mini = null; p.pedida = false }
        }
    }

    private companion object { const val MINIATURAS = 260 }

    private val motor: Vibrator? = if (Build.VERSION.SDK_INT >= 31) contexto.getSystemService(VibratorManager::class.java)?.defaultVibrator
    else @Suppress("DEPRECATION") (contexto.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)

    override fun vibrar(fuerza: Float, veces: Int) {
        if (!vm.ajustes.vibracion) return
        val m = motor?.takeIf { it.hasVibrator() } ?: return
        val dura = (8 + fuerza * 34).toLong()
        val golpe = (45 + fuerza * 210).toInt().coerceIn(1, 255)
        runCatching {
            m.vibrate(
                if (veces < 2) VibrationEffect.createOneShot(dura, if (m.hasAmplitudeControl()) golpe else VibrationEffect.DEFAULT_AMPLITUDE)
                else VibrationEffect.createWaveform(longArrayOf(0, dura, 34, dura + 8), if (m.hasAmplitudeControl()) intArrayOf(0, golpe, 0, golpe) else intArrayOf(0, 255, 0, 255), -1),
            )
        }
    }

    /** Tras usar un botón, los puntos enseñan cómo se hace con un gesto. */
    fun ensenar(gesto: String, texto: Int) {
        if (!vm.ajustes.toca(gesto)) return
        pista = texto
        campo.mostrar(gesto)
    }

    /** La carpeta de verdad en la que se está, o null en el inicio y en la papelera. */
    val carpeta: String? get() = campo.abierto?.takeIf { it.clase == Clase.CARPETA }?.clave
    private val raiz get() = vm.volumenes[0].raiz

    fun tirado(p: Punto) = vm.tirados.firstOrNull { it.datos.path == p.e.ruta }
    private fun archivos(fs: List<Punto>) = fs.map { it.e.archivo }

    override fun cambio() {
        version++
        vm.mirarDentro(campo.abierto?.takeIf { it.clase != Clase.PC }?.clave)
    }

    override fun entrar(p: Punto) { if (Boveda.es(p.e.archivo)) alAbrir(p.e) else campo.abrirDentro(p.e.ruta, p.e.nombre, p) }
    override fun ver(p: Punto) { if (!p.enPapelera) alAbrir(p.e) }

    override fun mandar(fs: List<Punto>, a: Destino, copia: Boolean) {
        val deLaPapelera = fs.mapNotNull(::tirado)
        when {
            a.esPc -> vm.ubicaciones.firstOrNull { it.arbol.toString() == a.ruta }?.let { vm.enviarA(it, archivos(fs)) }
            deLaPapelera.isNotEmpty() -> vm.recuperarEn(deLaPapelera, File(a.ruta))
            Boveda.es(File(a.ruta)) -> { campo.quedarse(); vm.tomarPara(archivos(fs), !copia); vm.entrarCifrada(File(a.ruta)) }
            else -> vm.pasarA(archivos(fs), File(a.ruta), !copia)
        }
    }

    override fun tirar(fs: List<Punto>) {
        vm.bolsillo = vm.bolsillo.filter { b -> fs.none { it.e.ruta == b.ruta } }
        vm.tirar(archivos(fs))
    }
    override fun recuperar(fs: List<Punto>) = vm.restaurar(fs.mapNotNull(::tirado))
    override fun compartir(fs: List<Punto>) {
        val l = fs.filter { !it.esCarpeta }
        if (l.isEmpty()) vm.aviso = Aviso(app.getString(R.string.compartir_carpeta)) else vm.compartir(archivos(l).take(500))
    }
    override fun comprimir(fs: List<Punto>) { campo.noComprimir(); alPedir(Hoja.Comprimir(fs.map { it.e })) }
    override fun extraer(f: Punto) = vm.extraer(f.e.archivo)
    override fun cifrar(f: Punto) { if (!f.esCarpeta && !f.enPapelera) alPedir(Hoja.Clave(f.e.archivo, cifrar = !f.cifrado)) }
    override fun crearCarpeta() = alPedir(Hoja.Nueva(carpeta ?: raiz))
    override fun alBolsillo(fs: List<Punto>) = vm.guardarEnBolsillo(fs.map { it.e })
    override fun tocarBolsillo() { bolsilloAbierto = true }
    override fun fijar(fs: List<Punto>) = vm.fijar(fs.map { it.e.ruta })
    override fun comparar(a: Punto, b: Punto) = vm.cotejar(a.e, b.e)
    override fun deshacer() = vm.deshacer()

    /** Busca lo que dice la frase y lo atrae. */
    suspend fun buscar() {
        val i = Iman.entender(frase)
        if (i == null) return campo.dejarIman()
        val base = when {
            i.papelera -> vm.tirados.map { t -> Entrada(t.datos.path, t.datos.isDirectory, if (t.datos.isDirectory) 0 else t.datos.length(), t.fecha) }
            i.repetidos -> vm.repetidos()
            else -> vm.todoParaBuscar(i.ideas.any { it is Iman.Idea.Palabra })
        }
        campo.atraer(kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { i.buscar(base) })
    }

    /** A dónde ir en cuanto se lean las carpetas, si todavía no se habían leído. */
    private var pendiente: String? = null
    private var porEnsenar: String? = null

    /** Enseña un gesto en cuanto el campo esté a la vista. */
    fun demostrar(gesto: String) { porEnsenar = gesto; version++ }
    fun atenderDemostracion() { porEnsenar?.let { porEnsenar = null; campo.mostrar(it) } }
    fun atenderPendiente() { pendiente?.let { pendiente = null; irA(it) } }

    /** Abre en el campo la misma carpeta que se veía en la vista clásica. null: el inicio. */
    fun irA(ruta: String?) {
        if (ruta != null && ruta == campo.abierto?.clave) return
        frase = ""
        if (campo.grupos.isEmpty()) { pendiente = ruta; return }
        campo.alInicio()
        if (ruta == null) return
        val g = campo.grupos.firstOrNull { it.clave == ruta }
        if (g != null) return campo.abrir(g)
        campo.grupos.firstOrNull { it.clave == vm.volumenes.firstOrNull { v -> ruta.startsWith(v.raiz) }?.raiz }?.let(campo::abrir)
        campo.abrirDentro(ruta, ruta.substringAfterLast('/'))
    }
}
