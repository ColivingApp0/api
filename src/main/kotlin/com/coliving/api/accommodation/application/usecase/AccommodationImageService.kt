package com.coliving.api.accommodation.application.usecase

import com.coliving.api.accommodation.application.port.out.AccommodationImageScope
import com.coliving.api.accommodation.application.port.out.AccommodationImageStorage
import com.coliving.api.accommodation.application.port.out.StoredAccommodationImage
import com.coliving.api.shared.error.InvalidArgumentException
import java.io.ByteArrayInputStream
import java.util.UUID
import javax.imageio.ImageIO
import org.springframework.stereotype.Service

/**
 * Validates host-uploaded room/property photographs and persists their bytes
 * through [AccommodationImageStorage]. The accepted formats are decoded by the
 * JVM image readers — the declared Content-Type from the client is never
 * trusted — and the size/pixel limits protect the small production host.
 */
@Service
class AccommodationImageService(
    private val imageStorage: AccommodationImageStorage,
) {

    /** Validates the real bytes and returns the canonical content type. */
    fun validate(bytes: ByteArray): String {
        if (bytes.isEmpty()) throw InvalidArgumentException("La imagen está vacía")
        if (bytes.size > MAX_IMAGE_SIZE_BYTES) {
            throw InvalidArgumentException("Cada imagen debe pesar como máximo 5 MB")
        }
        val input = ImageIO.createImageInputStream(ByteArrayInputStream(bytes))
            ?: throw InvalidArgumentException("El archivo no es una imagen válida")
        input.use { stream ->
            val readers = ImageIO.getImageReaders(stream)
            if (!readers.hasNext()) {
                throw InvalidArgumentException("Solo se admiten imágenes JPG, PNG o GIF")
            }
            val reader = readers.next()
            try {
                reader.setInput(stream, true, true)
                val width = reader.getWidth(0)
                val height = reader.getHeight(0)
                if (width <= 0 || height <= 0 || width > MAX_IMAGE_DIMENSION || height > MAX_IMAGE_DIMENSION) {
                    throw InvalidArgumentException("Las dimensiones de la imagen no son válidas")
                }
                if (width.toLong() * height.toLong() > MAX_IMAGE_PIXELS) {
                    throw InvalidArgumentException("La imagen supera los 40 megapíxeles")
                }
                return when (reader.formatName.lowercase()) {
                    "jpeg", "jpg" -> "image/jpeg"
                    "png" -> "image/png"
                    "gif" -> "image/gif"
                    else -> throw InvalidArgumentException("Solo se admiten imágenes JPG, PNG o GIF")
                }
            } catch (exception: InvalidArgumentException) {
                throw exception
            } catch (_: Exception) {
                throw InvalidArgumentException("El archivo no es una imagen válida")
            } finally {
                reader.dispose()
            }
        }
    }

    fun store(
        scope: AccommodationImageScope,
        ownerId: UUID,
        photoId: UUID,
        contentType: String,
        bytes: ByteArray,
    ) {
        imageStorage.store(scope, ownerId, photoId, contentType, bytes)
    }

    fun load(
        scope: AccommodationImageScope,
        ownerId: UUID,
        photoId: UUID,
    ): StoredAccommodationImage? = imageStorage.load(scope, ownerId, photoId)

    fun delete(
        scope: AccommodationImageScope,
        ownerId: UUID,
        photoId: UUID,
    ) {
        imageStorage.delete(scope, ownerId, photoId)
    }

    fun mediaUrl(
        scope: AccommodationImageScope,
        ownerId: UUID,
        photoId: UUID,
    ): String = "/api/v1/media/accommodation/${scope.path}/$ownerId/$photoId"

    companion object {
        const val MAX_IMAGES_PER_OWNER = 10
        const val MAX_IMAGE_SIZE_BYTES = 5 * 1024 * 1024
        private const val MAX_IMAGE_DIMENSION = 12_000
        private const val MAX_IMAGE_PIXELS = 40_000_000L
    }
}
