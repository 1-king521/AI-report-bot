package com.company.aireportbot.service;

import com.company.aireportbot.domain.AiUsageExtraction;
import com.company.aireportbot.domain.ConversationState;
import com.company.aireportbot.domain.IncomingMessage;
import com.company.aireportbot.entity.ConversationSession;
import com.company.aireportbot.integration.AiUsageInterpreter;
import com.company.aireportbot.integration.MentionInterpreter;
import com.company.aireportbot.integration.MentionUserResolver;
import com.company.aireportbot.integration.RobotGateway;
import com.company.aireportbot.domain.PersonMention;
import com.company.aireportbot.domain.ParsedMention;
import com.company.aireportbot.domain.UserResolution;
import com.company.aireportbot.config.AppProperties;
import com.company.aireportbot.repository.ConversationSessionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.time.Duration;
import java.time.LocalDateTime;

@Service
public class ConversationService {

    private static final Logger log = LoggerFactory.getLogger(ConversationService.class);
    private static final Set<String> FILING_START_COMMANDS = Set.of("报备", "我要报备", "开始报备");
    private static final Set<String> GREETINGS = Set.of("你好", "您好", "嗨", "hello", "hi", "在吗");
    private static final Set<String> CONTINUE_FILING_ANSWERS = Set.of("有", "还有", "继续", "是");
    private static final Set<String> END_FILING_ANSWERS = Set.of("没有", "没了", "无", "结束", "否", "不用了", "取消");
    private static final Pattern LABELED_RISK_ANSWER = Pattern.compile(
            "(?i)Q\\s*([1-5])\\s*[:=：]\\s*([12])");
    private static final String FILING_GUIDE = "请告诉我你使用了什么 AI 工具、完成了什么事项，以及应用在什么场景。\n"
            + "例如：我使用 ChatGPT 撰写了竞品分析，用于公司内部产品决策。";
    private static final String NEXT_FILING_PROMPT = "请问是否还有其他 AI 使用事项需要报备？\n"
            + "回复“有”继续报备；回复“没有”结束本次会话。";

    private final ConversationSessionRepository sessionRepository;
    private final FilingService filingService;
    private final RobotGateway robotGateway;
    private final AiUsageInterpreter aiUsageInterpreter;
    private final MentionInterpreter mentionInterpreter;
    private final MentionUserResolver mentionUserResolver;
    private final AppProperties appProperties;

    public ConversationService(ConversationSessionRepository sessionRepository,
                               FilingService filingService,
                               RobotGateway robotGateway,
                               AiUsageInterpreter aiUsageInterpreter,
                               MentionInterpreter mentionInterpreter,
                               MentionUserResolver mentionUserResolver,
                               AppProperties appProperties) {
        this.sessionRepository = sessionRepository;
        this.filingService = filingService;
        this.robotGateway = robotGateway;
        this.aiUsageInterpreter = aiUsageInterpreter;
        this.mentionInterpreter = mentionInterpreter;
        this.mentionUserResolver = mentionUserResolver;
        this.appProperties = appProperties;
    }

    @Transactional
    public void handleIncoming(String userId, String conversationId, String sessionWebhook, String rawContent) {
        handleIncoming(userId, conversationId, sessionWebhook, new IncomingMessage(rawContent, List.of(), null));
    }

