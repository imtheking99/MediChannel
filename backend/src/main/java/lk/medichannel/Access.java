package lk.medichannel;

import org.springframework.context.annotation.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

record Actor(long id, String role, int version, boolean temporary) {}

@Component
class Tokens {
  String issue(Actor a) {
    throw new UnsupportedOperationException("JWT signing not configured yet");
  }
}

@Configuration
class Access {

  @Bean
  BCryptPasswordEncoder bcrypt() {
    return new BCryptPasswordEncoder(12);
  }
}
