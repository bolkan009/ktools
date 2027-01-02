package dev.ktools.galeria

import android.view.WindowManager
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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangedIgnoreConsumed
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ktools.core.Letra
import dev.ktools.core.TemaCampo
import dev.ktools.core.TituloPuntos
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import java.time.LocalDate

/** Los colores del campo, también para las hojas y los botones de alrededor. */
val LocalCampo = staticCompositionLocalOf<TemaCampo> { error("sin tema") }

/** Lo que el menú del campo abre. */
class Puertas(
    val ajustes: () -> Unit, val lista: () -> Unit, val papelera: () -> Unit, val privacidad: () -> Unit, val limpieza: () -> Unit,
    val presentacion: () -> Unit, val duplicados: () -> Unit, val boveda: () -> Unit,
)

/**
 * La galería como campo de puntos: cada punto es una foto y se maneja con gestos. Cada gesto tiene también su botón.
 * El campo dibuja y entiende los dedos; aquí están los textos y los botones de alrededor.
 */
@Composable
fun PantallaPuntos(
    vm: GaleriaViewModel, estado: EstadoCampo, letra: Letra, tapada: Boolean, albumAbierto: Long?, idea: Idea?, consulta: String?,
    acciones: Acciones, puertas: Puertas, parcial: Boolean, alCambiarAcceso: () -> Unit,
    alElegir: (Long?) -> Unit, alPedir: (Idea?) -> Unit, alBuscar: (String?) -> Unit, alBorrar: (List<Medio>) -> Unit,
) {
    val tema = LocalCampo.current
    val campo = estado.campo
    val v = estado.version // lee los cambios del campo
    val foco = LocalFocusManager.current
    var guia by remember { mutableStateOf(false) }
    var hojaMuro by remember { mutableStateOf(false) }
    var hojaBolsillo by remember { mutableStateOf(false) }
    val textos = PintorCampo.Textos(stringResource(R.string.compartir), stringResource(R.string.bolsillo), stringResource(R.string.borrar))
    val dejar = campo.lleva == null
    SideEffect {
        val p = estado.pintor
        if (p.tema !== tema || p.favoritas !== vm.favoritos || p.letra != letra || p.conMandos != dejar) campo.despertar()
        p.tema = tema; p.favoritas = vm.favoritos; p.letra = letra; p.textos = textos; p.conMandos = dejar
    }
    // La barra sube sola con el teclado: sin esto, Android además empujaría la pantalla entera.
    val ventana = (LocalContext.current as? android.app.Activity)?.window
    DisposableEffect(ventana) {
        val antes = ventana?.attributes?.softInputMode ?: 0
        @Suppress("DEPRECATION") // «adjustResize» es lo único que da el alto del teclado antes de Android 11.
        ventana?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        onDispose { ventana?.setSoftInputMode(antes) }
    }
    LaunchedEffect(tema) { campo.onda(campo.w / 2, campo.h * .45f, 1.6f) }
    LaunchedEffect(estado.pista) { if (estado.pista != null) { delay(5000); estado.pista = null } }
    BackHandler(enabled = !tapada && v >= 0 && campo.puedeVolver) { foco.clearFocus(); campo.volver() }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color(tema.fondo))) {
        val densidad = LocalDensity.current
        estado.densidad = densidad.density
        val arriba = with(densidad) { WindowInsets.statusBars.getTop(this).toDp().value }
        val abajo = with(densidad) { WindowInsets.navigationBars.getBottom(this).toDp().value }
        val bajita = maxHeight < 480.dp
        var altoArriba by remember { mutableIntStateOf(0) }
        var altoAbajo by remember { mutableIntStateOf(0) }
        LaunchedEffect(maxWidth, maxHeight, arriba, abajo, altoArriba, altoAbajo, vm.columnas) {
            estado.altoMandos = altoAbajo / densidad.density
            if (altoArriba > 0 && altoAbajo > 0) campo.medir(maxWidth.value, maxHeight.value, altoArriba / densidad.density + 10, altoAbajo / densidad.density + 8, arriba, abajo, vm.columnas)
        }
        Lamina(estado)
        if (!tapada) Nodos(estado, vm, acciones, alBorrar)
        val iman = campo.iman
        val libre = iman == null && campo.lleva == null && campo.z < 3.5f
        val nivel = campo.nivel
        AnimatedVisibility(libre, enter = fadeIn(tween(220)), exit = fadeOut(tween(160))) {
            Column(Modifier.fillMaxWidth().onSizeChanged { altoArriba = it.height }.statusBarsPadding().padding(horizontal = 12.dp).padding(top = 8.dp)) {
                val todo = albumAbierto == null && idea == null && consulta.isNullOrBlank()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val eligiendo = campo.eligiendo
                    if (eligiendo) BotonPuntos("equis", R.string.dejar_de_elegir, campo::dejarDeElegir)
                    else if (nivel > 0 || !todo) BotonPuntos("atras", R.string.atras) { foco.clearFocus(); campo.ir(0) } else Spacer(Modifier.width(8.dp))
                    val titulo = when {
                        eligiendo -> pluralStringResource(R.plurals.elegidas, campo.elegidas.size, campo.elegidas.size)
                        !consulta.isNullOrBlank() -> consulta
                        idea != null -> stringResource(idea.nombre)
                        albumAbierto == FAVORITOS -> stringResource(R.string.favoritos)
                        albumAbierto != null -> vm.albumes.firstOrNull { it.id == albumAbierto }?.nombre.orEmpty()
                        nivel == 0 -> stringResource(R.string.galeria)
                        else -> stringResource(R.string.todas)
                    }
                    CompositionLocalProvider(LocalContentColor provides Color(tema.titulo(0f, 0f, 0f))) { TituloPuntos(titulo, Modifier.weight(1f).padding(start = 4.dp), 32.sp, tema.franja) }
                    if (bajita) Niveles(nivel, Modifier.width(300.dp)) { campo.ir(it, onda = true, ancla = true) }
                    BotonPuntos("lapiz", R.string.ajustes, puertas.ajustes)
                    MenuCampo(puertas) { guia = true }
                }
                val cuantas = pluralStringResource(R.plurals.cuantas_fotos, campo.cuantas(), campo.cuantas())
                val ayuda = stringResource(if (campo.eligiendo) R.string.ayuda_elegir else if (nivel == 0) R.string.ayuda_albumes else if (nivel == 3) R.string.ayuda_dias else R.string.ayuda_tiempo)
                Text(
                    estado.pista?.let { stringResource(it) } ?: if (vm.cargando) "…" else "$cuantas · $ayuda", Modifier.padding(horizontal = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    color = Color(if (estado.pista != null) tema.rotulo else tema.suave), fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (!bajita) Niveles(nivel, Modifier.fillMaxWidth().padding(top = 8.dp)) { campo.ir(it, onda = true, ancla = true) }
                if (parcial) Text(
                    stringResource(R.string.parcial), Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(16.dp)).background(Color(tema.pieza)).clickable(onClick = alCambiarAcceso).padding(14.dp),
                    color = Color(tema.tinta), fontSize = 14.sp,
                )
            }
        }
        if (!vm.cargando && campo.cuantas() == 0 && libre) Text(
            stringResource(if (consulta.isNullOrBlank()) R.string.vacio else R.string.sin_resultados), Modifier.align(Alignment.Center).padding(28.dp), color = Color(tema.suave), fontSize = 16.sp,
        )
        AnimatedVisibility(
            libre, Modifier.align(Alignment.BottomCenter), enter = fadeIn(tween(220)) + slideInVertically(tween(300)) { it / 5 }, exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { it / 5 },
        ) {
            Column(Modifier.fillMaxWidth().imePadding()) {
                Column(Modifier.onSizeChanged { altoAbajo = it.height }.navigationBarsPadding().padding(horizontal = 12.dp).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (vm.muro.isNotEmpty() || vm.bolsillo.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (vm.muro.isNotEmpty()) Pastilla(stringResource(R.string.muro_revisar, vm.muro.size)) { hojaMuro = true }
                        if (vm.bolsillo.isNotEmpty()) Pastilla(stringResource(R.string.bolsillo_con, vm.bolsillo.size)) { hojaBolsillo = true }
                    }
                    if (campo.eligiendo) MandosElegidas(vm, estado, acciones)
                    else if (!bajita) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val hayFavoritas = remember(vm.medios, vm.favoritos) { vm.medios.any { it.id in vm.favoritos } }
                        if (hayFavoritas) Pastilla(stringResource(R.string.favoritos), albumAbierto == FAVORITOS) { alElegir(if (albumAbierto == FAVORITOS) null else FAVORITOS) }
                        Idea.entries.forEach { i -> if (i != Idea.UBICACION || vm.conUbicacion.isNotEmpty()) Pastilla(stringResource(i.nombre), idea == i) { alPedir(if (idea == i) null else i) } }
                        vm.todasLasEtiquetas.forEach { e -> Pastilla(e, consulta == e) { alBuscar(if (consulta == e) null else e) } }
                    }
                    BarraBuscar(consulta.orEmpty(), alBuscar)
                }
            }
        }
        if (iman != null && campo.lleva == null) MandosIman(vm, estado, iman, acciones)
        if (hojaMuro) HojaMuro(vm, { hojaMuro = false }, acciones)
        if (hojaBolsillo) HojaBolsillo(vm, albumAbierto, { hojaBolsillo = false }, acciones, estado)
        if (guia) HojaGuia { guia = false }
    }
}

