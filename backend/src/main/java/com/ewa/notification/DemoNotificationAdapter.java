package com.ewa.notification;

import com.ewa.domain.entity.NotificationRecord;
import com.ewa.domain.enums.NotificationStatus;
import com.ewa.repository.NotificationRecordRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;

/**
 * Explicitly labeled Demo Notification Adapter.
 * Persists notifications into the database as SENT_SIMULATED (adapterMode="DEMO_PERSISTED", simulated=true)
 * and NEVER claims external email/SMS delivery occurred.
 */
@Service
public class DemoNotificationAdapter {

    public static final String ADAPTER_MODE = "DEMO_PERSISTED";

    private static final Logger log = LoggerFactory.getLogger(DemoNotificationAdapter.class);

    private final NotificationRecordRepository notificationRecordRepository;

    public DemoNotificationAdapter(NotificationRecordRepository notificationRecordRepository) {
        this.notificationRecordRepository = notificationRecordRepository;
    }

    public NotificationRecord dispatch(NotificationRecord notification) {
        notification.setAdapterMode(ADAPTER_MODE);
        notification.setSimulated(true);
        notification.setStatus(NotificationStatus.SENT_SIMULATED);
        notification.setSentAt(Instant.now());
        NotificationRecord saved = notificationRecordRepository.save(notification);
        log.info("[DEMO_PERSISTED simulated=true] Notification {} saved for recipient {} ({})",
                saved.getId(), saved.getRecipientName(), saved.getRecipientContact());
        return saved;
    }
}
