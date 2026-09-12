package com.company.aireportbot.integration;

import com.company.aireportbot.entity.FilingRecord;

public interface OaGateway {
    String highRiskApprovalUrl(FilingRecord filing);
}
