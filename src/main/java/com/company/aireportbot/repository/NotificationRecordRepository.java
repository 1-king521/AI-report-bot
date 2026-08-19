package com.company.aireportbot.repository;

import com.company.aireportbot.domain.NotificationStatus;
import com.company.aireportbot.entity.NotificationRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NotificationRecordRepository extends JpaRepository<NotificationRecord, Long> {
    List<NotificationRecord> findByFilingIdOrderByIdAsc(Long filingId);
    List<NotificationRecord> findTop100ByStatusAndRetryCountLessThanOrderByIdAsc(NotificationStatus status, int retryCount);
}

