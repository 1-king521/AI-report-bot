package com.company.aireportbot.service;

import com.company.aireportbot.config.AppProperties;
import com.company.aireportbot.config.CasdoorProperties;
import com.company.aireportbot.entity.AdminUser;
import com.company.aireportbot.repository.AdminUserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

@Service
public class AdminAuthService {
    public static final String SESSION_USER = "adminUser";
    private final AdminUserRepository repository; private final CasdoorProperties casdoor; private final AppProperties app; private final ObjectMapper mapper; private final RestClient client;
    public AdminAuthService(AdminUserRepository repository,CasdoorProperties casdoor,AppProperties app,ObjectMapper mapper){this.repository=repository;this.casdoor=casdoor;this.app=app;this.mapper=mapper;this.client=RestClient.builder().baseUrl(casdoor.getBaseUrl()).build();}
    public String authorizationUrl(String state){return casdoor.getBaseUrl()+"/login/oauth/authorize?client_id="+enc(casdoor.getClientId())+"&response_type=code&redirect_uri="+enc(casdoor.getRedirectUri())+"&scope=openid+profile&state="+enc(state);}
    public AdminUser authenticate(String code) {
        JsonNode token=client.post().uri("/api/login/oauth/access_token").contentType(MediaType.APPLICATION_FORM_URLENCODED).body("grant_type=authorization_code&client_id="+enc(casdoor.getClientId())+"&client_secret="+enc(casdoor.getClientSecret())+"&code="+enc(code)+"&redirect_uri="+enc(casdoor.getRedirectUri())).retrieve().body(JsonNode.class);
        String jwt=token==null?null:(token.has("id_token")?token.get("id_token").asText():token.path("access_token").asText(null));
        JsonNode claims=claims(jwt); String id=text(claims,"sub",text(claims,"id",null)); String username=text(claims,"name",text(claims,"preferred_username",id));
        if(!StringUtils.hasText(id)) throw new IllegalStateException("Casdoor token did not contain a user id");
        Optional<AdminUser> existing=repository.findByCasdoorUserIdAndEnabledTrue(id);
        if(existing.isPresent()) return existing.get();
        if(repository.count()==0 && app.getBootstrapCasdoorUserIds().stream().anyMatch(id::equals)) return repository.save(new AdminUser(id,username,text(claims,"displayName",username),text(claims,"email",null)));
        throw new SecurityException("当前 Casdoor 用户不是系统管理员");
    }
    public Optional<AdminUser> current(HttpSession session){if(session==null)return Optional.empty(); Object value=session.getAttribute(SESSION_USER); return value instanceof String id?repository.findByCasdoorUserIdAndEnabledTrue(id):Optional.empty();}
    public void establish(HttpSession session,AdminUser user){session.setAttribute(SESSION_USER,user.getCasdoorUserId());}
    private JsonNode claims(String jwt){try{if(!StringUtils.hasText(jwt))return mapper.createObjectNode(); String[] p=jwt.split("\\."); return mapper.readTree(new String(Base64.getUrlDecoder().decode(p[1]), StandardCharsets.UTF_8));}catch(Exception e){return mapper.createObjectNode();}}
    private String text(JsonNode n,String key,String fallback){return n.hasNonNull(key)?n.get(key).asText():fallback;} private String enc(String s){return java.net.URLEncoder.encode(s==null?"":s,StandardCharsets.UTF_8);}
}
