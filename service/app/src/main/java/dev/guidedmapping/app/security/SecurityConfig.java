package dev.guidedmapping.app.security;

import dev.guidedmapping.app.config.GmProperties;
import dev.guidedmapping.app.session.SessionExpiryFilter;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;

/** No login. CSRF protection for the single-page app, security headers, Host check and session expiry. */
@Configuration
public class SecurityConfig {

    static final String CSP = "default-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; "
            + "font-src 'self' data:; connect-src 'self'; frame-ancestors 'none'";

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http.authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .csrf(csrf -> csrf.spa())
                .exceptionHandling(handling -> handling.accessDeniedHandler(new CsrfAccessDeniedHandler()))
                .headers(headers -> headers.contentTypeOptions(options -> {})
                        .referrerPolicy(policy -> policy.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
                        .contentSecurityPolicy(policy -> policy.policyDirectives(CSP)))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable);
        return http.build();
    }

    /** Runs before the Spring Security chain. */
    @Bean
    FilterRegistrationBean<HostHeaderFilter> hostHeaderFilter(GmProperties properties) {
        FilterRegistrationBean<HostHeaderFilter> registration = new FilterRegistrationBean<>(
                new HostHeaderFilter(properties.security().allowedHosts()));
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }

    /** Runs after the Spring Security chain (order -100). */
    @Bean
    FilterRegistrationBean<SessionExpiryFilter> sessionExpiryFilter() {
        FilterRegistrationBean<SessionExpiryFilter> registration =
                new FilterRegistrationBean<>(new SessionExpiryFilter());
        registration.setOrder(0);
        return registration;
    }
}
