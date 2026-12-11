package lk.medichannel;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.*;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.time.*;
import java.util.*;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.context.annotation.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.web.*;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.stereotype.Component;
import org.springframework.web.cors.*;
import org.springframework.web.filter.OncePerRequestFilter;

record Actor(long id, String role, int version, boolean temporary) {
  void require(String... roles) {
    if (!List.of(roles).contains(role)) throw Fault.denied();
  }
}

@Component
class Tokens {

  final byte[] secret = Crypto.key("JWT_SECRET");
  final Store db;
  final JwtDecoder decoder = NimbusJwtDecoder.withSecretKey(
    new SecretKeySpec(secret, "HmacSHA256")
  ).build();

  Tokens(Store db) {
    this.db = db;
  }

  String issue(Actor a) {
    try {
      var claims = new JWTClaimsSet.Builder()
        .subject("" + a.id())
        .issuer("medichannel")
        .claim("v", a.version())
        .expirationTime(Date.from(Instant.now().plusSeconds(3600)))
        .build();
      var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
      jwt.sign(new MACSigner(secret));
      return jwt.serialize();
    } catch (Exception e) {
      throw new IllegalStateException();
    }
  }

  Actor read(String t) {
    try {
      var j = decoder.decode(t);
      var a = db.account(Long.parseLong(j.getSubject()));
      if (
        a != null &&
        a.active &&
        a.version == ((Number) j.getClaim("v")).intValue()
      ) return new Actor(a.id, a.role, a.version, a.temporary);
    } catch (JwtException | IllegalArgumentException ignored) {}
    throw new Fault(401, "Sign in again");
  }
}

@Configuration
class Access {

  @Bean
  BCryptPasswordEncoder bcrypt() {
    return new BCryptPasswordEncoder(12);
  }

  @Bean
  SecurityFilterChain security(
    HttpSecurity http,
    Tokens tokens
  ) throws Exception {
    var cors = new CorsConfiguration();
    cors.setAllowedOrigins(List.of(System.getenv("FRONTEND_URL")));
    cors.setAllowedMethods(List.of("GET", "POST", "OPTIONS"));
    cors.setAllowedHeaders(List.of("Content-Type", "Authorization"));
    var source = new UrlBasedCorsConfigurationSource();
    source.registerCorsConfiguration("/**", cors);
    return http
      .csrf(x -> x.disable())
      .cors(x -> x.configurationSource(source))
      .sessionManagement(x ->
        x.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
      )
      .addFilterBefore(
        new OncePerRequestFilter() {
          protected void doFilterInternal(
            HttpServletRequest req,
            HttpServletResponse res,
            FilterChain chain
          ) throws java.io.IOException, ServletException {
            String h = req.getHeader("Authorization");
            if (h != null && h.startsWith("Bearer ")) {
              try {
                Actor a = tokens.read(h.substring(7));
                String p = req.getRequestURI();
                if (
                  a.temporary() &&
                  !List.of("/api/password", "/api/me").contains(p)
                ) throw Fault.denied();
                SecurityContextHolder.getContext().setAuthentication(
                  new UsernamePasswordAuthenticationToken(
                    a,
                    null,
                    List.of(new SimpleGrantedAuthority(a.role()))
                  )
                );
              } catch (Fault f) {
                res.setStatus(f.status);
                res.setContentType("application/json");
                res
                  .getWriter()
                  .write(
                    "{\"error\":\"Authentication or password change required\"}"
                  );
                return;
              }
            }
            chain.doFilter(req, res);
          }
        },
        UsernamePasswordAuthenticationFilter.class
      )
      .authorizeHttpRequests(x ->
        x
          .requestMatchers(
            "/api/public/**",
            "/api/login",
            "/api/register",
            "/health",
            "/live"
          )
          .permitAll()
          .anyRequest()
          .authenticated()
      )
      .exceptionHandling(x ->
        x.authenticationEntryPoint((q, r, e) -> {
          r.setStatus(401);
          r.setContentType("application/json");
          r.getWriter().write("{\"error\":\"Sign in required\"}");
        })
      )
      .build();
  }
}
