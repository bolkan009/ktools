package dev.ktools.archivos

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangedIgnoreConsumed
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ktools.core.Letra
import dev.ktools.core.TemaCampo
import dev.ktools.core.TituloPuntos
import dev.ktools.core.familia
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormatSymbols
import java.util.Calendar
import java.util.Locale

/**
 * La interfaz de puntos: cada archivo es un punto y se maneja con gestos. Cada gesto tiene también su botón.
 * El campo dibuja y entiende los dedos; aquí están los textos y los botones de alrededor.
 */
@Composable
fun PantallaPuntos(
    vm: ArchivosViewModel, estado: EstadoCampo, tema: TemaCampo, marcos: Marcos, letra: Letra, barras: @Composable () -> Unit,
    alAbrir: (Entrada) -> Unit, alPedir: (Hoja) -> Unit, alAjustes: () -> Unit, alAspecto: () -> Unit, alGuia: () -> Unit, alClasico: (() -> Unit)?,
) = CompositionLocalProvider(LocalCampo provides tema, LocalMarcos provides marcos) {
    val campo = estado.campo
    val v = estado.version // lee los cambios del campo
    val foco = LocalFocusManager.current
    val alcance = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    val conectar = recordarConectar(vm)
    SideEffect {
        estado.alAbrir = alAbrir
        estado.alPedir = alPedir
        estado.pintor.letra = letra
        estado.pintor.dibujos = marcos.dibujos
        campo.agujero = vm.ajustes.agujero
        campo.estrellas = vm.ajustes.favoritos
        campo.enBolsillo = vm.bolsillo
    }
    LaunchedEffect(tema) { campo.vestir(tema, animado = estado.estrenado) }
    LaunchedEffect(vm.grupos) {
        val g = vm.grupos ?: return@LaunchedEffect
        campo.mudar(vm.mudanzas)
        vm.mudanzas.clear()
        campo.poner(g)
        if (!estado.estrenado) {
            estado.estrenado = true
            campo.arrancar()
        }
        estado.atenderPendiente()
    }
    LaunchedEffect(v) { estado.atenderDemostracion() }
    LaunchedEffect(vm.dentro) { vm.dentro?.let(campo::ponerDentro) }
    LaunchedEffect(estado.frase, vm.indice == null) {
        if (estado.frase.isNotBlank()) delay(280)
        estado.buscar()
    }
    // Al salir de una búsqueda desde el propio campo, la frase también se borra.
    val conIman = campo.iman != null
    var habiaIman by remember { mutableStateOf(false) }
    LaunchedEffect(conIman) { if (habiaIman && !conIman && !campo.escribiendo) estado.frase = ""; habiaIman = conIman }
    LaunchedEffect(estado.pista) { if (estado.pista != null) { delay(4500); estado.pista = null } }
    val abierto = campo.archivo
    val contexto = LocalContext.current
    LaunchedEffect(abierto) {
        val e = abierto?.e ?: return@LaunchedEffect
        if (!Miniaturas.tiene(e)) return@LaunchedEffect
        val b = Miniaturas.cargar(contexto, e)?.copy(Bitmap.Config.ARGB_8888, false) ?: return@LaunchedEffect
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        if (campo.archivo === abierto) { campo.imagen = Tramas.deImagen(px, b.width, b.height, e.tipo == Tipo.VIDEO); campo.despertar() }
    }
    val hay = campo.abierto != null || campo.iman != null || abierto != null || campo.eligiendo || campo.llevandoConBoton
    fun atras() { foco.clearFocus(); if (campo.iman != null && abierto == null && !campo.eligiendo && !campo.llevando) estado.frase = ""; campo.volver() }
    BackHandler(enabled = menu || hay || estado.conMarea) { if (menu) menu = false else if (estado.conMarea && abierto == null) { estado.conMarea = false; campo.dia = null } else atras() }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color(tema.fondo))) {
        val densidad = LocalDensity.current
        val arriba = with(densidad) { WindowInsets.statusBars.getTop(this).toDp() }
        val abajo = with(densidad) { WindowInsets.navigationBars.getBottom(this).toDp() }
        val fijados = vm.ajustes.favoritos.size
        LaunchedEffect(maxWidth, maxHeight, arriba, abajo, fijados > 0) { campo.medir(maxWidth.value, maxHeight.value, arriba.value, abajo.value, if (fijados > 0) 40f else 0f) }
        Lamina(estado)
        Nodos(estado)
        val libre = abierto == null && !campo.llevando && !campo.enArranque && !campo.lista
        // Arriba: dónde se está.
        AnimatedVisibility(libre, enter = fadeIn(tween(250)), exit = fadeOut(tween(200))) {
            Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 10.dp)) {
                Row(Modifier.padding(start = 12.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (campo.abierto != null || campo.iman != null) BotonPuntos("atras", R.string.atras, "flecha", ::atras) else Spacer(Modifier.width(8.dp))
                    TituloCampo(
                        if (campo.iman != null) stringResource(R.string.iman) else campo.abierto?.nombre ?: stringResource(R.string.app_name),
                        Modifier.weight(1f).padding(start = 4.dp).clickable(enabled = campo.abierto == null && campo.iman == null, onClickLabel = null) { campo.arrancar(); estado.cambio() }, 32.sp,
                    )
                    BotonPuntos("lapiz", R.string.aspecto) { alAspecto() }
                    if (alClasico != null) BotonPuntos("lista", R.string.vista_clasica) {
                        foco.clearFocus()
                        val filas = HashMap<String, Pair<Float, Float>>()
                        val grupos = HashMap<String, Pair<Float, Float>>()
                        // Los puntos forman los iconos de la primera pantalla de la lista, y la lista aparece encima.
                        (campo.iman ?: campo.abierto?.puntos.orEmpty()).take(12).forEachIndexed { i, p -> filas[p.e.ruta] = 43f to arriba.value + 150 + i * 64 }
                        campo.grupos.forEachIndexed { i, g -> grupos[g.clave] = 43f to arriba.value + 150 + i * 64 }
                        campo.formarLista(filas, grupos)
                        estado.cambio()
                        alcance.launch {
                            delay(if (campo.calma) 0 else 520)
                            alClasico()
                            campo.dejarLista()
                            estado.cambio()
                        }
                    }
                }
                Text(
                    estado.pista?.let { stringResource(it) } ?: lineaDeEstado(vm, estado), Modifier.padding(horizontal = 20.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    color = Color(if (estado.pista != null) tema.rotulo else tema.suave), fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (campo.abierto == null && campo.iman == null) Estrellas(vm, estado, alAbrir)
            }
        }
        // Abajo: chips, regla de fechas y búsqueda.
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding()) {
            AnimatedVisibility(!campo.llevando && abierto == null) { barras() }
            AnimatedVisibility(
                libre && !campo.eligiendo, enter = fadeIn(tween(250)) + slideInVertically(tween(350)) { it / 5 }, exit = fadeOut(tween(150)) + slideOutVertically(tween(200)) { it / 5 },
            ) {
                Column(Modifier.navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 14.dp, top = 6.dp)) {
                    if (estado.conMarea) Marea(vm, estado) else Chips(vm, estado, if (vm.ubicaciones.isEmpty()) conectar else null)
                    Spacer(Modifier.height(10.dp))
                    BarraBuscar(estado) { foco.clearFocus(); menu = !menu }
                }
            }
            AnimatedVisibility(libre && campo.eligiendo, enter = fadeIn() + slideInVertically { it / 5 }, exit = fadeOut()) { BarraElegidos(vm, estado) }
        }
        AnimatedVisibility(abierto != null && !campo.llevando, Modifier.fillMaxSize(), enter = fadeIn(tween(350, 250)), exit = fadeOut(tween(200))) {
            var ultimo by remember { mutableStateOf(abierto) }
            if (abierto != null) ultimo = abierto
            ultimo?.let { Ficha(vm, estado, it, alAbrir, alPedir, ::atras) }
        }
        // Con un archivo abierto, abajo están sus botones: los avisos salen arriba.
        if (abierto != null) Box(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 52.dp)) { barras() }
        if (campo.llevandoConBoton) {
            Boton(R.string.cancelar, Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 54.dp, end = 12.dp)) { campo.volver() }
        }
        if (menu) MenuCampo(vm, estado, { menu = false }, alPedir, alAjustes, alGuia, conectar)
        if (estado.bolsilloAbierto) Bolsillo(vm, estado)
    }
}

