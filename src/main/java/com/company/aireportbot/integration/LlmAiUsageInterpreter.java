package com.company.aireportbot.integration;

import com.company.aireportbot.config.LlmProperties;
import com.company.aireportbot.domain.AiUsageExtraction;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
public class LlmAiUsageInterpreter implements AiUsageInterpreter {

    private static final Logger log = LoggerFactory.getLogger(LlmAiUsageInterpreter.class);
    private static final String SYSTEM_PROMPT = """
            你是企业 AI 使用报备机器人的信息提取器。用户一旦与机器人对话，就始终处于 AI 使用报备场景，
            不需要再次表达“我要报备”。请判断本轮消息是否包含可用于报备的有效信息，并提取 AI 工具名称、使用事项和使用场景。
            “我写了一篇报告”“整理了项目周报”等工作描述属于有效使用事项，即使本轮没有再次提到 AI；
            “用了豆包”“工具是 ChatGPT”等内容属于有效 AI 工具信息。
            使用场景表示 AI 产出的应用范围或去向，例如公司内部使用、客户交付、对外公开发布、产品功能或教学培训。
            使用事项描述“做了什么”，使用场景描述“用在哪里”；不要将两者混为一谈。
            问候、天气、闲聊、询问机器人身份等内容不是有效报备信息。
            结合已知字段理解用户是在补充缺失信息，但不要猜测用户未提供的工具或事项。
            只返回一个 JSON 对象，不要返回 Markdown 或解释：
            {"reportableContent":true,"aiTool":"工具名称或null","purpose":"具体事项或null","usageScenario":"应用场景或null","confidence":0.0}
            reportableContent 仅在本轮至少包含一个有效的 AI 工具、工作事项或使用场景时为 true。
            purpose 应简洁、忠实于原意，不添加用户没有说过的事实。
            """;