/** El lienzo: pinta mientras algo se mueve y se para cuando todo está quieto. */
@Composable
private fun Lamina(estado: EstadoCampo) {
    val campo = estado.campo
    var cuadro by remember { mutableLongStateOf(0L) }
    val foco = LocalFocusManager.current
    LaunchedEffect(campo) {
        var despertador = CompletableDeferred<Unit>()
        campo.alDespertar = { despertador.complete(Unit) }
        while (true) {
            withFrameMillis { campo.cuadro(it); cuadro = it }
            if (!campo.vivo) {
                despertador = CompletableDeferred()
                if (!campo.vivo) despertador.await()
            }
        }
    }
    Canvas(
        Modifier.fillMaxSize().pointerInput(campo) {
            val d = density
            awaitPointerEventScope {
                while (true) for (c in awaitPointerEvent().changes) {
                    val x = c.position.x / d
                    val y = c.position.y / d
                    when {
                        c.changedToDownIgnoreConsumed() -> { foco.clearFocus(); campo.pulsa(c.id.value, x, y, c.uptimeMillis) }
                        // Android se quedó el gesto, por ejemplo para volver atrás: no es un toque.
                        c.changedToUpIgnoreConsumed() -> campo.levanta(c.id.value, x, y, c.isConsumed, c.uptimeMillis)
                        c.positionChangedIgnoreConsumed() -> campo.mueve(c.id.value, x, y, c.uptimeMillis)
                    }
                }
            }
        },
    ) {
        if (cuadro == 0L) return@Canvas
        drawIntoCanvas {
            val n = it.nativeCanvas
            val guardado = n.save()
            n.scale(density, density)
            estado.pintor.pintar(n, density)
            n.restoreToCount(guardado)
        }
    }
}

