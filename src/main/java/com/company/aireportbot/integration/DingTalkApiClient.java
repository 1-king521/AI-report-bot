package com.company.aireportbot.integration;

import com.company.aireportbot.config.DingTalkProperties;
import com.company.aireportbot.domain.EmployeeProfile;
import com.company.aireportbot.domain.DepartmentSummary;
import com.company.aireportbot.domain.SendResult;
import com.company.aireportbot.domain.UserSummary;
import com.company.aireportbot.entity.FilingRecord;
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
    private static final String USER_LIST_URL = "https://oapi.dingtalk.com/topapi/v2/user/list?access_token={token}";
    private static final String SINGLE_CHAT_URL = "https://api.dingtalk.com/v1.0/robot/oToMessages/batchSend";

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
    }

    @Override
    public EmployeeProfile resolveEmployee(String userId) {
        JsonNode user = getUser(userId);
        String name = text(user, "name", userId);
        List<DepartmentSummary> departments = new ArrayList<>();
        JsonNode departmentIds = user.path("dept_id_list");
        if (departmentIds.isArray()) {
            for (JsonNode departmentId : departmentIds) {
                Long id = longValue(departmentId);
                if (id == null) continue;
                JsonNode department = getDepartment(id);
                departments.add(new DepartmentSummary(id, text(department, "name", String.valueOf(id))));
            }
        }
        return new EmployeeProfile(userId, name, departments);
    }

    @Override
    public List<UserSummary> resolveSupervisors(EmployeeProfile employee) {
        Set<String> ids = new LinkedHashSet<>();
        for (DepartmentSummary department : employee.departments()) {
            addSupervisorsFromDepartment(employee.userId(), department.id(), ids);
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
    public List<UserSummary> searchUsersByName(String name) {
        if (!StringUtils.hasText(name)) return List.of();
        List<UserSummary> matches = new ArrayList<>();
        Set<Long> departments = new LinkedHashSet<>();
        collectDepartmentIds(properties.getOrganizationRootDepartmentId(), departments, 0);
        for (Long departmentId : departments) {
            long cursor = 0;
            boolean more;
            do {
                JsonNode response = restClient.post().uri(USER_LIST_URL, accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("dept_id", departmentId, "cursor", cursor, "size", 100,
                                "contain_access_limit", true))
                        .retrieve().body(JsonNode.class);
                JsonNode result = checkedResult(response, "search users by name");
                JsonNode users = result.path("list");
                if (users.isArray()) for (JsonNode user : users) {
                    String userName = text(user, "name", "");
                    String userId = text(user, "userid", "");
                    if (name.equals(userName) && StringUtils.hasText(userId)) {
                        matches.add(new UserSummary(userId, userName));
                    }
                }
                more = result.path("has_more").asBoolean(false);
                cursor = result.path("next_cursor").asLong(-1);
            } while (more && cursor >= 0);
        }
        Map<String, UserSummary> unique = new java.util.LinkedHashMap<>();
        for (UserSummary match : matches) unique.putIfAbsent(match.userId(), match);
        return new ArrayList<>(unique.values());
    }

    private void collectDepartmentIds(Long departmentId, Set<Long> result, int depth) {
        if (departmentId == null || departmentId <= 0 || depth > properties.getMaxDepartmentDepth()
                || !result.add(departmentId)) return;
        JsonNode department = getDepartment(departmentId);
        JsonNode children = department.path("sub_dept_id_list");
        if (children.isArray()) for (JsonNode child : children) {
            Long id = longValue(child);
            if (id != null) collectDepartmentIds(id, result, depth + 1);
        }
    }

    private void addSupervisorsFromDepartment(String employeeId, Long departmentId, Set<String> ids) {
        int depth = 0;
        Long currentDepartmentId = departmentId;
        while (currentDepartmentId != null && currentDepartmentId > 0
                && depth++ < properties.getMaxDepartmentDepth()) {
            JsonNode department = getDepartment(currentDepartmentId);
            List<String> managers = managerIds(department);
            managers.stream()
                    .filter(id -> !id.equals(employeeId))
                    .forEach(ids::add);
            if (managers.stream().anyMatch(id -> !id.equals(employeeId))) {
                return;
            }
            currentDepartmentId = longValue(department.path("parent_id"));
        }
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
    public SendResult sendSingleChatMarkdown(String userId, String title, String markdown) {
        if (!StringUtils.hasText(properties.getRobotCode())) return SendResult.failed("DINGTALK_ROBOT_CODE is not configured");
        try {
            String msgParam = objectMapper.writeValueAsString(Map.of("title", title, "text", markdown));
            JsonNode response = restClient.post().uri(SINGLE_CHAT_URL)
                    .header("x-acs-dingtalk-access-token", accessToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("robotCode", properties.getRobotCode(), "userIds", List.of(userId),
                            "msgKey", "sampleMarkdown", "msgParam", msgParam))
                    .retrieve().body(JsonNode.class);
            if (response == null) return SendResult.failed("Empty DingTalk single chat response");
            String errorCode = response.path("code").asText();
            if (StringUtils.hasText(errorCode) && !"0".equals(errorCode)) {
                return SendResult.failed("DingTalk single chat error " + errorCode + ": " + response.path("message").asText("Unknown error"));
            }
            return SendResult.ok();
        } catch (RuntimeException | JsonProcessingException ex) {
            log.error("Failed to send DingTalk markdown single chat to {}", userId, ex);
            return SendResult.failed(ex.getMessage());
        }
    }

    @Override
    public String highRiskApprovalUrl(FilingRecord filing) {
        String template = properties.getOaFormUrl();
        if (!StringUtils.hasText(template)) return "";
        return template.replace("{filingNo}", filing.getFilingNo());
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
