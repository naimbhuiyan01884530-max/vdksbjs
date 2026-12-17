package com.example.pdf

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class PdfError {
  AlreadyEncrypted,
  NotEncrypted,
  NotEncryptedUseLock,
  IncorrectPassword,
  InvalidOrCorruptPdf,
  SaveFailed,
}

sealed interface PdfProcessResult {
  data class Success(val tempFile: File) : PdfProcessResult

  data class Failure(val error: PdfError) : PdfProcessResult
}

class PdfProcessor(context: Context) {
  private val appContext: Context = context.applicationContext

  private fun ensureInitialized() {
    if (!PDFBoxResourceLoader.isReady()) {
      PDFBoxResourceLoader.init(appContext)
    }
  }

  suspend fun resolveDisplayName(uri: Uri): String =
    withContext(Dispatchers.IO) {
      var resolvedName: String? = null
      appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
          val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          if (index >= 0) {
            resolvedName = cursor.getString(index)
          }
        }
      }
      val fallback = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
      (resolvedName ?: fallback ?: "document.pdf").trim()
    }

  fun buildSuggestedOutputName(originalName: String, suffix: String): String {
    val cleanName = originalName.trim().ifBlank { "document.pdf" }
    val baseName =
      if (cleanName.endsWith(".pdf", ignoreCase = true)) {
        cleanName.dropLast(4)
      } else {
        cleanName
      }.ifBlank { "document" }
    return "${baseName}_${suffix}.pdf"
  }

  suspend fun prepareLockedPdf(sourceUri: Uri, password: String): PdfProcessResult =
    withContext(Dispatchers.IO) {
      ensureInitialized()
      val inputStream =
        appContext.contentResolver.openInputStream(sourceUri)
          ?: return@withContext PdfProcessResult.Failure(PdfError.InvalidOrCorruptPdf)

      inputStream.use { stream ->
        lockPdfStream(stream, password, appContext.cacheDir)
      }
    }

  suspend fun prepareUnlockedPdf(sourceUri: Uri, currentPassword: String): PdfProcessResult =
    withContext(Dispatchers.IO) {
      ensureInitialized()
      val inputStream =
        appContext.contentResolver.openInputStream(sourceUri)
          ?: return@withContext PdfProcessResult.Failure(PdfError.InvalidOrCorruptPdf)

      inputStream.use { stream ->
        unlockPdfStream(stream, currentPassword, appContext.cacheDir)
      }
    }

  suspend fun prepareChangedPasswordPdf(
    sourceUri: Uri,
    currentPassword: String,
    newPassword: String,
  ): PdfProcessResult =
    withContext(Dispatchers.IO) {
      ensureInitialized()
      val inputStream =
        appContext.contentResolver.openInputStream(sourceUri)
          ?: return@withContext PdfProcessResult.Failure(PdfError.InvalidOrCorruptPdf)

      inputStream.use { stream ->
        changePasswordPdfStream(stream, currentPassword, newPassword, appContext.cacheDir)
      }
    }

  suspend fun writeTempFileToDestination(tempFile: File, destinationUri: Uri): Boolean =
    withContext(Dispatchers.IO) {
      try {
        val outputStream = appContext.contentResolver.openOutputStream(destinationUri) ?: return@withContext false
        outputStream.use { out ->
          copyFileToStream(tempFile, out)
        }
        true
      } catch (_: Exception) {
        false
      } finally {
        tempFile.delete()
      }
    }

  internal fun lockPdfStream(inputStream: InputStream, password: String, tempDir: File): PdfProcessResult {
    var tempFile: File? = null
    return try {
      PDDocument.load(inputStream).use { document ->
        if (document.isEncrypted) {
          return PdfProcessResult.Failure(PdfError.AlreadyEncrypted)
        }
        val policy = createAes256Policy(password)
        document.protect(policy)

        val outFile = File.createTempFile("pdf_locked_", ".pdf", tempDir)
        tempFile = outFile
        outFile.outputStream().use { out ->
          document.save(out)
        }
        PdfProcessResult.Success(outFile)
      }
    } catch (_: InvalidPasswordException) {
      tempFile?.delete()
      PdfProcessResult.Failure(PdfError.AlreadyEncrypted)
    } catch (_: Exception) {
      tempFile?.delete()
      PdfProcessResult.Failure(PdfError.InvalidOrCorruptPdf)
    }
  }

  internal fun unlockPdfStream(inputStream: InputStream, currentPassword: String, tempDir: File): PdfProcessResult {
    var tempFile: File? = null
    return try {
      PDDocument.load(inputStream, currentPassword).use { document ->
        if (!document.isEncrypted) {
          return PdfProcessResult.Failure(PdfError.NotEncrypted)
        }
        document.isAllSecurityToBeRemoved = true

        val outFile = File.createTempFile("pdf_unlocked_", ".pdf", tempDir)
        tempFile = outFile
        outFile.outputStream().use { out ->
          document.save(out)
        }
        PdfProcessResult.Success(outFile)
      }
    } catch (_: InvalidPasswordException) {
      tempFile?.delete()
      PdfProcessResult.Failure(PdfError.IncorrectPassword)
    } catch (_: Exception) {
      tempFile?.delete()
      PdfProcessResult.Failure(PdfError.InvalidOrCorruptPdf)
    }
  }

  internal fun changePasswordPdfStream(
    inputStream: InputStream,
    currentPassword: String,
    newPassword: String,
    tempDir: File,
  ): PdfProcessResult {
    var tempFile: File? = null
    return try {
      val decryptedBytes =
        PDDocument.load(inputStream, currentPassword).use { document ->
          if (!document.isEncrypted) {
            return PdfProcessResult.Failure(PdfError.NotEncryptedUseLock)
          }
          document.isAllSecurityToBeRemoved = true
          ByteArrayOutputStream().use { buffer ->
            document.save(buffer)
            buffer.toByteArray()
          }
        }

      PDDocument.load(decryptedBytes).use { cleanDoc ->
        cleanDoc.protect(createAes256Policy(newPassword))
        val outFile = File.createTempFile("pdf_updated_", ".pdf", tempDir)
        tempFile = outFile
        outFile.outputStream().use { out ->
          cleanDoc.save(out)
        }
        PdfProcessResult.Success(outFile)
      }
    } catch (_: InvalidPasswordException) {
      tempFile?.delete()
      PdfProcessResult.Failure(PdfError.IncorrectPassword)
    } catch (_: Exception) {
      tempFile?.delete()
      PdfProcessResult.Failure(PdfError.InvalidOrCorruptPdf)
    }
  }

  private fun createAes256Policy(password: String): StandardProtectionPolicy {
    val permissions = AccessPermission()
    return StandardProtectionPolicy(password, password, permissions).apply {
      encryptionKeyLength = 256
      isPreferAES = true
    }
  }

  private fun copyFileToStream(source: File, out: OutputStream) {
    source.inputStream().use { input ->
      input.copyTo(out)
      out.flush()
    }
  }
}
