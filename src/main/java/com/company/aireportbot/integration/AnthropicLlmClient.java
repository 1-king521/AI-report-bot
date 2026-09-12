package com.company.aireportbot.integration;

import com.company.aireportbot.config.LlmProperties;
import com.company.aireportbot.config.LlmProtocol;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
class AnthropicLlmClient implements LlmProtocolClient {

    private static final Logger log = LoggerFactory.getLogger(AnthropicLlmClient.class);

    private final LlmProperties properties;
    private final ObjectMapper objectMapper;
    private final LlmRequestExecutor requestExecutor;
    private final RestClient restClient;

    AnthropicLlmClient(LlmProperties properties, ObjectMapper objectMapper, LlmRequestExecutor requestExecutor) {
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
        return LlmProtocol.ANTHROPIC;
    }

    @Override
    public Optional<String> generate(String systemPrompt, String userPrompt) {
        LlmHttpResponse rawResponse = requestExecutor.execute("anthropic", () -> restClient.post()
                .uri(properties.getBaseUrl().replaceAll("/+$", "") + "/messages")
                .header("x-api-key", properties.getApiKey())
                .header("anthropic-version", properties.getAnthropicVersion())
                .accept(MediaType.APPLICATION_JSON)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "model", properties.getModel(),
                        "max_tokens", properties.getMaxTokens(),
                        "system", systemPrompt,
                        "messages", List.of(Map.of("role", "user", "content", userPrompt))
                ))
                .exchange((requestData, responseData) -> new LlmHttpResponse(
                        responseData.getStatusCode().value(),
                        responseData.getHeaders().getContentType(),
                        responseData.getBody().readAllBytes())));
        String response = new String(rawResponse.body(), StandardCharsets.UTF_8);
        log.info("Anthropic response: status={}, contentType={}, bytes={}",
                rawResponse.status(), rawResponse.contentType(), rawResponse.body().length);
        if (rawResponse.status() < 200 || rawResponse.status() >= 300) {
            log.warn("Anthropic request returned HTTP {}; response preview={}",
                    rawResponse.status(), LlmResponseSupport.preview(response));
            return Optional.empty();
        }
        return responseText(response);
    }

    private Optional<String> responseText(String response) {
        try {
            JsonNode root = objectMapper.readTree(response);
            StringBuilder text = new StringBuilder();
            for (JsonNode content : root.path("content")) {
                if ("text".equals(content.path("type").asText())
                        && StringUtils.hasText(content.path("text").asText())) {
                    if (!text.isEmpty()) {
                        text.append('\n');
                    }
                    text.append(content.path("text").asText());
                }
            }
            if (text.isEmpty()) {
                log.warn("Anthropic response content is empty; response preview={}",
                        LlmResponseSupport.preview(response));
                return Optional.empty();
            }
            return Optional.of(text.toString());
        } catch (Exception ex) {
            log.warn("Unable to parse Anthropic response: {}; preview={}",
                    ex.getMessage(), LlmResponseSupport.preview(response));
            return Optional.empty();
        }
    }

}
