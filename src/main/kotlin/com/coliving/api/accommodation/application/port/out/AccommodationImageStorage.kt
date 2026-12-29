package com.coliving.api.accommodation.application.port.out

import java.util.UUID

/** Discriminator for the folder layout of uploaded accommodation photos. */
enum class AccommodationImageScope(val path: String) {
    PROPERTY("properties"),
    UNIT("units"),
}

/** Binary image returned by [AccommodationImageStorage.load]. */
data class StoredAccommodationImage(
    val contentType: String,
    val bytes: ByteArray,
)

/**
 * Stores the binary content of host-uploaded photographs outside the public
 * web root. Metadata (URL/position) still lives in the existing photo tables.
 */
interface AccommodationImageStorage {
    fun store(
        scope: AccommodationImageScope,
        ownerId: UUID,
        photoId: UUID,
        contentType: String,
        bytes: ByteArray,
    )

    fun load(
        scope: AccommodationImageScope,
        ownerId: UUID,
        photoId: UUID,
    ): StoredAccommodationImage?

    fun delete(
        scope: AccommodationImageScope,
        ownerId: UUID,
        photoId: UUID,
    )
}