private class Nodo(val nombre: String, val x: Float, val y: Float, val w: Float, val h: Float, val medio: Medio?, val tocar: () -> Unit)

/** Lo que el lienzo dibuja no existe para un lector de pantalla: aquí se le cuenta qué hay, dónde, y qué puede hacer con ello. */
@Composable
private fun Nodos(estado: EstadoCampo, vm: GaleriaViewModel, acciones: Acciones, alBorrar: (List<Medio>) -> Unit) {
    val campo = estado.campo
    var nodos by remember { mutableStateOf<List<Nodo>>(emptyList()) }
    val foto = stringResource(R.string.foto)
    val video = stringResource(R.string.video)
    val elegida = stringResource(R.string.elegida)
    val elegir = stringResource(R.string.elegir)
    LaunchedEffect(estado.version, vm.medios, vm.muro) {
        nodos = emptyList()
        while (true) {
            delay(500)
            val elegidas = campo.elegidas.toSet()
            val nuevos = ArrayList<Nodo>()
            if (campo.lleva == null && !campo.vivo || campo.ondas.isEmpty() && campo.dedos.isEmpty()) {
                val n = campo.nivel
                if (campo.iman == null) for (t in campo.plano(n).tramos) {
                    val y = t.arriba - campo.rueda[n]
                    if (y > campo.h) break
                    if (y + t.abajo - t.arriba < 0) continue
                    if (t.clase == Tramo.Clase.FECHA) nuevos += Nodo("${t.titulo}, ${t.detalle}", 0f, y, campo.w, 38f, null) { if (n == 2) campo.entrar(t, 2) }
                    else nuevos += Nodo("${t.titulo}, ${t.detalle}", t.izq, y, t.ancho, t.abajo - t.arriba, null) { if (n == 0) campo.entrar(t.album) else campo.entrar(t, 1) }
                }
                if (n == 3 || campo.iman != null || n == 2 && elegidas.isNotEmpty()) {
                    val porId = vm.medios.associateBy { it.id }
                    campo.activas.filter { it.a > .5f && it.w > 24 && it.y + it.h / 2 > campo.arriba - 40 && it.y - it.h / 2 < campo.h - campo.abajo + 30 }.sortedWith(compareBy({ it.y.toInt() }, { it.x })).forEach { p ->
                        val m = porId[p.id] ?: return@forEach
                        nuevos += Nodo("${if (m.esVideo) video else foto}, ${LocalDate.ofEpochDay(m.dia)}${if (campo.iman == null && p.id in elegidas) ", $elegida" else ""}", p.x - p.w / 2, p.y - p.h / 2, p.w, p.h, m) { campo.tocarFoto(p.id) }
                    }
                }
            }
            nodos = nuevos
            delay(700)
        }
    }
    val compartir = stringResource(R.string.compartir)
    val favorita = stringResource(R.string.favorito)
    val mover = stringResource(R.string.mover)
    val iman = stringResource(R.string.iman)
    val bolsillo = stringResource(R.string.bolsillo)
    val borrar = stringResource(R.string.borrar)
    nodos.forEach { n ->
        Spacer(
            Modifier.offset(n.x.dp, n.y.dp).size(n.w.dp, n.h.dp).semantics {
                contentDescription = n.nombre
                role = Role.Button
                onClick { n.tocar(); true }
                n.medio?.let { m ->
                    fun accion(texto: String, hacer: () -> Unit) = CustomAccessibilityAction(texto) { hacer(); true }
                    customActions = listOf(
                        accion(compartir) { acciones.compartir(listOf(m)) }, accion(favorita) { acciones.favorito(listOf(m)) }, accion(mover) { acciones.mover(listOf(m)) },
                        accion(iman) { campo.atraer(m.id) }, accion(elegir) { campo.alternar(m.id) }, accion(bolsillo) { vm.alBolsillo(listOf(m.id), true) }, accion(borrar) { alBorrar(listOf(m)) },
                    )
                }
            },
        )
    }
}

