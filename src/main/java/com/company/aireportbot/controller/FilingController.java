package com.company.aireportbot.controller;

import com.company.aireportbot.domain.NotifyStatus;
import com.company.aireportbot.domain.RiskLevel;
import com.company.aireportbot.entity.FilingRecord;
import com.company.aireportbot.entity.NotificationRecord;
import com.company.aireportbot.service.FilingService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api")
public class FilingController {

    private final FilingService filingService;

    public FilingController(FilingService filingService) {
        this.filingService = filingService;
    }

    @GetMapping("/filings")
    public Page<FilingResponse> list(
            @RequestParam(required = false) String reporterName,
            @RequestParam(required = false) String departmentName,
            @RequestParam(required = false) NotifyStatus notifyStatus,
            @RequestParam(required = false) RiskLevel riskLevel,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @PageableDefault(size = 20, sort = "filingTime", direction = Sort.Direction.DESC) Pageable pageable) {
        return filingService.search(reporterName, departmentName, notifyStatus, riskLevel, startDate, endDate, pageable)
                .map(FilingResponse::from);
    }

    @GetMapping("/filings/{id}")
    public FilingDetailResponse detail(@PathVariable Long id) {
        FilingRecord filing = filingService.requireById(id);
        return FilingDetailResponse.from(filing, filingService.notifications(id));
    }

    @PostMapping("/notifications/{id}/retry")
    public NotificationResponse retry(@PathVariable Long id) {
        NotificationRecord record = filingService.retryNotification(id);
        return NotificationResponse.from(record);
    }

    @PostMapping("/filings/{id}/oa/retry")
    public FilingResponse retryOa(@PathVariable Long id) {
        return FilingResponse.from(filingService.retryOa(id));
    }
}