    @Transactional
    public void handleIncoming(String userId, String conversationId, String sessionWebhook, IncomingMessage message) {
        String rawContent = message.content();
        String content = rawContent == null ? "" : rawContent.trim();
        ConversationSession existingSession = sessionRepository.findByUserId(userId).orElse(null);
        if (existingSession != null && isExpiredByTime(existingSession)) {
            sessionRepository.delete(existingSession);
            existingSession = null;
            robotGateway.replyToSession(sessionWebhook, "上一次报备会话因长时间未操作已超时结束，请重新开始报备。\n" + FILING_GUIDE);
            return;
        }
        boolean hasTextualMention = content.contains("@");
        if (hasTextualMention && existingSession != null
                && !canCaptureMentions(existingSession.getState())) {
            robotGateway.replyToSession(sessionWebhook,
                    "当前报备已进入风险评估或提交流程，暂不能添加额外抄送人。请回复“修改”后重新添加。");
            return;
        }
        ResolvedMentionMessage resolvedMessage = resolveMentions(userId, content, sessionWebhook);
        if (resolvedMessage == null) return;
        content = resolvedMessage.content();
        message = new IncomingMessage(message.messageId(), content, resolvedMessage.mentions(), message.file());
        if (existingSession != null && existingSession.getState() == ConversationState.WAITING_OA_CONFIRMATION) {
            if ("确认".equals(content)) { submit(existingSession, sessionWebhook); return; }
            if (isCancelOrModify(existingSession, content, userId, sessionWebhook)) return;
            robotGateway.replyToSession(sessionWebhook, "请回复“确认”提交 OA，回复“修改”重新填写，回复“取消”结束。" );
            return;
        }
        if (existingSession != null && existingSession.getState() == ConversationState.WAITING_NEXT_FILING) {
            if (CONTINUE_FILING_ANSWERS.contains(content)) {
                existingSession.startNextFiling();
                robotGateway.replyToSession(sessionWebhook, "好的，请继续填写下一项 AI 使用报备。\n" + FILING_GUIDE
                        + "\n回复“取消”可结束本次报备。");
                return;
            }
            if (END_FILING_ANSWERS.contains(content)) {
                sessionRepository.delete(existingSession);
                robotGateway.replyToSession(sessionWebhook, "本次报备已结束。");
                return;
            }
            robotGateway.replyToSession(sessionWebhook,
                    "请回复“有”继续报备，回复“没有”结束本次会话。");
            return;
        }

        if (!message.mentions().isEmpty()
                && (existingSession == null || canCaptureMentions(existingSession.getState()))) {
            ConversationSession session = ensureSession(userId, conversationId, existingSession);
            List<com.company.aireportbot.domain.PersonMention> recipients = message.mentions().stream()
                    .filter(mention -> mention != null && !userId.equals(mention.userId()))
                    .toList();
            session.addMentions(recipients);

            if (!StringUtils.hasText(content)) {
                if (session.getState() == ConversationState.WAITING_CONFIRMATION) {
                    robotGateway.replyToSession(sessionWebhook, confirmationText(session));
                } else {
                    robotGateway.replyToSession(sessionWebhook, mentionOnlyReply(session, recipients));
                }
                return;
            }
        }
        if (!StringUtils.hasText(content)) {
            robotGateway.replyToSession(sessionWebhook, "消息内容不能为空，请重新输入。");
            return;
        }

        ConversationSession session = sessionRepository.findByUserId(userId).orElse(null);
        if (isGreeting(content)) {
            if (session == null) {
                ensureSession(userId, conversationId, null);
                robotGateway.replyToSession(sessionWebhook, "你好！我可以帮你完成 AI 使用报备。\n" + FILING_GUIDE
                        + "\n回复“取消”可结束当前报备。");
            } else {
                robotGateway.replyToSession(sessionWebhook,
                        "你好，当前报备信息已保留。\n" + nextFilingPrompt(session));
            }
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
            session.startRiskAssessment();
            robotGateway.replyToSession(sessionWebhook, riskQuestionText());
            return;
        }
        if (session != null && isWaitingForRiskAnswer(session.getState())) {
            Optional<List<Boolean>> answers = parseRiskAnswers(content);
            if (answers.isEmpty()) {
                robotGateway.replyToSession(sessionWebhook,
                        "答案格式不正确，请按 Q1 到 Q5 的顺序回复 5 个数字，例如：12122。\n\n"
                                + riskQuestionText());
                return;
            }
            List<Boolean> values = answers.orElseThrow();
            session.answerRiskAssessment(values.get(0), values.get(1), values.get(2), values.get(3), values.get(4));
            robotGateway.replyToSession(sessionWebhook, riskSummaryText(session));
            return;
        }
        if (session != null && session.getState() == ConversationState.WAITING_RISK_CONFIRMATION
                && "确认".equals(content)) {
            submit(session, sessionWebhook);
            return;
        }
//如果没有会话就创建一个会话
        session = ensureSession(userId, conversationId, session);
        session.addMentions(message.mentions().stream()
                .filter(mention -> mention != null && !userId.equals(mention.userId()))
                .toList());

        Optional<AiUsageExtraction> extraction = aiUsageInterpreter.interpret(
                content,
                session.getAiTool(),
                session.getPurpose(),
                session.getUsageScenario());

        if (extraction.isEmpty()) {
            robotGateway.replyToSession(sessionWebhook,
                    "大模型异常，本次消息未写入报备，已有报备信息已保留。\n"
                            + nextFilingPrompt(session));
            return;
        }

        if (!extraction.get().reportableContent()
                || (!extraction.get().hasAiTool() && !extraction.get().hasPurpose()
                && !extraction.get().hasUsageScenario())) {
            robotGateway.replyToSession(sessionWebhook,
                    "当前消息中没有识别到新的报备信息，已有报备信息已保留。\n"
                            + nextFilingPrompt(session));
            return;
        }

        merge(session, extraction.orElseThrow());
        continueOrSubmit(session, sessionWebhook);
    }