// ---- Piezas

fun Modifier.discontinuo(color: Int, radio: Dp) = drawBehind {
    val g = 1.dp.toPx()
    drawRoundRect(
        Color(color), Offset(g / 2, g / 2), Size(size.width - g, size.height - g), CornerRadius(minOf(radio.toPx(), size.height / 2)),
        Stroke(g, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))),
    )
}

/** Un dibujo de 9 × 9 puntos. */
@Composable
fun Dibujo(cual: String, modifier: Modifier, tinta: Color? = null) {
    val tema = LocalCampo.current
    Canvas(modifier) {
        val p = size.minDimension / 9.2f
        val t = trazo(cual)
        for (i in t.acento.indices) {
            val x = t.xy[i * 2]; val y = t.xy[i * 2 + 1]
            drawCircle(if (t.acento[i]) Color(tema.ac(0f)) else tinta ?: Color(tema.ico(x * 9, y * 9, 0f)), p * .43f, Offset(size.width / 2 + x * p, size.height / 2 + y * p))
        }
    }
}

@Composable
fun BotonPuntos(cual: String, descripcion: Int, alTocar: () -> Unit) {
    val nombre = stringResource(descripcion)
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = alTocar).semantics { contentDescription = nombre }, contentAlignment = Alignment.Center) { Dibujo(cual, Modifier.size(25.dp)) }
}

@Composable
fun Pastilla(texto: String, elegida: Boolean = false, modifier: Modifier = Modifier, alTocar: () -> Unit) {
    val tema = LocalCampo.current
    Box(
        modifier.heightIn(min = 44.dp).clip(CircleShape).background(Color(if (elegida) tema.tinta else tema.pieza)).discontinuo(if (elegida) tema.tinta else tema.linea, 22.dp)
            .clickable(role = Role.Button, onClick = alTocar).semantics { selected = elegida }.padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(texto, color = Color(if (elegida) tema.sobreTinta else tema.tinta), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center) }
}

