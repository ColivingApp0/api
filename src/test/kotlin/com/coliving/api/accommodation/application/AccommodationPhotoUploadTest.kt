package com.coliving.api.accommodation.application

import com.coliving.api.accommodation.application.dto.DeletePhotoCommand
import com.coliving.api.accommodation.application.dto.UploadPhotoFile
import com.coliving.api.accommodation.application.dto.UploadPhotosCommand
import com.coliving.api.accommodation.application.port.out.AccommodationImageScope
import com.coliving.api.accommodation.application.port.out.HostVerificationPort
import com.coliving.api.accommodation.application.port.out.PublicProfileCard
import com.coliving.api.accommodation.application.port.out.PublicProfilePort
import com.coliving.api.accommodation.application.port.out.UnitOccupancyPort
import com.coliving.api.accommodation.application.usecase.AccommodationImageService
import com.coliving.api.accommodation.application.usecase.AccommodationViewAssembler
import com.coliving.api.accommodation.application.usecase.PropertyService
import com.coliving.api.accommodation.application.usecase.UnitService
import com.coliving.api.accommodation.domain.enums.BathroomType
import com.coliving.api.accommodation.domain.enums.PublicationStatus
import com.coliving.api.accommodation.domain.enums.RoomType
import com.coliving.api.accommodation.domain.model.Property
import com.coliving.api.accommodation.domain.model.PropertyPhoto
import com.coliving.api.accommodation.domain.model.Publication
import com.coliving.api.accommodation.domain.model.Unit
import com.coliving.api.accommodation.domain.model.UnitPhoto
import com.coliving.api.accommodation.domain.repository.PropertyPhotoRepository
import com.coliving.api.accommodation.domain.repository.PropertyRepository
import com.coliving.api.accommodation.domain.repository.PublicationRepository
import com.coliving.api.accommodation.domain.repository.UnitPhotoRepository
import com.coliving.api.accommodation.domain.repository.UnitRepository
import com.coliving.api.accommodation.infrastructure.storage.LocalAccommodationImageStorage
import com.coliving.api.shared.error.ForbiddenException
import com.coliving.api.shared.error.InvalidArgumentException
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.nio.file.Path
import java.util.UUID
import javax.imageio.ImageIO
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Verifies the host photo upload slice without Spring: real image bytes are
 * validated and persisted through the local storage and linked to property/room
 * galleries, enforcing ownership and the per-owner limit.
 */
class AccommodationPhotoUploadTest {

    @TempDir
    lateinit var tempDir: Path

    private lateinit var propertyRepository: PhotoTestPropertyRepository
    private lateinit var unitRepository: PhotoTestUnitRepository
    private lateinit var propertyPhotoRepository: InMemoryPropertyPhotoRepository
    private lateinit var unitPhotoRepository: InMemoryUnitPhotoRepository
    private lateinit var imageService: AccommodationImageService
    private lateinit var propertyService: PropertyService
    private lateinit var unitService: UnitService

    private val hostId = UUID.randomUUID()
    private val propertyId = UUID.randomUUID()
    private val unitId = UUID.randomUUID()

    @BeforeEach
    fun setUp() {
        propertyRepository = PhotoTestPropertyRepository()
        unitRepository = PhotoTestUnitRepository()
        propertyPhotoRepository = InMemoryPropertyPhotoRepository()
        unitPhotoRepository = InMemoryUnitPhotoRepository()
        val publicationRepository = PhotoTestPublicationRepository()
        imageService = AccommodationImageService(LocalAccommodationImageStorage(tempDir.toString()))
        val assembler = AccommodationViewAssembler(
            publicationRepository = publicationRepository,
            propertyPhotoRepository = propertyPhotoRepository,
            unitPhotoRepository = unitPhotoRepository,
            occupancyPort = PhotoTestOccupancyPort,
            publicProfilePort = PhotoTestPublicProfilePort,
        )
        propertyRepository.save(
            Property.create(
                id = propertyId,
                hostId = hostId,
                title = "Piso centro",
                description = "Piso luminoso",
                cityId = UUID.randomUUID(),
                cityName = "Madrid",
                neighborhood = "Centro",
                address = "Calle Mayor 1",
                amenities = listOf("WiFi"),
            ),
        )
        unitRepository.save(
            Unit.create(
                id = unitId,
                propertyId = propertyId,
                name = "Habitación 1",
                description = "Exterior",
                maxGuests = 1,
                monthlyPrice = BigDecimal("650.00"),
                roomType = RoomType.INDIVIDUAL,
                bathroomType = BathroomType.PRIVADO,
            ),
        )
        propertyService = PropertyService(
            propertyRepository = propertyRepository,
            unitRepository = unitRepository,
            publicationRepository = publicationRepository,
            propertyPhotoRepository = propertyPhotoRepository,
            occupancyPort = PhotoTestOccupancyPort,
            assembler = assembler,
            imageService = imageService,
        )
        unitService = UnitService(
            unitRepository = unitRepository,
            propertyRepository = propertyRepository,
            publicationRepository = publicationRepository,
            unitPhotoRepository = unitPhotoRepository,
            occupancyPort = PhotoTestOccupancyPort,
            hostVerificationPort = PhotoTestVerifiedHostPort,
            assembler = assembler,
            imageService = imageService,
        )
    }

