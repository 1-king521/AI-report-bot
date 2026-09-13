package com.company.aireportbot.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import com.company.aireportbot.service.AdminAuthService;

@Component
public class WebConfig implements WebMvcConfigurer {

    private final AppProperties properties;
    private final HandlerInterceptor adminKeyInterceptor;

    public WebConfig(AppProperties properties, AdminAuthService authService) {
        this.properties = properties;
        this.adminKeyInterceptor = new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
                    throws Exception {
                if ("OPTIONS".equalsIgnoreCase(request.getMethod())) return true;
                if (request.getRequestURI().startsWith("/api/auth/")) return true;
                if (authService.current(request.getSession(false)).isPresent()) return true;
                // Legacy X-Admin-Key is retained as an optional emergency bypass.
                String expected = WebConfig.this.properties.getAdminApiKey();
                if (!StringUtils.hasText(expected)) { response.sendError(HttpStatus.UNAUTHORIZED.value(), "Login required"); return false; }
                String actual = request.getHeader("X-Admin-Key");
                if (expected.equals(actual)) {
                    return true;
                }
                response.sendError(HttpStatus.UNAUTHORIZED.value(), "Missing or invalid X-Admin-Key");
                return false;
            }
        };
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
            registry.addInterceptor(adminKeyInterceptor).addPathPatterns("/api/**")
                .excludePathPatterns("/oa/attachments", "/oa/callback");
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(properties.getCorsAllowedOrigins().toArray(String[]::new))
                .allowedMethods("GET", "POST", "PATCH", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(true);
        registry.addMapping("/oa/**")
                .allowedOrigins(properties.getCorsAllowedOrigins().toArray(String[]::new))
                .allowedMethods("GET", "POST", "PATCH", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(true);
    }
}
