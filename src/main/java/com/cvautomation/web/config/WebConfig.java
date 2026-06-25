package com.cvautomation.web.config;

import com.cvautomation.web.web.AdminAuthInterceptor;
import com.cvautomation.web.web.CsrfInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final AdminAuthInterceptor adminAuthInterceptor;
    private final CsrfInterceptor csrfInterceptor;

    public WebConfig(AdminAuthInterceptor adminAuthInterceptor,
                     CsrfInterceptor csrfInterceptor) {
        this.adminAuthInterceptor = adminAuthInterceptor;
        this.csrfInterceptor = csrfInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(csrfInterceptor)
                .addPathPatterns(
                        "/admin/**",
                        "/client/**",
                        "/login",
                        "/register",
                        "/resend-verification",
                        "/forgot-password",
                        "/reset-password",
                        "/*/logout",
                        "/*/candidates/**",
                        "/*/account/**");

        registry.addInterceptor(adminAuthInterceptor)
                .addPathPatterns("/admin/**")
                .excludePathPatterns("/admin/login");
    }
}
