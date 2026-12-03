package com.coliving.api.accommodation.application.usecase

import com.coliving.api.accommodation.application.query.ListingContactInfo
import com.coliving.api.accommodation.application.query.ListingContactQuery
import com.coliving.api.accommodation.domain.repository.PropertyRepository
import com.coliving.api.accommodation.domain.repository.PublicationRepository
import com.coliving.api.accommodation.domain.repository.UnitRepository
import java.util.UUID
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class ListingContactQueryService(
    private val unitRepository: UnitRepository,
    private val propertyRepository: PropertyRepository,
    private val publicationRepository: PublicationRepository,
) : ListingContactQuery {

    @Transactional(readOnly = true)
    override fun findListing(unitId: UUID): ListingContactInfo? {
        val unit = unitRepository.findById(unitId) ?: return null
        val property = propertyRepository.findById(unit.propertyId) ?: return null
        val publication = publicationRepository.findByUnit(unit.id) ?: return null
        return ListingContactInfo(
            unitId = unit.id,
            publicationId = publication.id,
            hostId = property.hostId,
            roomTitle = unit.name,
            propertyTitle = property.title ?: "",
            cityName = property.cityName,
        )
    }

    @Transactional(readOnly = true)
    override fun findListings(unitIds: Collection<UUID>): Map<UUID, ListingContactInfo> {
        val units = unitRepository.findByIds(unitIds)
        if (units.isEmpty()) return emptyMap()

        val properties = propertyRepository.findByIds(units.map { it.propertyId }.distinct())
            .associateBy { it.id }
        val publications = publicationRepository.findByUnitIds(units.map { it.id })
            .associateBy { it.unitId }

        return units.mapNotNull { unit ->
            val property = properties[unit.propertyId] ?: return@mapNotNull null
            val publication = publications[unit.id] ?: return@mapNotNull null
            unit.id to ListingContactInfo(
                unitId = unit.id,
                publicationId = publication.id,
                hostId = property.hostId,
                roomTitle = unit.name,
                propertyTitle = property.title ?: "",
                cityName = property.cityName,
            )
        }.toMap()
    }
}
