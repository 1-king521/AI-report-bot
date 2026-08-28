package com.company.aireportbot.integration;

import com.company.aireportbot.config.DingTalkProperties;
import com.company.aireportbot.domain.EmployeeProfile;
import com.company.aireportbot.domain.SendResult;
import com.company.aireportbot.domain.UserSummary;
import com.company.aireportbot.domain.OaStartResult;
import com.company.aireportbot.entity.FilingRecord;
import com.company.aireportbot.entity.AttachmentDraft;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
@ConditionalOnProperty(prefix = "dingtalk", name = "enabled", havingValue = "true")
public class DingTalkApiClient implements OrganizationDirectory, RobotGateway, OaGateway {

    private static final Logger log = LoggerFactory.getLogger(DingTalkApiClient.class);
    private static final String TOKEN_URL = "https://api.dingtalk.com/v1.0/oauth2/accessToken";
    private static final String USER_URL = "https://oapi.dingtalk.com/topapi/v2/user/get?access_token={token}";
    private static final String DEPT_URL = "https://oapi.dingtalk.com/topapi/v2/department/get?access_token={token}";
    private static final String SINGLE_CHAT_URL = "https://api.dingtalk.com/v1.0/robot/oToMessages/batchSend";
    private static final String OA_CREATE_URL = "https://api.dingtalk.com/v1.0/workflow/processInstances";

    private final DingTalkProperties properties;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    private volatile String cachedToken;
    private volatile Instant tokenExpiresAt = Instant.EPOCH;

    public DingTalkApiClient(DingTalkProperties properties, RestClient.Builder builder, ObjectMapper objectMapper) {
        this.properties = properties;
        this.restClient = builder.build();
        this.objectMapper = objectMapper;
        requireConfiguration("DINGTALK_CLIENT_ID", properties.getClientId());
        requireConfiguration("DINGTALK_CLIENT_SECRET", properties.getClientSecret());
        requireConfiguration("DINGTALK_ROBOT_CODE", properties.getRobotCode());
        if (!StringUtils.hasText(properties.getOaProcessCode())) {
            log.error("DINGTALK_OA_PROCESS_CODE is not configured: low-risk filings remain available, "
                    + "but high-risk filings cannot create DingTalk OA approvals");
        }
    }

    @Override
    public EmployeeProfile resolveEmployee(String userId) {
        JsonNode user = getUser(userId);
        String name = text(user, "name", userId);
        Long deptId = firstLong(user.path("dept_id_list"));
        if (deptId == null) {
            return new EmployeeProfile(userId, name, null, null);
        }
        JsonNode dept = getDepartment(deptId);
        return new EmployeeProfile(userId, name, deptId, text(dept, "name", String.valueOf(deptId)));
    }

    @Override
    public List<UserSummary> resolveSupervisors(EmployeeProfile employee) {
        Set<String> ids = new LinkedHashSet<>();
        Long deptId = employee.primaryDepartmentId();
        int depth = 0;
        while (deptId != null && deptId > 0 && depth++ < properties.getMaxDepartmentDepth()) {
            JsonNode dept = getDepartment(deptId);
            managerIds(dept).stream()
                    .filter(id -> !id.equals(employee.userId()))
                    .forEach(ids::add);
            if (!ids.isEmpty()) {
                break;
            }
            deptId = longValue(dept.path("parent_id"));
        }
        if (ids.isEmpty()) {
            properties.getFallbackSupervisorUserIds().stream()
                    .filter(StringUtils::hasText)
                    .filter(id -> !id.equals(employee.userId()))
                    .forEach(ids::add);
        }
        List<UserSummary> result = new ArrayList<>();
        for (String id : ids) {
            try {
                result.add(new UserSummary(id, text(getUser(id), "name", id)));
            } catch (RuntimeException ex) {
                log.warn("Unable to resolve supervisor name for {}", id, ex);
                result.add(new UserSummary(id, id));
            }
        }
        return result;
    }