@Composable
private fun Niveles(nivel: Int, modifier: Modifier, alElegir: (Int) -> Unit) {
    val tema = LocalCampo.current
    Row(modifier.clip(CircleShape).background(Color(tema.pieza)).discontinuo(tema.linea, 22.dp)) {
        listOf(R.string.albumes, R.string.anios, R.string.meses, R.string.dias).forEachIndexed { i, t ->
            val si = i == nivel
            Box(
                Modifier.weight(1f).height(44.dp).clip(CircleShape).background(if (si) Color(tema.tinta) else Color.Transparent).clickable(role = Role.Tab) { alElegir(i) }.semantics { selected = si },
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(t), color = Color(if (si) tema.sobreTinta else tema.tinta), fontSize = 14.5.sp, maxLines = 1) }
        }
    }
}

@Composable
private fun MenuCampo(puertas: Puertas, alGuia: () -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    Box {
        BotonPuntos("lista", R.string.mas) { abierto = true }
        DropdownMenu(abierto, { abierto = false }) {
            @Composable
            fun opcion(texto: Int, accion: () -> Unit) = DropdownMenuItem({ Text(stringResource(texto)) }, { abierto = false; accion() })
            opcion(R.string.gestos, alGuia)
            opcion(R.string.ver_lista, puertas.lista)
            if (hayPapelera) opcion(R.string.papelera, puertas.papelera)
            opcion(R.string.privacidad, puertas.privacidad)
            opcion(R.string.limpieza, puertas.limpieza)
            opcion(R.string.duplicados, puertas.duplicados)
            opcion(R.string.presentacion, puertas.presentacion)
            opcion(R.string.boveda, puertas.boveda)
        }
    }
}

@Composable
private fun BarraBuscar(frase: String, alBuscar: (String?) -> Unit) {
    val tema = LocalCampo.current
    val foco = LocalFocusManager.current
    val pide = stringResource(R.string.pide)
    Row(
        Modifier.fillMaxWidth().height(56.dp).clip(CircleShape).background(Color(tema.pieza)).discontinuo(tema.linea, 28.dp).padding(start = 20.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(Color(tema.ac(0f))))
        BasicTextField(
            frase, { alBuscar(it.ifEmpty { null }) }, Modifier.weight(1f).semantics { contentDescription = pide }, singleLine = true,
            textStyle = TextStyle(color = Color(tema.tinta), fontSize = 16.sp), cursorBrush = SolidColor(Color(tema.ac(0f))),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { foco.clearFocus() }),
            decorationBox = { dentro -> Box(contentAlignment = Alignment.CenterStart) { if (frase.isEmpty()) Text(pide, color = Color(tema.suave), fontSize = 16.sp, maxLines = 1); dentro() } },
        )
        if (frase.isNotEmpty()) BotonPuntos("equis", R.string.cerrar) { foco.clearFocus(); alBuscar(null) }
    }
}

// ---- Las elegidas

/** Lo mismo que lanzarlas, con botones. */
@Composable
private fun MandosElegidas(vm: GaleriaViewModel, estado: EstadoCampo, acciones: Acciones) {
    val campo = estado.campo
    fun lanzar(a: Destino) { val ids = campo.elegidas.toList(); campo.dejarDeElegir(); estado.alLanzar(ids, a) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // No se dejan de elegir hasta que se muevan: Android o la persona pueden decir que no.
        Pastilla(stringResource(R.string.mover)) { val ids = campo.elegidas.toSet(); acciones.mover(vm.todos.filter { it.id in ids }) }
        Pastilla(stringResource(R.string.compartir)) { lanzar(Destino.Compartir) }
        Pastilla(stringResource(R.string.bolsillo)) { lanzar(Destino.Bolsillo) }
        Pastilla(stringResource(R.string.favorito)) { lanzar(Destino.Estrella) }
        Pastilla(stringResource(R.string.borrar)) { lanzar(Destino.Muro) }
    }
}

// ---- El imán

