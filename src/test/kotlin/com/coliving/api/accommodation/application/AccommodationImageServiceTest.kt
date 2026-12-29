package com.coliving.api.accommodation.application

import com.coliving.api.accommodation.application.port.out.AccommodationImageScope
import com.coliving.api.accommodation.application.usecase.AccommodationImageService
import com.coliving.api.accommodation.infrastructure.storage.LocalAccommodationImageStorage
import com.coliving.api.shared.error.InvalidArgumentException
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import javax.imageio.ImageIO
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccommodationImageServiceTest {

    @TempDir
    lateinit var tempDir: Path

    private fun imageBytes(format: String, width: Int = 8, height: Int = 8): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val graphics = image.createGraphics()
        graphics.color = Color(0x33, 0x99, 0x66)
        graphics.fillRect(0, 0, width, height)
        graphics.dispose()
        val output = ByteArrayOutputStream()
        assertTrue(ImageIO.write(image, format, output))
        return output.toByteArray()
    }

    @Test
    fun `validate detects real formats and ignores the declared type`() {
        val service = AccommodationImageService(LocalAccommodationImageStorage(tempDir.toString()))
        assertEquals("image/png", service.validate(imageBytes("png")))
        assertEquals("image/jpeg", service.validate(imageBytes("jpg")))
        assertEquals("image/gif", service.validate(imageBytes("gif")))
    }

    @Test
    fun `validate rejects empty, non-image and oversized payloads`() {
        val service = AccommodationImageService(LocalAccommodationImageStorage(tempDir.toString()))
        assertFailsWith<InvalidArgumentException> { service.validate(ByteArray(0)) }
        assertFailsWith<InvalidArgumentException> { service.validate("not an image".toByteArray()) }
        val oversized = ByteArray(AccommodationImageService.MAX_IMAGE_SIZE_BYTES + 1) { 1 }
        assertFailsWith<InvalidArgumentException> { service.validate(oversized) }
    }

    @Test
    fun `local storage writes under scope and owner, loads and deletes the image`() {
        val service = AccommodationImageService(LocalAccommodationImageStorage(tempDir.toString()))
        val ownerId = UUID.randomUUID()
        val photoId = UUID.randomUUID()
        val bytes = imageBytes("png")

        service.store(AccommodationImageScope.PROPERTY, ownerId, photoId, "image/png", bytes)

        assertTrue(Files.exists(tempDir.resolve("properties/$ownerId/$photoId.png")))
        val loaded = service.load(AccommodationImageScope.PROPERTY, ownerId, photoId)
        assertNotNull(loaded)
        assertEquals("image/png", loaded.contentType)
        assertTrue(bytes.contentEquals(loaded.bytes))
        assertNull(service.load(AccommodationImageScope.UNIT, ownerId, photoId))

        service.delete(AccommodationImageScope.PROPERTY, ownerId, photoId)
        assertNull(service.load(AccommodationImageScope.PROPERTY, ownerId, photoId))
        assertTrue(Files.notExists(tempDir.resolve("properties/$ownerId")))
    }
}
