package com.coliving.api.messaging.infrastructure.provider

import com.coliving.api.accommodation.application.query.ListingContactQuery
import com.coliving.api.messaging.application.port.out.ListingContact
import com.coliving.api.messaging.application.port.out.ListingContactPort
import java.util.UUID
import org.springframework.stereotype.Component

/** Adapter over accommodation's ListingContactQuery (host of a room). */
@Component
class AccommodationListingContactProvider(
    private val listingContactQuery: ListingContactQuery,
) : ListingContactPort {

    override fun findListing(unitId: UUID): ListingContact? =
        listingContactQuery.findListing(unitId)?.toContact()

    override fun findListings(unitIds: Collection<UUID>): Map<UUID, ListingContact> =
        listingContactQuery.findListings(unitIds).mapValues { (_, info) -> info.toContact() }

    private fun com.coliving.api.accommodation.application.query.ListingContactInfo.toContact() =
        ListingContact(
            unitId = unitId,
            publicationId = publicationId,
            hostId = hostId,
            roomTitle = roomTitle,
            propertyTitle = propertyTitle,
            cityName = cityName,
        )
}
