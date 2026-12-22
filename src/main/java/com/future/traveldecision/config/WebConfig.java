package com.future.traveldecision.config;

import com.future.traveldecision.interceptor.AuthInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web MVC 配置：注册登录/角色拦截器。
 * 只 implements WebMvcConfigurer，不加 @EnableWebMvc，保留 Spring Boot 对静态资源与 JSON 的自动配置。
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;

    public WebConfig(AuthInterceptor authInterceptor) {
        this.authInterceptor = authInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/api/**")
                // 登录与注册是公开接口，其余 /api/** 必须登录
                .excludePathPatterns("/api/auth/login", "/api/auth/register");
    }
}
