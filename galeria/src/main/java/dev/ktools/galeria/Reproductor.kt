package dev.ktools.galeria

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.text.format.DateUtils
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Reproductor hecho solo con MediaPlayer de Android. */
@Composable
fun Reproductor(clave: Any, preparar: (MediaPlayer) -> Unit, alFallar: () -> Unit) {
    val contexto = LocalContext.current
    val jugador = remember { MediaPlayer() }
    var listo by remember { mutableStateOf(false) }
    var sonando by remember { mutableStateOf(false) }
    var duracion by remember { mutableIntStateOf(0) }
    var posicion by remember { mutableIntStateOf(0) }
    var proporcion by remember { mutableFloatStateOf(16f / 9f) }

    val atributos = remember {
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build()
    }
    val audio = remember { contexto.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    fun pausar() {
        if (listo && sonando) jugador.pause()
        sonando = false
    }
    val foco = remember {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(atributos)
            .setOnAudioFocusChangeListener { cambio ->
                if (cambio == AudioManager.AUDIOFOCUS_LOSS || cambio == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) pausar()
            }.build()
    }
    fun seguir() {
        if (!listo) return
        audio.requestAudioFocus(foco) // pausa la música de otras apps
        jugador.start()
        sonando = true
    }

    LaunchedEffect(clave) {
        jugador.setAudioAttributes(atributos)
        jugador.setOnVideoSizeChangedListener { _, ancho, alto -> if (ancho > 0 && alto > 0) proporcion = ancho.toFloat() / alto }
        jugador.setOnPreparedListener {
            duracion = it.duration.coerceAtLeast(0)
            listo = true
            seguir()
        }
        jugador.setOnCompletionListener {
            sonando = false
            posicion = duracion
        }
        jugador.setOnErrorListener { _, _, _ ->
            alFallar()
            true
        }
        try {
            withContext(Dispatchers.IO) { preparar(jugador) }
            jugador.prepareAsync()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            alFallar()
        }
    }
    LaunchedEffect(sonando) {
        while (sonando) {
            posicion = jugador.currentPosition
            delay(250)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { pausar() }
    DisposableEffect(Unit) {
        onDispose {
            sonando = false
            listo = false
            audio.abandonAudioFocusRequest(foco)
            jugador.release()
        }
    }

    Box(
        Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { if (sonando) pausar() else seguir() } },
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            modifier = Modifier.aspectRatio(proporcion),
            factory = { ctx ->
                TextureView(ctx).apply {
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        private var superficie: Surface? = null

                        override fun onSurfaceTextureAvailable(textura: SurfaceTexture, ancho: Int, alto: Int) {
                            superficie = Surface(textura)
                            runCatching { jugador.setSurface(superficie) }
                        }

                        override fun onSurfaceTextureSizeChanged(textura: SurfaceTexture, ancho: Int, alto: Int) = Unit

                        override fun onSurfaceTextureDestroyed(textura: SurfaceTexture): Boolean {
                            runCatching { jugador.setSurface(null) } // puede estar ya liberado
                            superficie?.release()
                            return true
                        }

                        override fun onSurfaceTextureUpdated(textura: SurfaceTexture) = Unit
                    }
                }
            },
            update = { it.keepScreenOn = sonando },
        )
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.45f))
                .navigationBarsPadding().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { if (sonando) pausar() else seguir() }) {
                if (sonando) {
                    Icon(painterResource(R.drawable.ic_pausa), stringResource(R.string.pausar), tint = Color.White)
                } else {
                    Icon(Icons.Filled.PlayArrow, stringResource(R.string.reproducir), tint = Color.White)
                }
            }
            Slider(
                value = posicion.toFloat().coerceIn(0f, duracion.coerceAtLeast(1).toFloat()),
                onValueChange = {
                    if (listo) {
                        posicion = it.toInt()
                        jugador.seekTo(it.toLong(), MediaPlayer.SEEK_CLOSEST)
                    }
                },
                valueRange = 0f..duracion.coerceAtLeast(1).toFloat(),
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = MaterialTheme.colorScheme.secondary,
                    inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                ),
            )
            Text(
                DateUtils.formatElapsedTime(posicion / 1000L) + " / " + DateUtils.formatElapsedTime(duracion / 1000L),
                Modifier.padding(horizontal = 8.dp),
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}
