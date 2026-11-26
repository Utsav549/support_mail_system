package de.thm.mni.backend.storage

import de.thm.mni.backend.attachment.dto.AttachmentDTO
import de.thm.mni.backend.error.ResourceNotFoundException
import jakarta.annotation.PostConstruct
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.core.io.ByteArrayResource
import org.springframework.core.io.Resource
import org.springframework.stereotype.Repository
import org.springframework.web.multipart.MultipartFile
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider
import software.amazon.awssdk.core.ResponseBytes
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.CreateBucketRequest
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest
import software.amazon.awssdk.services.s3.model.GetObjectRequest
import software.amazon.awssdk.services.s3.model.HeadBucketRequest
import software.amazon.awssdk.services.s3.model.NoSuchBucketException
import software.amazon.awssdk.services.s3.model.PutObjectRequest
import software.amazon.awssdk.services.s3.model.S3Exception
import java.net.URI
import java.util.UUID

@Repository
class FileStorageRepository(
    @Value("\${s3.endpoint}") private val endpoint: String,
    @Value("\${s3.access-key}") private val accessKey: String,
    @Value("\${s3.secret-key}") private val secretKey: String,
    @Value("\${s3.bucket}") private val bucket: String,
    @Value("\${s3.region:us-east-1}") private val region: String,
) {
    private lateinit var s3Client: S3Client
    private val bucketInitializationLock = Any()

    @Volatile
    private var bucketReady = false

    @PostConstruct
    fun init() {
        s3Client =
            S3Client
                .builder()
                .endpointOverride(URI.create(endpoint))
                .credentialsProvider(
                    StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(accessKey, secretKey),
                    ),
                ).region(Region.of(region))
                .forcePathStyle(true)
                .build()

        try {
            ensureBucketReady()
        } catch (e: Exception) {
            logger.warn(
                "SeaweedFS bucket could not be initialized during startup; storage operations will retry: {}",
                e.message,
            )
        }
    }

    fun saveFile(file: MultipartFile): AttachmentDTO? {
        if (file.isEmpty) {
            return null
        }

        val originalFilename = file.originalFilename ?: "attachment"
        val objectKey = generateObjectKey(originalFilename)

        val putRequest =
            PutObjectRequest
                .builder()
                .bucket(bucket)
                .key(objectKey)
                .contentType(file.contentType)
                .contentLength(file.size)
                .build()

        ensureBucketReady()
        s3Client.putObject(
            putRequest,
            RequestBody.fromInputStream(file.inputStream, file.size),
        )

        return AttachmentDTO(
            size = file.size,
            fileName = originalFilename,
            mimeType = file.contentType,
            path = objectKey,
        )
    }

    fun saveBytes(
        bytes: ByteArray,
        originalFilename: String,
        contentType: String?,
    ): AttachmentDTO {
        val objectKey = generateObjectKey(originalFilename)

        val putRequest =
            PutObjectRequest
                .builder()
                .bucket(bucket)
                .key(objectKey)
                .contentType(contentType)
                .contentLength(bytes.size.toLong())
                .build()

        ensureBucketReady()
        s3Client.putObject(
            putRequest,
            RequestBody.fromBytes(bytes),
        )

        return AttachmentDTO(
            size = bytes.size.toLong(),
            fileName = originalFilename,
            mimeType = contentType,
            path = objectKey,
        )
    }

    fun deleteFile(filename: String) {
        ensureBucketReady()

        val deleteRequest =
            DeleteObjectRequest
                .builder()
                .bucket(bucket)
                .key(filename)
                .build()

        s3Client.deleteObject(deleteRequest)
    }

    fun load(filename: String): Resource {
        ensureBucketReady()

        val getRequest =
            GetObjectRequest
                .builder()
                .bucket(bucket)
                .key(filename)
                .build()

        val responseBytes: ResponseBytes<*> =
            try {
                s3Client.getObjectAsBytes(getRequest)
            } catch (e: S3Exception) {
                if (e.statusCode() == 404) {
                    throw ResourceNotFoundException("Attachment content not found")
                }

                throw e
            }

        return object : ByteArrayResource(responseBytes.asByteArray()) {
            override fun getFilename(): String = filename
        }
    }

    private fun ensureBucketReady() {
        if (bucketReady) {
            return
        }

        synchronized(bucketInitializationLock) {
            if (bucketReady) {
                return
            }

            createBucketIfMissing()
            bucketReady = true
        }
    }

    private fun createBucketIfMissing() {
        try {
            s3Client.headBucket(
                HeadBucketRequest
                    .builder()
                    .bucket(bucket)
                    .build(),
            )
        } catch (e: S3Exception) {
            if (e !is NoSuchBucketException && e.statusCode() != 404) {
                throw e
            }

            s3Client.createBucket(
                CreateBucketRequest
                    .builder()
                    .bucket(bucket)
                    .build(),
            )
        }
    }

    private fun generateObjectKey(originalFilename: String): String {
        val baseName = originalFilename.replace('\\', '/').substringAfterLast('/')
        val extension =
            baseName
                .substringAfterLast('.', missingDelimiterValue = "")
                .takeIf { value -> SAFE_EXTENSION_PATTERN.matches(value) }
                ?.let { value -> ".$value" }
                .orEmpty()

        return UUID.randomUUID().toString() + extension
    }

    private companion object {
        val logger = LoggerFactory.getLogger(FileStorageRepository::class.java)
        val SAFE_EXTENSION_PATTERN = Regex("[A-Za-z0-9]{1,20}")
    }
}
