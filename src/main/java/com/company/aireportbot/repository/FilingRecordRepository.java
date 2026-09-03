package com.company.aireportbot.repository;

import com.company.aireportbot.entity.FilingRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface FilingRecordRepository extends JpaRepository<FilingRecord, Long>, JpaSpecificationExecutor<FilingRecord> {
    java.util.Optional<FilingRecord> findByFilingNo(String filingNo);
}
