package com.company.aireportbot.service;

import com.company.aireportbot.domain.EmployeeProfile;
import com.company.aireportbot.domain.NotificationStatus;
import com.company.aireportbot.domain.NotifyStatus;
import com.company.aireportbot.domain.OaStartResult;
import com.company.aireportbot.domain.RiskLevel;
import com.company.aireportbot.domain.SendResult;
import com.company.aireportbot.domain.UserSummary;
import com.company.aireportbot.entity.AttachmentDraft;
import com.company.aireportbot.entity.ConversationSession;
import com.company.aireportbot.entity.FilingRecord;
import com.company.aireportbot.entity.NotificationRecord;
import com.company.aireportbot.integration.OrganizationDirectory;
import com.company.aireportbot.integration.RobotGateway;
import com.company.aireportbot.integration.OaGateway;
import com.company.aireportbot.repository.FilingRecordRepository;
import com.company.aireportbot.repository.NotificationRecordRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class FilingService {

    private final FilingRecordRepository filingRepository;
    private final NotificationRecordRepository notificationRepository;
    private final OrganizationDirectory organizationDirectory;
    private final RobotGateway robotGateway;
    private final OaGateway oaGateway;

    public FilingService(FilingRecordRepository filingRepository,
                         NotificationRecordRepository notificationRepository,
                         OrganizationDirectory organizationDirectory,
                         RobotGateway robotGateway,
                         OaGateway oaGateway) {
        this.filingRepository = filingRepository;
        this.notificationRepository = notificationRepository;
        this.organizationDirectory = organizationDirectory;
        this.robotGateway = robotGateway;
        this.oaGateway = oaGateway;
    }

    @Transactional
    public FilingRegistrationResult register(ConversationSession session) {
        return register(session, List.of());
    }

    @Transactional
    public FilingRegistrationResult register(ConversationSession session, List<AttachmentDraft> attachments) {
        EmployeeProfile employee = organizationDirectory.resolveEmployee(session.getUserId());
        List<UserSummary> supervisors = organizationDirectory.resolveSupervisors(employee);
        List<UserSummary> ccRecipients = session.getCcRecipients().stream()
                .filter(recipient -> !recipient.userId().equals(session.getUserId()))
                .toList();
        List<UserSummary> allRecipients = mergeRecipients(supervisors, ccRecipients);
        FilingRecord filing = filingRepository.save(new FilingRecord(
                nextFilingNo(), employee, session.getAiTool(), session.getPurpose(), session.getUsageScenario(),
                Boolean.TRUE.equals(session.getRiskQ1()), Boolean.TRUE.equals(session.getRiskQ2()),
                Boolean.TRUE.equals(session.getRiskQ3()), Boolean.TRUE.equals(session.getRiskQ4()),
                Boolean.TRUE.equals(session.getRiskQ5())));
        filing.setCcRecipients(ccRecipients);

        if (filing.getRiskLevel() == RiskLevel.HIGH) {
            String formUrl = oaGateway.highRiskApprovalUrl(filing);
            if (StringUtils.hasText(formUrl)) {
                SendResult sendResult = robotGateway.sendSingleChatMarkdown(session.getUserId(), "高风险报备待处理",
                        "高风险报备需要填写 OA 审批模板，请点击下方链接完成填写并提交。\n\n"
                                + "[点击填写 OA 审批](" + formUrl + ")\n\n报备编号：" + filing.getFilingNo());
                if (sendResult.success()) filing.markOaWaitingUser();
                else filing.applyOaResult(OaStartResult.failed(sendResult.errorMessage()));
            } else filing.applyOaResult(OaStartResult.notConfigured());
            sendHighRiskCcNotifications(filing, ccRecipients);
            filing.updateNotifyStatus(NotifyStatus.NOT_REQUIRED);
            return new FilingRegistrationResult(filingRepository.save(filing), List.of(), 0);
        }

        if (allRecipients.isEmpty()) {
            filing.updateNotifyStatus(NotifyStatus.NO_RECIPIENT);
            return new FilingRegistrationResult(filing, List.of(), 0);
        }

        List<String> names = new ArrayList<>();
        long successes = 0;
        for (UserSummary supervisor : allRecipients) {
            names.add(supervisor.name());
            NotificationRecord notification = notificationRepository.save(
                    new NotificationRecord(filing.getId(), supervisor));
            SendResult result = robotGateway.sendSingleChat(supervisor.userId(), supervisorMessage(filing));
            notification.applyResult(result);
            if (result.success()) successes++;
        }
        filing.updateNotifyStatus(successes == allRecipients.size()
                ? NotifyStatus.SUCCESS
                : successes == 0 ? NotifyStatus.FAILED : NotifyStatus.PARTIAL_FAILURE);
        return new FilingRegistrationResult(filing, names, successes);
    }

    @SafeVarargs
    private final List<UserSummary> mergeRecipients(List<UserSummary>... groups) {
        Map<String, UserSummary> unique = new LinkedHashMap<>();
        for (List<UserSummary> group : groups) {
            if (group != null) group.forEach(item -> {
                if (item != null && StringUtils.hasText(item.userId())) unique.putIfAbsent(item.userId(), item);
            });
        }
        return List.copyOf(unique.values());
    }

    private void sendHighRiskCcNotifications(FilingRecord filing, List<UserSummary> recipients) {
        for (UserSummary recipient : recipients) {
            NotificationRecord notification = notificationRepository.save(
                    new NotificationRecord(filing.getId(), recipient));
            SendResult result = robotGateway.sendSingleChat(recipient.userId(), highRiskCcMessage(filing));
            notification.applyResult(result);
        }
    }

    @Transactional(readOnly = true)
    public Page<FilingRecord> search(String reporterName, String departmentName, NotifyStatus status, RiskLevel riskLevel,
                                     LocalDate startDate, LocalDate endDate, Pageable pageable) {
        Specification<FilingRecord> spec = Specification.where(null);
        if (StringUtils.hasText(reporterName)) {
            spec = spec.and((root, query, cb) -> cb.like(root.get("reporterName"), "%" + reporterName.trim() + "%"));
        }
        if (StringUtils.hasText(departmentName)) {
            spec = spec.and((root, query, cb) -> cb.like(root.get("departments").as(String.class),
                    "%" + departmentName.trim() + "%"));
        }
        if (status != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("notifyStatus"), status));
        }
        if (riskLevel != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("riskLevel"), riskLevel));
        }
        if (startDate != null) {
            spec = spec.and((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("filingTime"), startDate.atStartOfDay()));
        }
        if (endDate != null) {
            spec = spec.and((root, query, cb) -> cb.lessThanOrEqualTo(root.get("filingTime"), endDate.atTime(LocalTime.MAX)));
        }
        return filingRepository.findAll(spec, pageable);
    }

    @Transactional(readOnly = true)
    public FilingRecord requireById(Long id) {
        return filingRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Filing record not found: " + id));
    }

    @Transactional(readOnly = true)
    public List<NotificationRecord> notifications(Long filingId) {
        return notificationRepository.findByFilingIdOrderByIdAsc(filingId);
    }

    @Transactional
    public NotificationRecord retryNotification(Long id) {
        NotificationRecord record = notificationRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Notification not found: " + id));
        FilingRecord filing = requireById(record.getFilingId());
        boolean highRiskCc = filing.getRiskLevel() == RiskLevel.HIGH
                && filing.getCcRecipients().stream().anyMatch(item -> item.userId().equals(record.getReceiverId()));
        SendResult result = robotGateway.sendSingleChat(record.getReceiverId(),
                highRiskCc ? highRiskCcMessage(filing) : supervisorMessage(filing));
        record.applyResult(result);
        refreshFilingNotifyStatus(filing);
        return record;
    }

    @Transactional
    public FilingRecord retryOa(Long id) {
        FilingRecord filing = requireById(id);
        if (filing.getRiskLevel() != RiskLevel.HIGH) {
            throw new IllegalArgumentException("Only high-risk filings have an OA approval");
        }
        String formUrl = oaGateway.highRiskApprovalUrl(filing);
        if (StringUtils.hasText(formUrl)) {
            SendResult result = robotGateway.sendSingleChatMarkdown(filing.getReporterId(), "高风险报备待处理",
                    "高风险报备需要填写 OA 审批模板，请点击下方链接完成填写并提交。\n\n"
                            + "[点击填写 OA 审批](" + formUrl + ")\n\n报备编号：" + filing.getFilingNo());
            if (result.success()) filing.markOaWaitingUser();
            else filing.applyOaResult(OaStartResult.failed(result.errorMessage()));
        } else filing.applyOaResult(OaStartResult.notConfigured());
        filing.updateNotifyStatus(NotifyStatus.NOT_REQUIRED);
        return filingRepository.save(filing);
    }

    @Transactional
    public FilingRecord completeOa(String filingNo, String processInstanceId) {
        FilingRecord filing = filingRepository.findByFilingNo(filingNo)
                .orElseThrow(() -> new IllegalArgumentException("Filing record not found: " + filingNo));
        if (filing.getRiskLevel() != RiskLevel.HIGH) throw new IllegalArgumentException("Only high-risk filings have OA");
        if (filing.getOaStatus() != com.company.aireportbot.domain.OaStatus.SUBMITTED) {
            filing.markOaSubmitted(processInstanceId);
            filingRepository.save(filing);
            robotGateway.sendSingleChat(filing.getReporterId(), "高风险报备已完成，OA 已提交。\n报备编号：" + filing.getFilingNo());
        }
        return filing;
    }

    @Transactional
    public void retryFailedNotifications(int maxRetryCount) {
        List<NotificationRecord> failed = notificationRepository
                .findTop100ByStatusAndRetryCountLessThanOrderByIdAsc(NotificationStatus.FAILED, maxRetryCount);
        failed.forEach(record -> retryNotification(record.getId()));
    }

    private void refreshFilingNotifyStatus(FilingRecord filing) {
        List<NotificationRecord> all = notificationRepository.findByFilingIdOrderByIdAsc(filing.getId());
        if (filing.getRiskLevel() == RiskLevel.HIGH) {
            filing.updateNotifyStatus(NotifyStatus.NOT_REQUIRED);
            return;
        }
        long success = all.stream().filter(n -> n.getStatus() == NotificationStatus.SUCCESS).count();
        filing.updateNotifyStatus(success == all.size()
                ? NotifyStatus.SUCCESS
                : success == 0 ? NotifyStatus.FAILED : NotifyStatus.PARTIAL_FAILURE);
    }

    private String nextFilingNo() {
        String time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        String suffix = UUID.randomUUID().toString().substring(0, 4).toUpperCase(Locale.ROOT);
        return "AI-" + time + "-" + suffix;
    }

    private String supervisorMessage(FilingRecord filing) {
        return "AI 使用报备通知\n"
                + "报备编号：" + filing.getFilingNo() + "\n"
                + "报备人：" + filing.getReporterName() + "\n"
                + "部门：" + (filing.getDepartmentName() == null ? "未获取" : filing.getDepartmentName()) + "\n"
                + "AI 工具：" + filing.getAiTool() + "\n"
                + "使用事项：" + filing.getPurpose() + "\n"
                + "使用场景：" + filing.getUsageScenario() + "\n"
                + "报备时间：" + filing.getFilingTime().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
    }

    private String highRiskCcMessage(FilingRecord filing) {
        return "高风险 AI 使用报备知会\n"
                + "报备人：" + filing.getReporterName() + "\n"
                + "报备编号：" + filing.getFilingNo() + "\n"
                + "OA 审批已发起，请知悉。";
    }
}
