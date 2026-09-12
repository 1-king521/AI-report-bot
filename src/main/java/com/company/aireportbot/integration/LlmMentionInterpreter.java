package com.company.aireportbot.integration;

import com.company.aireportbot.config.LlmProperties;
import com.company.aireportbot.domain.ParsedMention;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Component
public class LlmMentionInterpreter implements MentionInterpreter {
    private static final Logger log = LoggerFactory.getLogger(LlmMentionInterpreter.class);
    private static final String SYSTEM_PROMPT = """
            你是企业 AI 使用报备机器人的人员称呼提取器。只提取用户消息中使用 @ 明确指定的人员，
            不要提取普通叙述中出现的人名，不要猜测用户未提供的信息，也不要生成 userId。
            对“@管志达(达达)”或“@管志达（达达）”，真实姓名是“管志达”，花名是“达达”；
            对只有一个称呼的“@达达”，不能确定它是姓名还是花名，应放入 keyword，其他字段为 null。
            rawMention 必须是原文中 @ 符号之后的完整称呼（不包含 @），displayName 保留姓名加花名的完整称呼。
            只返回 JSON，不要返回 Markdown 或解释：
            {"mentions":[{"rawMention":"原始称呼","displayName":"姓名(花名)或null","realName":"真实姓名或null","tag":"花名或null","keyword":"无法分类的单独称呼或null"}]}
            没有文本形式的 @人员时返回 {"mentions":[]}。
            """;

    private final LlmProperties properties;
    private final ObjectMapper objectMapper;
    private final List<LlmProtocolClient> clients;

    public LlmMentionInterpreter(LlmProperties properties, ObjectMapper objectMapper,
                                 List<LlmProtocolClient> clients) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.clients = clients;
    }

    @Override
    public Optional<List<ParsedMention>> interpret(String message) {
        if (!properties.isEnabled() || !StringUtils.hasText(message)) return Optional.empty();
        Optional<LlmProtocolClient> client = clients.stream()
                .filter(item -> item.protocol() == properties.getProtocol())
                .findFirst();
        if (client.isEmpty()) {
            log.warn("No LLM client is available for mention parsing protocol {}", properties.getProtocol());
            return Optional.empty();
        }
        Optional<String> response = client.orElseThrow().generate(SYSTEM_PROMPT, "用户本轮消息：" + message);
        if (response.isEmpty()) return Optional.empty();
        try {
            JsonNode root = objectMapper.readTree(stripCodeFence(response.orElseThrow()));
            JsonNode mentions = root.path("mentions");
            if (!mentions.isArray()) return Optional.empty();
            List<ParsedMention> result = new ArrayList<>();
            for (JsonNode node : mentions) {
                String rawMention = nullableText(node.get("rawMention"));
                if (!StringUtils.hasText(rawMention)) continue;
                if (rawMention.startsWith("@")) rawMention = rawMention.substring(1).trim();
                // Reject hallucinated mentions before they can reach the directory lookup.
                if (!message.contains("@" + rawMention)) {
                    log.warn("Ignoring LLM mention that is absent from the source message: {}", rawMention);
                    continue;
                }
                result.add(new ParsedMention(
                        rawMention,
                        nullableText(node.get("displayName")),
                        nullableText(node.get("realName")),
                        nullableText(node.get("tag")),
                        nullableText(node.get("keyword"))
                ));
            }
            return Optional.of(List.copyOf(result));
        } catch (Exception ex) {
            log.warn("Unable to parse LLM mention response: {}; preview={}",
                    ex.getMessage(), LlmResponseSupport.preview(response.orElse("")));
            return Optional.empty();
        }
    }

    private String nullableText(JsonNode node) {
        return node == null || node.isNull() || !StringUtils.hasText(node.asText())
                ? null : node.asText().trim();
    }

    private String stripCodeFence(String content) {
        String trimmed = content.trim();
        if (!trimmed.startsWith("```")) return trimmed;
        int firstLineEnd = trimmed.indexOf('\n');
        int closingFence = trimmed.lastIndexOf("```");
        return firstLineEnd >= 0 && closingFence > firstLineEnd
                ? trimmed.substring(firstLineEnd + 1, closingFence).trim()
                : trimmed;
    }
}
