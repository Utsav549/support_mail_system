package de.thm.mni.backend.storage

import de.thm.mni.backend.attachment.dto.AttachmentDTO
import de.thm.mni.backend.error.ResourceCannotBeModifiedException
import org.slf4j.LoggerFactory
import org.springframework.core.io.Resource
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.web.multipart.MaxUploadSizeExceededException
import org.springframework.web.multipart.MultipartFile
import java.util.Locale

@Service
class FileStorageService(
    private val fileStorageRepository: FileStorageRepository,
) {
    fun validateFiles(files: List<MultipartFile>) {
        files.filterNot { file -> file.isEmpty }.forEach(AttachmentPolicy::validate)
    }

    fun saveFile(file: MultipartFile): AttachmentDTO? {
        validateFiles(listOf(file))

        val attachment = fileStorageRepository.saveFile(file)
        attachment?.let { savedAttachment -> deleteOnRollback(savedAttachment.path) }
        return attachment
    }

    fun saveBytes(
        bytes: ByteArray,
        originalFilename: String,
        contentType: String?,
    ): AttachmentDTO {
        val attachment = fileStorageRepository.saveBytes(bytes, originalFilename, contentType)
        deleteOnRollback(attachment.path)
        return attachment
    }

    fun deleteFile(filename: String?) {
        val objectKey = requireNotNull(filename) { "Filename is null" }

        if (hasTransactionSynchronization()) {
            TransactionSynchronizationManager.registerSynchronization(
                object : TransactionSynchronization {
                    override fun afterCompletion(status: Int) {
                        if (status == TransactionSynchronization.STATUS_COMMITTED) {
                            deleteSafely(objectKey, "after database commit")
                        }
                    }
                },
            )
        } else {
            fileStorageRepository.deleteFile(objectKey)
        }
    }

    fun load(filename: String): Resource = fileStorageRepository.load(filename)

    private fun deleteOnRollback(objectKey: String) {
        if (!hasTransactionSynchronization()) {
            return
        }

        TransactionSynchronizationManager.registerSynchronization(
            object : TransactionSynchronization {
                override fun afterCompletion(status: Int) {
                    if (status == TransactionSynchronization.STATUS_ROLLED_BACK) {
                        deleteSafely(objectKey, "after database rollback")
                    }
                }
            },
        )
    }

    private fun hasTransactionSynchronization(): Boolean =
        TransactionSynchronizationManager.isActualTransactionActive() &&
            TransactionSynchronizationManager.isSynchronizationActive()

    private fun deleteSafely(
        objectKey: String,
        reason: String,
    ) {
        try {
            fileStorageRepository.deleteFile(objectKey)
        } catch (e: Exception) {
            logger.error("Failed to delete attachment object {} {}", objectKey, reason, e)
        }
    }

    private companion object {
        val logger = LoggerFactory.getLogger(FileStorageService::class.java)
    }
}

internal object AttachmentPolicy {
    const val MAX_FILE_SIZE_BYTES = 1_000_000L

    private val allowedImageMimeTypes =
        setOf(
            "image/jpeg",
            "image/png",
            "image/gif",
            "image/webp",
        )
    private val allowedMimeTypes = allowedImageMimeTypes + "application/pdf"

    fun validate(file: MultipartFile) {
        if (file.size > MAX_FILE_SIZE_BYTES) {
            throw MaxUploadSizeExceededException(MAX_FILE_SIZE_BYTES)
        }

        if (normalizeMimeType(file.contentType) !in allowedMimeTypes) {
            throw ResourceCannotBeModifiedException("Unsupported attachment type")
        }
    }

    fun allowedImageMimeType(mimeType: String?): String? =
        normalizeMimeType(mimeType).takeIf { normalized -> normalized in allowedImageMimeTypes }

    private fun normalizeMimeType(mimeType: String?): String? =
        mimeType
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?.takeIf { normalized -> normalized.isNotEmpty() }
}
