package pos.pos.notification.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import pos.pos.notification.entity.Notification;
import pos.pos.notification.enums.NotificationChannel;

import java.util.UUID;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    @Query("""
            select n from Notification n
            where n.restaurant.id = :restaurantId
              and (n.recipientUser is null or n.recipientUser.id = :userId)
              and n.audience <> 'FLOOR'
              and (:branchId is null or n.branch is null or n.branch.id = :branchId)
              and (:channel is null or n.channel = :channel)
              and (cast(:topicPrefix as String) is null or upper(n.eventCode) like concat(cast(:topicPrefix as String), '%'))
              and (cast(:eventCode as String) is null or upper(n.eventCode) = cast(:eventCode as String))
              and (:personalOnly = false or n.recipientUser.id = :userId)
              and (:unreadOnly = false or (n.recipientUser.id = :userId and n.readAt is null))
            """)
    Page<Notification> searchFeed(
            UUID restaurantId,
            UUID userId,
            UUID branchId,
            NotificationChannel channel,
            String topicPrefix,
            String eventCode,
            boolean personalOnly,
            boolean unreadOnly,
            Pageable pageable
    );

    // What every till and tablet on a branch's floor shows (V151): floor notifications since [since], newest first.
    @Query("""
            select n from Notification n
            where n.branch.id = :branchId
              and n.audience = 'FLOOR'
              and n.createdAt > :since
            order by n.createdAt desc
            """)
    java.util.List<Notification> findFloor(UUID branchId, java.time.OffsetDateTime since, Pageable pageable);

    // A person's own notifications from every restaurant (support admins work outside restaurants).
    @Query("""
            select n from Notification n
            where n.recipientUser.id = :userId
              and n.audience <> 'FLOOR'
              and (:unreadOnly = false or n.readAt is null)
            """)
    Page<Notification> findMine(UUID userId, boolean unreadOnly, Pageable pageable);

    @org.springframework.data.jpa.repository.Modifying
    @Query("""
            update Notification n
               set n.readAt = :readAt, n.status = :readStatus, n.updatedAt = :readAt, n.updatedBy = :userId
             where n.recipientUser.id = :userId and n.readAt is null and n.deliveredAt is not null
            """)
    int markAllMineRead(UUID userId, java.time.OffsetDateTime readAt, pos.pos.notification.enums.NotificationStatus readStatus);

    java.util.Optional<Notification> findByIdAndRestaurant_Id(UUID id, UUID restaurantId);

    // Marks delivered unread personal notifications visible to the user (optionally one branch plus restaurant-wide).
    @org.springframework.data.jpa.repository.Modifying
    @Query("""
            update Notification n
               set n.readAt = :readAt,
                   n.status = :readStatus,
                   n.updatedAt = :readAt,
                   n.updatedBy = :userId
             where n.restaurant.id = :restaurantId
               and n.recipientUser.id = :userId
               and n.readAt is null
               and n.deliveredAt is not null
               and (:branchId is null or n.branch is null or n.branch.id = :branchId)
            """)
    int markAllRead(
            UUID restaurantId,
            UUID userId,
            UUID branchId,
            java.time.OffsetDateTime readAt,
            pos.pos.notification.enums.NotificationStatus readStatus
    );
}