/** El lienzo: pinta mientras algo se mueve y se para cuando todo está quieto. */
@Composable
private fun Lamina(estado: EstadoCampo) {
    val campo = estado.campo
    val pintor = estado.pintor
    var cuadro by remember { mutableLongStateOf(0L) }
    var despertador by remember { mutableStateOf(CompletableDeferred<Unit>()) }
    LaunchedEffect(campo) {
        campo.alDespertar = { despertador.complete(Unit) }
        while (true) {
            withFrameMillis { cuadro = it }
            if (!campo.vivo && cuadro > 0) {
                val espera = CompletableDeferred<Unit>()
                despertador = espera
                if (!campo.vivo) espera.await()
            }
        }
    }
    Canvas(
        Modifier.fillMaxSize().pointerInput(campo) {
            val d = density
            awaitPointerEventScope {
                while (true) {
                    for (c in awaitPointerEvent().changes) {
                        val x = c.position.x / d
                        val y = c.position.y / d
                        when {
                            c.changedToDownIgnoreConsumed() -> campo.pulsa(c.id.value, x, y, c.uptimeMillis)
                            // Android se quedó el gesto, por ejemplo para volver atrás: no es un toque.
                            c.changedToUpIgnoreConsumed() -> campo.levanta(c.id.value, x, y, c.isConsumed, c.uptimeMillis)
                            c.positionChangedIgnoreConsumed() -> campo.mueve(c.id.value, x, y, c.uptimeMillis)
                        }
                    }
                }
            }
        },
    ) {
        val t = cuadro
        if (t == 0L) return@Canvas
        drawIntoCanvas {
            val n = it.nativeCanvas
            val guardado = n.save()
            n.scale(density, density)
            pintor.canvas = n
            campo.cuadro(pintor, t)
            n.restoreToCount(guardado)
        }
    }
}

