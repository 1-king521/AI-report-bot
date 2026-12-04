package com.company.aireportbot;

import com.company.aireportbot.domain.AiUsageExtraction;
import com.company.aireportbot.domain.NotifyStatus;
import com.company.aireportbot.entity.FilingRecord;
import com.company.aireportbot.integration.AiUsageInterpreter;
import com.company.aireportbot.repository.ConversationSessionRepository;
import com.company.aireportbot.repository.FilingRecordRepository;
import com.company.aireportbot.service.ConversationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@SpringBootTest
@Transactional
class ConversationFlowIntegrationTest {

    @Autowired
    private ConversationService conversationService;

    @Autowired
    private FilingRecordRepository filingRepository;

    @Autowired
    private ConversationSessionRepository sessionRepository;

    @MockitoBean
    private AiUsageInterpreter aiUsageInterpreter;

    @Test
    void completesFixedConversationAndCreatesFiling() {
        String userId = "employee-001";
        when(aiUsageInterpreter.interpret("通义千问", null, null))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, "通义千问", null, 0.95)));
        when(aiUsageInterpreter.interpret("整理项目周报", "通义千问", null))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, null, "整理项目周报", 0.95)));

        conversationService.handleIncoming(userId, "conversation-001", "local-webhook", "我要报备");
        conversationService.handleIncoming(userId, "conversation-001", "local-webhook", "通义千问");
        conversationService.handleIncoming(userId, "conversation-001", "local-webhook", "整理项目周报");

        assertThat(filingRepository.findAll()).isEmpty();
        assertThat(sessionRepository.findByUserId(userId)).isPresent();

        conversationService.handleIncoming(userId, "conversation-001", "local-webhook", "确认");

        List<FilingRecord> filings = filingRepository.findAll();
        assertThat(filings).hasSize(1);
        assertThat(filings.getFirst().getReporterId()).isEqualTo(userId);
        assertThat(filings.getFirst().getAiTool()).isEqualTo("通义千问");
        assertThat(filings.getFirst().getPurpose()).isEqualTo("整理项目周报");
        assertThat(filings.getFirst().getNotifyStatus()).isEqualTo(NotifyStatus.SUCCESS);
        assertThat(sessionRepository.findByUserId(userId)).isEmpty();
    }

    @Test
    void extractsCompleteNaturalLanguageAndFilesImmediately() {
        String userId = "employee-natural-language";
        when(aiUsageInterpreter.interpret(
                "我今天用 ChatGPT 写了竞品分析", null, null))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, "ChatGPT", "撰写竞品分析", 0.98)));

        conversationService.handleIncoming(
                userId, "conversation-natural-language", "local-webhook",
                "我今天用 ChatGPT 写了竞品分析");

        assertThat(filingRepository.findAll()).isEmpty();
        assertThat(sessionRepository.findByUserId(userId)).isPresent();

        conversationService.handleIncoming(
                userId, "conversation-natural-language", "local-webhook", "确认");

        FilingRecord filing = filingRepository.findAll().getFirst();
        assertThat(filing.getReporterId()).isEqualTo(userId);
        assertThat(filing.getAiTool()).isEqualTo("ChatGPT");
        assertThat(filing.getPurpose()).isEqualTo("撰写竞品分析");
        assertThat(sessionRepository.findByUserId(userId)).isEmpty();
    }

    @Test
    void asksForMissingToolAndFilesAfterUserSuppliesIt() {
        String userId = "employee-guided";
        when(aiUsageInterpreter.interpret("我用 AI 整理了项目周报", null, null))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, null, "整理项目周报", 0.9)));
        when(aiUsageInterpreter.interpret("通义千问", null, "整理项目周报"))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, "通义千问", null, 0.95)));

        conversationService.handleIncoming(
                userId, "conversation-guided", "local-webhook", "我用 AI 整理了项目周报");

        assertThat(sessionRepository.findByUserId(userId)).isPresent();
        assertThat(filingRepository.findAll()).isEmpty();

        conversationService.handleIncoming(
                userId, "conversation-guided", "local-webhook", "通义千问");

        assertThat(filingRepository.findAll()).isEmpty();
        assertThat(sessionRepository.findByUserId(userId)).isPresent();

        conversationService.handleIncoming(
                userId, "conversation-guided", "local-webhook", "确认");

        FilingRecord filing = filingRepository.findAll().getFirst();
        assertThat(filing.getAiTool()).isEqualTo("通义千问");
        assertThat(filing.getPurpose()).isEqualTo("整理项目周报");
        assertThat(sessionRepository.findByUserId(userId)).isEmpty();
    }

    @Test
    void greetingDuringActiveFilingDoesNotBecomeAiTool() {
        String userId = "employee-greeting";
        conversationService.handleIncoming(
                userId, "conversation-greeting", "local-webhook", "我要报备");

        conversationService.handleIncoming(
                userId, "conversation-greeting", "local-webhook", "你好");

        assertThat(sessionRepository.findByUserId(userId)).isPresent();
        assertThat(sessionRepository.findByUserId(userId).orElseThrow().getAiTool()).isNull();
        assertThat(filingRepository.findAll()).isEmpty();
    }

    @Test
    void llmFailureDoesNotWriteAnyFilingField() {
        String userId = "employee-llm-failure";
        conversationService.handleIncoming(
                userId, "conversation-llm-failure", "local-webhook", "我要报备");

        conversationService.handleIncoming(
                userId, "conversation-llm-failure", "local-webhook",
                "我使用豆包撰写了竞品分析");

        assertThat(filingRepository.findAll()).isEmpty();
        assertThat(sessionRepository.findByUserId(userId)).isPresent();
        assertThat(sessionRepository.findByUserId(userId).orElseThrow().getAiTool()).isNull();
        assertThat(sessionRepository.findByUserId(userId).orElseThrow().getPurpose()).isNull();
    }

    @Test
    void nonReportableContentCreatesSessionAndDoesNotBecomeAiTool() {
        String userId = "employee-non-reporting";
        when(aiUsageInterpreter.interpret("你是谁", null, null))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        false, null, null, 0.99)));

        conversationService.handleIncoming(
                userId, "conversation-non-reporting", "local-webhook", "你是谁");

        assertThat(filingRepository.findAll()).isEmpty();
        assertThat(sessionRepository.findByUserId(userId).orElseThrow().getAiTool()).isNull();
        assertThat(sessionRepository.findByUserId(userId).orElseThrow().getPurpose()).isNull();
    }

    @Test
    void firstWorkDescriptionBecomesPurposeAndAsksForTool() {
        String userId = "employee-purpose-first";
        when(aiUsageInterpreter.interpret("我写了一篇报告", null, null))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, null, "撰写报告", 0.96)));

        conversationService.handleIncoming(
                userId, "conversation-purpose-first", "local-webhook", "我写了一篇报告");

        assertThat(filingRepository.findAll()).isEmpty();
        assertThat(sessionRepository.findByUserId(userId)).isPresent();
        assertThat(sessionRepository.findByUserId(userId).orElseThrow().getAiTool()).isNull();
        assertThat(sessionRepository.findByUserId(userId).orElseThrow().getPurpose()).isEqualTo("撰写报告");
    }

    @Test
    void cancelAtConfirmationDeletesDraftWithoutFiling() {
        String userId = "employee-cancel-confirmation";
        when(aiUsageInterpreter.interpret("我使用豆包撰写了竞品分析", null, null))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, "豆包", "撰写竞品分析", 0.98)));

        conversationService.handleIncoming(
                userId, "conversation-cancel", "local-webhook",
                "我使用豆包撰写了竞品分析");
        conversationService.handleIncoming(
                userId, "conversation-cancel", "local-webhook", "取消");

        assertThat(filingRepository.findAll()).isEmpty();
        assertThat(sessionRepository.findByUserId(userId)).isEmpty();
    }

    @Test
    void modifyAtConfirmationClearsOldDraftAndWaitsForNewConfirmation() {
        String userId = "employee-modify-confirmation";
        when(aiUsageInterpreter.interpret("我使用豆包撰写了竞品分析", null, null))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, "豆包", "撰写竞品分析", 0.98)));
        when(aiUsageInterpreter.interpret("我使用 ChatGPT 整理项目周报", null, null))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, "ChatGPT", "整理项目周报", 0.98)));

        conversationService.handleIncoming(
                userId, "conversation-modify", "local-webhook",
                "我使用豆包撰写了竞品分析");
        conversationService.handleIncoming(
                userId, "conversation-modify", "local-webhook", "修改");

        assertThat(sessionRepository.findByUserId(userId).orElseThrow().getAiTool()).isNull();
        assertThat(sessionRepository.findByUserId(userId).orElseThrow().getPurpose()).isNull();

        conversationService.handleIncoming(
                userId, "conversation-modify", "local-webhook",
                "我使用 ChatGPT 整理项目周报");

        assertThat(filingRepository.findAll()).isEmpty();
        assertThat(sessionRepository.findByUserId(userId).orElseThrow().getAiTool()).isEqualTo("ChatGPT");
        assertThat(sessionRepository.findByUserId(userId).orElseThrow().getPurpose()).isEqualTo("整理项目周报");

        conversationService.handleIncoming(
                userId, "conversation-modify", "local-webhook", "确认");

        FilingRecord filing = filingRepository.findAll().getFirst();
        assertThat(filing.getAiTool()).isEqualTo("ChatGPT");
        assertThat(filing.getPurpose()).isEqualTo("整理项目周报");
    }
}
