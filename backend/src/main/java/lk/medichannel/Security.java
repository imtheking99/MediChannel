package lk.medichannel;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.stereotype.Component;
import org.springframework.web.cors.*;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

@Configuration
class Security {

  @Bean
  SecurityFilterChain securityFilterChain(
    HttpSecurity http,
    JwtFilter jwt
  ) throws Exception {
    http
      .csrf(csrf -> csrf.disable())
      .cors(Customizer.withDefaults())
      .addFilterBefore(jwt, UsernamePasswordAuthenticationFilter.class)
      .authorizeHttpRequests(auth -> auth
        .requestMatchers(
          "/health",
          "/api/login",
          "/api/register",
          "/api/public/**",
          "/live",
          "/error"
        ).permitAll()
        .requestMatchers("/api/admin/**").hasAuthority("ADMIN")
        .requestMatchers("/api/manager/**").hasAnyAuthority("MANAGER", "ADMIN")
        .requestMatchers("/api/doctor/**").hasAuthority("DOCTOR")
        .requestMatchers("/api/**").authenticated()
        .anyRequest().permitAll()
      );
    return http.build();
  }

  @Bean
  CorsConfigurationSource corsConfigurationSource() {
    CorsConfiguration config = new CorsConfiguration();
    String origin = first(
      System.getenv("FRONTEND_URL"),
      System.getProperty("FRONTEND_URL"),
      "http://localhost:3000"
    );
    config.setAllowedOrigins(List.of(origin));
    config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
    config.setAllowedHeaders(List.of("Authorization", "Content-Type"));
    config.setAllowCredentials(true);
    UrlBasedCorsConfigurationSource source =
      new UrlBasedCorsConfigurationSource();
    source.registerCorsConfiguration("/**", config);
    return source;
  }

  private static String first(String... values) {
    for (String value : values) if (value != null && !value.isBlank()) return value;
    return "http://localhost:3000";
  }
}

@Component
class JwtFilter extends OncePerRequestFilter {

  final Tokens tokens;
  final Identity identity;

  JwtFilter(Tokens tokens, Identity identity) {
    this.tokens = tokens;
    this.identity = identity;
  }

  @Override
  protected void doFilterInternal(
    HttpServletRequest request,
    HttpServletResponse response,
    FilterChain chain
  ) throws ServletException, IOException {
    String authorization = request.getHeader("Authorization");
    if (authorization != null) {
      if (!authorization.startsWith("Bearer ") || authorization.length() <= 7) {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"Unauthorized\"}");
        return;
      }
      try {
        Actor actor = tokens.read(authorization.substring(7).trim());
        identity.requireActive(actor);
        var authentication = new UsernamePasswordAuthenticationToken(
          actor,
          null,
          List.of(new SimpleGrantedAuthority(actor.role()))
        );
        SecurityContextHolder.getContext().setAuthentication(authentication);
      } catch (Fault f) {
        response.setStatus(f.status);
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"" + escape(f.getMessage()) + "\"}");
        return;
      }
    }
    chain.doFilter(request, response);
  }

  private static String escape(String value) {
    return value.replace("\\", "\\\\").replace("\"", "\\\"");
  }
}

@org.springframework.web.bind.annotation.RestControllerAdvice
class ApiErrors {

  @org.springframework.web.bind.annotation.ExceptionHandler(Fault.class)
  ResponseEntity<Map<String, Object>> fault(Fault fault) {
    return ResponseEntity
      .status(fault.status)
      .body(Map.of("error", fault.getMessage()));
  }

  @org.springframework.web.bind.annotation.ExceptionHandler(
    org.springframework.web.bind.MethodArgumentNotValidException.class
  )
  ResponseEntity<Map<String, Object>> invalid(
    org.springframework.web.bind.MethodArgumentNotValidException error
  ) {
    java.util.Map<String, String> fields = new java.util.LinkedHashMap<>();
    error
      .getBindingResult()
      .getFieldErrors()
      .forEach(field -> fields.put(field.getField(), field.getDefaultMessage()));
    return ResponseEntity
      .unprocessableEntity()
      .body(Map.of("error", "Validation failed", "fields", fields));
  }

  @org.springframework.web.bind.annotation.ExceptionHandler(
    org.springframework.dao.DataIntegrityViolationException.class
  )
  ResponseEntity<Map<String, Object>> database(
    org.springframework.dao.DataIntegrityViolationException error
  ) {
    return ResponseEntity
      .status(HttpStatus.CONFLICT)
      .body(Map.of("error", "The request conflicts with clinic data"));
  }
}
