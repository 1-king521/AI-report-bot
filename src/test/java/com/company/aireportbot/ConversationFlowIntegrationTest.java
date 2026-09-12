package com.company.aireportbot;

import com.company.aireportbot.domain.AiUsageExtraction;
import com.company.aireportbot.domain.ConversationState;
import com.company.aireportbot.domain.EmployeeProfile;
import com.company.aireportbot.domain.IncomingMessage;
import com.company.aireportbot.domain.NotifyStatus;
import com.company.aireportbot.domain.PersonMention;
import com.company.aireportbot.domain.RiskLevel;
import com.company.aireportbot.domain.SendResult;
import com.company.aireportbot.domain.UserSummary;
import com.company.aireportbot.entity.FilingRecord;
import com.company.aireportbot.integration.AiUsageInterpreter;
import com.company.aireportbot.integration.OaGateway;
import com.company.aireportbot.integration.OrganizationDirectory;
import com.company.aireportbot.integration.RobotGateway;
import com.company.aireportbot.repository.ConversationSessionRepository;
import com.company.aireportbot.repository.FilingRecordRepository;
import com.company.aireportbot.service.ConversationService;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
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

    @MockitoBean
    private OrganizationDirectory organizationDirectory;

    @MockitoBean
    private RobotGateway robotGateway;

    @MockitoBean
    private OaGateway oaGateway;

    @BeforeEach
    void configureDingTalkMocks() {
        when(organizationDirectory.resolveEmployee(anyString())).thenAnswer(invocation -> {
            String userId = invocation.getArgument(0);
            return new EmployeeProfile(userId, "测试用户-" + userId, 1L, "测试部门");
        });
        when(organizationDirectory.resolveSupervisors(any(EmployeeProfile.class)))
                .thenReturn(List.of(new UserSummary("test-supervisor", "测试主管")));
        when(robotGateway.sendSingleChat(anyString(), anyString())).thenReturn(SendResult.ok());
        when(oaGateway.highRiskApprovalUrl(any(FilingRecord.class)))
                .thenReturn("https://oa.example/form?filingNo={filingNo}");
    }

    @Test
    void completesFixedConversationAndCreatesFiling() {
        String userId = "employee-001";
        when(aiUsageInterpreter.interpret("通义千问", null, null, null))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, "通义千问", null, "内部办公", 0.95)));
        when(aiUsageInterpreter.interpret("整理项目周报", "通义千问", null, "内部办公"))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, null, "整理项目周报", "内部办公", 0.95)));

        conversationService.handleIncoming(userId, "conversation-001", "local-webhook", "我要报备");
        conversationService.handleIncoming(userId, "conversation-001", "local-webhook", "通义千问");
        conversationService.handleIncoming(userId, "conversation-001", "local-webhook", "整理项目周报");

        assertThat(filingRepository.findAll()).isEmpty();
        assertThat(sessionRepository.findByUserId(userId)).isPresent();

        completeRiskAssessment(userId, "conversation-001");

        List<FilingRecord> filings = filingRepository.findAll();
        assertThat(filings).hasSize(1);
        assertThat(filings.getFirst().getReporterId()).isEqualTo(userId);
        assertThat(filings.getFirst().getAiTool()).isEqualTo("通义千问");
        assertThat(filings.getFirst().getPurpose()).isEqualTo("整理项目周报");
        assertThat(filings.getFirst().getUsageScenario()).isEqualTo("内部办公");
        assertThat(filings.getFirst().getNotifyStatus()).isEqualTo(NotifyStatus.SUCCESS);
        assertThat(sessionRepository.findByUserId(userId).orElseThrow().getState())
                .isEqualTo(ConversationState.WAITING_NEXT_FILING);

        ArgumentCaptor<String> messages = ArgumentCaptor.forClass(String.class);
        verify(robotGateway, atLeastOnce()).replyToSession(eq("local-webhook"), messages.capture());
        assertThat(messages.getAllValues()).endsWith(
                "一般风险报备成功。\n报备编号：" + filings.getFirst().getFilingNo()
                        + "\n通知对象：测试主管\n通知成功：1 人",
                "请问是否还有其他 AI 使用事项需要报备？\n"
                        + "回复“有”继续报备；回复“没有”结束本次会话。");
    }

    @Test
    void notifiesSupervisorsAcrossAllDepartments() {
        String userId = "employee-multi-department";
        when(organizationDirectory.resolveEmployee(userId)).thenReturn(new EmployeeProfile(
                userId, "多部门用户", List.of(
                new com.company.aireportbot.domain.DepartmentSummary(1L, "技术部"),
                new com.company.aireportbot.domain.DepartmentSummary(2L, "产品部"))));
        when(organizationDirectory.resolveSupervisors(any(EmployeeProfile.class)))
                .thenReturn(List.of(
                        new UserSummary("supervisor-tech", "技术主管"),
                        new UserSummary("supervisor-product", "产品主管")));
        when(aiUsageInterpreter.interpret("我使用 ChatGPT 整理项目周报", null, null, null))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, "ChatGPT", "整理项目周报", "内部办公", 0.98)));

        conversationService.handleIncoming(userId, "conversation-multi-department", "local-webhook",
                "我使用 ChatGPT 整理项目周报");
        completeRiskAssessment(userId, "conversation-multi-department");

        FilingRecord filing = filingRepository.findAll().getFirst();
        assertThat(filing.getDepartments()).extracting("name")
                .containsExactly("技术部", "产品部");
        verify(robotGateway, times(1)).sendSingleChat(eq("supervisor-tech"), anyString());
        verify(robotGateway, times(1)).sendSingleChat(eq("supervisor-product"), anyString());
    }

    @Test
    void accumulatesMentionedRecipientsWhileCollectingDetailsAndNotifiesThemOnce() {
        String userId = "employee-with-cc";
        when(aiUsageInterpreter.interpret("我使用 ChatGPT", null, null, null))
                .thenReturn(Optional.of(new AiUsageExtraction(true, "ChatGPT", null, null, 0.98)));
        when(aiUsageInterpreter.interpret("整理项目周报", "ChatGPT", null, null))
                .thenReturn(Optional.of(new AiUsageExtraction(true, null, "整理项目周报", null, 0.98)));
        when(aiUsageInterpreter.interpret("公司内部使用", "ChatGPT", "整理项目周报", null))
                .thenReturn(Optional.of(new AiUsageExtraction(true, null, null, "公司内部使用", 0.98)));

        conversationService.handleIncoming(userId, "conversation-with-cc", "local-webhook",
                new IncomingMessage("我使用 ChatGPT",
                        List.of(new PersonMention("cc-001", "张三")), null));
        conversationService.handleIncoming(userId, "conversation-with-cc", "local-webhook",
                new IncomingMessage("整理项目周报",
                        List.of(new PersonMention("cc-002", "李四")), null));
        conversationService.handleIncoming(userId, "conversation-with-cc", "local-webhook",
                new IncomingMessage("公司内部使用",
                        List.of(new PersonMention("cc-001", "张三"), new PersonMention(userId, "自己")), null));

        completeRiskAssessment(userId, "conversation-with-cc");

        FilingRecord filing = filingRepository.findAll().getFirst();
        assertThat(filing.getCcRecipients()).extracting("userId")
                .containsExactly("cc-001", "cc-002");
        verify(robotGateway, times(1)).sendSingleChat(eq("test-supervisor"), anyString());
        verify(robotGateway, times(1)).sendSingleChat(eq("cc-001"), anyString());
        verify(robotGateway, times(1)).sendSingleChat(eq("cc-002"), anyString());
    }

    @Test
    void highRiskKeepsOaFlowAndSeparatelyNotifiesMentionedRecipients() {
        String userId = "employee-high-risk-cc";
        when(aiUsageInterpreter.interpret("我使用 ChatGPT 生成付费角色设定", null, null, null))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, "ChatGPT", "生成付费角色设定", "对外发布", 0.98)));

        conversationService.handleIncoming(userId, "conversation-high-risk-cc", "local-webhook",
                new IncomingMessage("我使用 ChatGPT 生成付费角色设定",
                        List.of(new PersonMention("cc-high", "风险知会人")), null));
        completeRiskAssessment(userId, "conversation-high-risk-cc", "11111");

        FilingRecord filing = filingRepository.findAll().getFirst();
        assertThat(filing.getRiskLevel()).isEqualTo(RiskLevel.HIGH);
        assertThat(filing.getCcRecipients()).extracting("userId").containsExactly("cc-high");
        verify(robotGateway, times(1)).sendSingleChatMarkdown(eq(userId), eq("高风险报备待处理"), anyString());
        verify(robotGateway, times(1)).sendSingleChat(eq("cc-high"), anyString());
        verify(robotGateway, times(0)).sendSingleChat(eq("test-supervisor"), anyString());
    }

    @Test
    void mentionOnlyMessageRespondsAndDoesNotAddReporterAsCc() {
        String userId = "employee-self-mention";
        conversationService.handleIncoming(userId, "conversation-self-mention", "local-webhook",
                new IncomingMessage("我使用 ChatGPT 整理项目周报",
                        List.of(), null));
        conversationService.handleIncoming(userId, "conversation-self-mention", "local-webhook",
                new IncomingMessage(" ", List.of(new PersonMention(userId, "坤坤")), null));

        assertThat(sessionRepository.findByUserId(userId).orElseThrow().getCcRecipients()).isEmpty();
        verify(robotGateway, times(1)).replyToSession(eq("local-webhook"),
                org.mockito.ArgumentMatchers.contains("不能将自己添加为额外抄送人"));
    }

    @Test
    void extractsCompleteNaturalLanguageAndFilesImmediately() {
        String userId = "employee-natural-language";
        when(aiUsageInterpreter.interpret(
                "我今天用 ChatGPT 写了竞品分析", null, null, null))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, "ChatGPT", "撰写竞品分析", "内部产品决策", 0.98)));

        conversationService.handleIncoming(
                userId, "conversation-natural-language", "local-webhook",
                "我今天用 ChatGPT 写了竞品分析");

        assertThat(filingRepository.findAll()).isEmpty();
        assertThat(sessionRepository.findByUserId(userId)).isPresent();

        completeRiskAssessment(userId, "conversation-natural-language");

        FilingRecord filing = filingRepository.findAll().getFirst();
        assertThat(filing.getReporterId()).isEqualTo(userId);
        assertThat(filing.getAiTool()).isEqualTo("ChatGPT");
        assertThat(filing.getPurpose()).isEqualTo("撰写竞品分析");
        assertThat(filing.getUsageScenario()).isEqualTo("内部产品决策");
        assertThat(sessionRepository.findByUserId(userId).orElseThrow().getState())
                .isEqualTo(ConversationState.WAITING_NEXT_FILING);
    }

    @Test
    void asksForMissingToolAndFilesAfterUserSuppliesIt() {
        String userId = "employee-guided";
        when(aiUsageInterpreter.interpret("我用 AI 整理了项目周报", null, null, null))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, null, "整理项目周报", "内部办公", 0.9)));
        when(aiUsageInterpreter.interpret("通义千问", null, "整理项目周报", "内部办公"))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, "通义千问", null, "内部办公", 0.95)));

        conversationService.handleIncoming(
                userId, "conversation-guided", "local-webhook", "我用 AI 整理了项目周报");

        assertThat(sessionRepository.findByUserId(userId)).isPresent();
        assertThat(filingRepository.findAll()).isEmpty();

        conversationService.handleIncoming(
                userId, "conversation-guided", "local-webhook", "通义千问");

        assertThat(filingRepository.findAll()).isEmpty();
        assertThat(sessionRepository.findByUserId(userId)).isPresent();

        completeRiskAssessment(userId, "conversation-guided");

        FilingRecord filing = filingRepository.findAll().getFirst();
        assertThat(filing.getAiTool()).isEqualTo("通义千问");
        assertThat(filing.getPurpose()).isEqualTo("整理项目周报");
        assertThat(filing.getUsageScenario()).isEqualTo("内部办公");
        assertThat(sessionRepository.findByUserId(userId).orElseThrow().getState())
                .isEqualTo(ConversationState.WAITING_NEXT_FILING);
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
        when(aiUsageInterpreter.interpret("你是谁", null, null, null))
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
        when(aiUsageInterpreter.interpret("我写了一篇报告", null, null, null))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, null, "撰写报告", "内部办公", 0.96)));

        conversationService.handleIncoming(
                userId, "conversation-purpose-first", "local-webhook", "我写了一篇报告");

        assertThat(filingRepository.findAll()).isEmpty();
        assertThat(sessionRepository.findByUserId(userId)).isPresent();
        assertThat(sessionRepository.findByUserId(userId).orElseThrow().getAiTool()).isNull();
        assertThat(sessionRepository.findByUserId(userId).orElseThrow().getPurpose()).isEqualTo("撰写报告");
    }

    @Test
    void asksForMissingUsageScenarioBeforeConfirmation() {
        String userId = "employee-missing-scenario";
        when(aiUsageInterpreter.interpret("我使用 ChatGPT 撰写报告", null, null, null))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, "ChatGPT", "撰写报告", null, 0.96)));
        when(aiUsageInterpreter.interpret("公司内部使用", "ChatGPT", "撰写报告", null))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, null, null, "公司内部使用", 0.96)));

        conversationService.handleIncoming(userId, "conversation-missing-scenario", "local-webhook",
                "我使用 ChatGPT 撰写报告");

        var session = sessionRepository.findByUserId(userId).orElseThrow();
        assertThat(session.getState()).isEqualTo(ConversationState.WAITING_USAGE_SCENARIO);
        assertThat(filingRepository.findAll()).isEmpty();

        conversationService.handleIncoming(userId, "conversation-missing-scenario", "local-webhook",
                "公司内部使用");

        session = sessionRepository.findByUserId(userId).orElseThrow();
        assertThat(session.getState()).isEqualTo(ConversationState.WAITING_CONFIRMATION);
        assertThat(session.getUsageScenario()).isEqualTo("公司内部使用");
    }

    @Test
    void cancelAtConfirmationDeletesDraftWithoutFiling() {
        String userId = "employee-cancel-confirmation";
        when(aiUsageInterpreter.interpret("我使用豆包撰写了竞品分析", null, null, null))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, "豆包", "撰写竞品分析", "内部产品决策", 0.98)));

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
        when(aiUsageInterpreter.interpret("我使用豆包撰写了竞品分析", null, null, null))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, "豆包", "撰写竞品分析", "内部产品决策", 0.98)));
        when(aiUsageInterpreter.interpret("我使用 ChatGPT 整理项目周报", null, null, null))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, "ChatGPT", "整理项目周报", "内部办公", 0.98)));

        conversationService.handleIncoming(
                userId, "conversation-modify", "local-webhook",
                "我使用豆包撰写了竞品分析");
        conversationService.handleIncoming(
                userId, "conversation-modify", "local-webhook", "修改");

        assertThat(sessionRepository.findByUserId(userId).orElseThrow().getAiTool()).isNull();
        assertThat(sessionRepository.findByUserId(userId).orElseThrow().getPurpose()).isNull();
        assertThat(sessionRepository.findByUserId(userId).orElseThrow().getUsageScenario()).isNull();

        conversationService.handleIncoming(
                userId, "conversation-modify", "local-webhook",
                "我使用 ChatGPT 整理项目周报");

        assertThat(filingRepository.findAll()).isEmpty();
        assertThat(sessionRepository.findByUserId(userId).orElseThrow().getAiTool()).isEqualTo("ChatGPT");
        assertThat(sessionRepository.findByUserId(userId).orElseThrow().getPurpose()).isEqualTo("整理项目周报");
        assertThat(sessionRepository.findByUserId(userId).orElseThrow().getUsageScenario()).isEqualTo("内部办公");

        completeRiskAssessment(userId, "conversation-modify");

        FilingRecord filing = filingRepository.findAll().getFirst();
        assertThat(filing.getAiTool()).isEqualTo("ChatGPT");
        assertThat(filing.getPurpose()).isEqualTo("整理项目周报");
        assertThat(filing.getUsageScenario()).isEqualTo("内部办公");
    }

    @Test
    void highRiskAssessmentCreatesOaApprovalInsteadOfSupervisorNotification() {
        String userId = "employee-high-risk";
        when(aiUsageInterpreter.interpret("我使用 ChatGPT 生成付费角色设定", null, null, null))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, "ChatGPT", "生成付费角色设定", "对外发布", 0.98)));

        conversationService.handleIncoming(userId, "conversation-high-risk", "local-webhook", "我使用 ChatGPT 生成付费角色设定");
        completeRiskAssessment(userId, "conversation-high-risk", "Q1=1 Q2=1 Q3=1 Q4=1 Q5=2");

        FilingRecord filing = filingRepository.findAll().getFirst();
        assertThat(filing.getRiskSignalCount()).isEqualTo(4);
        assertThat(filing.getRiskLevel()).isEqualTo(com.company.aireportbot.domain.RiskLevel.HIGH);
        assertThat(filing.getOaStatus()).isEqualTo(com.company.aireportbot.domain.OaStatus.WAITING_USER);
        assertThat(filing.getNotifyStatus()).isEqualTo(NotifyStatus.NOT_REQUIRED);
    }

    @Test
    void invalidBatchRiskAnswersDoNotAdvanceAndCanBeCorrected() {
        String userId = "employee-invalid-risk-answers";
        when(aiUsageInterpreter.interpret("我使用 ChatGPT 整理项目周报", null, null, null))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, "ChatGPT", "整理项目周报", "内部办公", 0.98)));

        conversationService.handleIncoming(userId, "conversation-invalid-risk", "local-webhook",
                "我使用 ChatGPT 整理项目周报");
        conversationService.handleIncoming(userId, "conversation-invalid-risk", "local-webhook", "确认");
        conversationService.handleIncoming(userId, "conversation-invalid-risk", "local-webhook", "122");

        var session = sessionRepository.findByUserId(userId).orElseThrow();
        assertThat(session.getState()).isEqualTo(ConversationState.WAITING_RISK_ANSWERS);
        assertThat(session.getRiskQ1()).isNull();
        assertThat(filingRepository.findAll()).isEmpty();

        conversationService.handleIncoming(userId, "conversation-invalid-risk", "local-webhook", "2,2,2,2,2");
        conversationService.handleIncoming(userId, "conversation-invalid-risk", "local-webhook", "确认");

        assertThat(filingRepository.findAll()).hasSize(1);
        assertThat(filingRepository.findAll().getFirst().getRiskSignalCount()).isZero();
    }

    @Test
    void canCreateMultipleFilingsAndEndConversation() {
        String userId = "employee-multiple-filings";
        String conversationId = "conversation-multiple-filings";
        when(aiUsageInterpreter.interpret("我使用 ChatGPT 整理项目周报", null, null, null))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, "ChatGPT", "整理项目周报", "内部办公", 0.98)));
        when(aiUsageInterpreter.interpret("我使用豆包制作宣传文案", null, null, null))
                .thenReturn(Optional.of(new AiUsageExtraction(
                        true, "豆包", "制作宣传文案", "内部评审", 0.98)));

        conversationService.handleIncoming(userId, conversationId, "local-webhook",
                "我使用 ChatGPT 整理项目周报");
        completeRiskAssessment(userId, conversationId);

        var session = sessionRepository.findByUserId(userId).orElseThrow();
        assertThat(session.getState()).isEqualTo(ConversationState.WAITING_NEXT_FILING);

        conversationService.handleIncoming(userId, conversationId, "local-webhook", "有");

        session = sessionRepository.findByUserId(userId).orElseThrow();
        assertThat(session.getState()).isEqualTo(ConversationState.WAITING_DETAILS);
        assertThat(session.getAiTool()).isNull();
        assertThat(session.getPurpose()).isNull();
        assertThat(session.getUsageScenario()).isNull();

        conversationService.handleIncoming(userId, conversationId, "local-webhook",
                "我使用豆包制作宣传文案");
        completeRiskAssessment(userId, conversationId);

        assertThat(filingRepository.findAll()).hasSize(2)
                .extracting(FilingRecord::getAiTool)
                .containsExactlyInAnyOrder("ChatGPT", "豆包");
        assertThat(sessionRepository.findByUserId(userId).orElseThrow().getState())
                .isEqualTo(ConversationState.WAITING_NEXT_FILING);

        conversationService.handleIncoming(userId, conversationId, "local-webhook", "没有");

        assertThat(sessionRepository.findByUserId(userId)).isEmpty();
    }

    private void completeRiskAssessment(String userId, String conversationId) {
        completeRiskAssessment(userId, conversationId, "22222");
    }

    private void completeRiskAssessment(String userId, String conversationId, String answers) {
        conversationService.handleIncoming(userId, conversationId, "local-webhook", "确认");
        conversationService.handleIncoming(userId, conversationId, "local-webhook", answers);
        if (answers.replaceAll("[^1]", "").length() >= 4) {
            conversationService.handleIncoming(userId, conversationId, "local-webhook", "跳过");
            conversationService.handleIncoming(userId, conversationId, "local-webhook", "跳过");
            conversationService.handleIncoming(userId, conversationId, "local-webhook", "确认");
        } else {
            conversationService.handleIncoming(userId, conversationId, "local-webhook", "确认");
        }
    }
}
