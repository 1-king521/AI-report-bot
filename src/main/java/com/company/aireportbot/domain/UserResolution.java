package com.company.aireportbot.domain;

public record UserResolution(Status status, UserSummary user, String detail) {

    public enum Status {
        FOUND,
        NOT_FOUND,
        AMBIGUOUS,
        MISSING_DINGTALK,
        ERROR
    }

    public static UserResolution found(UserSummary user) {
        return new UserResolution(Status.FOUND, user, null);
    }

    public static UserResolution of(Status status, String detail) {
        return new UserResolution(status, null, detail);
    }
}