    private fun imageBytes(format: String = "png"): ByteArray {
        val image = BufferedImage(16, 12, BufferedImage.TYPE_INT_RGB)
        val graphics = image.createGraphics()
        graphics.color = Color(0x11, 0x66, 0xcc)
        graphics.fillRect(0, 0, 16, 12)
        graphics.dispose()
        val output = ByteArrayOutputStream()
        assertTrue(ImageIO.write(image, format, output))
        return output.toByteArray()
    }

    @Test
    fun `host uploads property photos that are stored and publicly readable`() {
        val response = propertyService.uploadPhotos(
            UploadPhotosCommand(
                ownerId = propertyId,
                hostId = hostId,
                files = listOf(UploadPhotoFile(imageBytes("png")), UploadPhotoFile(imageBytes("jpg"))),
            ),
        )

        assertEquals(2, response.photos.size)
        assertTrue(response.photos.all { it.url.startsWith("/api/v1/media/accommodation/properties/$propertyId/") })
        val first = response.photos.first()
        val content = propertyService.photoContent(propertyId, first.id)
        assertNotNull(content)
        assertEquals("image/png", content.contentType)
        assertTrue(imageBytes("png").contentEquals(content.bytes))

        val removed = propertyService.deletePhoto(DeletePhotoCommand(propertyId, first.id, hostId))
        assertEquals(1, removed.photos.size)
        assertNull(propertyService.photoContent(propertyId, first.id))
        assertNull(imageService.load(AccommodationImageScope.PROPERTY, propertyId, first.id))
    }

    @Test
    fun `host uploads a room photo and ownership is enforced`() {
        val response = unitService.uploadPhotos(
            UploadPhotosCommand(
                ownerId = unitId,
                hostId = hostId,
                files = listOf(UploadPhotoFile(imageBytes("png"))),
            ),
        )
        assertEquals(1, response.photos.size)
        val photo = response.photos.single()
        assertTrue(photo.url.startsWith("/api/v1/media/accommodation/units/$unitId/"))
        assertEquals("image/png", unitService.photoContent(unitId, photo.id)?.contentType)

        val otherHost = UUID.randomUUID()
        assertFailsWith<ForbiddenException> {
            propertyService.uploadPhotos(
                UploadPhotosCommand(propertyId, otherHost, listOf(UploadPhotoFile(imageBytes()))),
            )
        }
        assertNull(propertyService.photoContent(propertyId, UUID.randomUUID()))
    }

    @Test
    fun `upload rejects invalid images and more than ten photos without leaving files`() {
        assertFailsWith<InvalidArgumentException> {
            propertyService.uploadPhotos(
                UploadPhotosCommand(propertyId, hostId, listOf(UploadPhotoFile("not-an-image".toByteArray()))),
            )
        }
        assertTrue(propertyPhotoRepository.findByProperty(propertyId).isEmpty())

        val tenPhotos = List(AccommodationImageService.MAX_IMAGES_PER_OWNER) {
            UploadPhotoFile(imageBytes("png"))
        }
        propertyService.uploadPhotos(UploadPhotosCommand(propertyId, hostId, tenPhotos))
        assertEquals(10, propertyPhotoRepository.findByProperty(propertyId).size)
        assertFailsWith<InvalidArgumentException> {
            propertyService.uploadPhotos(
                UploadPhotosCommand(propertyId, hostId, listOf(UploadPhotoFile(imageBytes("png")))),
            )
        }
        assertEquals(10, propertyPhotoRepository.findByProperty(propertyId).size)
    }
}

