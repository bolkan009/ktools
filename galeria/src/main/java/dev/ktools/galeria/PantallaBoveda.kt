package dev.ktools.galeria

import android.Manifest
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.ktools.core.TituloPuntos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer

private const val MINIMO_CONTRASENA = 8

@Composable
fun PantallaBoveda(
    vm: BovedaViewModel,
    porGuardar: List<Medio>,
    alGuardar: (List<Medio>) -> Unit,
    alCerrar: () -> Unit,
) {
    val contexto = LocalContext.current
    var viendo by remember { mutableStateOf<Guardado?>(null) }
    val elegir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { if (it != null) vm.elegir(it) }
    // Sin este permiso, Android nos entregaría las fotos sin su ubicación y la copia guardada no sería fiel.
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.agregar(porGuardar, alGuardar) }
    LaunchedEffect(vm.estado, porGuardar, vm.ocupada == null) {
        if (vm.estado == BovedaViewModel.Estado.ABIERTA && porGuardar.isNotEmpty() && vm.ocupada == null && vm.aviso == null) {
            if (Privacidad.hayQuePedirPermiso(contexto)) pedir.launch(Manifest.permission.ACCESS_MEDIA_LOCATION)
            else vm.agregar(porGuardar, alGuardar)
        }
    }
    DisposableEffect(Unit) {
        vm.aLaVista = true
        onDispose { vm.aLaVista = false }
    }
    BackHandler { if (viendo != null) viendo = null else if (vm.ocupada == null) { vm.cerrar(); alCerrar() } }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                BotonIcono(Icons.AutoMirrored.Filled.ArrowBack, R.string.atras) { if (vm.ocupada == null) { vm.cerrar(); alCerrar() } }
                TituloPuntos(stringResource(R.string.boveda), Modifier.padding(horizontal = 8.dp))
            }
            val ocupada = vm.ocupada
            vm.aviso?.let {
                Text(stringResource(it), Modifier.padding(horizontal = 24.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.tertiary)
            }
            if (ocupada != null) {
                Column(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    if (ocupada.isNotEmpty()) Text(stringResource(R.string.boveda_guardando) + " " + ocupada)
                }
            } else when (vm.estado) {
                BovedaViewModel.Estado.SIN_CARPETA -> Explicacion(R.string.boveda_intro, R.string.boveda_elegir) {
                    elegir.launch(DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents"))
                }
                BovedaViewModel.Estado.NUEVA -> Contrasena(nueva = true) { vm.crear(it) }
                BovedaViewModel.Estado.CERRADA -> Column {
                    Contrasena(nueva = false) { vm.abrir(it) }
                    TextButton(onClick = { elegir.launch(null) }, Modifier.padding(horizontal = 12.dp)) { Text(stringResource(R.string.boveda_otra)) }
                }
                BovedaViewModel.Estado.ABIERTA -> if (vm.elementos.isEmpty()) {
                    Text(stringResource(R.string.boveda_vacia), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    LazyVerticalGrid(
                        GridCells.Adaptive(110.dp), Modifier.fillMaxSize().padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        items(vm.elementos, key = { it.uri.toString() }) { g -> Celda(g) { viendo = g } }
                    }
                }
            }
        }
    }
    val g = viendo
    if (g != null && vm.estado == BovedaViewModel.Estado.ABIERTA) Mirar(vm, g) { viendo = null }
}

@Composable
private fun Explicacion(texto: Int, boton: Int, alTocar: () -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Text(stringResource(texto), style = MaterialTheme.typography.bodyLarge)
        Button(onClick = alTocar) { Text(stringResource(boton)) }
    }
}

@Composable
private fun Contrasena(nueva: Boolean, alAceptar: (CharArray) -> Unit) {
    var una by remember { mutableStateOf("") }
    var otra by remember { mutableStateOf("") }
    val debil = nueva && remember(una) { Cifrado.esDebil(una) }
    val teclado = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (nueva) Text(stringResource(R.string.boveda_nueva), style = MaterialTheme.typography.bodyLarge)
        OutlinedTextField(
            una, { una = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.contrasena)) },
            singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = teclado,
        )
        if (debil && una.length >= MINIMO_CONTRASENA) {
            Text(stringResource(R.string.boveda_debil), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        if (nueva) {
            OutlinedTextField(
                otra, { otra = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.contrasena_repetir)) },
                singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = teclado,
                isError = otra.isNotEmpty() && otra != una,
            )
            Text(
                stringResource(R.string.boveda_advertencia), color = MaterialTheme.colorScheme.tertiary,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Button(
            onClick = { alAceptar(una.toCharArray()) },
            enabled = if (nueva) !debil && una == otra else una.isNotEmpty(),
        ) { Text(stringResource(if (nueva) R.string.boveda_crear else R.string.boveda_abrir)) }
    }
}