    private boolean isExpiredByTime(ConversationSession session) {
        long timeoutMs = appProperties.getConversationTimeoutMs();
        return timeoutMs > 0 && session.getUpdatedAt() != null
                && session.getUpdatedAt().plus(Duration.ofMillis(timeoutMs)).isBefore(LocalDateTime.now());
    }

    private ResolvedMentionMessage resolveMentions(String userId, String content, String sessionWebhook) {
        if (!content.contains("@")) {
            return new ResolvedMentionMessage(content, List.of());
        }

        Optional<List<ParsedMention>> interpreted = mentionInterpreter.interpret(content);
        if (interpreted.isEmpty()) {
            robotGateway.replyToSession(sessionWebhook,
                    "大模型暂时无法解析 @人员，请稍后重试。");
            return null;
        }
        List<ParsedMention> parsedMentions = interpreted.orElseThrow();
        if (parsedMentions.isEmpty()) {
            robotGateway.replyToSession(sessionWebhook,
                    "未能从消息中识别出 @人员，请确认称呼后重试。");
            return null;
        }
        List<PersonMention> result = new ArrayList<>();
        String contentWithoutMentions = content;
        for (ParsedMention parsed : parsedMentions) {
            UserResolution resolution = mentionUserResolver.resolve(parsed);
            if (resolution.status() != UserResolution.Status.FOUND || resolution.user() == null) {
                robotGateway.replyToSession(sessionWebhook, resolutionMessage(parsed, resolution));
                return null;
            }
            result.add(new PersonMention(resolution.user().userId(), resolution.user().name()));
            contentWithoutMentions = contentWithoutMentions.replace("@" + parsed.rawMention(), "");
        }
        return new ResolvedMentionMessage(removeMentionCommandPrefix(contentWithoutMentions), List.copyOf(result));
    }

    private String resolutionMessage(ParsedMention mention, UserResolution resolution) {
        return switch (resolution.status()) {
            case NOT_FOUND -> "未找到 @" + mention.rawMention() + " 对应的用户，请确认姓名或花名。";
            case AMBIGUOUS -> "@" + mention.rawMention() + " 匹配到多位用户，请补充更准确的信息。";
            case MISSING_DINGTALK -> "已找到 @" + mention.rawMention()
                    + "，但该账号尚未同步钉钉 userId，请联系管理员。";
            case ERROR -> "暂时无法通过 Casdoor 查询 @" + mention.rawMention() + "，请稍后重试。";
            case FOUND -> throw new IllegalStateException("FOUND resolution must include a user");
        };
    }

    private boolean isGreeting(String content) {
        return GREETINGS.contains(content.toLowerCase());
    }

    private void merge(ConversationSession session, AiUsageExtraction extraction) {
        session.mergeDetails(extraction.aiTool(), extraction.purpose(), extraction.usageScenario());
    }

    private boolean canCaptureMentions(ConversationState state) {
        return state == ConversationState.WAITING_DETAILS
                || state == ConversationState.WAITING_AI_TOOL
                || state == ConversationState.WAITING_PURPOSE
                || state == ConversationState.WAITING_USAGE_SCENARIO
                || state == ConversationState.WAITING_CONFIRMATION;
    }

