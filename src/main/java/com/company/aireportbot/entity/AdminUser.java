package com.company.aireportbot.entity;
import jakarta.persistence.*;
import java.time.Instant;
@Entity @Table(name="admin_user", uniqueConstraints=@UniqueConstraint(name="uk_admin_casdoor_id", columnNames="casdoor_user_id"))
public class AdminUser {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(name="casdoor_user_id", nullable=false) private String casdoorUserId;
 @Column(nullable=false) private String username;
 private String displayName; private String email;
 @Column(nullable=false) private boolean enabled=true;
 @Column(nullable=false) private Instant createdAt=Instant.now(); @Column(nullable=false) private Instant updatedAt=Instant.now();
 protected AdminUser(){} public AdminUser(String id,String username,String displayName,String email){this.casdoorUserId=id;this.username=username;this.displayName=displayName;this.email=email;}
 @PreUpdate void touch(){updatedAt=Instant.now();}
 public Long getId(){return id;} public String getCasdoorUserId(){return casdoorUserId;} public String getUsername(){return username;} public String getDisplayName(){return displayName;} public String getEmail(){return email;} public boolean isEnabled(){return enabled;} public void setEnabled(boolean v){enabled=v;} public Instant getCreatedAt(){return createdAt;} public Instant getUpdatedAt(){return updatedAt;}
}
