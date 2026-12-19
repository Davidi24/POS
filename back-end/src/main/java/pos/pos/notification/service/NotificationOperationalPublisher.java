package pos.pos.notification.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import pos.pos.notification.enums.NotificationChannel;
import pos.pos.notification.enums.NotificationMutationType;
import pos.pos.notification.enums.NotificationPriority;
import pos.pos.notification.enums.NotificationTopic;
import pos.pos.notification.support.NotificationEventCodeSupport;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class NotificationOperationalPublisher {

    private final NotificationDispatchService notificationDispatchService;
    private final NotificationEntityResolver notificationEntityResolver;

    private final ThreadLocal<Map<String, NotificationOperationalEvent>> queuedEvents =
            ThreadLocal.withInitial(LinkedHashMap::new);
    private final ThreadLocal<Boolean> synchronizationRegistered =
            ThreadLocal.withInitial(() -> Boolean.FALSE);
    private final ThreadLocal<List<NotificationDispatchService.DispatchPair>> persistedEvents = new ThreadLocal<>();
    private final ThreadLocal<OffsetDateTime> happenedAt = new ThreadLocal<>();

    public void publishEntityChange(Object entity, NotificationMutationType mutationType) {
        notificationEntityResolver.resolveEntityChange(entity, mutationType).ifPresent(this::queue);
    }

    public void publishCustom(
            NotificationTopic topic,
            NotificationMutationType mutationType,
            NotificationChannel channel,
            NotificationPriority priority,
            String eventCode,
            UUID restaurantId,
            UUID branchId,
            UUID recipientUserId,
            String referenceType,
            UUID referenceId,
            UUID actorId,
            String subject,
            String body
    ) {
        publishCustom(topic, mutationType, channel, priority, eventCode, restaurantId, branchId, recipientUserId, referenceType,
                referenceId, actorId, subject, body, NotificationExtras.NONE);
    }

    /** The same, with what the notification shows besides its words (V151: person, table, floor, urgent). */
    public void publishCustom(
            NotificationTopic topic,
            NotificationMutationType mutationType,
            NotificationChannel channel,
            NotificationPriority priority,
            String eventCode,
            UUID restaurantId,
            UUID branchId,
            UUID recipientUserId,
            String referenceType,
            UUID referenceId,
            UUID actorId,
            String subject,
            String body,
            NotificationExtras extras
    ) {
        if (restaurantId == null) {
            return;
        }

        NotificationOperationalEvent event = new NotificationOperationalEvent(
                topic,
                mutationType,
                channel == null ? NotificationChannel.IN_APP : channel,
                priority == null ? NotificationPriority.NORMAL : priority,
                NotificationEventCodeSupport.normalizeEventCode(eventCode, topic, mutationType, referenceType),
                restaurantId,
                branchId,
                recipientUserId,
                NotificationEventCodeSupport.toToken(referenceType),
                referenceId,
                actorId,
                subject,
                body,
                extras == null ? NotificationExtras.NONE : extras
        );
        queue(event);
    }

    private void queue(NotificationOperationalEvent event) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            queuedEvents.get().put(event.dedupeKey(), event);
            registerAfterCommitIfNeeded();
            return;
        }

        notificationDispatchService.dispatch(List.of(event));
    }

    private void registerAfterCommitIfNeeded() {
        if (Boolean.TRUE.equals(synchronizationRegistered.get())) {
            return;
        }

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void beforeCommit(boolean readOnly) {
                Collection<NotificationOperationalEvent> events = List.copyOf(queuedEvents.get().values());
                OffsetDateTime commitTime = OffsetDateTime.now(ZoneOffset.UTC);
                persistedEvents.set(notificationDispatchService.persistOperationalEvents(events, commitTime));
                happenedAt.set(commitTime);
            }

            @Override
            public void afterCommit() {
                List<NotificationDispatchService.DispatchPair> saved = persistedEvents.get();
                OffsetDateTime occurredAt = happenedAt.get();
                if (saved != null && occurredAt != null) {
                    notificationDispatchService.broadcast(saved, occurredAt);
                }
            }

            @Override
            public void afterCompletion(int status) {
                clear();
            }

            private void clear() {
                queuedEvents.remove();
                synchronizationRegistered.remove();
                persistedEvents.remove();
                happenedAt.remove();
            }
        });

        synchronizationRegistered.set(Boolean.TRUE);
    }
}