    @Override
    public void replyToSession(String sessionWebhook, String content) {
        if (!StringUtils.hasText(sessionWebhook)) {
            log.warn("Session webhook is empty, reply skipped: {}", content);
            return;
        }
        restClient.post()
                .uri(sessionWebhook)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("msgtype", "text", "text", Map.of("content", content)))
                .retrieve()
                .toBodilessEntity();
    }

    @Override
    public SendResult sendSingleChat(String userId, String content) {
        if (!StringUtils.hasText(properties.getRobotCode())) {
            return SendResult.failed("DINGTALK_ROBOT_CODE is not configured");
        }
        try {
            String msgParam = objectMapper.writeValueAsString(Map.of("content", content));
            JsonNode response = restClient.post()
                    .uri(SINGLE_CHAT_URL)
                    .header("x-acs-dingtalk-access-token", accessToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "robotCode", properties.getRobotCode(),
                            "userIds", List.of(userId),
                            "msgKey", "sampleText",
                            "msgParam", msgParam
                    ))
                    .retrieve()
                    .body(JsonNode.class);
            if (response == null) {
                return SendResult.failed("Empty DingTalk single-chat response");
            }
            String errorCode = response.path("code").asText();
            if (StringUtils.hasText(errorCode) && !"0".equals(errorCode)) {
                return SendResult.failed("DingTalk single-chat error " + errorCode + ": "
                        + response.path("message").asText("Unknown error"));
            }
            return SendResult.ok();
        } catch (RuntimeException | JsonProcessingException ex) {
            log.error("Failed to send DingTalk single chat to {}", userId, ex);
            return SendResult.failed(ex.getMessage());
        }
    }

    @Override
    public OaStartResult startHighRiskApproval(FilingRecord filing) {
        return startHighRiskApproval(filing, List.of());
    }

    @Override
    public OaStartResult startHighRiskApproval(FilingRecord filing, List<AttachmentDraft> attachments) {
        if (!StringUtils.hasText(properties.getOaProcessCode())) {
            log.error("Unable to create DingTalk OA approval for high-risk filing {}: "
                    + "DINGTALK_OA_PROCESS_CODE is not configured", filing.getFilingNo());
            return OaStartResult.notConfigured();
        }
        try {
            String forms = objectMapper.writeValueAsString(List.of(
                    Map.of("name", "使用AI平台/工具名称", "value", normalizeAiTool(filing.getAiTool()), "componentType", "DDSelectField"),
                    Map.of("name", "内容说明", "value", filing.getPurpose()),
                    Map.of("name", "使用场景描述", "value", filing.getUsageScenario()),
                    Map.of("name", properties.getOaAttachmentFieldName(), "value", attachmentValue(attachments), "componentType", "DDAttachment")
            ));
            Map<String, Object> body = new java.util.LinkedHashMap<>();
            body.put("processCode", properties.getOaProcessCode());
            body.put("originatorUserId", filing.getReporterId());
            body.put("deptId", filing.getDepartmentId());
            body.put("formComponentValues", objectMapper.readTree(forms));
            JsonNode response = restClient.post()
                    .uri(OA_CREATE_URL)
                    .header("x-acs-dingtalk-access-token", accessToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve().body(JsonNode.class);
            if (response == null) {
                return OaStartResult.failed("Empty OA response");
            }
            int errcode = response.path("errcode").asInt(0);
            if (errcode != 0) {
                return OaStartResult.failed("DingTalk OA error " + errcode + ": "
                        + response.path("errmsg").asText("Unknown error"));
            }
            String instanceId = response.path("instanceId").asText();
            if (!StringUtils.hasText(instanceId)) {
                return OaStartResult.failed(response.path("errmsg").asText("OA instance id is empty"));
            }
            return OaStartResult.started(instanceId);
        } catch (RuntimeException | JsonProcessingException ex) {
            log.error("Failed to create DingTalk OA approval for {}", filing.getFilingNo(), ex);
            return OaStartResult.failed(ex.getMessage());
        }
    }

    private String riskAnswers(FilingRecord filing) {
        return String.join(",", Boolean.toString(filing.isRiskQ1()), Boolean.toString(filing.isRiskQ2()),
                Boolean.toString(filing.isRiskQ3()), Boolean.toString(filing.isRiskQ4()), Boolean.toString(filing.isRiskQ5()));
    }

    private String normalizeAiTool(String value) {
        if (value == null) return "其他";
        String normalized = value.trim().toLowerCase(java.util.Locale.ROOT);
        if (normalized.contains("魔搭") || normalized.contains("modelscope")) return "魔搭社区";
        if (normalized.contains("midjourney") || normalized.equals("mj")) return "MidJourney";
        if (normalized.contains("可灵") || normalized.contains("kling")) return "可灵AI";
        if (normalized.contains("dall")) return "DALL-E 3";
        if (normalized.contains("neowow")) return "neowow";
        if (normalized.contains("小云雀") || normalized.equals("云雀")) return "小云雀";
        if (normalized.contains("漫屋") || normalized.contains("集合平台")) return "集合平台（漫屋）";
        return "其他";
    }

    private String attachmentValue(List<AttachmentDraft> attachments) throws JsonProcessingException {
        List<Map<String, Object>> values = new ArrayList<>();
        for (AttachmentDraft attachment : attachments) {
            if (!StringUtils.hasText(attachment.getOaFileId())) {
                throw new IllegalStateException("Attachment has not been uploaded to OA: " + attachment.getFileName());
            }
            Map<String, Object> value = new java.util.LinkedHashMap<>();
            value.put("spaceId", attachment.getSpaceId());
            value.put("fileName", attachment.getFileName());
            value.put("fileSize", String.valueOf(attachment.getFileSize() == null ? 0 : attachment.getFileSize()));
            value.put("fileType", attachment.getFileType());
            value.put("fileId", attachment.getOaFileId());
            values.add(value);
        }
        return objectMapper.writeValueAsString(values);
    }

    private void requireConfiguration(String name, String value) {
        if (!StringUtils.hasText(value)) {
            throw new IllegalStateException(name + " is required for real DingTalk integration");
        }
    }

    private synchronized String accessToken() {
        if (StringUtils.hasText(cachedToken) && Instant.now().isBefore(tokenExpiresAt.minusSeconds(60))) {
            return cachedToken;
        }
        JsonNode response = restClient.post()
                .uri(TOKEN_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("appKey", properties.getClientId(), "appSecret", properties.getClientSecret()))
                .retrieve()
                .body(JsonNode.class);
        if (response == null || !StringUtils.hasText(response.path("accessToken").asText())) {
            throw new IllegalStateException("DingTalk accessToken response is empty");
        }
        cachedToken = response.path("accessToken").asText();
        long expiresIn = response.path("expireIn").asLong(7200);
        tokenExpiresAt = Instant.now().plusSeconds(expiresIn);
        return cachedToken;
    }

    private JsonNode getUser(String userId) {
        JsonNode response = restClient.post()
                .uri(USER_URL, accessToken())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("userid", userId, "language", "zh_CN"))
                .retrieve()
                .body(JsonNode.class);
        return checkedResult(response, "query user " + userId);
    }

    private JsonNode getDepartment(Long deptId) {
        JsonNode response = restClient.post()
                .uri(DEPT_URL, accessToken())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("dept_id", deptId, "language", "zh_CN"))
                .retrieve()
                .body(JsonNode.class);
        return checkedResult(response, "query department " + deptId);
    }

    private JsonNode checkedResult(JsonNode response, String action) {
        if (response == null) {
            throw new IllegalStateException("Empty response while trying to " + action);
        }
        int errcode = response.path("errcode").asInt(0);
        if (errcode != 0) {
            throw new IllegalStateException(action + " failed: " + response.path("errmsg").asText());
        }
        JsonNode result = response.path("result");
        if (result.isMissingNode() || result.isNull()) {
            throw new IllegalStateException(action + " returned no result");
        }
        return result;
    }

    private List<String> managerIds(JsonNode dept) {
        JsonNode value = dept.path("dept_manager_userid_list");
        List<String> result = new ArrayList<>();
        if (value.isArray()) {
            value.forEach(node -> {
                if (StringUtils.hasText(node.asText())) result.add(node.asText());
            });
        } else if (value.isTextual()) {
            for (String item : value.asText().split(",")) {
                if (StringUtils.hasText(item)) result.add(item.trim());
            }
        }
        return result;
    }

    private Long firstLong(JsonNode array) {
        return array.isArray() && !array.isEmpty() ? longValue(array.get(0)) : null;
    }

    private Long longValue(JsonNode value) {
        if (value == null || value.isNull() || value.isMissingNode()) return null;
        if (value.isNumber()) return value.asLong();
        try {
            return Long.valueOf(value.asText());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String text(JsonNode node, String field, String fallback) {
        String value = node.path(field).asText();
        return StringUtils.hasText(value) ? value : fallback;
    }
}
