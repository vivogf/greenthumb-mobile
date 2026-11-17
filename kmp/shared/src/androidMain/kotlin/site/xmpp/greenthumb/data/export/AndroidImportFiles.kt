package site.xmpp.greenthumb.data.export

import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import site.xmpp.greenthumb.core.platform.AppActivityHolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.CRC32
import java.util.zip.ZipFile
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume

/** Подкаталог кэша для копии выбранного архива импорта. */
private const val IMPORT_DIR = "gt-import"

private val importDirLock = Any()

/** Каталог уже очищен в этом процессе: стартовой очисткой или открытием нового файла. */
private var importDirCleared = false

private var importRequestCounter = 0

private var importFileCounter = 0

/**
 * Любой документ: провайдеры (Drive, мессенджеры) часто отдают zip как application/octet-stream, и фильтр
 * по типу спрятал бы настоящий экспорт. Что выбранный файл — экспорт, проверяет содержимое, а не тип.
 */
private val DOCUMENT_TYPES = arrayOf("*/*")

/**
 * Удаляет копию архива прошлого процесса (процесс умер посреди импорта). Зовётся на старте из фонового
 * потока; если импорт этого процесса уже открыл файл, каталог он очистил сам и трогать его нельзя.
 */
public fun deleteStaleImports(context: Context) {
    synchronized(importDirLock) {
        if (!importDirCleared) {
            File(context.cacheDir, IMPORT_DIR).deleteRecursively()
            importDirCleared = true
        }
    }
}

/**
 * SAF OpenDocument (без разрешений на хранилище) и чтение архива через java.util.zip. Выбранный документ
 * копируется в `cacheDir/gt-import`: ZipFile нужен файл с произвольным доступом; копия удаляется при
 * закрытии экрана импорта, а после смерти процесса — на следующем старте.
 */
public class AndroidImportFiles(context: Context) : ImportFiles {
    private val appContext = context.applicationContext
    private val directory get() = File(appContext.cacheDir, IMPORT_DIR)

    override suspend fun pick(): ImportDocument? {
        val activity = AppActivityHolder.activity ?: return null
        return openDocument(activity)?.let { ImportDocument(it.toString()) }
    }

    override suspend fun open(document: ImportDocument): ImportFile = withContext(Dispatchers.IO) {
        val copy = synchronized(importDirLock) {
            // Один файл за раз: копия прошлого импорта уже не нужна.
            directory.deleteRecursively()
            importDirCleared = true
            directory.mkdirs()
            File(directory, "import-${importFileCounter++}.zip")
        }
        try {
            val input = appContext.contentResolver.openInputStream(Uri.parse(document.uri))
                ?: throw ImportFileException(ImportFileProblem.Unreadable)
            input.use { source -> copy.outputStream().use { target -> copyCancellable(source, target) } }
            val header = copy.inputStream().use { stream -> ByteArray(4).let { it.copyOf(stream.read(it).coerceAtLeast(0)) } }
            requireZipHeader(header)
            val zip = try {
                ZipFile(copy)
            } catch (notZip: IOException) {
                throw ImportFileException(ImportFileProblem.NotZip)
            }
            ZipImportFile(zip, copy)
        } catch (problem: ImportFileException) {
            copy.delete()
            throw problem
        } catch (cancellation: CancellationException) {
            copy.delete()
            throw cancellation
        } catch (failure: Exception) {
            // Нет доступа к документу, ошибка ввода-вывода, документ исчез.
            copy.delete()
            throw ImportFileException(ImportFileProblem.Unreadable)
        }
    }

    private suspend fun copyCancellable(source: InputStream, target: java.io.OutputStream) {
        val buffer = ByteArray(64 * 1024)
        while (true) {
            coroutineContext.ensureActive()
            val read = source.read(buffer)
            if (read < 0) return
            target.write(buffer, 0, read)
        }
    }

    private suspend fun openDocument(activity: ComponentActivity): Uri? =
        suspendCancellableCoroutine { continuation ->
            val key = "gt-import-open-${importRequestCounter++}"
            lateinit var launcher: ActivityResultLauncher<Array<String>>
            launcher = activity.activityResultRegistry.register(key, ActivityResultContracts.OpenDocument()) { uri ->
                launcher.unregister()
                if (continuation.isActive) continuation.resume(uri)
            }
            continuation.invokeOnCancellation { launcher.unregister() }
            if (continuation.isActive) launcher.launch(DOCUMENT_TYPES)
        }

    private class ZipImportFile(private val zip: ZipFile, private val copy: File) : ImportFile {
        override val names: Set<String> =
            zip.entries().asSequence().filterNot { it.isDirectory }.map { it.name }.toSet()

        override suspend fun read(name: String, maxBytes: Int): ByteArray? = withContext(Dispatchers.IO) {
            val entry = zip.getEntry(name) ?: throw ImportFileException(ImportFileProblem.MissingPhoto)
            try {
                zip.getInputStream(entry).use { readAtMost(it, maxBytes) }?.also { bytes ->
                    // ZipFile.getInputStream контрольную сумму не сверяет: испорченные байты иначе ушли бы на сервер.
                    if (entry.crc >= 0 && CRC32().apply { update(bytes) }.value != entry.crc) {
                        throw ImportFileException(ImportFileProblem.Damaged)
                    }
                }
            } catch (broken: IOException) {
                throw ImportFileException(ImportFileProblem.Damaged)
            }
        }

        override fun close() {
            runCatching { zip.close() }
            copy.delete()
        }

        /** Размер в заголовке записи может лгать: читаем не больше [maxBytes] + 1 байта. */
        private fun readAtMost(stream: InputStream, maxBytes: Int): ByteArray? {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) return out.toByteArray()
                out.write(buffer, 0, read)
                if (out.size() > maxBytes) return null
            }
        }
    }
}
