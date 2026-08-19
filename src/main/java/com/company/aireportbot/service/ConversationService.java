package com.company.aireportbot.service;

import com.company.aireportbot.domain.ConversationState;
import com.company.aireportbot.entity.ConversationSession;
import com.company.aireportbot.integration.RobotGateway;
import com.company.aireportbot.repository.ConversationSessionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Set;
import java.util.UUID;

@Service
public class ConversationService {

    private static final Set<String> FILING_START_COMMANDS = Set.of("报备", "我要报备", "开始报备");

    private final ConversationSessionRepository sessionRepository;
    private final FilingService filingService;
    private final RobotGateway robotGateway;

    public ConversationService(ConversationSessionRepository sessionRepository,
                               FilingService filingService,
                               RobotGateway robotGateway) {
        this.sessionRepository = sessionRepository;
        this.filingService = filingService;
        this.robotGateway = robotGateway;
    }

    @Transactional
    public void handleIncoming(String userId, String conversationId, String sessionWebhook, String rawContent) {
        String content = rawContent == null ? "" : rawContent.trim();
        if (!StringUtils.hasText(content)) {
            robotGateway.replyToSession(sessionWebhook, "消息内容不能为空，请重新输入。");
            return;
        }

        ConversationSession session = sessionRepository.findByUserId(userId).orElse(null);
        if (session == null) {
            if (!isFilingStartCommand(content)) {
                robotGateway.replyToSession(sessionWebhook, "请输入“报备”开始 AI 使用报备。");
                return;
            }
            sessionRepository.save(ConversationSession.start(userId, conversationId, UUID.randomUUID().toString()));
            robotGateway.replyToSession(sessionWebhook, "开始 AI 使用报备。请回复你使用的 AI 工具名称，例如：ChatGPT。");
            return;
        }

        if (isFilingStartCommand(content)) {
            session.restart();
            robotGateway.replyToSession(sessionWebhook, "已重新开始 AI 使用报备。请回复你使用的 AI 工具名称，例如：ChatGPT。");
            return;
        }

        if (session.getState() == ConversationState.WAITING_AI_TOOL) {
            session.captureAiTool(content);
            robotGateway.replyToSession(sessionWebhook, "请说明使用该 AI 完成什么事项，例如：撰写竞品分析。");
            return;
        }
        if (session.getState() == ConversationState.WAITING_PURPOSE) {
            session.capturePurpose(content);
            robotGateway.replyToSession(sessionWebhook, confirmationText(session));
            return;
        }

        handleConfirmation(session, sessionWebhook, content);
    }

    private boolean isFilingStartCommand(String content) {
        return FILING_START_COMMANDS.contains(content);
    }

    private void handleConfirmation(ConversationSession session, String sessionWebhook, String content) {
        if ("确认".equals(content)) {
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
                robotGateway.replyToSession(sessionWebhook, "报备暂未完成，请稍后回复“确认”重试。原因：" + ex.getMessage());
            }
            return;
        }
        if ("修改".equals(content)) {
            session.restart();
            robotGateway.replyToSession(sessionWebhook, "已返回修改。请重新回复 AI 工具名称。");
            return;
        }
        if ("取消".equals(content)) {
            sessionRepository.delete(session);
            robotGateway.replyToSession(sessionWebhook, "本次报备已取消，不会生成报备记录。");
            return;
        }
        robotGateway.replyToSession(sessionWebhook, "请回复“确认”“修改”或“取消”。\n" + confirmationText(session));
    }

    private String confirmationText(ConversationSession session) {
        return "请确认 AI 使用报备：\n"
                + "AI 工具：" + session.getAiTool() + "\n"
                + "使用事项：" + session.getPurpose() + "\n"
                + "回复“确认”提交，回复“修改”重新填写，回复“取消”结束。";
    }
}
