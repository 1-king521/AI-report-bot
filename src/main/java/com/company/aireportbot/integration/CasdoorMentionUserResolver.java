package com.company.aireportbot.integration;

import com.company.aireportbot.config.CasdoorProperties;
import com.company.aireportbot.domain.ParsedMention;
import com.company.aireportbot.domain.UserResolution;
import com.company.aireportbot.domain.UserSummary;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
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
public class CasdoorMentionUserResolver implements MentionUserResolver {
    private static final Logger log = LoggerFactory.getLogger(CasdoorMentionUserResolver.class);

    private final CasdoorProperties properties;
    private final RestClient restClient;
    private volatile String cachedToken;
    private volatile Instant tokenExpiresAt = Instant.EPOCH;

    public CasdoorMentionUserResolver(CasdoorProperties properties) {
        this.properties = properties;
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.getTimeout());
        requestFactory.setReadTimeout(properties.getTimeout());
        this.restClient = RestClient.builder()
                .baseUrl(removeTrailingSlash(properties.getBaseUrl()))
                .requestFactory(requestFactory)
                .build();
    }

    @Override
    public UserResolution resolve(ParsedMention mention) {
        if (!properties.isEnabled()) {
            return UserResolution.of(UserResolution.Status.ERROR, "Casdoor 用户查询未启用");
        }
        try {
            for (Query query : queriesFor(mention)) {
                List<JsonNode> matches = exactMatches(query);
                if (matches.isEmpty()) continue;
                if (matches.size() > 1) {
                    return UserResolution.of(UserResolution.Status.AMBIGUOUS,
                            "按" + query.label() + "“" + query.value() + "”匹配到多位用户");
                }
                JsonNode user = matches.getFirst();
                String dingtalk = text(user, "dingtalk");
                if (!StringUtils.hasText(dingtalk) || "null".equalsIgnoreCase(dingtalk)) {
                    return UserResolution.of(UserResolution.Status.MISSING_DINGTALK,
                            "用户“" + displayName(user, mention) + "”没有 dingtalk 字段");
                }
                return UserResolution.found(new UserSummary(dingtalk.trim(), displayName(user, mention)));
            }
            return UserResolution.of(UserResolution.Status.NOT_FOUND,
                    "未找到 @" + mention.rawMention() + " 对应的用户");
        } catch (RuntimeException ex) {
            log.warn("Casdoor user resolution failed for @{}: {}", mention.rawMention(), ex.getMessage(), ex);
            return UserResolution.of(UserResolution.Status.ERROR, "Casdoor 用户查询失败");
        }
    }

    public List<JsonNode> searchUsers(String keyword) {
        if (!properties.isEnabled() || !StringUtils.hasText(keyword)) return List.of();
        Map<String, JsonNode> unique = new java.util.LinkedHashMap<>();
        for (String field : List.of("displayName", "tag", "realName")) {
            JsonNode response = restClient.get().uri(builder -> builder.path("/api/get-users")
                    .queryParam("owner", properties.getOrganization()).queryParam("p", 1)
                    .queryParam("pageSize", Math.min(properties.getPageSize(), 20))
                    .queryParam("field", field).queryParam("value", keyword.trim()).build())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken()).retrieve().body(JsonNode.class);
            JsonNode data = response == null ? null : response.path("data");
            if (data != null && data.isArray()) for (JsonNode user : data) {
                String id = user.path("id").asText();
                if (StringUtils.hasText(id)) unique.putIfAbsent(id, user);
            }
        }
        return new ArrayList<>(unique.values());
    }

    private List<Query> queriesFor(ParsedMention mention) {
        List<Query> queries = new ArrayList<>();
        Set<String> unique = new LinkedHashSet<>();
        if (StringUtils.hasText(mention.displayName())) {
            addQuery(queries, unique, "displayName", mention.displayName(), "姓名和花名");
        }
        addQuery(queries, unique, "tag", mention.tag(), "花名");
        addQuery(queries, unique, "realName", mention.realName(), "真实姓名");
        if (StringUtils.hasText(mention.keyword())) {
            addQuery(queries, unique, "tag", mention.keyword(), "花名");
            addQuery(queries, unique, "realName", mention.keyword(), "真实姓名");
        }
        return queries;
    }

    private void addQuery(List<Query> queries, Set<String> unique, String field, String value, String label) {
        if (!StringUtils.hasText(value)) return;
        String trimmed = value.trim();
        if (unique.add(field + "\u0000" + trimmed)) queries.add(new Query(field, trimmed, label));
    }

    private List<JsonNode> exactMatches(Query query) {
        JsonNode response = restClient.get()
                .uri(builder -> builder.path("/api/get-users")
                        .queryParam("owner", properties.getOrganization())
                        .queryParam("p", 1)
                        .queryParam("pageSize", properties.getPageSize())
                        .queryParam("field", query.field())
                        .queryParam("value", query.value())
                        .build())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken())
                .retrieve()
                .body(JsonNode.class);
        if (response == null || !"ok".equalsIgnoreCase(response.path("status").asText())) {
            throw new IllegalStateException("Casdoor get-users failed: "
                    + (response == null ? "empty response" : response.path("msg").asText("unknown error")));
        }
        JsonNode data = response.path("data");
        if (!data.isArray()) throw new IllegalStateException("Casdoor get-users returned non-array data");
        List<JsonNode> matches = new ArrayList<>();
        for (JsonNode user : data) {
            String actual = text(user, query.field());
            boolean equal = "displayName".equals(query.field())
                    ? normalizeDisplayName(actual).equals(normalizeDisplayName(query.value()))
                    : actual.trim().equals(query.value().trim());
            if (equal) matches.add(user);
        }
        return matches;
    }

    private synchronized String accessToken() {
        if (StringUtils.hasText(cachedToken) && Instant.now().isBefore(tokenExpiresAt.minusSeconds(60))) {
            return cachedToken;
        }
        JsonNode response = restClient.post()
                .uri("/api/login/oauth/access_token")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "grant_type", "client_credentials",
                        "client_id", properties.getClientId(),
                        "client_secret", properties.getClientSecret()))
                .retrieve()
                .body(JsonNode.class);
        String token = response == null ? "" : response.path("access_token").asText();
        if (!StringUtils.hasText(token)) throw new IllegalStateException("Casdoor access token response is empty");
        cachedToken = token;
        long expiresIn = response.path("expires_in").asLong(7200);
        tokenExpiresAt = Instant.now().plusSeconds(Math.max(expiresIn, 120));
        return cachedToken;
    }

    private String displayName(JsonNode user, ParsedMention mention) {
        String displayName = text(user, "displayName");
        if (StringUtils.hasText(displayName)) return displayName.trim();
        if (StringUtils.hasText(mention.displayName())) return mention.displayName().trim();
        if (StringUtils.hasText(mention.rawMention())) return mention.rawMention().trim();
        return "未知用户";
    }

    private String text(JsonNode node, String field) {
        String value = node.path(field).asText("");
        return value == null ? "" : value;
    }

    private String normalizeDisplayName(String value) {
        return value == null ? "" : value.trim().replace('（', '(').replace('）', ')');
    }

    private static String removeTrailingSlash(String value) {
        if (value == null) return "";
        String result = value.trim();
        while (result.endsWith("/")) result = result.substring(0, result.length() - 1);
        return result;
    }

    private record Query(String field, String value, String label) {
    }
}
