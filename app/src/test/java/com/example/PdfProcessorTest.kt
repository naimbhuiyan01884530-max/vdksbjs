package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.pdf.PdfError
import com.example.pdf.PdfProcessResult
import com.example.pdf.PdfProcessor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PdfProcessorTest {
  private lateinit var context: Context
  private lateinit var processor: PdfProcessor

  @Before
  fun setup() {
    context = ApplicationProvider.getApplicationContext()
    PDFBoxResourceLoader.init(context)
    processor = PdfProcessor(context)
  }

  private fun createSamplePdfBytes(): ByteArray {
    return PDDocument().use { doc ->
      doc.addPage(PDPage())
      ByteArrayOutputStream().use { out ->
        doc.save(out)
        out.toByteArray()
      }
    }
  }

  @Test
  fun `suggested output names strip pdf extension cleanly`() {
    assertEquals("contract_locked.pdf", processor.buildSuggestedOutputName("contract.pdf", "locked"))
    assertEquals("Report_unlocked.pdf", processor.buildSuggestedOutputName("Report.PDF", "unlocked"))
    assertEquals("notes_updated.pdf", processor.buildSuggestedOutputName("notes", "updated"))
  }

  @Test
  fun `lock pdf encrypts with AES-256 and rejects already encrypted pdf`() {
    val plainBytes = createSamplePdfBytes()
    val lockResult =
      processor.lockPdfStream(
        inputStream = ByteArrayInputStream(plainBytes),
        password = "Secret123!",
        tempDir = context.cacheDir,
      )
    assertTrue(lockResult is PdfProcessResult.Success)
    val lockedFile: File = (lockResult as PdfProcessResult.Success).tempFile
    try {
      val lockedBytes = lockedFile.readBytes()

      PDDocument.load(ByteArrayInputStream(lockedBytes), "Secret123!").use { doc ->
        assertTrue(doc.isEncrypted)
        assertEquals(256, doc.encryption.length)
      }

      var wrongRejected = false
      try {
        PDDocument.load(ByteArrayInputStream(lockedBytes), "WrongPass").close()
      } catch (_: InvalidPasswordException) {
        wrongRejected = true
      }
      assertTrue(wrongRejected)

      val secondLock =
        processor.lockPdfStream(
          inputStream = ByteArrayInputStream(lockedBytes),
          password = "AnotherPassword",
          tempDir = context.cacheDir,
        )
      assertEquals(PdfProcessResult.Failure(PdfError.AlreadyEncrypted), secondLock)
    } finally {
      lockedFile.delete()
    }
  }

  @Test
  fun `unlock pdf removes encryption and rejects wrong password or plain pdf`() {
    val plainBytes = createSamplePdfBytes()

    val plainUnlock =
      processor.unlockPdfStream(
        inputStream = ByteArrayInputStream(plainBytes),
        currentPassword = "any",
        tempDir = context.cacheDir,
      )
    assertEquals(PdfProcessResult.Failure(PdfError.NotEncrypted), plainUnlock)

    val lockedFile =
      (processor.lockPdfStream(ByteArrayInputStream(plainBytes), "MyPass#1", context.cacheDir)
          as PdfProcessResult.Success)
        .tempFile
    try {
      val lockedBytes = lockedFile.readBytes()

      val wrongUnlock =
        processor.unlockPdfStream(
          inputStream = ByteArrayInputStream(lockedBytes),
          currentPassword = "BadPassword",
          tempDir = context.cacheDir,
        )
      assertEquals(PdfProcessResult.Failure(PdfError.IncorrectPassword), wrongUnlock)

      val unlockResult =
        processor.unlockPdfStream(
          inputStream = ByteArrayInputStream(lockedBytes),
          currentPassword = "MyPass#1",
          tempDir = context.cacheDir,
        )
      assertTrue(unlockResult is PdfProcessResult.Success)
      val unlockedFile = (unlockResult as PdfProcessResult.Success).tempFile
      try {
        PDDocument.load(unlockedFile).use { doc ->
          assertFalse(doc.isEncrypted)
        }
      } finally {
        unlockedFile.delete()
      }
    } finally {
      lockedFile.delete()
    }
  }

  @Test
  fun `change password re-encrypts with new AES-256 password`() {
    val plainBytes = createSamplePdfBytes()
    val lockedFile =
      (processor.lockPdfStream(ByteArrayInputStream(plainBytes), "OldPass123", context.cacheDir)
          as PdfProcessResult.Success)
        .tempFile
    try {
      val lockedBytes = lockedFile.readBytes()

      val wrongChange =
        processor.changePasswordPdfStream(
          inputStream = ByteArrayInputStream(lockedBytes),
          currentPassword = "WrongOld",
          newPassword = "NewPass456",
          tempDir = context.cacheDir,
        )
      assertEquals(PdfProcessResult.Failure(PdfError.IncorrectPassword), wrongChange)

      val changeResult =
        processor.changePasswordPdfStream(
          inputStream = ByteArrayInputStream(lockedBytes),
          currentPassword = "OldPass123",
          newPassword = "NewPass456",
          tempDir = context.cacheDir,
        )
      assertTrue(changeResult is PdfProcessResult.Success)
      val updatedFile = (changeResult as PdfProcessResult.Success).tempFile
      try {
        val updatedBytes = updatedFile.readBytes()

        var oldRejected = false
        try {
          PDDocument.load(ByteArrayInputStream(updatedBytes), "OldPass123").close()
        } catch (_: InvalidPasswordException) {
          oldRejected = true
        }
        assertTrue(oldRejected)

        PDDocument.load(ByteArrayInputStream(updatedBytes), "NewPass456").use { doc ->
          assertTrue(doc.isEncrypted)
          assertEquals(256, doc.encryption.length)
        }
      } finally {
        updatedFile.delete()
      }
    } finally {
      lockedFile.delete()
    }
  }
}
