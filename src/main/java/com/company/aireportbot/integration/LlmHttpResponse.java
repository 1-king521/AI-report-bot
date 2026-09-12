package com.company.aireportbot.integration;

import org.springframework.http.MediaType;

record LlmHttpResponse(int status, MediaType contentType, byte[] body) {
    LlmHttpResponse {
        body = body == null ? new byte[0] : body;
    }
}