private data class Nodo(val nombre: String, val x: Float, val y: Float, val r: Float, val id: Any)

/** Lo que el lienzo dibuja no existe para un lector de pantalla: aquí se le cuenta qué hay, dónde, y cómo abrirlo. */
@Composable
private fun Nodos(estado: EstadoCampo) {
    val campo = estado.campo
    var nodos by remember { mutableStateOf<List<Nodo>>(emptyList()) }
    val contexto = LocalContext.current
    LaunchedEffect(estado.version) {
        nodos = emptyList()
        while (true) {
            delay(700)
            val enInicio = campo.abierto == null && campo.iman == null && campo.archivo == null && !campo.lista && !campo.enArranque && !campo.llevando
            nodos = if (enInicio) campo.grupos.map { Nodo("${it.nombre}, ${contexto.resources.getQuantityString(R.plurals.elementos, it.total, it.total)}", it.x, it.y, it.radio, it) }
            else campo.aLaVista().map { Nodo(it.e.nombre, it.sx.toInt().toFloat(), it.sy.toInt().toFloat(), 22f, it) }
            if (!campo.vivo) delay(1500)
        }
    }
    nodos.forEach { n ->
        Spacer(
            Modifier.offset((n.x - n.r).dp, (n.y - n.r).dp).size((n.r * 2).dp).semantics {
                contentDescription = n.nombre
                role = Role.Button
                onClick {
                    when (val q = n.id) { is Grupo -> campo.alTocarGrupo(q); is Punto -> campo.tocar(q) }
                    true
                }
            },
        )
    }
}

@Composable
private fun lineaDeEstado(vm: ArchivosViewModel, estado: EstadoCampo): String {
    val contexto = LocalContext.current
    val campo = estado.campo
    val h = campo.iman
    val c = campo.abierto
    val ix = vm.indice
    return when {
        h != null && h.isEmpty() -> stringResource(R.string.nada_con, estado.frase)
        h != null -> contarElementos(h.size) + " · " + estado.frase
        c != null -> contarElementos(c.total) + " · " + tamanoTexto(contexto, if (c.clase == Clase.PAPELERA) vm.tamanoPapelera else ix?.tamanos?.get(c.clave) ?: c.puntos.sumOf { it.e.tamano })
        ix == null -> stringResource(R.string.revisando, (vm.revisados ?: 0).toString())
        else -> ix.porTipo.values.let { l -> pluralStringResource(R.plurals.cuantos_archivos, l.sumOf { it.size }, l.sumOf { it.size }) + " · " + tamanoTexto(contexto, l.sumOf { t -> t.sumOf { it.tamano } }) }
    }
}

@Composable
fun TituloCampo(texto: String, modifier: Modifier = Modifier, tamano: TextUnit = 30.sp) =
    CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Color(LocalCampo.current.titulo(0f, 0f, 0f))) { TituloPuntos(texto, modifier.adorno(), tamano) }

/** La franja del tema, de lado a lado, o nada si sus títulos van lisos. Con [aclarar] se acerca al blanco, para escribir encima. */
fun TemaCampo.fundido(aclarar: Float = 0f): Brush? =
    if (franja.size < 2) null else Brush.horizontalGradient(franja.map { Color(TemaPropio.mezclar(it, 0xFFFFFFFF.toInt(), aclarar)) })

/** Lo que el tema pone en los títulos: su franja de lado a lado, o las dos sombras de los temas con fallos de imagen. */
@Composable
fun Modifier.adorno(): Modifier {
    val tema = LocalCampo.current
    // Se pinta sobre las letras ya dibujadas. Como color del propio texto, el emulador de Android 15 se caía (causa sin confirmar).
    val franja = remember(tema) { tema.fundido() }
    if (franja != null) return graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent { drawContent(); drawRect(franja, blendMode = BlendMode.SrcIn) }
    if (!tema.roto) return this
    val capas = listOf(tema.sombraA to 2, tema.sombraB to -2).map { (c, x) -> Triple(rememberGraphicsLayer(), c, x) }
    return drawWithContent {
        for ((capa, color, x) in capas) {
            capa.colorFilter = ColorFilter.tint(Color(color).copy(alpha = .6f))
            capa.record { this@drawWithContent.drawContent() }
            translate(left = x.dp.toPx()) { drawLayer(capa) }
        }
        drawContent()
    }
}

