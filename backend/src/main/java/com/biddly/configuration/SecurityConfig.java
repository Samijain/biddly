package com.biddly.configuration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Deny by default (R29): only the paths listed as public work without an access token; everything else, including
 * any endpoint added later, needs one. /api/v1/admin/** also needs the ADMIN role (R32). Who may change which
 * auction (R1) is decided in the services, not here.
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JsonSecurityErrors jsonSecurityErrors) throws Exception {
        return http
                // The API is authenticated by a Bearer header, which other sites can't make a browser send. The refresh
                // cookie can be sent, but only same-site (SameSite=Strict) and only to /api/v1/auth.
                .csrf(AbstractHttpConfigurer::disable)
                // Uses CorsConfig's rules, so a browser's preflight OPTIONS request isn't refused for lacking a token.
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers("/api/v1/auth/me").authenticated()
                        .requestMatchers("/api/v1/auth/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/auctions/**", "/api/v1/categories/**").permitAll()
                        .requestMatchers("/actuator/health/**", "/actuator/info", "/error").permitAll()
                        // R32: approving sellers is for admins. A signed-in USER gets 403 FORBIDDEN here.
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(jsonSecurityErrors)
                        .accessDeniedHandler(jsonSecurityErrors))
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(roleFromToken()))
                        .authenticationEntryPoint(jsonSecurityErrors)
                        .accessDeniedHandler(jsonSecurityErrors))
                .build();
    }

    /**
     * Our access tokens carry {@code "role": "ADMIN"} or {@code "USER"} (JwtService). Spring's default reads the OAuth
     * {@code scope} claim instead, so without this every user would have no authorities and hasRole would never match.
     * The role is as fresh as the access token: a promotion shows up after the next refresh, at most 15 minutes.
     */
    private static JwtAuthenticationConverter roleFromToken() {
        var authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName("role");
        authorities.setAuthorityPrefix("ROLE_");
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }

    /** BCrypt with Spring's default cost of 10: about 100 ms per hash on a laptop. */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
