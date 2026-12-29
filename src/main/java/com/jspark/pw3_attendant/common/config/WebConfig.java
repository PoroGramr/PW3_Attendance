package com.jspark.pw3_attendant.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
            .allowedOrigins(
                "http://localhost:3000",
                "http://localhost:8080",
                "https://pw-3-attendance-fe.vercel.app",
                "https://api.pw3hub.xyz",
                "https://pw3-attendance-fe-9qf1.vercel.app",
                "https://www.pw3hub.xyz",
                "https://churchmate.xyz",
                "https://www.churchmate.xyz"
            )
            .allowedMethods("*");
    }
}
