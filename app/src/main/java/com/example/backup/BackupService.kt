package com.example.backup

import okio.source
import okio.buffer
import android.content.Context
import android.net.Uri
import com.example.viewmodel.HabitsDiary
import com.example.data.AppDatabase
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import java.security.SecureRandom
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

// Credentials travel only in authenticated, password-encrypted exports.
// Permission grants and AI response caches deliberately do not travel.
data class BackupAsset(val name: String, val size: Long, val sha256: String)
data class BackupArchive(
    val format: String, val version: Int, val schema: Int, val createdAt: String,
    val data: BackupData, val photosEnabled: Boolean,
    val assets: Map<String, BackupAsset>, val missingFiles: List<String>,
    val habitsDiary: String = "",
    val mealSets: String = "[]",
    val reminders: String = "",
    val usability: String = "",
    val geminiKey: String = "", val pixabayKey: String = "", val photoAiKey: String = ""
) {
    // Avoid printing credentials or other personal data from preview/restore diagnostics.
    override fun toString() = "BackupArchive(format=$format, version=$version, schema=$schema)"
}
class PreparedBackup internal constructor(
    val archive: BackupArchive,
    val directory: File,
    internal val passwordAuthenticated: Boolean = false,
) {
    val inventory: BackupInventory = BackupInventory.from(archive, passwordAuthenticated)
    fun dispose() { directory.deleteRecursively() }
}

