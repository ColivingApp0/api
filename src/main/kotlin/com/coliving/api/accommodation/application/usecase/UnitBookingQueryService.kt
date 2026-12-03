package com.coliving.api.accommodation.application.usecase

import com.coliving.api.accommodation.application.dto.UnitBookingInfo
import com.coliving.api.accommodation.application.query.UnitBookingQuery
import com.coliving.api.accommodation.domain.model.Property
import com.coliving.api.accommodation.domain.model.Publication
import com.coliving.api.accommodation.domain.model.Unit
import com.coliving.api.accommodation.domain.repository.PropertyPhotoRepository
import com.coliving.api.accommodation.domain.repository.PropertyRepository
import com.coliving.api.accommodation.domain.repository.PublicationRepository
import com.coliving.api.accommodation.domain.repository.UnitPhotoRepository
import com.coliving.api.accommodation.domain.repository.UnitRepository
import java.util.UUID
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * Read-side implementation of [UnitBookingQuery]. Pure projection over the
 * accommodation aggregates; deciding whether a publication admits requests is
 * the booking context's job (RN-03).
 */
@Service
class UnitBookingQueryService(
    private val unitRepository: UnitRepository,
    private val propertyRepository: PropertyRepository,
    private val publicationRepository: PublicationRepository,
    private val unitPhotoRepository: UnitPhotoRepository,
    private val propertyPhotoRepository: PropertyPhotoRepository,
) : UnitBookingQuery {

    @Transactional(readOnly = true)
    override fun getUnitBookingInfo(unitId: UUID): UnitBookingInfo? {
        val unit = unitRepository.findById(unitId) ?: return null
        return toInfo(unit)
    }

    @Transactional(readOnly = true)
    override fun getUnitBookingInfos(unitIds: Collection<UUID>): Map<UUID, UnitBookingInfo> {
        val units = unitRepository.findByIds(unitIds)
        if (units.isEmpty()) return emptyMap()

        val ids = units.map { it.id }
        val publications = publicationRepository.findByUnitIds(ids).associateBy { it.unitId }
        val properties = propertyRepository.findByIds(units.map { it.propertyId }.distinct())
            .associateBy { it.id }
        val unitPhotos = unitPhotoRepository.findByUnitIds(ids).groupBy { it.unitId }
        val propertyPhotos = propertyPhotoRepository.findByPropertyIds(properties.keys)
            .groupBy { it.propertyId }

        return units.mapNotNull { unit ->
            val publication = publications[unit.id] ?: return@mapNotNull null
            val property = properties[unit.propertyId] ?: return@mapNotNull null
            val photoUrl = unitPhotos[unit.id]?.firstOrNull()?.url
                ?: propertyPhotos[property.id]?.firstOrNull()?.url
            unit.id to toInfo(unit, publication, property, photoUrl)
        }.toMap()
    }

    @Transactional
    override fun lockUnitBookingInfo(unitId: UUID): UnitBookingInfo? {
        val unit = unitRepository.findByIdForUpdate(unitId) ?: return null
        return toInfo(unit)
    }

    @Transactional(readOnly = true)
    override fun unitIdsOfHost(hostId: UUID): List<UUID> {
        val properties = propertyRepository.findByHost(hostId)
        if (properties.isEmpty()) return emptyList()
        return unitRepository.findByPropertyIds(properties.map { it.id }).map { it.id }
    }

    @Transactional(readOnly = true)
    override fun isHostOfUnit(unitId: UUID, hostId: UUID): Boolean =
        hostOfUnit(unitId) == hostId

    @Transactional(readOnly = true)
    override fun hostOfUnit(unitId: UUID): UUID? {
        val unit = unitRepository.findById(unitId) ?: return null
        val property = propertyRepository.findById(unit.propertyId) ?: return null
        return property.hostId
    }

    private fun toInfo(unit: Unit): UnitBookingInfo? {
        val publication = publicationRepository.findByUnit(unit.id) ?: return null
        val property = propertyRepository.findById(unit.propertyId) ?: return null
        val photoUrl = unitPhotoRepository.findByUnit(unit.id).firstOrNull()?.url
            ?: propertyPhotoRepository.findByProperty(property.id).firstOrNull()?.url
        return toInfo(unit, publication, property, photoUrl)
    }

    private fun toInfo(
        unit: Unit,
        publication: Publication,
        property: Property,
        photoUrl: String?,
    ): UnitBookingInfo =
        UnitBookingInfo(
            unitId = unit.id,
            propertyId = property.id,
            publicationId = publication.id,
            publicationStatus = publication.status.name,
            unitName = unit.name,
            propertyTitle = property.title ?: "",
            cityName = property.cityName,
            neighborhood = property.neighborhood,
            photoUrl = photoUrl,
            capacity = unit.maxGuests,
            monthlyPrice = unit.monthlyPrice,
            currency = unit.currency,
            priceUnit = unit.priceUnit,
            hostId = property.hostId,
        )
}