/** Un botón redondo con un dibujo de puntos. [pieza] permite cambiarlo por uno hecho a mano. */
@Composable
fun BotonPuntos(cual: String, descripcion: Int, pieza: String? = null, alTocar: () -> Unit) {
    val tema = LocalCampo.current
    val nombre = stringResource(descripcion)
    val mano = pieza?.let { LocalMarcos.current.dibujos[it] }?.firstOrNull()
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = alTocar).semantics { contentDescription = nombre }, contentAlignment = Alignment.Center,
    ) {
        if (mano != null) androidx.compose.foundation.Image(mano.asImageBitmap(), null, Modifier.size(30.dp), colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Color(tema.tinta)))
        else Dibujo(cual, Modifier.size(24.dp))
    }
}

/** Un dibujo de 9 × 9 con los colores del campo, también en el estilo Clásico. */
@Composable
fun Dibujo(cual: String, modifier: Modifier) {
    val tema = LocalCampo.current
    Canvas(modifier) {
        val p = size.minDimension / 9.2f
        for ((x, y, acento) in trazo(cual).puntos) {
            drawCircle(Color(if (acento) tema.ac(0f) else tema.ico(x * 9f, y * 9f, 0f)), p * .43f, androidx.compose.ui.geometry.Offset(size.width / 2 + x * p, size.height / 2 + y * p))
        }
    }
}

/** El botón del campo: una píldora con su marco. */
@Composable
fun Boton(texto: Int, modifier: Modifier = Modifier, fuerte: Boolean = false, activo: Boolean = true, alto: Dp = 44.dp, alTocar: () -> Unit) =
    BotonTexto(stringResource(texto), modifier, fuerte, activo, alto, alTocar)

