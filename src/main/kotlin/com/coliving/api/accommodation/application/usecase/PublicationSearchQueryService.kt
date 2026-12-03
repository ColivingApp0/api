package com.coliving.api.accommodation.application.usecase

import com.coliving.api.accommodation.application.dto.PublishedListingInfo
import com.coliving.api.accommodation.application.port.out.UnitOccupancyPort
import com.coliving.api.accommodation.application.query.PublicationSearchQuery
import com.coliving.api.accommodation.domain.enums.PublicationStatus
import com.coliving.api.accommodation.domain.repository.PropertyPhotoRepository
import com.coliving.api.accommodation.domain.repository.PropertyRepository
import com.coliving.api.accommodation.domain.repository.PublicationRepository
import com.coliving.api.accommodation.domain.repository.UnitPhotoRepository
import com.coliving.api.accommodation.domain.repository.UnitRepository
import java.util.UUID
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * Read-side implementation of [PublicationSearchQuery]: a pure projection over
 * accommodation aggregates. Filtering and ordering belong to `search`.
 */
@Service
class PublicationSearchQueryService(
    private val publicationRepository: PublicationRepository,
    private val unitRepository: UnitRepository,
    private val propertyRepository: PropertyRepository,
    private val unitPhotoRepository: UnitPhotoRepository,
    private val propertyPhotoRepository: PropertyPhotoRepository,
    private val occupancyPort: UnitOccupancyPort,
) : PublicationSearchQuery {

    @Transactional(readOnly = true)
    override fun findPublishedListings(): List<PublishedListingInfo> {
        val publications = publicationRepository.findAllPublished()
        if (publications.isEmpty()) return emptyList()

        val unitIds = publications.map { it.unitId }
        val units = unitRepository.findByIds(unitIds).associateBy { it.id }
        val propertyIds = units.values.map { it.propertyId }.distinct()
        val properties = propertyRepository.findByIds(propertyIds).associateBy { it.id }
        val unitPhotos = unitPhotoRepository.findByUnitIds(unitIds).groupBy { it.unitId }
        val propertyPhotos = propertyPhotoRepository.findByPropertyIds(propertyIds).groupBy { it.propertyId }
        val occupancy = occupancyPort.occupiedPlacesOf(unitIds)

        return publications.mapNotNull { publication ->
            val unit = units[publication.unitId] ?: return@mapNotNull null
            val property = properties[unit.propertyId] ?: return@mapNotNull null
            if (property.archived) return@mapNotNull null
            val occupied = occupancy[unit.id] ?: 0
            PublishedListingInfo(
                publicationId = publication.id,
                unitId = unit.id,
                propertyId = property.id,
                roomTitle = unit.name,
                propertyTitle = property.title ?: "",
                description = unit.description,
                cityId = property.cityId,
                cityName = property.cityName,
                neighborhood = property.neighborhood,
                monthlyPrice = unit.monthlyPrice,
                currency = unit.currency.name,
                priceUnit = unit.priceUnit.name,
                roomType = unit.roomType.name,
                bathroomType = unit.bathroomType.name,
                airConditioning = unit.airConditioning,
                fan = unit.fan,
                capacity = unit.maxGuests,
                occupiedPlaces = occupied,
                availablePlaces = unit.availablePlaces(occupied),
                photoUrl = unitPhotos[unit.id]?.firstOrNull()?.url,
                propertyPhotoUrl = propertyPhotos[property.id]?.firstOrNull()?.url,
                publishedAt = publication.updatedAt,
                serviceCodes = publication.services,
                accessibilityCodes = unit.accessibilityCodes,
            )
        }
    }

    @Transactional(readOnly = true)
    override fun isPublished(publicationId: UUID): Boolean {
        val publication = publicationRepository.findById(publicationId) ?: return false
        return publication.status == PublicationStatus.PUBLICADA
    }
}
