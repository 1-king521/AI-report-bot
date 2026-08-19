package com.company.aireportbot.service;

import com.company.aireportbot.entity.FilingRecord;

import java.util.List;

public record FilingRegistrationResult(FilingRecord filing, List<String> recipientNames, long successCount) {
}

