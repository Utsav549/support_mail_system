package de.thm.mni.backend.storage

import de.thm.mni.backend.attachment.dto.AttachmentDTO
import de.thm.mni.backend.error.ResourceCannotBeModifiedException
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.mock.web.MockMultipartFile
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.web.multipart.MaxUploadSizeExceededException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class FileStorageServiceTests {
    private val repository = Mockito.mock(FileStorageRepository::class.java)
    private val service = FileStorageService(repository)

    @AfterEach
    fun clearTransactionState() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization()
        }
        TransactionSynchronizationManager.setActualTransactionActive(false)
    }

    @Test
    fun `allowed JPEG upload is stored`() {
        val file = MockMultipartFile("attachments", "photo.jpg", "image/jpeg", byteArrayOf(1, 2, 3))
        val expected = AttachmentDTO(3, "photo.jpg", "image/jpeg", "stored-photo.jpg")
        Mockito.`when`(repository.saveFile(file)).thenReturn(expected)

        val actual = service.saveFile(file)

        assertEquals(expected, actual)
        Mockito.verify(repository).saveFile(file)
    }

    @Test
    fun `allowed PDF upload is stored`() {
        val file = MockMultipartFile("attachments", "report.pdf", "application/pdf", byteArrayOf(1, 2, 3))
        val expected = AttachmentDTO(3, "report.pdf", "application/pdf", "stored-report.pdf")
        Mockito.`when`(repository.saveFile(file)).thenReturn(expected)

        val actual = service.saveFile(file)

        assertEquals(expected, actual)
        Mockito.verify(repository).saveFile(file)
    }

    @Test
    fun `unsupported upload is rejected before storage`() {
        val file =
            MockMultipartFile(
                "attachments",
                "script.js",
                "application/javascript",
                "alert(1)".toByteArray(),
            )

        assertFailsWith<ResourceCannotBeModifiedException> {
            service.saveFile(file)
        }

        Mockito.verifyNoInteractions(repository)
    }

    @Test
    fun `oversized upload is rejected before storage`() {
        val file =
            MockMultipartFile(
                "attachments",
                "large.jpg",
                "image/jpeg",
                ByteArray(AttachmentPolicy.MAX_FILE_SIZE_BYTES.toInt() + 1),
            )

        assertFailsWith<MaxUploadSizeExceededException> {
            service.saveFile(file)
        }

        Mockito.verifyNoInteractions(repository)
    }

    @Test
    fun `all files are validated before a mixed upload can reach storage`() {
        val allowed = MockMultipartFile("attachments", "photo.jpg", "image/jpeg", byteArrayOf(1, 2, 3))
        val unsupported =
            MockMultipartFile(
                "attachments",
                "script.js",
                "application/javascript",
                "alert(1)".toByteArray(),
            )

        assertFailsWith<ResourceCannotBeModifiedException> {
            service.validateFiles(listOf(allowed, unsupported))
        }

        Mockito.verifyNoInteractions(repository)
    }

    @Test
    fun `uploaded object is removed when database transaction rolls back`() {
        val objectKey = "new-object.pdf"
        val bytes = byteArrayOf(1, 2, 3)
        Mockito
            .`when`(repository.saveBytes(bytes, "report.pdf", "application/pdf"))
            .thenReturn(AttachmentDTO(3, "report.pdf", "application/pdf", objectKey))
        beginTransaction()

        service.saveBytes(bytes, "report.pdf", "application/pdf")

        Mockito.verify(repository, Mockito.never()).deleteFile(objectKey)
        completeTransaction(TransactionSynchronization.STATUS_ROLLED_BACK)
        Mockito.verify(repository).deleteFile(objectKey)
    }

    @Test
    fun `existing object is deleted only after database transaction commits`() {
        val objectKey = "old-object.pdf"
        beginTransaction()

        service.deleteFile(objectKey)

        Mockito.verify(repository, Mockito.never()).deleteFile(objectKey)
        completeTransaction(TransactionSynchronization.STATUS_COMMITTED)
        Mockito.verify(repository).deleteFile(objectKey)
    }

    @Test
    fun `existing object remains when database transaction rolls back`() {
        val objectKey = "retained-object.pdf"
        beginTransaction()

        service.deleteFile(objectKey)
        completeTransaction(TransactionSynchronization.STATUS_ROLLED_BACK)

        Mockito.verify(repository, Mockito.never()).deleteFile(objectKey)
    }

    private fun beginTransaction() {
        TransactionSynchronizationManager.setActualTransactionActive(true)
        TransactionSynchronizationManager.initSynchronization()
    }

    private fun completeTransaction(status: Int) {
        TransactionSynchronizationManager
            .getSynchronizations()
            .forEach { synchronization -> synchronization.afterCompletion(status) }
    }
}
