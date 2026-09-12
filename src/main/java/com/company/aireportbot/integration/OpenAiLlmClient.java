package com.company.aireportbot.integration;

import com.company.aireportbot.config.LlmProperties;
import com.company.aireportbot.config.LlmProtocol;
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
class OpenAiLlmClient implements LlmProtocolClient {

    private static final Logger log = LoggerFactory.getLogger(OpenAiLlmClient.class);

    private final LlmProperties properties;
    private final ObjectMapper objectMapper;
    private final LlmRequestExecutor requestExecutor;
    private final RestClient restClient;

    OpenAiLlmClient(LlmProperties properties, ObjectMapper objectMapper, LlmRequestExecutor requestExecutor) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.requestExecutor = requestExecutor;
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.getTimeout());
        requestFactory.setReadTimeout(properties.getTimeout());
        this.restClient = RestClient.builder().requestFactory(requestFactory).build();
    }

    @Override
    public LlmProtocol protocol() {
        return LlmProtocol.OPENAI;
    }

    @Override
    public Optional<String> generate(String systemPrompt, String userPrompt) {
        LlmHttpResponse rawResponse = requestExecutor.execute("openai", () -> restClient.post()
                .uri(apiUrl())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.getApiKey())
                .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                .contentType(MediaType.APPLICATION_JSON)
                .body(requestBody(systemPrompt, userPrompt))
                .exchange((requestData, responseData) -> new LlmHttpResponse(
                        responseData.getStatusCode().value(),
                        responseData.getHeaders().getContentType(),
                        responseData.getBody().readAllBytes())));
        String response = new String(rawResponse.body(), StandardCharsets.UTF_8);
        log.info("OpenAI response: status={}, apiMode={}, contentType={}, bytes={}",
                rawResponse.status(), properties.getApiMode(), rawResponse.contentType(), rawResponse.body().length);
        if (rawResponse.status() < 200 || rawResponse.status() >= 300) {
            log.warn("OpenAI request returned HTTP {}; response preview={}",
                    rawResponse.status(), LlmResponseSupport.preview(response));
            return Optional.empty();
        }
        return responseText(response);
    }

    private Map<String, Object> requestBody(String systemPrompt, String userPrompt) {
        if (isResponsesApi()) {
            return Map.of(
                    "model", properties.getModel(),
                    "instructions", systemPrompt,
                    "input", userPrompt,
                    "stream", false
            );
        }
        return Map.of(
                "model", properties.getModel(),
                "stream", false,
                "messages", List.of(
                        Map.of("role", "system", "content", systemPrompt),
                        Map.of("role", "user", "content", userPrompt)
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

    private Optional<String> responseText(String response) {
        try {
            JsonNode root = objectMapper.readTree(normalizeResponse(response));
            String content = isResponsesApi()
                    ? responsesOutputText(root)
                    : root.path("choices").path(0).path("message").path("content").asText();
            if (!StringUtils.hasText(content)) {
                log.warn("OpenAI response content is empty; apiMode={}, response preview={}",
                        properties.getApiMode(), LlmResponseSupport.preview(response));
                return Optional.empty();
            }
            return Optional.of(content);
        } catch (Exception ex) {
            log.warn("Unable to parse OpenAI response: {}; preview={}",
                    ex.getMessage(), LlmResponseSupport.preview(response));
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
            // The response parser below reports a concise error with a truncated preview.
        }
        return data;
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

}
