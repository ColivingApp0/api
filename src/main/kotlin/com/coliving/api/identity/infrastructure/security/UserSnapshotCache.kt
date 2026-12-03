package com.coliving.api.identity.infrastructure.security

import com.coliving.api.identity.domain.model.User
import com.coliving.api.identity.domain.repository.UserRepository
import com.github.benmanes.caffeine.cache.Caffeine
import java.time.Duration
import java.util.UUID
import org.springframework.stereotype.Component

/**
 * Short-lived cache of the authenticated user snapshot.
 *
 * The bearer filter needs the user and its roles on every request; without this
 * cache each call pays two extra queries (user row + role rows). A 15-second TTL
 * keeps role/status changes effectively immediate while removing the repeated
 * reads from the hot path.
 */
@Component
class UserSnapshotCache(
    private val userRepository: UserRepository,
) {

    private val cache = Caffeine.newBuilder()
        .maximumSize(10_000)
        .expireAfterWrite(Duration.ofSeconds(15))
        .build<UUID, User>()

    fun findById(id: UUID): User? =
        cache.getIfPresent(id) ?: userRepository.findById(id)?.also { cache.put(id, it) }

    fun evict(id: UUID) {
        cache.invalidate(id)
    }
}
