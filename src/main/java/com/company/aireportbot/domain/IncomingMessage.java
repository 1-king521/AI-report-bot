package com.company.aireportbot.domain;

import java.util.List;

public record IncomingMessage(String messageId, String content, List<PersonMention> mentions, IncomingFile file) {
    public IncomingMessage(String content, List<PersonMention> mentions, IncomingFile file) {
        this(null, content, mentions, file);
    }

    public IncomingMessage {
        mentions = mentions == null ? List.of() : List.copyOf(mentions);
    }
}