    private final LlmProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    public LlmAiUsageInterpreter(LlmProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.getTimeout());
        requestFactory.setReadTimeout(properties.getTimeout());
        this.restClient = RestClient.builder().requestFactory(requestFactory).build();
    }

    @Override
    public Optional<AiUsageExtraction> interpret(String message, String knownAiTool, String knownPurpose,
                                                 String knownUsageScenario) {
        if (!isConfigured()) {
            return Optional.empty();
        }
        try {
            //获取发送给大模型的提示词
            Map<String, Object> request = requestBody(message, knownAiTool, knownPurpose, knownUsageScenario);
            RawLlmResponse rawResponse = restClient.post()
                    .uri(apiUrl())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.getApiKey())
                    .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    //封装返回信息，可自己通过日志排查错误
                    .exchange((requestData, responseData) -> new RawLlmResponse(
                            responseData.getStatusCode().value(),
                            responseData.getHeaders().getContentType(),
                            responseData.getBody().readAllBytes()));
            String response = new String(rawResponse.body(), StandardCharsets.UTF_8);
            log.info("LLM response: status={}, contentType={}, bytes={}",
                    rawResponse.status(), rawResponse.contentType(), rawResponse.body().length);
            if (rawResponse.status() < 200 || rawResponse.status() >= 300) {
                log.warn("LLM request returned HTTP {}; response preview={}",
                        rawResponse.status(), preview(response));
                return Optional.empty();
            }
            Optional<AiUsageExtraction> extraction = parseResponse(response);
            extraction.ifPresent(value -> log.info(
                    "LLM extraction succeeded: reportableContent={}, hasAiTool={}, hasPurpose={}, confidence={}",
                    value.reportableContent(), value.hasAiTool(), value.hasPurpose(), value.confidence()));
            return extraction;
        } catch (RuntimeException ex) {
            log.warn("LLM extraction failed; message will not be written to filing: {}", ex.getMessage(), ex);
            return Optional.empty();
        }
    }

    private Optional<AiUsageExtraction> parseResponse(String response) {
        try {
            response = normalizeResponse(response);
            JsonNode root = objectMapper.readTree(response);
            String content = isResponsesApi()
                    ? responsesOutputText(root)
                    : root.path("choices").path(0).path("message").path("content").asText();
            if (!StringUtils.hasText(content)) {
                log.warn("LLM response content is empty; apiMode={}, response preview={}",
                        isResponsesApi() ? "responses" : "chat-completions",
                        preview(response));
                return Optional.empty();
            }
            JsonNode extracted = objectMapper.readTree(stripCodeFence(content));
            return Optional.of(new AiUsageExtraction(
                    extracted.path("reportableContent").asBoolean(false),
                    nullableText(extracted.get("aiTool")),
                    nullableText(extracted.get("purpose")),
                    nullableText(extracted.get("usageScenario")),
                    extracted.path("confidence").asDouble(0)
            ));
        } catch (Exception ex) {
            log.warn("Unable to parse LLM extraction response: {}; preview={}", ex.getMessage(), preview(response));
            return Optional.empty();
        }
    }

    private String normalizeResponse(String response) {
        String trimmed = response == null ? "" : response.trim();
        if (!trimmed.startsWith("data:")) {
            return trimmed;
        }
        String lastJson = "";
        for (String line : trimmed.split("\\R")) {
            if (!line.startsWith("data:")) {
                continue;
            }
            String data = line.substring("data:".length()).trim();
            if (!data.isEmpty() && !"[DONE]".equals(data)) {
                lastJson = completedResponseOrData(data);
            }
        }
        return lastJson;
    }

    private String completedResponseOrData(String data) {
        try {
            JsonNode event = objectMapper.readTree(data);
            if (event.has("response") && event.get("response").isObject()) {
                return event.get("response").toString();
            }
        } catch (Exception ignored) {
            // The caller will report a concise parse error with a truncated response preview.
        }
        return data;
    }

    private String preview(String value) {
        if (!StringUtils.hasText(value)) {
            return "<empty>";
        }
        String normalized = value.replaceAll("\\s+", " ");
        return normalized.length() <= 500 ? normalized : normalized.substring(0, 500) + "...";
    }

    private boolean isConfigured() {
        return properties.isEnabled()
                && StringUtils.hasText(properties.getBaseUrl())
                && StringUtils.hasText(properties.getApiKey())
                && StringUtils.hasText(properties.getModel());
    }

    private Map<String, Object> requestBody(String message, String knownAiTool, String knownPurpose,
                                            String knownUsageScenario) {
        String prompt = userPrompt(message, knownAiTool, knownPurpose, knownUsageScenario);
        if (isResponsesApi()) {
            return Map.of(
                    "model", properties.getModel(),
                    "instructions", SYSTEM_PROMPT,
                    "input", prompt,
                    "stream", false
            );
        }
        return Map.of(
                "model", properties.getModel(),
                "stream", false,
                "messages", List.of(
                        Map.of("role", "system", "content", SYSTEM_PROMPT),
                        Map.of("role", "user", "content", prompt)
                )
        );
    }

    private String apiUrl() {
        return properties.getBaseUrl().replaceAll("/+$", "")
                + (isResponsesApi() ? "/responses" : "/chat/completions");
    }

    private boolean isResponsesApi() {
        return "responses".equalsIgnoreCase(properties.getApiMode());
    }

    private String responsesOutputText(JsonNode root) {
        if (StringUtils.hasText(root.path("output_text").asText())) {
            return root.path("output_text").asText();
        }
        for (JsonNode output : root.path("output")) {
            for (JsonNode content : output.path("content")) {
                if ("output_text".equals(content.path("type").asText())) {
                    return content.path("text").asText();
                }
            }
        }
        return "";
    }

    private String userPrompt(String message, String knownAiTool, String knownPurpose, String knownUsageScenario) {
        return "已知 AI 工具：" + valueOrMissing(knownAiTool)
                + "\n已知使用事项：" + valueOrMissing(knownPurpose)
                + "\n已知使用场景：" + valueOrMissing(knownUsageScenario)
                + "\n用户本轮消息：" + message;
    }

    private String valueOrMissing(String value) {
        return StringUtils.hasText(value) ? value : "未提供";
    }

    private String nullableText(JsonNode node) {
        return node == null || node.isNull() || !StringUtils.hasText(node.asText()) ? null : node.asText();
    }

    private String stripCodeFence(String content) {
        String trimmed = content.trim();
        if (!trimmed.startsWith("```")) {
            return trimmed;
        }
        int firstLineEnd = trimmed.indexOf('\n');
        int closingFence = trimmed.lastIndexOf("```");
        return firstLineEnd >= 0 && closingFence > firstLineEnd
                ? trimmed.substring(firstLineEnd + 1, closingFence).trim()
                : trimmed;
    }

    private record RawLlmResponse(int status, MediaType contentType, byte[] body) {
        private RawLlmResponse {
            body = body == null ? new byte[0] : body;
        }
    }
}
