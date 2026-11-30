package com.realestate.crm;

import java.io.IOException;
import java.util.List;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
class SecurityConfig {
    @Bean
    SecurityFilterChain security(HttpSecurity http, AuthService auth) throws Exception {
        return http.csrf(csrf -> csrf.disable())
            .headers(headers -> headers.contentSecurityPolicy(policy -> policy.policyDirectives(
                "default-src 'self'; object-src 'none'; base-uri 'none'; frame-ancestors 'none'; form-action 'self'")))
            .sessionManagement(sessions -> sessions.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(rules -> rules.requestMatchers("/api/v1/auth/login","/","/index.html","/crm.html","/app/**","/assets/**","/vendor/**","/error").permitAll()
                .anyRequest().authenticated())
            .exceptionHandling(errors -> errors.authenticationEntryPoint((request,response,error) -> unauthorized(response)))
            .addFilterBefore(new OncePerRequestFilter() {
                @Override
                protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                        throws ServletException, IOException {
                    String header = request.getHeader("Authorization");
                    if (header != null && header.startsWith("Bearer ") && !request.getServletPath().equals("/api/v1/auth/login")) {
                        Session session;
                        try { session = auth.authenticate(header.substring(7)); }
                        catch (ApiError error) { unauthorized(response); return; }
                        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(session,null,List.of()));
                    }
                    chain.doFilter(request,response);
                }
            },AnonymousAuthenticationFilter.class).build();
    }

    private static void unauthorized(HttpServletResponse response) throws IOException {
        response.setStatus(401);
        response.setContentType("application/json");
        response.getWriter().write("{\"message\":\"Authentication required.\"}");
    }
}