@Composable
private fun Celda(g: Guardado, alTocar: () -> Unit) {
    val mapa = remember(g) { BitmapFactory.decodeByteArray(g.ficha.miniatura, 0, g.ficha.miniatura.size) }
    val descripcion = stringResource(R.string.boveda_archivo)
    Box(
        Modifier.aspectRatio(1f).clip(RoundedCornerShape(5.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClickLabel = descripcion, onClick = alTocar),
        contentAlignment = Alignment.Center,
    ) {
        if (mapa != null) Image(remember(mapa) { mapa.asImageBitmap() }, descripcion, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(Icons.Filled.Lock, descripcion)
        if (g.ficha.esVideo) Icon(Icons.Filled.PlayArrow, null, tint = Color.White)
    }
}

@Composable
private fun Mirar(vm: BovedaViewModel, g: Guardado, alCerrar: () -> Unit) {
    var confirmar by remember { mutableStateOf(false) }
    var fallo by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Color.Black).clickable(enabled = false) { }, contentAlignment = Alignment.Center) {
        if (fallo) Text(stringResource(R.string.error_abrir), color = Color.White)
        else if (g.ficha.esVideo) {
            Reproductor(g.uri, { it.setDataSource(vm.fuente(g)) }) { fallo = true }
        } else {
            val mapa by produceState<Bitmap?>(null, g) {
                value = vm.contenido(g)?.let { withContext(Dispatchers.Default) { decodificar(it) } }
                if (value == null) fallo = true
            }
            var escala by remember { mutableFloatStateOf(1f) }
            var mover by remember { mutableStateOf(Offset.Zero) }
            val gesto = rememberTransformableState { zoom, paso, _ ->
                escala = (escala * zoom).coerceIn(1f, 8f)
                mover = if (escala == 1f) Offset.Zero else mover + paso * escala
            }
            mapa?.let {
                Image(
                    remember(it) { it.asImageBitmap() }, stringResource(R.string.foto),
                    Modifier.fillMaxSize().transformable(gesto).graphicsLayer {
                        scaleX = escala
                        scaleY = escala
                        translationX = mover.x
                        translationY = mover.y
                    },
                    contentScale = ContentScale.Fit,
                )
            } ?: CircularProgressIndicator()
        }
        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.45f)).statusBarsPadding().padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BotonIcono(Icons.AutoMirrored.Filled.ArrowBack, R.string.atras, Color.White, alCerrar)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { alCerrar(); vm.sacar(g) { } }) { Text(stringResource(R.string.boveda_sacar), color = Color.White) }
            BotonIcono(Icons.Filled.Delete, R.string.borrar_siempre, Color.White) { confirmar = true }
        }
    }
    if (confirmar) {
        AlertDialog(
            onDismissRequest = { confirmar = false },
            title = { Text(stringResource(R.string.borrar_siempre)) },
            text = { Text(stringResource(R.string.boveda_borrar)) },
            confirmButton = {
                TextButton(onClick = { alCerrar(); vm.borrar(g) }) { Text(stringResource(R.string.borrar), color = MaterialTheme.colorScheme.tertiary) }
            },
            dismissButton = { TextButton(onClick = { confirmar = false }) { Text(stringResource(R.string.cancelar)) } },
        )
    }
}

private fun decodificar(d: ByteArray): Bitmap? = try {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(d))) { dec, info, _ ->
            val mayor = maxOf(info.size.width, info.size.height)
            if (mayor > 4096) dec.setTargetSize(maxOf(1, info.size.width * 4096 / mayor), maxOf(1, info.size.height * 4096 / mayor))
        }
    } else {
        val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(d, 0, d.size, medidas)
        var muestra = 1
        while (maxOf(medidas.outWidth, medidas.outHeight) / muestra > 4096) muestra *= 2
        BitmapFactory.decodeByteArray(d, 0, d.size, BitmapFactory.Options().apply { inSampleSize = muestra })
            ?.let { Imagenes.enderezar(it, LectorExif.leer(d.inputStream())?.orientacion ?: 1) }
    }
} catch (e: Exception) {
    null
} catch (e: OutOfMemoryError) {
    null
}
