package com.company.aireportbot.domain;

public record ParsedMention(
        String rawMention,
        String displayName,
        String realName,
        String tag,
        String keyword
) {
}
