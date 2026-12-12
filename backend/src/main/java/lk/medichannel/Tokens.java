package lk.medichannel;

import com.fasterxml.jackson.databind.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

@Component
class Tokens {

  private final byte[] secret;
  private final ObjectMapper json;

  Tokens(ObjectMapper json) {
    this.json = json;
    String value = first(
      System.getenv("JWT_SECRET"),
      System.getProperty("JWT_SECRET")
    );
    if (value == null || value.isBlank()) throw new IllegalStateException(
      "Missing required environment variable JWT_SECRET"
    );
    try {
      secret = Base64.getDecoder().decode(value);
    } catch (RuntimeException e) {
      throw new IllegalStateException("JWT_SECRET must be Base64-encoded", e);
    }
    if (secret.length < 32) throw new IllegalStateException(
      "JWT_SECRET must contain at least 32 bytes"
    );
  }

  private static String first(String... values) {
    for (String value : values) if (value != null && !value.isBlank()) return value;
    return null;
  }

  String create(Actor actor, long seconds) {
    try {
      String header = json.writeValueAsString(
        java.util.Map.of("alg", "HS256", "typ", "JWT")
      );
      Instant now = Instant.now();
      String payload = json.writeValueAsString(
        java.util.Map.of(
          "sub",
          String.valueOf(actor.id()),
          "id",
          actor.id(),
          "role",
          actor.role(),
          "name",
          actor.name(),
          "temporary",
          actor.temporary(),
          "iat",
          now.getEpochSecond(),
          "exp",
          now.plusSeconds(seconds).getEpochSecond()
        )
      );
      String encoded = encode(header) + "." + encode(payload);
      return encoded + "." + Base64
        .getUrlEncoder()
        .withoutPadding()
        .encodeToString(sign(encoded));
    } catch (Exception e) {
      throw new IllegalStateException("JWT creation failed", e);
    }
  }

  Actor read(String token) {
    if (token == null) throw Fault.unauthorised();
    try {
      String[] parts = token.split("\\.");
      if (parts.length != 3) throw Fault.unauthorised();
      byte[] supplied = Base64.getUrlDecoder().decode(parts[2]);
      byte[] expected = sign(parts[0] + "." + parts[1]);
      if (!java.security.MessageDigest.isEqual(supplied, expected)) throw Fault.unauthorised();
      JsonNode payload = json.readTree(
        Base64.getUrlDecoder().decode(parts[1])
      );
      if (
        payload.path("exp").asLong(0) < Instant.now().getEpochSecond()
      ) throw Fault.unauthorised();
      if (!payload.path("role").asText().matches("ADMIN|MANAGER|CUSTOMER|DOCTOR")) {
        throw Fault.unauthorised();
      }
      return new Actor(
        payload.path("id").asLong(),
        payload.path("role").asText(),
        payload.path("name").asText(""),
        payload.path("temporary").asBoolean()
      );
    } catch (Fault f) {
      throw f;
    } catch (Exception e) {
      throw Fault.unauthorised();
    }
  }

  private byte[] sign(String data) throws Exception {
    Mac mac = Mac.getInstance("HmacSHA256");
    mac.init(new SecretKeySpec(secret, "HmacSHA256"));
    return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
  }

  private String encode(String value) {
    return Base64
      .getUrlEncoder()
      .withoutPadding()
      .encodeToString(value.getBytes(StandardCharsets.UTF_8));
  }
}