class BackupService internal constructor(
    private val context: Context,
    private val database: AppDatabase,
    private val photoSettings: (Context) -> com.example.viewmodel.RecipePhotoSettings,
) {
    constructor(context: Context, database: AppDatabase) :
        this(context, database, { com.example.viewmodel.RecipePhotoSettings(it) })
    private val adapter = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build().adapter(BackupArchive::class.java)
    val recoveryFile: File get() = File(context.filesDir, "fitmango-before-restore.zip")

    val automaticFile: File get() = File(context.filesDir, "fitmango-automatic.zip")
    suspend fun saveAutomatic(): Int = saveAutomaticWithInventory().missingAssets

    internal suspend fun saveAutomaticWithInventory(): BackupInventory = withContext(Dispatchers.IO) {
        val temp = File(context.filesDir, "fitmango-automatic.tmp")
        try {
            var inventory: BackupInventory? = null
            temp.outputStream().use { writeArchive(it, onWritten = { result -> inventory = result }) }
            require(temp.renameTo(automaticFile)) { "Nie udało się zachować kopii lokalnej." }
            checkNotNull(inventory)
        } finally { temp.delete() }
    }

    suspend fun exportAutomatic(uri: Uri) { exportAutomaticWithInventory(uri) }
    internal suspend fun exportAutomaticWithInventory(uri: Uri): BackupInventory = withContext(Dispatchers.IO) {
        require(automaticFile.isFile && automaticFile.length() > 0L) { "Brak prawidłowej kopii automatycznej." }
        exportKeylessFile(automaticFile, uri)
    }

    /** Read only the bounded manifest of a previously created ZIP and verify the exported length.
     * No second unpack of potentially hundreds of MB of photos just to show the inventory. */
    private fun exportKeylessFile(file: File, uri: Uri): BackupInventory {
        val inventory = java.util.zip.ZipFile(file).use { zip ->
            val entry = zip.getEntry("backup.json") ?: error("Brak danych FITMango w kopii.")
            val manifest = ByteArrayOutputStream()
            zip.getInputStream(entry).use { copyLimited(it, manifest, MAX_MANIFEST.toLong()) }
            val archive = adapter.fromJson(manifest.toString("UTF-8")) ?: error("Nieprawidłowe dane kopii.")
            validate(archive)
            require(archive.geminiKey.isBlank() && archive.pixabayKey.isBlank() && archive.photoAiKey.isBlank()) {
                "Kopia bez hasła zawiera niedozwolone klucze. Utwórz nową kopię."
            }
            BackupInventory.from(archive, encrypted = false)
        }
        val expected = file.length()
        context.contentResolver.openOutputStream(uri, "wt")?.use { output ->
            file.inputStream().buffered().use { input ->
                val copied = input.copyTo(output, 64 * 1024)
                require(copied == expected) { "Niepełny eksport kopii lokalnej." }
            }
            output.flush()
        } ?: error("Nie można zapisać pliku.")
        verifyExportedFile(uri, expected, encrypted = false)
        return inventory
    }

    suspend fun export(uri: Uri, password: String): String = withContext(Dispatchers.IO) {
        require(password.length >= 8) { "Hasło kopii musi mieć co najmniej 8 znaków." }
        val temp = File.createTempFile("fitmango-backup-", ".zip", context.cacheDir)
        try {
            var inventory: BackupInventory? = null
            temp.outputStream().use { writeArchive(it, includeKeys = true, onWritten = { result -> inventory = result }) }
            require(temp.length() > 0L) { "Nie udało się przygotować danych kopii." }
            // Encrypt to disk in a stream. Reading a 200+ MB ZIP and its AES-GCM
            // output into RAM can exhaust the Android heap and leave a 0-byte file.
            val encryptedFile = File.createTempFile("fitmango-encrypted-", ".bin", context.cacheDir)
            try {
                encryptedFile.outputStream().buffered().use { output ->
                    val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
                    val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
                    output.write(MAGIC)
                    output.write(salt)
                    output.write(nonce)
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.ENCRYPT_MODE, derivedKey(password, salt), GCMParameterSpec(128, nonce))
                    javax.crypto.CipherOutputStream(output, cipher).use { encryptedOutput ->
                        temp.inputStream().buffered().use { input -> input.copyTo(encryptedOutput, 64 * 1024) }
                    }
                }
                val expectedSize = encryptedFile.length()
                require(expectedSize > 48L) { "Zaszyfrowana kopia jest pusta." }
                context.contentResolver.openOutputStream(uri, "wt")?.use { output ->
                    encryptedFile.inputStream().buffered().use { input -> input.copyTo(output, 64 * 1024) }
                    output.flush()
                } ?: error("Nie można zapisać pliku w wybranym miejscu.")
                verifyExportedFile(uri, expectedSize, encrypted = true)
            } catch (e: Exception) {
                // Keep the failed file for diagnosis: deleting it can hide the actual error.
                throw IllegalStateException("Nie udało się zapisać pełnej kopii: ${e.message}", e)
            } finally {
                encryptedFile.delete()
            }
            "Kopia szyfrowana zapisana i sprawdzona. Przechowuj ją w bezpiecznym miejscu.\n" +
                checkNotNull(inventory).describe()
        } finally { temp.delete() }
    }

    /** Verify the actual exported bytes even when the document provider reports an unknown size. */
    private fun verifyExportedFile(uri: Uri, expected: Long, encrypted: Boolean) {
        require(expected > 0L) { "Nie można potwierdzić pustej kopii." }
        val reported = context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize }
        if (reported != null && reported >= 0L) {
            require(reported == expected) {
                "Niepełna kopia: zapisano $reported z $expected bajtów."
            }
        }
        val input = context.contentResolver.openInputStream(uri)
            ?: error("Nie można ponownie odczytać zapisanej kopii.")
        input.buffered().use { stream ->
            val header = ByteArray(4)
            var offset = 0
            while (offset < header.size) {
                val read = stream.read(header, offset, header.size - offset)
                require(read > 0) { "Zapisany plik jest pusty lub niepełny." }
                offset += read
            }
            require(header.contentEquals(if (encrypted) MAGIC else byteArrayOf(80, 75, 3, 4))) {
                "Zapisany plik nie ma prawidłowego nagłówka kopii."
            }
            var count = header.size.toLong()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = stream.read(buffer)
                if (n < 0) break
                count += n
                require(count <= expected) { "Zapisany plik ma nieoczekiwany rozmiar." }
            }
            require(count == expected) {
                "Niepełna kopia: odczytano $count z $expected bajtów."
            }
        }
    }

    // Also used before a restore, so the previous data can be recovered locally.
    internal suspend fun writeArchive(output: OutputStream, includeKeys: Boolean = false, downloadRemote: Boolean = true,
        onWritten: ((BackupInventory) -> Unit)? = null): Int {
        var inventory: BackupInventory? = null
        val data = database.backupDao().snapshot()
        val uris = (data.recipes.map { it.imageUrl } + data.documents.map { it.uriString } +
            data.photos.flatMap { listOf(it.frontUri, it.sideUri, it.backUri) })
            .filter { it.startsWith("content://") || it.startsWith("file://") && !it.startsWith("file:///android_asset/") ||
                it.startsWith(context.filesDir.absolutePath + "/") ||
                it.startsWith("https://cdn.pixabay.com/") || it.startsWith("https://pixabay.com/") }
            .distinct()
            .filter { downloadRemote || !it.startsWith("https://") }
        require(uris.size < 20_000) { "Za dużo zdjęć i dokumentów do jednej kopii." }
        val assets = linkedMapOf<String, BackupAsset>()
        val missing = mutableListOf<String>()
        var total = 0L
        ZipOutputStream(output).use { zip ->
            for ((index, source) in uris.withIndex()) {
                val staged = File.createTempFile("backup-asset-", ".bin", context.cacheDir)
                try {
                    try {
                        if (source.startsWith("https://cdn.pixabay.com/") || source.startsWith("https://pixabay.com/")) {
                            // Trusted Pixabay image only; bounded download, no credentials in URL.
                            val bytes = com.example.viewmodel.RecipePhotoService().download(
                                com.example.viewmodel.AutomaticPhoto(source, "", false))
                            val options = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                            require(options.outWidth in 1..4096 && options.outHeight in 1..4096 &&
                                options.outMimeType in listOf("image/jpeg", "image/png", "image/webp"))
                            staged.writeBytes(bytes)
                        } else {
                            val input = if (source.startsWith(context.filesDir.absolutePath + "/")) File(source).inputStream()
                                else if (source.startsWith("file://")) File(Uri.parse(source).path ?: "").inputStream()
                                else context.contentResolver.openInputStream(Uri.parse(source)) ?: error("Niedostępny plik")
                            input.use { stream -> staged.outputStream().use { copyLimited(stream, it, MAX_ASSET) } }
                        }
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { missing.add(source); continue }
                    total += staged.length()
                    require(total <= MAX_TOTAL) { "Zdjęcia i dokumenty przekraczają limit kopii 256 MB." }
                    val name = "assets/$index.bin"
                    assets[source] = BackupAsset(name, staged.length(), digest(staged))
                    zip.putNextEntry(ZipEntry(name))
                    staged.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                } finally { staged.delete() }
            }
            val photoTokens = if (includeKeys) photoSettings(context) else null
            val archive = BackupArchive("FITMango", 1, 9, java.time.Instant.now().toString(), data,
                context.getSharedPreferences("RecipePhotoSettings", Context.MODE_PRIVATE).getBoolean("enabled", true), assets, missing, HabitsDiary.export(context), com.example.viewmodel.MealConvenienceSupport.export(context), com.example.reminders.ReminderSupport.export(context), com.example.viewmodel.UsabilityPreferences.export(context),
                if (includeKeys) com.example.ai.SecureKeyStorage.getKey().orEmpty() else "",
                photoTokens?.token("pixabay").orEmpty(), photoTokens?.token("hf").orEmpty())
            validate(archive)
            val json = adapter.toJson(archive).toByteArray(Charsets.UTF_8)
            require(json.size <= MAX_MANIFEST && total + json.size <= MAX_TOTAL) { "Dane przekraczają limit kopii." }
            zip.putNextEntry(ZipEntry("backup.json")); zip.write(json); zip.closeEntry()
            if (onWritten != null) inventory = BackupInventory.from(archive, encrypted = includeKeys)
        }
        if (onWritten != null) onWritten(checkNotNull(inventory))
        return missing.size
    }

    suspend fun prepare(uri: Uri, password: String = "", progress: (String) -> Unit = {}): PreparedBackup = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, "backup-preview-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            var total = 0L
            val names = mutableSetOf<String>()
            // Stage the archive on disk instead of allocating a 200+ MB ByteArray.
            // For encrypted backups, fully consume the cipher stream so AES-GCM
            // authentication is checked before any restored data is accepted.
            val preparationContext = kotlin.coroutines.coroutineContext
            progress("Otwieranie pliku kopii…")
            val stagedZip = File(directory, "staged-backup.zip")
            var passwordAuthenticated = false
            context.contentResolver.openInputStream(uri)?.buffered()?.use { source ->
                val header = ByteArray(4)
                var offset = 0
                while (offset < header.size) {
                    val count = source.read(header, offset, header.size - offset)
                    if (count < 0) break
                    offset += count
                }
                require(offset == 4) { "Plik kopii jest pusty lub uszkodzony." }
                if (header.contentEquals(MAGIC)) {
                    require(password.isNotEmpty()) { "Podaj hasło zaszyfrowanej kopii." }
                    progress("Odszyfrowywanie i sprawdzanie hasła…")
                    val salt = ByteArray(16)
                    val nonce = ByteArray(12)
                    java.io.DataInputStream(source).apply {
                        readFully(salt)
                        readFully(nonce)
                    }
                    stagedZip.outputStream().buffered().use { output ->
                        progress("Generowanie klucza z hasła…")
                        val key = derivedKey(password, salt).encoded
                        val expected = runCatching { context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) - 32 else null } }.getOrNull()
                        val started = android.os.SystemClock.elapsedRealtime()
                        progress("Odszyfrowywanie: 0 MB…")
                        decryptLegacyStream(source, output, key, nonce) { bytes ->
                            preparationContext[kotlinx.coroutines.Job]?.let { if (!it.isActive) throw kotlinx.coroutines.CancellationException("Anulowano import") }
                            val percent = expected?.takeIf { it > 0 }?.let { (bytes * 100 / it).coerceIn(0, 99) }
                            val seconds = (android.os.SystemClock.elapsedRealtime() - started) / 1000
                            progress("Odszyfrowywanie: ${percent?.let { "$it% • " }.orEmpty()}${bytes / (1024 * 1024)} MB • ${seconds}s")
                        }
                        passwordAuthenticated = true
                        progress("Hasło i integralność potwierdzone…")
                    }
                } else {
                    stagedZip.outputStream().buffered().use { output ->
                        copyLimited(java.io.SequenceInputStream(ByteArrayInputStream(header), source), output, MAX_TOTAL + 1024L)
                    }
                }
            } ?: error("Nie można otworzyć kopii.")
            progress("Rozpakowywanie kopii…")
            val input = stagedZip.inputStream().buffered()
            ZipInputStream(input).use { zip ->
                while (true) {
                    if (preparationContext[kotlinx.coroutines.Job]?.isActive == false) throw kotlinx.coroutines.CancellationException("Anulowano import")
                    val entry = zip.nextEntry ?: break
                    require(!entry.isDirectory && (entry.name == "backup.json" || ASSET_NAME.matches(entry.name))) { "Nieprawidłowa zawartość kopii." }
                    require(names.add(entry.name) && names.size <= 20_000) { "Powtórzone pliki lub zbyt duża kopia." }
                    val file = File(directory, entry.name)
                    file.parentFile?.mkdirs()
                    val limit = if (entry.name == "backup.json") MAX_MANIFEST.toLong() else MAX_ASSET
                    val size = file.outputStream().use { copyLimited(zip, it, minOf(limit, MAX_TOTAL - total)) }
                    total += size
                    zip.closeEntry()
                }
            }
            stagedZip.delete()
            val manifest = File(directory, "backup.json")
            require(manifest.isFile) { "Brak danych FITMango w pliku." }
            progress("Sprawdzanie danych kopii…")
            val archive = try {
                val parsed = manifest.source().buffer().use { adapter.fromJson(it) }
                    ?: error("Nieprawidłowe dane kopii.")
                if (passwordAuthenticated) parsed else parsed.copy(geminiKey = "", pixabayKey = "", photoAiKey = "")
            } finally {
                // Preview reads the manifest in memory; do not keep a second copy in cache.
                manifest.delete()
            }
            validate(archive)
            val declaredNames = archive.assets.values.map { it.name }
            require(declaredNames.distinct().size == declaredNames.size && names == declaredNames.toSet() + "backup.json") { "Niezgodna lista plików w kopii." }
            progress("Sprawdzanie integralności zdjęć i dokumentów…")
            archive.assets.values.forEach { asset ->
                require(ASSET_NAME.matches(asset.name)) { "Nieprawidłowa ścieżka zdjęcia." }
                val file = File(directory, asset.name)
                require(file.isFile && file.length() == asset.size && digest(file) == asset.sha256) { "Kopia jest uszkodzona. Obecne dane pozostają bez zmian." }
            }
            PreparedBackup(archive, directory, passwordAuthenticated)
        } catch (e: OutOfMemoryError) {
            directory.deleteRecursively()
            throw IllegalStateException("Kopia jest zbyt duża dla pamięci telefonu. Dane nie zostały zmienione.", e)
        } catch (e: Exception) {
            directory.deleteRecursively()
            if (generateSequence<Throwable>(e) { it.cause }.any { it is javax.crypto.AEADBadTagException }) {
                throw IllegalArgumentException("Nieprawidłowe hasło lub uszkodzona kopia.", e)
            }
            throw e
        }
    }

    // Call while Health Connect / photo writers are paused by the coordinator.
    suspend fun restore(prepared: PreparedBackup): String = withContext(Dispatchers.IO) {
        validate(prepared.archive)
        val previous = File.createTempFile("previous-data-", ".zip", context.cacheDir)
        val target = File(context.filesDir, "restored-files/${UUID.randomUUID()}")
        var committed = false
        try {
            previous.outputStream().use { writeArchive(it, downloadRemote = false) }
            // Preserve the previous recovery file unless the new one is ready.
            if (!previous.renameTo(recoveryFile)) {
                previous.copyTo(recoveryFile, overwrite = true); previous.delete()
            }
            val replacements = prepared.archive.assets.mapValues { (_, asset) ->
                val from = File(prepared.directory, asset.name)
                require(from.length() == asset.size && digest(from) == asset.sha256) { "Uszkodzony załącznik w kopii." }
                val to = File(target, asset.name).apply { parentFile?.mkdirs() }
                from.copyTo(to)
                Uri.fromFile(to).toString()
            }
            fun restoredUri(source: String): String = replacements[source] ?: when {
                source.startsWith("https://") || source.startsWith("http://") || source.startsWith("file:///android_asset/") -> source
                else -> ""
            }
            val original = prepared.archive.data
            val data = original.copy(
                recipes = original.recipes.map { it.copy(imageUrl = restoredUri(it.imageUrl)) },
                documents = original.documents.map { it.copy(uriString = replacements[it.uriString].orEmpty()) },
                photos = original.photos.map { it.copy(frontUri = restoredUri(it.frontUri), sideUri = restoredUri(it.sideUri), backUri = restoredUri(it.backUri)) },
                health = original.health.map { it.copy(isConnected = false, syncStatusMessage = "Przywrócono kopię. Połącz ponownie z Health Connect.") }
            )
            // A cancellation after COMMIT must not delete attachments referenced by Room.
            withContext(NonCancellable) {
                database.backupDao().restore(data)
                committed = true
                context.getSharedPreferences("RecipePhotoSettings", Context.MODE_PRIVATE).edit()
                    .putBoolean("enabled", prepared.archive.photosEnabled).apply()
                com.example.viewmodel.UsabilityPreferences.restore(context, prepared.archive.usability)
                HabitsDiary.restore(context, prepared.archive.habitsDiary)
                com.example.viewmodel.MealConvenienceSupport.restore(context, prepared.archive.mealSets)
                com.example.reminders.ReminderSupport.save(context, com.example.reminders.ReminderSupport.decode(prepared.archive.reminders))
                if (prepared.passwordAuthenticated) {
                    if (prepared.archive.geminiKey.isNotBlank()) com.example.ai.SecureKeyStorage.saveKey(prepared.archive.geminiKey)
                    photoSettings(context).restoreTokens(prepared.archive.pixabayKey, prepared.archive.photoAiKey)
                }
            }
            "Przywrócono dane z kopii. Lokalna kopia sprzed przywrócenia została zachowana. Health Connect połącz ponownie w Profilu.\n" +
                prepared.inventory.describe()
        } finally {
            previous.delete()
            if (!committed) target.deleteRecursively()
        }
    }

    suspend fun exportRecovery(uri: Uri) { exportRecoveryWithInventory(uri) }
    internal suspend fun exportRecoveryWithInventory(uri: Uri): BackupInventory = withContext(Dispatchers.IO) {
        require(recoveryFile.isFile) { "Brak kopii sprzed przywrócenia." }
        exportKeylessFile(recoveryFile, uri)
    }

    companion object {
        private val MAGIC = byteArrayOf(70, 77, 66, 50)
        private fun derivedKey(password: String, salt: ByteArray): SecretKeySpec {
            val spec = PBEKeySpec(password.toCharArray(), salt, 210_000, 256)
            return try { SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES") }
            finally { spec.clearPassword() }
        }
        private fun encryptArchive(plain: ByteArray, password: String): ByteArray {
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, derivedKey(password, salt), GCMParameterSpec(128, nonce))
            return MAGIC + salt + nonce + cipher.doFinal(plain)
        }
        private fun decryptArchive(bytes: ByteArray, password: String): ByteArray {
            require(password.isNotEmpty()) { "Podaj hasło zaszyfrowanej kopii." }
            require(bytes.size >= 48) { "Uszkodzona kopia." }
            return try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, derivedKey(password, bytes.copyOfRange(4, 20)), GCMParameterSpec(128, bytes.copyOfRange(20, 32)))
                cipher.doFinal(bytes.copyOfRange(32, bytes.size))
            } catch (_: javax.crypto.AEADBadTagException) { error("Nieprawidłowe hasło lub uszkodzona kopia.") }
        }
        // Plaintext is staged only in private cache; never parsed before tag verification.
        internal fun decryptLegacyStream(input: InputStream, output: OutputStream, key: ByteArray, nonce: ByteArray, progress: (Long) -> Unit = {}) {
            val cipher = org.bouncycastle.crypto.modes.GCMBlockCipher(org.bouncycastle.crypto.engines.AESEngine())
            cipher.init(false, org.bouncycastle.crypto.params.AEADParameters(org.bouncycastle.crypto.params.KeyParameter(key), 128, nonce))
            val buffer = ByteArray(64 * 1024)
            val plain = ByteArray(buffer.size + 32)
            var total = 0L
            try {
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    total += n
                    progress(total)
                    require(total <= MAX_TOTAL + 1024L + 16L) { "Plik kopii przekracza dozwolony rozmiar." }
                    val written = cipher.processBytes(buffer, 0, n, plain, 0)
                    output.write(plain, 0, written)
                }
                val written = cipher.doFinal(plain, 0)
                output.write(plain, 0, written)
            } catch (e: org.bouncycastle.crypto.InvalidCipherTextException) {
                throw IllegalArgumentException("Nieprawidłowe hasło lub uszkodzona kopia.", e)
            } finally {
                plain.fill(0)
                key.fill(0)
            }
        }
        private const val MAX_MANIFEST = 16 * 1024 * 1024
        private const val MAX_ASSET = 64L * 1024 * 1024
        private const val MAX_TOTAL = 256L * 1024 * 1024
        private val ASSET_NAME = Regex("assets/[0-9]{1,8}\\.bin")
        private fun digest(file: File): String {
            val hash = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input -> val buffer = ByteArray(8192); while (true) {
                val n = input.read(buffer); if (n < 0) break; hash.update(buffer, 0, n)
            } }
            return hash.digest().joinToString("") { "%02x".format(it) }
        }
        private fun copyLimited(input: InputStream, output: OutputStream, limit: Long): Long {
            var total = 0L; val buffer = ByteArray(8192)
            while (true) { val n = input.read(buffer); if (n < 0) return total
                total += n; require(total <= limit) { "Plik kopii przekracza dozwolony rozmiar." }; output.write(buffer, 0, n)
            }
        }
        internal fun validate(archive: BackupArchive) {
            HabitsDiary.validate(archive.habitsDiary)
            com.example.viewmodel.MealConvenienceSupport.decode(archive.mealSets)
            com.example.viewmodel.UsabilityPreferences.validate(archive.usability)
            com.example.reminders.ReminderSupport.decode(archive.reminders)
            require(archive.format == "FITMango" && archive.version == 1 && archive.schema in 8..9) { "Nieobsługiwana wersja kopii FITMango." }
            java.time.Instant.parse(archive.createdAt)
            val d = archive.data
            fun ids(values: List<Long>) { require(values.size <= 100_000 && values.all { it in 1 until Long.MAX_VALUE } && values.distinct().size == values.size) { "Nieprawidłowe identyfikatory danych." } }
            ids(d.recipes.map { it.id }); ids(d.ingredients.map { it.id }); ids(d.meals.map { it.id })
            d.shopping.forEach { item ->
                if (item.weekStart.isNotBlank()) com.example.viewmodel.ShoppingWeekSupport.requireWeek(item.weekStart)
            }
            ids(d.shopping.map { it.id }); ids(d.weights.map { it.id }); ids(d.measurements.map { it.id })
            ids(d.photos.map { it.id }); ids(d.documents.map { it.id }); ids(d.beverages.map { it.id })
            require(d.profiles.size <= 1 && d.profiles.all { it.id == 1 } && d.health.size <= 1 && d.health.all { it.id == 1 })
            require(d.creatine.size <= 100_000 && d.creatine.map { it.date }.distinct().size == d.creatine.size)
            val recipeIds = d.recipes.map { it.id }.toSet(); val mealIds = d.meals.map { it.id }.toSet()
            require(d.meals.all { it.recipeId == 0L || it.recipeId in recipeIds }) { "Brak przepisu dla posiłku w kopii." }
            require(d.ingredients.all { it.recipeId in recipeIds || it.recipeId < 0 && -it.recipeId in mealIds }) { "Brak przepisu lub posiłku dla składnika." }
            require(d.recipes.all { it.title.isNotBlank() && it.calories >= 0 && it.protein >= 0 && it.carbs >= 0 && it.fat >= 0 })
            require(d.meals.all { it.servings.isFinite() && it.servings > 0 && it.calories >= 0 })
            require(d.ingredients.all { row -> listOf(row.quantity, row.grams, row.caloriesPer100g, row.proteinPer100g, row.carbsPer100g, row.fatPer100g).all { it.isFinite() } })
            require(d.measurements.all { it.weightKg.isFinite() } && d.weights.all { it.weightKg.isFinite() })
            require(d.profiles.all { it.heightCm.isFinite() && it.currentWeightKg.isFinite() })
            require(d.health.all { it.latestWeightKg.isFinite() && it.totalCaloriesBurned.isFinite() && it.activeCaloriesBurned.isFinite() })
        }
    }
}
