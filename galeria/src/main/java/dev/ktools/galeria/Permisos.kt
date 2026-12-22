package dev.ktools.galeria

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

object Permisos {
    fun aPedir(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        )
        Build.VERSION.SDK_INT >= 33 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
        )
        Build.VERSION.SDK_INT >= 30 -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }

    private fun tiene(contexto: Context, permiso: String) =
        contexto.checkSelfPermission(permiso) == PackageManager.PERMISSION_GRANTED

    fun hayAcceso(contexto: Context) = aPedir().any { tiene(contexto, it) }

    /** Android 14+: la persona eligió solo algunas fotos. */
    fun esParcial(contexto: Context) = Build.VERSION.SDK_INT >= 34 &&
        !tiene(contexto, Manifest.permission.READ_MEDIA_IMAGES) &&
        tiene(contexto, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
}
