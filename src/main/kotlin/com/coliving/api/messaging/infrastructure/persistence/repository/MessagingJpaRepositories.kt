package com.coliving.api.messaging.infrastructure.persistence.repository

import com.coliving.api.messaging.infrastructure.persistence.entity.ConversationBlockEntity
import com.coliving.api.messaging.infrastructure.persistence.entity.ConversationEntity
import com.coliving.api.messaging.infrastructure.persistence.entity.ConversationReportEntity
import com.coliving.api.messaging.infrastructure.persistence.entity.MessageEntity
import com.coliving.api.messaging.infrastructure.persistence.entity.NotificationEntity
import com.coliving.api.messaging.infrastructure.persistence.entity.PushTokenEntity
import java.time.Instant
import java.util.UUID
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface ConversationJpaRepository : JpaRepository<ConversationEntity, UUID> {

    fun findByReservationId(reservationId: UUID): ConversationEntity?

    fun findByUnitIdAndGuestUserIdAndReservationIdIsNull(
        unitId: UUID,
        guestUserId: UUID,
    ): ConversationEntity?

    /** Threads of a user, whichever side they are on; newest first. */
    fun findByGuestUserIdOrHostUserIdOrderByCreatedAtDesc(
        guestUserId: UUID,
        hostUserId: UUID,
    ): List<ConversationEntity>
}

interface MessageJpaRepository : JpaRepository<MessageEntity, UUID> {

    /** Chronological reading order (RF-050). */
    fun findByConversationIdOrderBySentAtAsc(conversationId: UUID): List<MessageEntity>

    /** Latest message of a thread, for the summary's last-activity mark. */
    fun findFirstByConversationIdOrderBySentAtDesc(conversationId: UUID): MessageEntity?

    fun countByConversationId(conversationId: UUID): Long

    @Query(
        """
        SELECT m.conversationId AS conversationId,
               COUNT(m) AS total,
               MAX(m.sentAt) AS lastSentAt
        FROM MessageEntity m
        WHERE m.conversationId IN :conversationIds
        GROUP BY m.conversationId
        """,
    )
    fun statsByConversationIds(
        @Param("conversationIds") conversationIds: List<UUID>,
    ): List<ConversationMessageStats>
}

interface ConversationMessageStats {
    fun getConversationId(): UUID
    fun getTotal(): Long
    fun getLastSentAt(): Instant?
}

interface NotificationJpaRepository : JpaRepository<NotificationEntity, UUID> {

    /** Inbox of a user, newest first. */
    fun findByUserIdOrderByCreatedAtDesc(userId: UUID): List<NotificationEntity>

    /** Unread notifications of a user, newest first. */
    fun findByUserIdAndReadAtIsNullOrderByCreatedAtDesc(userId: UUID): List<NotificationEntity>
}

interface ConversationBlockJpaRepository : JpaRepository<ConversationBlockEntity, UUID> {

    fun findByBlockerUserIdOrderByCreatedAtDesc(blockerUserId: UUID): List<ConversationBlockEntity>

    fun findByBlockerUserIdAndBlockedUserId(blockerUserId: UUID, blockedUserId: UUID): ConversationBlockEntity?

    fun existsByBlockerUserIdAndBlockedUserId(blockerUserId: UUID, blockedUserId: UUID): Boolean
}

interface ConversationReportJpaRepository : JpaRepository<ConversationReportEntity, UUID> {

    fun findByReporterUserIdOrderByCreatedAtDesc(reporterUserId: UUID): List<ConversationReportEntity>

    fun findByConversationIdAndReporterUserId(
        conversationId: UUID,
        reporterUserId: UUID,
    ): ConversationReportEntity?
}

interface PushTokenJpaRepository : JpaRepository<PushTokenEntity, UUID> {

    fun findByUserId(userId: UUID): List<PushTokenEntity>

    fun findByToken(token: String): PushTokenEntity?
}