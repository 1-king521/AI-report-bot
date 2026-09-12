package com.company.aireportbot.integration;

import com.company.aireportbot.domain.ParsedMention;

import java.util.List;
import java.util.Optional;

public interface MentionInterpreter {
    /**
     * Empty Optional means that the model call or response parsing failed. An empty list means that
     * the model successfully determined that the message contains no textual @ mention.
     */
    Optional<List<ParsedMention>> interpret(String message);
}
