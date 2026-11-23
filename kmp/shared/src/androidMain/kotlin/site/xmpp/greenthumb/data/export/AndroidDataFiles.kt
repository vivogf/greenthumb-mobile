package site.xmpp.greenthumb.data.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import site.xmpp.greenthumb.core.platform.AppActivityHolder
import site.xmpp.greenthumb.core.platform.awaitActivityResult
import site.xmpp.greenthumb.core.platform.newActivityResultKey
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Подкаталог кэша для архивов экспорта; FileProvider открывает только его (res/xml/file_paths.xml). */
private const val EXPORT_DIR = "gt-export"

private val exportDirLock = Any()

/** Каталог уже очищен в этом процессе: стартовой очисткой или началом нового экспорта. */
private var exportDirCleared = false

/**
 * Удаляет архивы прошлых запусков: недописанный (процесс умер посреди экспорта) и уже отданный.
 * Зовётся на старте процесса из фонового потока. Если новый экспорт успел начаться раньше, он уже
 * очистил каталог сам, и его свежий архив трогать нельзя.
 */
public fun deleteStaleExports(context: Context) {
    synchronized(exportDirLock) {
        if (!exportDirCleared) {
            File(context.cacheDir, EXPORT_DIR).deleteRecursively()
            exportDirCleared = true
        }
    }
}

/** Архив в `cacheDir/gt-export` (java.util.zip), «Поделиться» и SAF CreateDocument. */
public class AndroidDataFiles(context: Context) : DataFiles {
    private val appContext = context.applicationContext
    private val directory get() = File(appContext.cacheDir, EXPORT_DIR)

    override fun newArchive(fileName: String): ExportArchive = synchronized(exportDirLock) {
        // Один архив за раз: прошлый файл уже отдан или брошен, держать его в кэше незачем.
        directory.deleteRecursively()
        exportDirCleared = true
        directory.mkdirs()
        ZipArchive(File(directory, fileName))
    }

    override suspend fun share(file: ExportedFile): Unit = withContext(Dispatchers.Main.immediate) {
        val activity = AppActivityHolder.activity ?: throw IllegalStateException("no activity to share from")
        val uri = FileProvider.getUriForFile(activity, activity.packageName + ".fileprovider", File(file.path))
        val send = Intent(Intent.ACTION_SEND).apply {
            type = ZIP_TYPE
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(file.fileName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        activity.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    override suspend fun save(file: ExportedFile): SaveOutcome {
        if (AppActivityHolder.activity == null) return SaveOutcome.Failed
        // The Activity that opened the dialog may be gone when the answer comes (rotation): the application
        // context writes the document.
        val target = awaitActivityResult(
            key = newActivityResultKey("gt-export-save"),
            contract = ActivityResultContracts.CreateDocument(ZIP_TYPE),
            input = file.fileName,
        ) ?: return SaveOutcome.Cancelled
        return withContext(Dispatchers.IO) {
            val written = try {
                appContext.contentResolver.openOutputStream(target, "w")
                    ?.use { stream -> File(file.path).inputStream().use { it.copyTo(stream) } } != null
            } catch (cancellation: CancellationException) {
                forgetDocument(target)
                throw cancellation
            } catch (failure: Exception) {
                false
            }
            if (written) {
                SaveOutcome.Saved
            } else {
                // Документ уже создан выбором пользователя: пустой или недописанный zip в его папке не оставляем.
                forgetDocument(target)
                SaveOutcome.Failed
            }
        }
    }

    private fun forgetDocument(target: Uri) {
        runCatching { DocumentsContract.deleteDocument(appContext.contentResolver, target) }
    }

    override fun delete(file: ExportedFile) {
        File(file.path).delete()
    }

    private class ZipArchive(private val file: File) : ExportArchive {
        private val zip = ZipOutputStream(FileOutputStream(file).buffered()).apply {
            // Папка есть и в пустом экспорте: формат v1 — manifest.json и photos/ в корне.
            putNextEntry(ZipEntry("photos/"))
            closeEntry()
        }

        override suspend fun putPhoto(file: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
            zip.putNextEntry(ZipEntry(file))
            zip.write(bytes)
            zip.closeEntry()
        }

        override suspend fun finish(manifest: ByteArray): ExportedFile = withContext(Dispatchers.IO) {
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(manifest)
            zip.closeEntry()
            zip.close()
            ExportedFile(path = file.absolutePath, fileName = file.name)
        }

        override fun discard() {
            runCatching { zip.close() }
            file.delete()
        }
    }

    private companion object {
        const val ZIP_TYPE = "application/zip"
    }
}