@Composable
fun BotonTexto(texto: String, modifier: Modifier = Modifier, fuerte: Boolean = false, activo: Boolean = true, alto: Dp = 44.dp, alTocar: () -> Unit) {
    val tema = LocalCampo.current
    val aMano = LocalMarcos.current.dibujos.containsKey("boton")
    val fondo = if (aMano) tema.fondo else if (fuerte) tema.tinta else tema.pieza
    val franja = if (fuerte && !aMano) tema.fundido(.28f) else null
    Box(
        modifier.heightIn(min = alto).clip(RoundedCornerShape(if (aMano) 8.dp else alto / 2)).then(if (franja != null) Modifier.background(franja) else Modifier.background(Color(fondo))).marco("boton", alto / 2)
            .clickable(enabled = activo, role = Role.Button, onClick = alTocar).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            texto, color = Color(if (fuerte && !aMano) tema.sobreTinta else tema.tinta).copy(alpha = if (activo) 1f else .4f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
    }
}

/** Lo fijado, siempre a la vista en el inicio. */
@Composable
private fun Estrellas(vm: ArchivosViewModel, estado: EstadoCampo, alAbrir: (Entrada) -> Unit) {
    val tema = LocalCampo.current
    val l = remember(vm.ajustes.favoritos, vm.grupos) { vm.ajustes.favoritos.map { java.io.File(it) }.filter { it.exists() }.map(Entrada::de).sortedWith { a, b -> compararNombres(a.nombre, b.nombre) } }
    if (l.isEmpty()) return
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
        l.forEach { e ->
            Row(
                Modifier.height(48.dp).clip(CircleShape).clickable { if (e.esCarpeta && !Boveda.es(e.archivo)) estado.irA(e.ruta) else alAbrir(e) }.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Canvas(Modifier.size(16.dp)) { val p = size.minDimension / 9.2f; for ((x, y) in trazo("estrella").puntos) drawCircle(Color(tema.canal("estrella", x * 9f, y * 9f, 0f)), p * .45f, androidx.compose.ui.geometry.Offset(size.width / 2 + x * p, size.height / 2 + y * p)) }
                Text(e.sinExtension, Modifier.widthIn(max = 130.dp), color = Color(tema.claro), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Chips(vm: ArchivosViewModel, estado: EstadoCampo, alConectar: (() -> Unit)?) {
    val campo = estado.campo
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (campo.abierto?.clase == Clase.PAPELERA && campo.iman == null) {
            if (vm.tirados.isNotEmpty()) {
                Boton(R.string.recuperar_todo) { vm.restaurar(vm.tirados) }
                DosVeces(R.string.vaciar_papelera) { vm.borrarSiempre(vm.tirados) }
            }
            return@Row
        }
        BotonTexto(stringResource(R.string.por_dia)) { estado.conMarea = true; estado.ensenar("marea", R.string.pista_marea) }
        val mes = remember { DateFormatSymbols(Locale.getDefault()).months[Calendar.getInstance().get(Calendar.MONTH)] }
        listOf(R.string.idea_semana, R.string.idea_pesado, R.string.idea_repetidos).forEach { i ->
            val t = stringResource(i)
            BotonTexto(t) { estado.frase = t }
        }
        val delMes = stringResource(R.string.idea_mes, mes)
        BotonTexto(delMes) { estado.frase = delMes }
        if (alConectar != null) Boton(R.string.pc_o_nas, alTocar = alConectar)
    }
}

/** Lo que no tiene vuelta atrás pide un segundo toque. */
@Composable
fun DosVeces(texto: Int, modifier: Modifier = Modifier, alto: Dp = 44.dp, alConfirmar: () -> Unit) {
    var seguro by remember { mutableStateOf(false) }
    LaunchedEffect(seguro) { if (seguro) { delay(3000); seguro = false } }
    Boton(if (seguro) R.string.para_siempre else texto, modifier, alto = alto) { if (seguro) { seguro = false; alConfirmar() } else seguro = true }
}

@Composable
private fun BarraBuscar(estado: EstadoCampo, alMas: () -> Unit) {
    val tema = LocalCampo.current
    val campo = estado.campo
    val foco = LocalFocusManager.current
    val densidad = LocalDensity.current
    val aMano = LocalMarcos.current.dibujos.containsKey("barra")
    val pide = stringResource(R.string.pide)
    Row(
        Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(if (aMano) 8.dp else 28.dp)).background(Color(if (aMano) tema.fondo else tema.pieza)).marco("barra", 28.dp).padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Aquí descansa el punto que piensa.
        Box(Modifier.size(52.dp, 56.dp).onGloballyPositioned { c ->
            val p = c.positionInRoot()
            campo.casaX = with(densidad) { (p.x + c.size.width / 2).toDp().value } + 1
            campo.casaY = with(densidad) { (p.y + c.size.height / 2).toDp().value }
            campo.despertar()
        }) {
            val v = estado.version
            Canvas(Modifier.fillMaxSize()) { if (v >= 0) drawCircle(Color(tema.ac(0f)), 6.dp.toPx(), center.copy(x = center.x + 1.dp.toPx())) }
        }
        BasicTextField(
            estado.frase, { estado.frase = it }, Modifier.weight(1f).onFocusChanged { campo.escribiendo = it.isFocused }.semantics { contentDescription = pide },
            singleLine = true, textStyle = TextStyle(color = Color(tema.tinta), fontSize = 16.sp), cursorBrush = SolidColor(Color(tema.ac(0f))),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { foco.clearFocus() }),
            decorationBox = { dentro -> Box(contentAlignment = Alignment.CenterStart) { if (estado.frase.isEmpty()) Text(pide, color = Color(tema.suave), fontSize = 16.sp, maxLines = 1); dentro() } },
        )
        if (estado.frase.isNotEmpty()) BotonPuntos("equis", R.string.borrar_busqueda) { estado.frase = "" } else BotonPuntos("agregar", R.string.mas) { alMas() }
    }
}

/** La regla de fechas: cada columna es un día con archivos. Al deslizar, los de ese día se encienden. */
@Composable
private fun Marea(vm: ArchivosViewModel, estado: EstadoCampo) {
    val tema = LocalCampo.current
    val campo = estado.campo
    val contexto = LocalContext.current
    val ix = vm.indice
    val donde = campo.abierto?.takeIf { it.clase == Clase.CARPETA }?.clave
    // En una carpeta, sus días; en el inicio, los de todo el teléfono.
    val dias = remember(ix, donde) {
        ix?.porTipo?.values?.flatten().orEmpty().filter { donde == null || it.ruta.startsWith("$donde/") }
            .groupBy { Campo.diaDe(it.fecha).first }.toSortedMap().entries.toList().takeLast(180).map { it.key to it.value }
    }
    var cual by remember(dias) { mutableIntStateOf(dias.lastIndex) }
    LaunchedEffect(dias, cual) { campo.dia = dias.getOrNull(cual)?.let { Campo.diaDe(it.first) } }
    val mayor = remember(dias) { dias.maxOfOrNull { it.second.size } ?: 1 }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val d = dias.getOrNull(cual)
            Text(
                if (d == null) stringResource(R.string.nada) else fechaTexto(contexto, d.first) + " · " + pluralStringResource(R.plurals.cuantos_archivos, d.second.size, d.second.size),
                Modifier.weight(1f).padding(start = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = Color(tema.claro), fontSize = 15.sp, maxLines = 1,
            )
            if (d != null) Boton(R.string.reunir) {
                estado.conMarea = false
                campo.dia = null
                campo.atraer(d.second.sortedByDescending { it.fecha }.take(Iman.MAXIMO))
            }
            BotonPuntos("equis", R.string.cerrar) { estado.conMarea = false; campo.dia = null }
        }
        val regla = stringResource(R.string.regla_fechas)
        Canvas(
            Modifier.fillMaxWidth().height(48.dp).semantics { contentDescription = regla }.pointerInput(dias) {
                awaitEachGesture {
                    fun ir(x: Float) {
                        val n = (x / size.width * dias.size).toInt().coerceIn(0, (dias.size - 1).coerceAtLeast(0))
                        if (n != cual) { cual = n; estado.vibrar(.05f) }
                    }
                    ir(awaitFirstDown().position.x)
                    while (true) {
                        val c = awaitPointerEvent().changes.first()
                        if (!c.pressed) break
                        ir(c.position.x)
                        c.consume()
                    }
                }
            },
        ) {
            if (dias.isEmpty()) return@Canvas
            val paso = size.width / dias.size
            val r = minOf(paso * .36f, 2.6.dp.toPx())
            dias.forEachIndexed { i, (_, l) ->
                val alto = 1 + (l.size.toFloat() / mayor * 6).toInt()
                val x = (i + .5f) * paso
                val cerca = kotlin.math.exp(-((i - cual) * (i - cual)) / 6f)
                for (j in 0 until alto) {
                    drawCircle(
                        Color(if (i == cual) tema.canal("marea", x, 0f, 0f) else tema.tinta).copy(alpha = if (i == cual) 1f else .35f + cerca * .4f), if (i == cual) r.coerceAtLeast(2.4.dp.toPx()) else r,
                        androidx.compose.ui.geometry.Offset(x, size.height - 6.dp.toPx() - j * 5.6.dp.toPx() - cerca * 5.dp.toPx()),
                    )
                }
            }
        }
    }
}

@Composable
private fun BarraElegidos(vm: ArchivosViewModel, estado: EstadoCampo) {
    val tema = LocalCampo.current
    val campo = estado.campo
    val contexto = LocalContext.current
    val l = estado.version.let { campo.elegidos.toList() }
    val hay = l.isNotEmpty()
    Column(Modifier.navigationBarsPadding().padding(horizontal = 12.dp).padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (hay) contarElementos(l.size) + " · " + tamanoTexto(contexto, l.sumOf { it.e.tamano }) else stringResource(R.string.rodea),
                Modifier.weight(1f).padding(start = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = Color(tema.claro), fontSize = 15.sp,
            )
            if (campo.abierto != null || campo.iman != null) Boton(R.string.todo) { campo.elegirTodo() }
            BotonPuntos("equis", R.string.cerrar) { campo.dejar() }
        }
        val botones: List<Triple<Int, Boolean, () -> Unit>> = if (hay && l.all { it.enPapelera }) listOf(
            Triple(R.string.restaurar, true) { campo.dejar(); estado.recuperar(l) },
            Triple(R.string.mover, true) { campo.llevar(l, false) },
        ) else listOf(
            Triple(R.string.mover, hay) { campo.llevar(l, false) },
            Triple(R.string.copiar, hay) { campo.llevar(l, true) },
            Triple(R.string.compartir, hay) { campo.dejar(); estado.compartir(l); estado.ensenar("compartir", R.string.pista_compartir) },
            Triple(R.string.comprimir, hay) { estado.comprimir(l); campo.dejar(); estado.ensenar("comprimir", R.string.pista_comprimir) },
            Triple(R.string.al_bolsillo, hay) { campo.dejar(); estado.alBolsillo(l); estado.ensenar("bolsillo", R.string.pista_bolsillo) },
            Triple(R.string.tirar, hay) { campo.tirarCon(l); estado.ensenar("tirar", R.string.pista_tirar) },
            Triple(R.string.fijar, hay) { campo.dejar(); estado.fijar(l); estado.ensenar("fijar", R.string.pista_fijar) },
            Triple(R.string.renombrar, hay) { estado.alPedir(Hoja.Renombrar(l.map { it.e })); campo.dejar() },
            Triple(R.string.comparar, l.size == 2 && l.none { it.esCarpeta }) { campo.dejar(); estado.comparar(l[0], l[1]); estado.ensenar("comparar", R.string.pista_comparar) },
        )
        botones.chunked(3).forEachIndexed { i, fila ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                fila.forEachIndexed { j, (t, activo, accion) -> Boton(t, Modifier.weight(1f), fuerte = i == 0 && j == 0, activo = activo, alto = 48.dp, alTocar = accion) }
                if (hay && l.all { it.enPapelera }) DosVeces(R.string.borrar, Modifier.weight(1f), 48.dp) { campo.dejar(); vm.borrarSiempre(l.mapNotNull(estado::tirado)) }
            }
        }
    }
}

