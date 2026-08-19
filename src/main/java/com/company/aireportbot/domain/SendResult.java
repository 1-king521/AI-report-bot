package com.company.aireportbot.domain;

public record SendResult(boolean success, String errorMessage) {

    public static SendResult ok() {
        return new SendResult(true, null);
    }

    public static SendResult failed(String message) {
        return new SendResult(false, message);
    }
}

