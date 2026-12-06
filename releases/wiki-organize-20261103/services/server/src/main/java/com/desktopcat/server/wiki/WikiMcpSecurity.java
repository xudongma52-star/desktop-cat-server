package com.desktopcat.server.wiki;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.*;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.server.ResponseStatusException;

@Configuration(proxyBeanMethods=false)
@Profile("postgres")
public class WikiMcpSecurity {
    @Bean
    @Order(1)
    SecurityFilterChain wikiMcpSecurityChain(HttpSecurity http, WikiTokenService tokens, ObjectMapper mapper) throws Exception {
        return http.securityMatcher("/api/mcp")
                .csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a.anyRequest().hasRole("WIKI_READ"))
                .addFilterBefore(new OncePerRequestFilter() {
                    @Override
                    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                            throws ServletException, IOException {
                        response.setHeader("Cache-Control", "no-store");
                        try {
                            String header = request.getHeader("Authorization");
                            var access = tokens.authenticate(header != null && header.startsWith("Bearer ") ? header.substring(7) : null);
                            request.setAttribute(WikiMcpConfig.ACCESS, access);
                            var authentication = UsernamePasswordAuthenticationToken.authenticated(access.tokenId(), null,
                                    List.of(new SimpleGrantedAuthority("ROLE_WIKI_READ")));
                            SecurityContextHolder.getContext().setAuthentication(authentication);
                        } catch (ResponseStatusException exception) {
                            response.setStatus(exception.getStatusCode().value());
                            response.setContentType("application/json;charset=UTF-8");
                            response.setHeader("WWW-Authenticate", "Bearer");
                            mapper.writeValue(response.getOutputStream(), Map.of("message", exception.getReason()));
                            return;
                        }
                        chain.doFilter(request, response);
                    }
                }, UsernamePasswordAuthenticationFilter.class)
                .build();
    }
}