/** El archivo abierto: su nombre, sus datos y todo lo que se puede hacer con él. */
@Composable
private fun Ficha(vm: ArchivosViewModel, estado: EstadoCampo, p: Punto, alAbrir: (Entrada) -> Unit, alPedir: (Hoja) -> Unit, alCerrar: () -> Unit) = Box(Modifier.fillMaxSize()) {
    val tema = LocalCampo.current
    val campo = estado.campo
    val contexto = LocalContext.current
    val e = p.e
    val tirado = estado.tirado(p)
    Box(Modifier.statusBarsPadding().padding(start = 8.dp, top = 10.dp)) { BotonPuntos("equis", R.string.cerrar_archivo, alTocar = alCerrar) }
    if (LocalMarcos.current.dibujos.containsKey("tarjeta")) {
        val lado = campo.lado + 24
        Box(Modifier.offset(((campo.ancho - lado) / 2).dp, (campo.centroImagen - lado / 2).dp).size(lado.dp).marco("tarjeta", 22.dp))
    }
    Column(
        Modifier.align(Alignment.BottomCenter).widthIn(max = 520.dp).navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val renombrar = stringResource(R.string.renombrar)
        Text(
            e.nombre,
            Modifier.clickable(enabled = tirado == null, onClickLabel = renombrar) { alPedir(Hoja.Renombrar(listOf(e))) }.drawBehind {
                if (tirado != null) return@drawBehind
                val paso = 5.dp.toPx()
                var x = 0f
                while (x < size.width) { drawCircle(Color(tema.linea), 1.dp.toPx(), androidx.compose.ui.geometry.Offset(x, size.height)); x += paso }
            }.padding(vertical = 4.dp).adorno(),
            color = Color(tema.titulo(0f, 0f, 0f)), fontSize = 21.sp, lineHeight = 24.sp, fontFamily = estado.pintor.letra.familia(), fontWeight = if (estado.pintor.letra == Letra.PUNTOS) FontWeight.Black else FontWeight.SemiBold,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        val donde = tirado?.original?.parentFile?.name?.let { stringResource(R.string.estaba_en, it) } ?: e.ruta.substringBeforeLast('/').substringAfterLast('/')
        Text(
            listOfNotNull(donde, if (e.esCarpeta) null else tamanoTexto(contexto, e.tamano), fechaTexto(contexto, e.fecha)).joinToString(" · "),
            Modifier.clickable(enabled = tirado == null, onClickLabel = stringResource(R.string.detalles)) { alPedir(Hoja.Detalles(listOf(e))) }.padding(4.dp), color = Color(tema.suave), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        val l = listOf(p)
        if (tirado != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Boton(R.string.restaurar, Modifier.weight(1f), fuerte = true, alto = 50.dp) { campo.tirarCon(l) }
                Boton(R.string.mover, Modifier.weight(1f), alto = 50.dp) { campo.llevar(l, false) }
                DosVeces(R.string.borrar, Modifier.weight(1f), 50.dp) { campo.cerrar(); vm.borrarSiempre(listOf(tirado)) }
            }
            return@Column
        }
        val zip = e.tipo == Tipo.COMPRIMIDO
        val fijado = e.ruta in vm.ajustes.favoritos
        val botones: List<Pair<Int, () -> Unit>> = listOf(
            R.string.abrir to { alAbrir(e) },
            R.string.mover to { campo.llevar(l, false) },
            R.string.copiar to { campo.llevar(l, true) },
            R.string.compartir to { estado.compartir(l); estado.ensenar("compartir", R.string.pista_compartir) },
            if (zip) R.string.extraer to { campo.cerrar(); estado.extraer(p); estado.ensenar("extraer", R.string.pista_extraer) }
            else R.string.parecidos to { campo.cerrar(); campo.atraer(Iman.parecidos(e, vm.indice?.porTipo?.get(e.tipo).orEmpty())) },
            (if (p.cifrado) R.string.descifrar else R.string.cifrar) to { campo.cerrar(); estado.cifrar(p); estado.ensenar("cifrar", R.string.pista_cifrar) },
            R.string.al_bolsillo to { campo.cerrar(); estado.alBolsillo(l); estado.ensenar("bolsillo", R.string.pista_bolsillo) },
            (if (fijado) R.string.soltar_estrella else R.string.fijar) to { campo.cerrar(); estado.fijar(l); if (!fijado) estado.ensenar("fijar", R.string.pista_fijar) },
            R.string.tirar to { campo.tirarCon(l); estado.ensenar("tirar", R.string.pista_tirar) },
        )
        botones.chunked(3).forEachIndexed { i, fila ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { fila.forEachIndexed { j, (t, a) -> Boton(t, Modifier.weight(1f), fuerte = i + j == 0, alto = 50.dp, alTocar = a) } }
        }
    }
}

@Composable
private fun BoxScope.MenuCampo(
    vm: ArchivosViewModel, estado: EstadoCampo, alCerrar: () -> Unit, alPedir: (Hoja) -> Unit, alAjustes: () -> Unit, alGuia: () -> Unit, alConectar: () -> Unit,
) {
    val tema = LocalCampo.current
    val campo = estado.campo
    val c = campo.abierto?.takeIf { campo.iman == null }
    val raices = vm.volumenes.map { it.raiz }
    val quitable = c != null && c.clase == Clase.CARPETA && c.clave !in raices
    Box(Modifier.matchParentSize().pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume(); alCerrar() } })
    Column(
        Modifier.align(Alignment.BottomEnd).imePadding().navigationBarsPadding().padding(end = 12.dp, bottom = 80.dp, top = 60.dp).width(272.dp).clip(RoundedCornerShape(24.dp))
            .background(Color(tema.pieza)).marco("ancho", 24.dp).verticalScroll(rememberScrollState()).padding(8.dp),
    ) {
        @Composable
        fun opcion(texto: Int, alTocar: () -> Unit) = Text(
            stringResource(texto), Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { alCerrar(); alTocar() }.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 13.dp),
            color = Color(tema.tinta), fontSize = 15.sp,
        )
        if (c?.clase != Clase.PAPELERA) {
            opcion(R.string.elegir_varios) { campo.elegir(emptyList()); estado.ensenar("elegir", R.string.pista_elegir) }
            opcion(R.string.nueva_carpeta) { estado.crearCarpeta(); if (c == null) estado.ensenar("crear", R.string.pista_crear) }
            opcion(R.string.nueva_cifrada) { alPedir(Hoja.NuevaCifrada(java.io.File(estado.carpeta ?: raices[0]))) }
        } else opcion(R.string.elegir_varios) { campo.elegir(emptyList()) }
        if (quitable) {
            opcion(R.string.renombrar_carpeta) { alPedir(Hoja.Renombrar(listOf(Entrada(c.clave, true, 0, 0)))) }
            opcion(R.string.tirar_carpeta) { campo.volver(); vm.tirar(listOf(java.io.File(c.clave))) }
        }
        opcion(R.string.deshacer_ultimo) { vm.deshacer(); estado.ensenar("deshacer", R.string.pista_deshacer) }
        opcion(R.string.conectar_red, alConectar)
        opcion(R.string.espacio_y_mapa) { vm.irASeccion(ESPACIO) }
        opcion(R.string.ver_gestos, alGuia)
        opcion(R.string.ajustes, alAjustes)
        Text(stringResource(R.string.ordenar_por), Modifier.padding(start = 16.dp, top = 10.dp, bottom = 6.dp), color = Color(tema.suave), fontSize = 13.sp)
        Row {
            listOf(Orden.FECHA to R.string.fecha_corta, Orden.TAMANO to R.string.tamano, Orden.NOMBRE to R.string.nombre).forEach { (o, t) ->
                val si = vm.ajustes.ordenCampo == o
                Text(
                    stringResource(t),
                    Modifier.weight(1f).clip(CircleShape).background(if (si) Color(tema.tinta) else Color.Transparent).clickable { alCerrar(); vm.ajustes.ordenarCampo(o); vm.releerCampo() }.padding(vertical = 13.dp),
                    color = Color(if (si) tema.sobreTinta else tema.tinta), fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 1,
                )
            }
        }
    }
}

