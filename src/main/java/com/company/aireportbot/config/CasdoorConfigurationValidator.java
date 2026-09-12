package com.company.aireportbot.config;

import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
class CasdoorConfigurationValidator {
    private final CasdoorProperties properties;

    CasdoorConfigurationValidator(CasdoorProperties properties) {
        this.properties = properties;
    }

    @PostConstruct
    void validate() {
        if (!properties.isEnabled()) return;
        requireText(properties.getBaseUrl(), "casdoor.base-url");
        requireText(properties.getOrganization(), "casdoor.organization");
        requireText(properties.getClientId(), "casdoor.client-id");
        requireText(properties.getClientSecret(), "casdoor.client-secret");
        if (properties.getPageSize() <= 0) {
            throw new IllegalStateException("casdoor.page-size must be greater than zero");
        }
        if (properties.getTimeout() == null || properties.getTimeout().isZero()
                || properties.getTimeout().isNegative()) {
            throw new IllegalStateException("casdoor.timeout must be greater than zero");
        }
    }

    private void requireText(String value, String property) {
        if (!StringUtils.hasText(value)) {
            throw new IllegalStateException(property + " must not be blank when casdoor.enabled=true");
        }
    }
}