    private String removeMentionCommandPrefix(String content) {
        String normalized = content == null ? "" : content.trim();
        // “抄送：@某人” and “通知 @某人” are mention-only commands, not report content.
        normalized = normalized.replaceFirst("^(?:抄送|通知|知会|发送给)\\s*[:：]?\\s*$", "");
        return normalized.replaceFirst("[，,\\s]*(?:抄送|通知|知会|发送给)\\s*[:：]?\\s*$", "").trim();
    }

    private record ResolvedMentionMessage(String content, List<PersonMention> mentions) {
    }

    private String mentionOnlyReply(ConversationSession session, List<PersonMention> recipients) {
        String result = recipients.isEmpty()
                ? "不能将自己添加为额外抄送人。"
                : "已添加额外抄送：" + recipients.stream()
                .map(PersonMention::name)
                .reduce((left, right) -> left + "、" + right)
                .orElse("");
        return result + "\n" + nextFilingPrompt(session);
    }

    private String nextFilingPrompt(ConversationSession session) {
        if (session.isComplete()) return confirmationText(session);
        if (!StringUtils.hasText(session.getAiTool())) {
            return "请问你使用的是哪个 AI 工具？例如：ChatGPT、通义千问。\n回复“取消”可结束本次报备。";
        }
        if (!StringUtils.hasText(session.getPurpose())) {
            return "已识别 AI 工具：" + session.getAiTool()
                    + "\n请说明使用该 AI 完成了什么事项。例如：撰写竞品分析。"
                    + "\n回复“修改”可重新填写，回复“取消”可结束本次报备。";
        }
        return "已识别 AI 工具：" + session.getAiTool()
                + "\n已识别使用事项：" + session.getPurpose()
                + "\n请说明该 AI 产出应用在什么场景。例如：公司内部使用、客户交付或对外公开发布。"
                + "\n回复“修改”可重新填写，回复“取消”可结束本次报备。";
    }

    private void continueOrSubmit(ConversationSession session, String sessionWebhook) {
        robotGateway.replyToSession(sessionWebhook, nextFilingPrompt(session));
    }

    private String confirmationText(ConversationSession session) {
        String cc = session.getCcRecipients().isEmpty()
                ? "无"
                : session.getCcRecipients().stream().map(summary -> summary.name()).reduce((a, b) -> a + "、" + b).orElse("无");
        return "请确认 AI 使用报备：\n"
                + "AI 工具：" + session.getAiTool() + "\n"
                + "使用事项：" + session.getPurpose() + "\n"
                + "使用场景：" + session.getUsageScenario() + "\n"
                + "额外抄送：" + cc + "\n"
                + "如需添加额外抄送，请直接@对应人员；没有请回复“确认”。\n"
                + "回复“确认”进入风险评估，回复“修改”重新填写，回复“取消”结束。";
    }

    private boolean isWaitingForRiskAnswer(ConversationState state) {
        return state == ConversationState.WAITING_RISK_ANSWERS
                || state == ConversationState.WAITING_RISK_Q1 || state == ConversationState.WAITING_RISK_Q2
                || state == ConversationState.WAITING_RISK_Q3 || state == ConversationState.WAITING_RISK_Q4
                || state == ConversationState.WAITING_RISK_Q5;
    }

    private String riskQuestionText() {
        return "风险评估（共 5 题）\n\n"
                + "Q1 用户会看到这个内容吗？\n1. 公开发布，所有人可见\n2. 仅内部使用\n\n"
                + "Q2 用户会为之付费吗？\n1. 付费购买\n2. 免费浏览\n\n"
                + "Q3 该内容能否撤回或修改？\n1. 已印刷、已发售或无法撤回\n2. 可删除、可替换或可撤回\n\n"
                + "Q4 AI 参与部分涉及角色设定吗？\n1. 涉及角色外观、表情或设定\n2. 仅背景、特效等附属元素\n\n"
                + "Q5 这个内容需要进行版权登记吗？\n1. 需要\n2. 不需要\n\n"
                + "请按 Q1 到 Q5 的顺序一次回复 5 个数字，例如：12122。";
    }

