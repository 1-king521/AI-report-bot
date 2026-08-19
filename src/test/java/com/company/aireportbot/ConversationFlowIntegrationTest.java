package com.company.aireportbot;

import com.company.aireportbot.domain.NotifyStatus;
import com.company.aireportbot.entity.FilingRecord;
import com.company.aireportbot.repository.ConversationSessionRepository;
import com.company.aireportbot.repository.FilingRecordRepository;
import com.company.aireportbot.service.ConversationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class ConversationFlowIntegrationTest {

    @Autowired
    private ConversationService conversationService;

    @Autowired
    private FilingRecordRepository filingRepository;

    @Autowired
    private ConversationSessionRepository sessionRepository;

    @Test
    void completesFixedConversationAndCreatesFiling() {
        String userId = "employee-001";

        conversationService.handleIncoming(userId, "conversation-001", "local-webhook", "我要报备");
        conversationService.handleIncoming(userId, "conversation-001", "local-webhook", "通义千问");
        conversationService.handleIncoming(userId, "conversation-001", "local-webhook", "整理项目周报");
        conversationService.handleIncoming(userId, "conversation-001", "local-webhook", "确认");

        List<FilingRecord> filings = filingRepository.findAll();
        assertThat(filings).hasSize(1);
        assertThat(filings.getFirst().getReporterId()).isEqualTo(userId);
        assertThat(filings.getFirst().getAiTool()).isEqualTo("通义千问");
        assertThat(filings.getFirst().getPurpose()).isEqualTo("整理项目周报");
        assertThat(filings.getFirst().getNotifyStatus()).isEqualTo(NotifyStatus.SUCCESS);
        assertThat(sessionRepository.findByUserId(userId)).isEmpty();
    }
}