/** Lo que viaja en el bolsillo, para sacarlo con un botón en vez de arrastrarlo. */
@Composable
private fun BoxScope.Bolsillo(vm: ArchivosViewModel, estado: EstadoCampo) {
    val tema = LocalCampo.current
    val l = vm.bolsillo
    fun cerrar() { estado.bolsilloAbierto = false }
    if (l.isEmpty()) return SideEffect { cerrar() }
    BackHandler(onBack = ::cerrar)
    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .5f)).pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume(); cerrar() } })
    Column(
        Modifier.align(Alignment.BottomCenter).widthIn(max = 520.dp).fillMaxWidth().navigationBarsPadding().padding(12.dp).clip(RoundedCornerShape(26.dp)).background(Color(tema.pieza)).marco("ancho", 26.dp).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TituloCampo(stringResource(R.string.bolsillo), tamano = 24.sp)
        Text(l.take(6).joinToString("\n") { it.nombre } + if (l.size > 6) "\n+${l.size - 6}" else "", color = Color(tema.claro), fontSize = 14.sp, maxLines = 7, overflow = TextOverflow.Ellipsis)
        val aqui = estado.carpeta
        if (aqui == null) Text(stringResource(R.string.bolsillo_ayuda), color = Color(tema.suave), fontSize = 14.sp)
        else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Boton(R.string.mover_aqui, Modifier.weight(1f), fuerte = true, alto = 48.dp) { cerrar(); vm.pasarA(l.map { it.archivo }, java.io.File(aqui), true) }
            Boton(R.string.copiar_aqui, Modifier.weight(1f), alto = 48.dp) { cerrar(); vm.pasarA(l.map { it.archivo }, java.io.File(aqui), false) }
        }
        Boton(R.string.vaciar_bolsillo, Modifier.fillMaxWidth(), alto = 48.dp) { cerrar(); vm.bolsillo = emptyList() }
    }
}