    private Optional<List<Boolean>> parseRiskAnswers(String content) {
        String compact = content.replaceAll("[\\s,，;；、/|]+", "");
        if (compact.matches("[12]{5}")) {
            return Optional.of(compact.chars().mapToObj(value -> value == '1').toList());
        }

        String[] labeled = new String[5];
        Matcher matcher = LABELED_RISK_ANSWER.matcher(content);
        int count = 0;
        while (matcher.find()) {
            int index = Integer.parseInt(matcher.group(1)) - 1;
            if (labeled[index] != null) {
                return Optional.empty();
            }
            labeled[index] = matcher.group(2);
            count++;
        }
        if (count != 5) {
            return Optional.empty();
        }
        List<Boolean> answers = new ArrayList<>(5);
        for (String answer : labeled) {
            if (answer == null) {
                return Optional.empty();
            }
            answers.add("1".equals(answer));
        }
        return Optional.of(answers);
    }

    private String riskSummaryText(ConversationSession session) {
        String riskMessage = session.riskSignalCount() >= 4
                ? "经风险评估，本次报备事项风险等级为高风险，须提交 OA 审批。"
                : "经风险评估，本次报备事项风险等级为一般风险，将直接完成报备。";
        return riskMessage + "\n"
                + "回复“确认”提交；回复“修改”重新填写；回复“取消”结束本次报备。";
    }

    private void submit(ConversationSession session, String sessionWebhook) {
        try {
            FilingRegistrationResult result = filingService.register(session, List.of());
            boolean oaFailed = result.filing().getRiskLevel() == com.company.aireportbot.domain.RiskLevel.HIGH
                    && (result.filing().getOaStatus() == com.company.aireportbot.domain.OaStatus.CREATE_FAILED
                    || result.filing().getOaStatus() == com.company.aireportbot.domain.OaStatus.NOT_CONFIGURED);
            if (!oaFailed) {
                session.waitForNextFiling();
            } else {
                session.startOaConfirmation();
            }
            String recipients = result.recipientNames().isEmpty()
                    ? "未找到主管，已记录待处理"
                    : String.join("、", result.recipientNames());
            robotGateway.replyToSession(sessionWebhook, submissionText(result, recipients));
            if (!oaFailed) {
                robotGateway.replyToSession(sessionWebhook, NEXT_FILING_PROMPT);
            }
        } catch (RuntimeException ex) {
            log.error("Unable to submit AI usage filing for user {}", session.getUserId(), ex);
            robotGateway.replyToSession(sessionWebhook, "报备暂未完成，请稍后回复“确认”重试。");
        }
    }

    private void replyFinalConfirmation(ConversationSession session, String webhook) {
        robotGateway.replyToSession(webhook, confirmationText(session) + "\n附件：未上传"
                + "\n审批流程：部门主管 → CEO\n固定抄送：模板配置的4人"
                + "\n回复“确认”提交 OA，回复“取消”结束。");
    }

    private boolean isCancelOrModify(ConversationSession session, String content, String userId, String webhook) {
        if ("取消".equals(content)) {
            sessionRepository.delete(session);
            robotGateway.replyToSession(webhook, "本次报备已取消。");
            return true;
        }
        if ("修改".equals(content)) {
            session.restart();
            robotGateway.replyToSession(webhook, "已重新填写。\n" + FILING_GUIDE);
            return true;
        }
        return false;
    }

    private String submissionText(FilingRegistrationResult result, String recipients) {
        if (result.filing().getRiskLevel() == com.company.aireportbot.domain.RiskLevel.HIGH) {
            String status = switch (result.filing().getOaStatus()) {
                case WAITING_USER -> "已发送 OA 模板，请填写并提交后完成报备";
                case SUBMITTED, PENDING -> "已提交";
                case NOT_CONFIGURED -> "未配置 OA 模板入口";
                case CREATE_FAILED -> "发送失败，可重试";
                default -> "待处理";
            };
            return "高风险报备" + status + "。\n报备编号：" + result.filing().getFilingNo()
                    + "\n风险信号：" + result.filing().getRiskSignalCount() + "/5"
                    + "\nOA 状态：" + status
                    + (result.filing().getOaProcessInstanceId() == null ? "" : "，流程编号：" + result.filing().getOaProcessInstanceId());
        }
        return "一般风险报备成功。\n报备编号：" + result.filing().getFilingNo()
                + "\n通知对象：" + recipients
                + "\n通知成功：" + result.successCount() + " 人";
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
