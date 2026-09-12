package com.company.aireportbot.integration;

import com.company.aireportbot.domain.EmployeeProfile;
import com.company.aireportbot.domain.UserSummary;

import java.util.List;

public interface OrganizationDirectory {
    EmployeeProfile resolveEmployee(String userId);
    List<UserSummary> resolveSupervisors(EmployeeProfile employee);

    default List<UserSummary> searchUsersByName(String name) { return List.of(); }
}
