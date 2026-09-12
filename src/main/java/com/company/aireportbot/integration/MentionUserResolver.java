package com.company.aireportbot.integration;

import com.company.aireportbot.domain.ParsedMention;
import com.company.aireportbot.domain.UserResolution;

public interface MentionUserResolver {
    UserResolution resolve(ParsedMention mention);
}