@Composable
private fun androidx.compose.foundation.layout.BoxScope.MandosIman(vm: GaleriaViewModel, estado: EstadoCampo, iman: Campo.Iman, acciones: Acciones) {
    val tema = LocalCampo.current
    val campo = estado.campo
    val centro = iman.fotos[0].id
    var pidiendo by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(pidiendo) {
        val id = pidiendo ?: return@LaunchedEffect
        campo.atraerParecidas(id, vm.parecidasA(id))
        pidiendo = null
    }
    // Al tocar otra foto se conserva el modo elegido.
    var porParecido by remember { mutableStateOf(false) }
    LaunchedEffect(centro) { if (porParecido && !iman.parecidas) pidiendo = centro }
    Box(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(12.dp)) { BotonPuntos("equis", R.string.cerrar, campo::cerrarIman) }
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val n = iman.fotos.size - 1
        Text(
            when {
                iman.lleno -> stringResource(R.string.iman_lleno, Campo.TOPE_IMAN)
                iman.jaladas > 0 -> pluralStringResource(R.plurals.iman_jaladas, n, n)
                iman.parecidas && !vm.paqueteListo -> stringResource(R.string.iman_falta_paquete)
                n == 0 -> stringResource(if (iman.parecidas) R.string.iman_sin_parecidas else R.string.iman_solas)
                iman.parecidas -> stringResource(R.string.iman_parecidas)
                else -> pluralStringResource(R.plurals.iman_momento, n, n)
            },
            Modifier.padding(horizontal = 12.dp), color = Color(tema.suave), fontSize = 14.sp, textAlign = TextAlign.Center,
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!iman.lleno) Pastilla(stringResource(R.string.jalar_mas), alTocar = campo::jalarMas)
            Pastilla(stringResource(R.string.elegir), alTocar = campo::elegirDelIman)
            Pastilla(stringResource(R.string.mismo_momento), !iman.parecidas) { porParecido = false; campo.atraer(centro) }
            Pastilla(stringResource(R.string.se_parecen), iman.parecidas) { porParecido = true; pidiendo = centro }
            val porId = { iman.fotos.mapNotNull { p -> vm.medios.firstOrNull { it.id == p.id } } }
            Pastilla(stringResource(R.string.mover_todas)) { acciones.mover(porId()) }
            Pastilla(stringResource(R.string.compartir)) { acciones.compartir(porId()) }
        }
    }
}

// ---- Hojas

@Composable
private fun Hoja(titulo: String, texto: String?, alCerrar: () -> Unit, contenido: @Composable ColumnScope.() -> Unit) {
    val tema = LocalCampo.current
    BackHandler(onBack = alCerrar)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .6f)).pointerInput(Unit) { detectTapGestures { alCerrar() } }, contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier.navigationBarsPadding().statusBarsPadding().padding(8.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Color(tema.pieza)).discontinuo(tema.linea, 28.dp)
                .pointerInput(Unit) { detectTapGestures { } }.padding(20.dp),
        ) {
            CompositionLocalProvider(LocalContentColor provides Color(tema.tinta)) {
                TituloPuntos(titulo, tamano = 24.sp)
                if (texto != null) Text(texto, Modifier.padding(top = 4.dp, bottom = 14.dp), color = Color(tema.suave), fontSize = 15.sp)
                contenido()
            }
        }
    }
}

/** Unas cuantas fotos pequeñas. Con [alTocar], cada una es un botón. */
@Composable
private fun Mini(medios: List<Medio>, alTocar: ((Medio) -> Unit)? = null, descripcion: String = "") = Column(
    Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
) {
    medios.take(100).chunked(5).forEach { fila ->
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            fila.forEach { m ->
                Miniatura(m, Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(8.dp)).then(if (alTocar == null) Modifier else Modifier.clickable { alTocar(m) }.semantics { contentDescription = descripcion }))
            }
            repeat(5 - fila.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun HojaMuro(vm: GaleriaViewModel, alCerrar: () -> Unit, acciones: Acciones) {
    val fs = vm.todos.filter { it.id in vm.muro }
    LaunchedEffect(fs.isEmpty()) { if (fs.isEmpty()) alCerrar() }
    Hoja(stringResource(R.string.en_el_muro), stringResource(R.string.muro_texto), alCerrar) {
        Mini(fs, { vm.alMuro(listOf(it.id), false) }, stringResource(R.string.rescatar))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pastilla(stringResource(R.string.devolver_todas), modifier = Modifier.weight(1f)) { vm.alMuro(fs.map { it.id }, false); alCerrar() }
            Pastilla(pluralStringResource(R.plurals.borrar_cuantas, fs.size, fs.size), true, Modifier.weight(1f)) { alCerrar(); acciones.borrar(fs) }
        }
    }
}

@Composable
private fun HojaBolsillo(vm: GaleriaViewModel, album: Long?, alCerrar: () -> Unit, acciones: Acciones, estado: EstadoCampo) {
    val fs = vm.todos.filter { it.id in vm.bolsillo }
    val aqui = vm.albumes.firstOrNull { it.id == album && Organizar.carpeta(it.portadas.first()) != null }
    LaunchedEffect(fs.isEmpty()) { if (fs.isEmpty()) alCerrar() }
    Hoja(stringResource(R.string.bolsillo), stringResource(if (aqui != null) R.string.bolsillo_texto else R.string.bolsillo_entra), alCerrar) {
        Mini(fs, { vm.alBolsillo(listOf(it.id), false) }, stringResource(R.string.sacar))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (aqui != null) Pastilla(stringResource(R.string.dejar_en, aqui.nombre), true) {
                alCerrar()
                estado.alLanzar(fs.map { it.id }, Destino.A(aqui.id, aqui.nombre, 0f, 0f, emptyList()))
            }
            Pastilla(stringResource(R.string.compartir)) { alCerrar(); acciones.compartir(fs) }
            Pastilla(stringResource(R.string.mover)) { alCerrar(); acciones.mover(fs) }
            Pastilla(stringResource(R.string.vaciar)) { vm.alBolsillo(fs.map { it.id }, false) }
        }
    }
}

