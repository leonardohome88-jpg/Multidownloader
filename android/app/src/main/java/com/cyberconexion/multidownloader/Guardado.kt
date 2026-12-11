package com.cyberconexion.multidownloader

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Guarda los archivos terminados en las carpetas públicas del teléfono:
 *   Música/MultiDownloader/<lote>   y   Películas/MultiDownloader/<lote>
 * y los ZIP en Descargas/MultiDownloader.
 */
object Guardado {
    const val CARPETA = "MultiDownloader"

    fun mime(ext: String) = when (ext.lowercase()) {
        "mp3" -> "audio/mpeg"; "m4a" -> "audio/mp4"; "opus", "ogg" -> "audio/ogg"; "wav" -> "audio/wav"
        "mp4" -> "video/mp4"; "webm" -> "video/webm"; "mkv" -> "video/x-matroska"; "mov" -> "video/quicktime"
        "zip" -> "application/zip"; else -> "application/octet-stream"
    }

    fun esAudio(ext: String) = mime(ext).startsWith("audio")

    fun rutaVisible(esVideo: Boolean, sub: String) =
        (if (esVideo) "Películas" else "Música") + "/$CARPETA/$sub"

    /** Copia el archivo a la galería/música y devuelve su Uri. */
    fun guardar(ctx: Context, archivo: File, sub: String): Uri? {
        val ext = archivo.extension
        val tipo = mime(ext)
        val audio = esAudio(ext)
        return if (Build.VERSION.SDK_INT >= 29) {
            val col = if (audio) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                      else MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val base = if (audio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
            val v = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, archivo.name)
                put(MediaStore.MediaColumns.MIME_TYPE, tipo)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$base/$CARPETA/$sub")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val cr = ctx.contentResolver
            val uri = cr.insert(col, v) ?: return null
            cr.openOutputStream(uri)?.use { out -> archivo.inputStream().use { it.copyTo(out) } }
            cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            uri
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(
                if (audio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES), "$CARPETA/$sub")
            dir.mkdirs()
            var destino = File(dir, archivo.name)
            var n = 2
            while (destino.exists()) { destino = File(dir, "${archivo.nameWithoutExtension} ($n).${archivo.extension}"); n++ }
            archivo.copyTo(destino)
            MediaScannerConnection.scanFile(ctx, arrayOf(destino.absolutePath), arrayOf(tipo), null)
            FileProvider.getUriForFile(ctx, "${ctx.packageName}.archivos", destino)
        }
    }

    /** Crea un ZIP con varios archivos y lo deja en Descargas/MultiDownloader. */
    fun guardarZip(ctx: Context, archivos: List<File>, nombre: String): Uri? {
        if (archivos.isEmpty()) return null
        val tmp = File(ctx.cacheDir, "$nombre.zip")
        ZipOutputStream(tmp.outputStream().buffered()).use { zip ->
            zip.setLevel(0) // MP3/MP4 ya vienen comprimidos: más rápido sin recomprimir
            val usados = mutableSetOf<String>()
            for (f in archivos) {
                var n = f.name; var i = 2
                while (!usados.add(n)) { n = "${f.nameWithoutExtension} ($i).${f.extension}"; i++ }
                zip.putNextEntry(ZipEntry(n)); f.inputStream().use { it.copyTo(zip) }; zip.closeEntry()
            }
        }
        val uri = if (Build.VERSION.SDK_INT >= 29) {
            val v = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, tmp.name)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$CARPETA")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val cr = ctx.contentResolver
            val u = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)
            if (u != null) {
                cr.openOutputStream(u)?.use { out -> tmp.inputStream().use { it.copyTo(out) } }
                cr.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            }
            u
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), CARPETA)
            dir.mkdirs()
            val d = File(dir, tmp.name); tmp.copyTo(d, overwrite = true)
            MediaScannerConnection.scanFile(ctx, arrayOf(d.absolutePath), arrayOf("application/zip"), null)
            FileProvider.getUriForFile(ctx, "${ctx.packageName}.archivos", d)
        }
        tmp.delete()
        return uri
    }

    fun abrir(ctx: Context, uri: Uri, tipo: String) {
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, tipo)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try { ctx.startActivity(Intent.createChooser(i, "Abrir con").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
    }

    fun compartir(ctx: Context, uri: Uri, tipo: String) {
        val i = Intent(Intent.ACTION_SEND).setType(tipo).putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(i, "Compartir").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
