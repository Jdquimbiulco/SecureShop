package com.secureshop.orderservice.config;

import com.secureshop.orderservice.security.CurrentUserArgumentResolver;
import com.secureshop.orderservice.security.RemoteJwtAuthInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Arrays;
import java.util.List;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final RemoteJwtAuthInterceptor remoteJwtAuthInterceptor;
    private final CurrentUserArgumentResolver currentUserArgumentResolver;
    private final AppProperties appProperties;

    public WebMvcConfig(
            RemoteJwtAuthInterceptor remoteJwtAuthInterceptor,
            CurrentUserArgumentResolver currentUserArgumentResolver,
            AppProperties appProperties
    ) {
        this.remoteJwtAuthInterceptor = remoteJwtAuthInterceptor;
        this.currentUserArgumentResolver = currentUserArgumentResolver;
        this.appProperties = appProperties;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(remoteJwtAuthInterceptor)
                .addPathPatterns("/api/**");
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(currentUserArgumentResolver);
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        String[] origins = Arrays.stream(appProperties.cors().allowedOrigins().split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toArray(String[]::new);

        registry.addMapping("/**")
                .allowedOrigins(origins)
                .allowedMethods("GET", "POST", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("Content-Type", "Accept", "Authorization", "X-Request-Id")
                .exposedHeaders("X-Request-Id")
                .allowCredentials(false)
                .maxAge(86400);
    }
}
