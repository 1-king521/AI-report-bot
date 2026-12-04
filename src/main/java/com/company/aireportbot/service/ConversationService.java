package com.company.aireportbot.service;

import com.company.aireportbot.domain.AiUsageExtraction;
import com.company.aireportbot.domain.ConversationState;
import com.company.aireportbot.entity.ConversationSession;
import com.company.aireportbot.integration.AiUsageInterpreter;
import com.company.aireportbot.integration.RobotGateway;
import com.company.aireportbot.repository.ConversationSessionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class ConversationService {

    private static final Logger log = LoggerFactory.getLogger(ConversationService.class);
    private static final Set<String> FILING_START_COMMANDS = Set.of("报备", "我要报备", "开始报备");
    private static final Set<String> GREETINGS = Set.of("你好", "您好", "嗨", "hello", "hi", "在吗");
    private static final String FILING_GUIDE = "请告诉我你使用了什么 AI 工具，以及完成了什么事项。\n"
            + "例如：我使用 ChatGPT 撰写了竞品分析。";

    private final ConversationSessionRepository sessionRepository;
    private final FilingService filingService;
    private final RobotGateway robotGateway;
    private final AiUsageInterpreter aiUsageInterpreter;

    public ConversationService(ConversationSessionRepository sessionRepository,
                               FilingService filingService,
                               RobotGateway robotGateway,
                               AiUsageInterpreter aiUsageInterpreter) {
        this.sessionRepository = sessionRepository;
        this.filingService = filingService;
        this.robotGateway = robotGateway;
        this.aiUsageInterpreter = aiUsageInterpreter;
    }

    @Transactional
    public void handleIncoming(String userId, String conversationId, String sessionWebhook, String rawContent) {
        String content = rawContent == null ? "" : rawContent.trim();
        if (!StringUtils.hasText(content)) {
            robotGateway.replyToSession(sessionWebhook, "消息内容不能为空，请重新输入。");
            return;
        }

        ConversationSession session = sessionRepository.findByUserId(userId).orElse(null);
        if (isGreeting(content)) {
            session = ensureSession(userId, conversationId, session);
            robotGateway.replyToSession(sessionWebhook, "你好！我可以帮你完成 AI 使用报备。\n" + FILING_GUIDE
                    + "\n回复“取消”可结束当前报备。");
            return;
        }
        if ("取消".equals(content) && session != null) {
            sessionRepository.delete(session);
            robotGateway.replyToSession(sessionWebhook, "本次报备已取消，不会生成报备记录。");
            return;
        }
        if ("修改".equals(content) && session != null) {
            session.restart();
            robotGateway.replyToSession(sessionWebhook, "已重新填写。\n" + FILING_GUIDE);
            return;
        }
        if (isFilingStartCommand(content)) {
            startOrRestart(userId, conversationId, sessionWebhook, session);
            return;
        }
        if (session != null && session.getState() == ConversationState.WAITING_CONFIRMATION
                && "确认".equals(content)) {
            submit(session, sessionWebhook);
            return;
        }
//如果没有会话就创建一个会话
        session = ensureSession(userId, conversationId, session);

        Optional<AiUsageExtraction> extraction = aiUsageInterpreter.interpret(
                content,
                session.getAiTool(),
                session.getPurpose());

        if (extraction.isEmpty()) {
            robotGateway.replyToSession(sessionWebhook,
                    "大模型识别失败，本次消息未写入报备。请稍后重新发送；回复“取消”可结束当前报备。");
            return;
        }

        if (!extraction.get().reportableContent()
                || (!extraction.get().hasAiTool() && !extraction.get().hasPurpose())) {
            robotGateway.replyToSession(sessionWebhook,
                    "当前消息中没有识别到有效的报备信息。\n" + FILING_GUIDE
                            + "\n当前报备内容未发生变化，回复“取消”可结束。");
            return;
        }

        merge(session, extraction.orElseThrow());
        continueOrSubmit(session, sessionWebhook);
    }

    private boolean isGreeting(String content) {
        return GREETINGS.contains(content.toLowerCase());
    }

    private void merge(ConversationSession session, AiUsageExtraction extraction) {
        session.mergeDetails(extraction.aiTool(), extraction.purpose());
    }

    private void continueOrSubmit(ConversationSession session, String sessionWebhook) {
        if (session.isComplete()) {
            robotGateway.replyToSession(sessionWebhook, confirmationText(session));
            return;
        }
        if (!StringUtils.hasText(session.getAiTool())) {
            robotGateway.replyToSession(sessionWebhook, "请问你使用的是哪个 AI 工具？例如：ChatGPT、通义千问。\n回复“取消”可结束本次报备。");
        } else {
            robotGateway.replyToSession(sessionWebhook,
                    "已识别 AI 工具：" + session.getAiTool()
                            + "\n请说明使用该 AI 完成了什么事项。例如：撰写竞品分析。"
                            + "\n回复“修改”可重新填写，回复“取消”可结束本次报备。");
        }
    }

    private String confirmationText(ConversationSession session) {
        return "请确认 AI 使用报备：\n"
                + "AI 工具：" + session.getAiTool() + "\n"
                + "使用事项：" + session.getPurpose() + "\n"
                + "回复“确认”提交，回复“修改”重新填写，回复“取消”结束。";
    }

    private void submit(ConversationSession session, String sessionWebhook) {
        try {
            FilingRegistrationResult result = filingService.register(session);
            sessionRepository.delete(session);
            String recipients = result.recipientNames().isEmpty()
                    ? "未找到主管，已记录待处理"
                    : String.join("、", result.recipientNames());
            robotGateway.replyToSession(sessionWebhook,
                    "报备成功。\n报备编号：" + result.filing().getFilingNo()
                            + "\n通知对象：" + recipients
                            + "\n通知成功：" + result.successCount() + " 人");
        } catch (RuntimeException ex) {
            log.error("Unable to submit AI usage filing for user {}", session.getUserId(), ex);
            robotGateway.replyToSession(sessionWebhook, "报备暂未完成，请稍后回复“确认”重试。");
        }
    }

    private void startOrRestart(String userId, String conversationId, String sessionWebhook,
                                ConversationSession session) {
        if (session == null) {
            sessionRepository.save(ConversationSession.start(
                    userId, conversationId, UUID.randomUUID().toString()));
        } else {
            session.restart();
        }
        robotGateway.replyToSession(sessionWebhook, "开始 AI 使用报备。\n" + FILING_GUIDE
                + "\n回复“取消”可结束本次报备。");
    }

    private ConversationSession ensureSession(String userId, String conversationId, ConversationSession session) {
        if (session != null) {
            return session;
        }
        return sessionRepository.save(ConversationSession.start(
                userId, conversationId, UUID.randomUUID().toString()));
    }

    private boolean isFilingStartCommand(String content) {
        return FILING_START_COMMANDS.contains(content);
    }
}
