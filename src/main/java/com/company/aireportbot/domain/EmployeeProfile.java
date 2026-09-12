package com.company.aireportbot.domain;

import java.util.List;

public record EmployeeProfile(String userId, String name, List<DepartmentSummary> departments) {

    public EmployeeProfile {
        departments = departments == null ? List.of() : List.copyOf(departments);
    }

    public EmployeeProfile(String userId, String name, Long primaryDepartmentId, String primaryDepartmentName) {
        this(userId, name, primaryDepartmentId == null && primaryDepartmentName == null
                ? List.of()
                : List.of(new DepartmentSummary(primaryDepartmentId, primaryDepartmentName)));
    }

    public Long primaryDepartmentId() {
        return departments.isEmpty() ? null : departments.getFirst().id();
    }

    public String primaryDepartmentName() {
        return departments.isEmpty() ? null : departments.getFirst().name();
    }
}