private class PhotoTestPropertyRepository : PropertyRepository {
    private val store = mutableMapOf<UUID, Property>()
    override fun findById(id: UUID): Property? = store[id]
    override fun findByIds(ids: Collection<UUID>): List<Property> = ids.mapNotNull { store[it] }
    override fun findByHost(hostId: UUID): List<Property> = store.values.filter { it.hostId == hostId }
    override fun save(property: Property) {
        store[property.id] = property
    }
}

private class PhotoTestUnitRepository : UnitRepository {
    private val store = mutableMapOf<UUID, Unit>()
    override fun findById(id: UUID): Unit? = store[id]
    override fun findByIdForUpdate(id: UUID): Unit? = store[id]
    override fun findByIds(ids: Collection<UUID>): List<Unit> = ids.mapNotNull { store[it] }
    override fun findByProperty(propertyId: UUID): List<Unit> = store.values.filter { it.propertyId == propertyId }
    override fun findByPropertyIds(propertyIds: Collection<UUID>): List<Unit> =
        store.values.filter { it.propertyId in propertyIds }

    override fun save(unit: Unit) {
        store[unit.id] = unit
    }
}

private class PhotoTestPublicationRepository : PublicationRepository {
    private val store = mutableMapOf<UUID, Publication>()
    override fun findById(id: UUID): Publication? = store[id]
    override fun findByUnit(unitId: UUID): Publication? = store.values.firstOrNull { it.unitId == unitId }
    override fun findByUnitIds(unitIds: Collection<UUID>): List<Publication> =
        store.values.filter { it.unitId in unitIds }

    override fun findByStatus(status: PublicationStatus): List<Publication> = store.values.filter { it.status == status }
    override fun findAllPublished(): List<Publication> = store.values.filter { it.status == PublicationStatus.PUBLICADA }
    override fun save(publication: Publication) {
        store[publication.id] = publication
    }
}

private class InMemoryPropertyPhotoRepository : PropertyPhotoRepository {
    private val store = linkedMapOf<UUID, PropertyPhoto>()
    override fun findByProperty(propertyId: UUID): List<PropertyPhoto> =
        store.values.filter { it.propertyId == propertyId }.sortedBy { it.position }

    override fun findByPropertyIds(propertyIds: Collection<UUID>): List<PropertyPhoto> =
        store.values.filter { it.propertyId in propertyIds }

    override fun findById(id: UUID): PropertyPhoto? = store[id]
    override fun save(photo: PropertyPhoto) {
        store[photo.id] = photo
    }

    override fun delete(photo: PropertyPhoto) {
        store.remove(photo.id)
    }
}

private class InMemoryUnitPhotoRepository : UnitPhotoRepository {
    private val store = linkedMapOf<UUID, UnitPhoto>()
    override fun findByUnit(unitId: UUID): List<UnitPhoto> =
        store.values.filter { it.unitId == unitId }.sortedBy { it.position }

    override fun findByUnitIds(unitIds: Collection<UUID>): List<UnitPhoto> =
        store.values.filter { it.unitId in unitIds }

    override fun findById(id: UUID): UnitPhoto? = store[id]
    override fun save(photo: UnitPhoto) {
        store[photo.id] = photo
    }

    override fun delete(photo: UnitPhoto) {
        store.remove(photo.id)
    }
}

private object PhotoTestOccupancyPort : UnitOccupancyPort {
    override fun occupiedPlacesOf(unitIds: Collection<UUID>): Map<UUID, Int> = emptyMap()
    override fun residentIdsOf(unitId: UUID): List<UUID> = emptyList()
}

private object PhotoTestPublicProfilePort : PublicProfilePort {
    override fun findPublicProfile(userId: UUID): PublicProfileCard? = null
}

private object PhotoTestVerifiedHostPort : HostVerificationPort {
    override fun isVerifiedHost(userId: UUID): Boolean = true
}
