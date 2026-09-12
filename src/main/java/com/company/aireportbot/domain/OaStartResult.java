package com.company.aireportbot.domain;

public record OaStartResult(boolean success, boolean configured, String processInstanceId, String errorMessage) {
    public static OaStartResult started(String processInstanceId) {
        return new OaStartResult(true, true, processInstanceId, null);
    }

    public static OaStartResult notConfigured() {
        return new OaStartResult(false, false, null, "DINGTALK_OA_FORM_URL is not configured");
    }

    public static OaStartResult failed(String message) {
        return new OaStartResult(false, true, null, message);
    }
}
