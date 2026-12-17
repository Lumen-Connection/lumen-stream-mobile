package com.lumenconnection.stream.media

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.IOException

/**
 * Grava arquivos finalizados na biblioteca do usuário:
 * - padrão: MediaStore (Movies/Music/Pictures/Downloads → "Volumen")
 * - opcional: pasta escolhida via SAF (tree uri)
 */
object MediaSaver {

    /** O que foi baixado antes da troca de nome segue na pasta "Lumen Stream". */
    const val FOLDER = "Volumen"

    fun mimeTypeFor(ext: String): String = when (ext.lowercase()) {
        "mp4", "m4v" -> "video/mp4"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "avi" -> "video/x-msvideo"
        "mov" -> "video/quicktime"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "opus" -> "audio/opus"
        "ogg", "oga" -> "audio/ogg"
        "wav" -> "audio/wav"
        "flac" -> "audio/flac"
        "aac" -> "audio/aac"
        "aiff" -> "audio/x-aiff"
        "srt", "vtt" -> "text/plain"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "avif" -> "image/avif"
        "heic" -> "image/heic"
        "bmp" -> "image/bmp"
        "tiff" -> "image/tiff"
        "ico" -> "image/x-icon"
        "svg" -> "image/svg+xml"
        "pdf" -> "application/pdf"
        else -> "application/octet-stream"
    }

    fun isVideoExt(ext: String) = ext.lowercase() in setOf("mp4", "m4v", "webm", "mkv", "avi", "mov")
    fun isAudioExt(ext: String) =
        ext.lowercase() in setOf("mp3", "m4a", "opus", "ogg", "oga", "wav", "flac", "aac", "aiff")
    fun isImageExt(ext: String) = mimeTypeFor(ext).startsWith("image/")
    fun isSubtitleExt(ext: String) = ext.lowercase() in setOf("srt", "vtt")

    /**
     * Copia [file] para o destino configurado e retorna a uri final. Apaga o arquivo
     * temporário. Com [replace] falso, um nome que já existe ganha número: converter
     * "foto.png" na pasta dela não pode apagar a original.
     */
    fun persist(context: Context, file: File, customTreeUri: String?, replace: Boolean = true): Uri {
        val uri = if (customTreeUri != null) {
            saveToTree(context, Uri.parse(customTreeUri), file, replace)
        } else {
            saveToMediaStore(context, file, replace)
        }
        file.delete()
        return uri
    }

    private fun freeName(file: File, replace: Boolean, taken: (String) -> Boolean): String {
        if (replace || !taken(file.name)) return file.name
        return generateSequence(2) { it + 1 }
            .map { "${file.nameWithoutExtension} ($it).${file.extension}" }
            .first { !taken(it) }
    }

    private fun saveToMediaStore(context: Context, file: File, replace: Boolean): Uri {
        val ext = file.extension
        val mime = mimeTypeFor(ext)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val (collection, relativeDir) = when {
                isVideoExt(ext) -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
                    "${Environment.DIRECTORY_MOVIES}/$FOLDER"
                isAudioExt(ext) -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
                    "${Environment.DIRECTORY_MUSIC}/$FOLDER"
                isImageExt(ext) -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
                    "${Environment.DIRECTORY_PICTURES}/$FOLDER"
                else -> MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
                    "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER"
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            // Um aparelho que não reconhece o formato (AVIF, ICO) pode recusá-lo na
            // coleção de imagens; em Downloads entra qualquer arquivo.
            val uri = runCatching { resolver.insert(collection, values) }.getOrNull()
                ?: resolver.insert(
                    MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                    ContentValues(values).apply {
                        put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER")
                    },
                )
                ?: throw IOException("MediaStore insert failed for ${file.name}")
            resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { it.copyTo(out) }
            } ?: throw IOException("openOutputStream failed")
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri
        }

        // API 26–28: diretório público + media scanner
        val publicDir = when {
            isVideoExt(ext) -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
            isAudioExt(ext) -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
            isImageExt(ext) -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
            else -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        }
        val outDir = File(publicDir, FOLDER).apply { mkdirs() }
        val outFile = File(outDir, freeName(file, replace) { File(outDir, it).exists() })
        file.copyTo(outFile, overwrite = true)
        MediaScannerConnection.scanFile(context, arrayOf(outFile.absolutePath), arrayOf(mime), null)
        return Uri.fromFile(outFile)
    }

    private fun saveToTree(context: Context, treeUri: Uri, file: File, replace: Boolean): Uri {
        val tree = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IOException("invalid tree uri")
        val mime = mimeTypeFor(file.extension)
        val name = freeName(file, replace) { tree.findFile(it) != null }
        tree.findFile(name)?.delete()
        val doc = tree.createFile(mime, name)
            ?: throw IOException("createFile failed in tree")
        context.contentResolver.openOutputStream(doc.uri)?.use { out ->
            file.inputStream().use { it.copyTo(out) }
        } ?: throw IOException("openOutputStream failed")
        return doc.uri
    }
}
