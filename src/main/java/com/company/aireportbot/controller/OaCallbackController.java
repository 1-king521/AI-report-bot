package com.company.aireportbot.controller;

import com.company.aireportbot.entity.FilingRecord;
import com.company.aireportbot.service.FilingService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/oa")
public class OaCallbackController {
    private final FilingService filingService;

    public OaCallbackController(FilingService filingService) {
        this.filingService = filingService;
    }

    @PostMapping("/callback")
    public FilingResponse callback(@RequestBody CallbackRequest request) {
        if (request == null || request.filingNo() == null || request.filingNo().isBlank()) {
            throw new IllegalArgumentException("filingNo is required");
        }
        String status = request.status() == null ? "" : request.status().trim().toUpperCase();
        if (!("SUBMITTED".equals(status) || "COMPLETED".equals(status) || "FINISH".equals(status))) {
            throw new IllegalArgumentException("Unsupported OA callback status: " + request.status());
        }
        FilingRecord filing = filingService.completeOa(request.filingNo(), request.processInstanceId());
        return FilingResponse.from(filing);
    }

    public record CallbackRequest(String filingNo, String processInstanceId, String status) {}
}
