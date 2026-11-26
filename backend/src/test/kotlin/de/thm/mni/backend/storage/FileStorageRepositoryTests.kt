package de.thm.mni.backend.storage

import de.thm.mni.backend.error.ResourceNotFoundException
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.util.ReflectionTestUtils
import software.amazon.awssdk.core.ResponseBytes
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.CreateBucketRequest
import software.amazon.awssdk.services.s3.model.CreateBucketResponse
import software.amazon.awssdk.services.s3.model.GetObjectRequest
import software.amazon.awssdk.services.s3.model.GetObjectResponse
import software.amazon.awssdk.services.s3.model.HeadBucketRequest
import software.amazon.awssdk.services.s3.model.HeadBucketResponse
import software.amazon.awssdk.services.s3.model.NoSuchBucketException
import software.amazon.awssdk.services.s3.model.NoSuchKeyException
import software.amazon.awssdk.services.s3.model.PutObjectRequest
import software.amazon.awssdk.services.s3.model.PutObjectResponse
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals

class FileStorageRepositoryTests {
    private val s3Client = Mockito.mock(S3Client::class.java)
    private val repository =
        FileStorageRepository(
            endpoint = "http://localhost:8333",
            accessKey = "test-access",
            secretKey = "test-secret",
            bucket = "mail-attachments",
            region = "us-east-1",
        ).also { storageRepository ->
            ReflectionTestUtils.setField(storageRepository, "s3Client", s3Client)
        }

    @Test
    fun `uploads bytes and uses different safe keys for the same original filename`() {
        val bytes = "attachment-content".toByteArray()
        val firstFile = MockMultipartFile("attachments", "../../invoice.pdf", "application/pdf", bytes)
        val secondFile = MockMultipartFile("attachments", "../../invoice.pdf", "application/pdf", bytes)
        Mockito
            .`when`(s3Client.headBucket(Mockito.any(HeadBucketRequest::class.java)))
            .thenReturn(HeadBucketResponse.builder().build())
        Mockito
            .`when`(
                s3Client.putObject(
                    Mockito.any(PutObjectRequest::class.java),
                    Mockito.any(RequestBody::class.java),
                ),
            ).thenReturn(PutObjectResponse.builder().build())

        val first = repository.saveFile(firstFile)!!
        val second = repository.saveFile(secondFile)!!

        assertEquals("../../invoice.pdf", first.fileName)
        assertEquals("application/pdf", first.mimeType)
        assertEquals(bytes.size.toLong(), first.size)
        assertNotEquals(first.path, second.path)
        assertFalse(first.path.contains('/'))
        assertFalse(first.path.contains('\\'))
        assertEquals("pdf", first.path.substringAfterLast('.'))

        val requestCaptor = ArgumentCaptor.forClass(PutObjectRequest::class.java)
        val bodyCaptor = ArgumentCaptor.forClass(RequestBody::class.java)
        Mockito
            .verify(s3Client, Mockito.times(2))
            .putObject(requestCaptor.capture(), bodyCaptor.capture())
        assertEquals(listOf("mail-attachments", "mail-attachments"), requestCaptor.allValues.map { it.bucket() })
        assertContentEquals(
            bytes,
            bodyCaptor
                .allValues
                .first()
                .contentStreamProvider()
                .newStream()
                .use { stream -> stream.readBytes() },
        )
    }

    @Test
    fun `creates missing bucket before upload`() {
        Mockito
            .`when`(s3Client.headBucket(Mockito.any(HeadBucketRequest::class.java)))
            .thenThrow(NoSuchBucketException.builder().statusCode(404).build())
        Mockito
            .`when`(s3Client.createBucket(Mockito.any(CreateBucketRequest::class.java)))
            .thenReturn(CreateBucketResponse.builder().build())
        Mockito
            .`when`(
                s3Client.putObject(
                    Mockito.any(PutObjectRequest::class.java),
                    Mockito.any(RequestBody::class.java),
                ),
            ).thenReturn(PutObjectResponse.builder().build())

        repository.saveBytes("content".toByteArray(), "message.txt", "text/plain")

        val bucketCaptor = ArgumentCaptor.forClass(CreateBucketRequest::class.java)
        Mockito.verify(s3Client).createBucket(bucketCaptor.capture())
        assertEquals("mail-attachments", bucketCaptor.value.bucket())
    }

    @Test
    fun `loads the exact stored bytes`() {
        val bytes = byteArrayOf(1, 2, 3, 4)
        Mockito
            .`when`(s3Client.headBucket(Mockito.any(HeadBucketRequest::class.java)))
            .thenReturn(HeadBucketResponse.builder().build())
        Mockito
            .`when`(s3Client.getObjectAsBytes(Mockito.any(GetObjectRequest::class.java)))
            .thenReturn(
                ResponseBytes.fromByteArray(
                    GetObjectResponse.builder().contentLength(bytes.size.toLong()).build(),
                    bytes,
                ),
            )

        val resource = repository.load("stored-object.bin")

        assertEquals("stored-object.bin", resource.filename)
        assertContentEquals(bytes, resource.inputStream.use { stream -> stream.readBytes() })
    }

    @Test
    fun `missing stored object is reported as not found`() {
        Mockito
            .`when`(s3Client.headBucket(Mockito.any(HeadBucketRequest::class.java)))
            .thenReturn(HeadBucketResponse.builder().build())
        Mockito
            .`when`(s3Client.getObjectAsBytes(Mockito.any(GetObjectRequest::class.java)))
            .thenThrow(NoSuchKeyException.builder().statusCode(404).build())

        assertFailsWith<ResourceNotFoundException> {
            repository.load("missing-object")
        }
    }
}
