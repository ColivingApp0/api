package com.coliving.api.accommodation.infrastructure.storage

import com.coliving.api.accommodation.application.port.out.AccommodationImageScope
import com.coliving.api.accommodation.application.port.out.AccommodationImageStorage
import com.coliving.api.accommodation.application.port.out.StoredAccommodationImage
import com.coliving.api.shared.error.InvalidArgumentException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.util.UUID
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component

/**
 * Local-disk implementation of [AccommodationImageStorage]. Files are stored
 * under a configurable directory (mounted on a persistent volume in production)
 * as `<scope>/<ownerId>/<photoId>.<ext>`; the database keeps the public URL of
 * each photo.
 */
@Component
class LocalAccommodationImageStorage(
    @Value("\${accommodation.images.directory:./storage/accommodation-images}")
    directory: String,
) : AccommodationImageStorage {

    private val root: Path = Paths.get(directory).toAbsolutePath().normalize()

    private val extensionByContentType = mapOf(
        "image/jpeg" to "jpg",
        "image/png" to "png",
        "image/gif" to "gif",
    )

    private val contentTypeByExtension = extensionByContentType.entries.associate { (type, ext) -> ext to type }

    override fun store(
        scope: AccommodationImageScope,
        ownerId: UUID,
        photoId: UUID,
        contentType: String,
        bytes: ByteArray,
    ) {
        val extension = extensionByContentType[contentType]
            ?: throw InvalidArgumentException("Tipo de imagen no soportado")
        val ownerDirectory = ownerDirectory(scope, ownerId)
        Files.createDirectories(ownerDirectory)
        val target = ownerDirectory.resolve("$photoId.$extension").normalize()
        check(target.startsWith(root)) { "Invalid accommodation image path" }
        val temporary = Files.createTempFile(ownerDirectory, ".$photoId-", ".tmp")
        try {
            Files.write(temporary, bytes)
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    override fun load(
        scope: AccommodationImageScope,
        ownerId: UUID,
        photoId: UUID,
    ): StoredAccommodationImage? {
        val ownerDirectory = ownerDirectory(scope, ownerId)
        if (!Files.isDirectory(ownerDirectory)) return null
        val file = Files.list(ownerDirectory).use { entries ->
            entries
                .filter { Files.isRegularFile(it) && it.fileName.toString().startsWith("$photoId.") }
                .findFirst()
                .orElse(null)
        } ?: return null
        val extension = file.fileName.toString().substringAfterLast('.', "")
        val contentType = contentTypeByExtension[extension] ?: return null
        return StoredAccommodationImage(contentType = contentType, bytes = Files.readAllBytes(file))
    }

    override fun delete(
        scope: AccommodationImageScope,
        ownerId: UUID,
        photoId: UUID,
    ) {
        val ownerDirectory = ownerDirectory(scope, ownerId)
        if (!Files.isDirectory(ownerDirectory)) return
        val matches = Files.list(ownerDirectory).use { entries ->
            entries
                .filter { Files.isRegularFile(it) && it.fileName.toString().startsWith("$photoId.") }
                .toList()
        }
        matches.forEach { Files.deleteIfExists(it) }
        // Remove the owner folder when its last photo was deleted; ignore a non-empty folder.
        runCatching { Files.deleteIfExists(ownerDirectory) }
    }

    private fun ownerDirectory(scope: AccommodationImageScope, ownerId: UUID): Path {
        val directory = root.resolve(scope.path).resolve(ownerId.toString()).normalize()
        check(directory.startsWith(root)) { "Invalid accommodation image path" }
        return directory
    }
}
