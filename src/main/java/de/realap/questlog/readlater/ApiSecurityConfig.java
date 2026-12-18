package de.realap.questlog.readlater;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Eigene Filterkette für {@code /api/readlater}: Apple-Kurzbefehl und Skripte melden sich mit einem
 * persönlichen Token im Header {@code Authorization: Bearer …} an. Kein Formular-Login, keine
 * Sitzung, kein CSRF, weil hier kein Browser mit Cookies spricht.
 */
@Configuration
class ApiSecurityConfig {

  static final String API = "/api/readlater";
  private static final Logger LOG = LoggerFactory.getLogger(ApiSecurityConfig.class);

  @Bean
  @Order(1)
  SecurityFilterChain readLaterApi(HttpSecurity http, ReadLaterProperties properties) {
    if (!properties.apiEnabled()) {
      LOG.warn("QUESTLOG_READLATER_TOKEN fehlt: {} nimmt nichts an", API);
    }
    return http.securityMatcher(API, API + "/**")
        .authorizeHttpRequests(requests -> requests.anyRequest().authenticated())
        .csrf(AbstractHttpConfigurer::disable)
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .exceptionHandling(errors ->
            errors.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
        .addFilterBefore(new TokenFilter(properties.apiToken()), BasicAuthenticationFilter.class)
        .build();
  }

  /** Meldet an, wenn das Token stimmt; sonst bleibt die Anfrage anonym und bekommt 401. */
  static final class TokenFilter extends OncePerRequestFilter {

    private static final String PREFIX = "Bearer ";
    private final byte[] token;

    TokenFilter(String token) {
      super();
      this.token = token == null ? new byte[0] : token.strip().getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected void doFilterInternal(
        HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
      String header = request.getHeader("Authorization");
      if (token.length > 0 && header != null && header.startsWith(PREFIX)) {
        byte[] given = header.substring(PREFIX.length()).strip().getBytes(StandardCharsets.UTF_8);
        if (MessageDigest.isEqual(token, given)) {
          var context = SecurityContextHolder.createEmptyContext();
          context.setAuthentication(
              new UsernamePasswordAuthenticationToken(
                  "read-later-api", null, AuthorityUtils.NO_AUTHORITIES));
          SecurityContextHolder.setContext(context);
        }
      }
      chain.doFilter(request, response);
    }
  }
}
