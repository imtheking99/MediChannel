package lk.medichannel;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

@Configuration
class Access {

  @Bean
  BCryptPasswordEncoder bcrypt() {
    return new BCryptPasswordEncoder(12);
  }
}