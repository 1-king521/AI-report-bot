package com.company.aireportbot.repository;
import com.company.aireportbot.entity.AdminUser; import org.springframework.data.jpa.repository.JpaRepository; import java.util.*;
public interface AdminUserRepository extends JpaRepository<AdminUser,Long>{ Optional<AdminUser> findByCasdoorUserIdAndEnabledTrue(String id); boolean existsByCasdoorUserId(String id); }