private val GUIA = listOf(
    R.string.guia_zoom to R.string.guia_zoom_texto, R.string.iman to R.string.guia_iman_texto, R.string.jalar_mas to R.string.guia_jalar_texto, R.string.guia_elegir to R.string.guia_elegir_texto, R.string.mover to R.string.guia_mover_texto,
    R.string.guia_momento to R.string.guia_momento_texto, R.string.compartir to R.string.guia_compartir_texto, R.string.favorito to R.string.guia_favorita_texto,
    R.string.bolsillo to R.string.guia_bolsillo_texto, R.string.borrar to R.string.guia_borrar_texto, R.string.deshacer to R.string.guia_deshacer_texto,
    R.string.ocultar_album to R.string.guia_ocultar_texto,
)

@Composable
private fun HojaGuia(alCerrar: () -> Unit) {
    val tema = LocalCampo.current
    Hoja(stringResource(R.string.gestos), null, alCerrar) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            GUIA.forEach { (t, d) ->
                Column {
                    Text(stringResource(t), fontSize = 16.sp)
                    Text(stringResource(d), color = Color(tema.suave), fontSize = 14.5.sp)
                }
            }
        }
        Pastilla(stringResource(R.string.listo), true, Modifier.fillMaxWidth(), alCerrar)
    }
}

/** Lo que acaba de pasar, con la forma de volver atrás. */
@Composable
fun BarraAviso(aviso: Aviso, modifier: Modifier, alCerrar: () -> Unit) {
    val tema = LocalCampo.current
    LaunchedEffect(aviso) { delay(8000); alCerrar() }
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(26.dp)).background(Color(tema.pieza)).discontinuo(tema.linea, 26.dp).padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(aviso.texto, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, color = Color(tema.tinta), fontSize = 15.sp)
        aviso.deshacer?.let { d ->
            Box(Modifier.heightIn(min = 48.dp).clip(CircleShape).clickable(role = Role.Button) { alCerrar(); d() }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.deshacer), color = Color(tema.rotulo), fontSize = 15.sp)
            }
        }
    }
}

/** Los seis botones de una foto abierta: lo mismo que los gestos, a un toque. */
@Composable
fun BotonesDeFoto(favorita: Boolean, modifier: Modifier, alTocar: (String) -> Unit) {
    val tema = LocalCampo.current
    Row(modifier.fillMaxWidth()) {
        listOf(
            Triple("compartir", R.string.compartir, R.string.compartir), Triple("estrella", R.string.favorito, if (favorita) R.string.quitar_favorito else R.string.agregar_favorito),
            Triple("campo", R.string.iman, R.string.iman), Triple("carpeta", R.string.mover_corto, R.string.mover), Triple("bolsillo", R.string.bolsillo, R.string.bolsillo), Triple("papelera", R.string.borrar, R.string.borrar),
        ).forEach { (cual, corto, largo) ->
            val nombre = stringResource(largo)
            val si = cual == "estrella" && favorita
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) { alTocar(cual) }.semantics(mergeDescendants = true) { contentDescription = nombre }.padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                // El visor siempre es negro.
                Dibujo(cual, Modifier.size(25.dp), if (si) Color(tema.ac(0f)) else Color.White)
                Text(stringResource(corto), color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
