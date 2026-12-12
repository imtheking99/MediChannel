package lk.medichannel;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class Member3FoundationTest {

  @Test
  void actorRoleAuthorizationIsStrict() {
    Actor doctor = new Actor(12, "DOCTOR", "Doctor", false);
    assertDoesNotThrow(() -> doctor.require("DOCTOR"));
    assertThrows(Fault.class, () -> doctor.require("MANAGER", "ADMIN"));
  }

  @Test
  void faultStatusMappingsAreCorrect() {
    assertEquals(401, Fault.unauthorised().status);
    assertEquals(403, Fault.denied().status);
    assertEquals(404, Fault.missing().status);
    assertEquals(409, Fault.conflict("Busy").status);
    assertEquals(422, Fault.invalid("Invalid").status);
  }

  @Test
  void clinicIntegerAndIdHelpersRejectInvalidDatabaseTypes() {
    assertEquals(4, Clinic.integer(4L));
    assertEquals(27L, Clinic.identifier(27));
    assertThrows(Fault.class, () -> Clinic.integer("not-a-number"));
  }

  @Test
  void jwtCreatesAndValidatesItsOwnActor() {
    String previous = System.getProperty("JWT_SECRET");
    System.setProperty(
      "JWT_SECRET",
      java.util.Base64.getEncoder().encodeToString(new byte[32])
    );
    try {
      Tokens tokens = new Tokens(new ObjectMapper());
      Actor actor = new Actor(42, "DOCTOR", "Test Doctor", false);
      String token = tokens.create(actor, 300);
      assertEquals(actor, tokens.read(token));
      assertThrows(Fault.class, () -> tokens.read(token + "tampered"));
    } finally {
      if (previous == null) System.clearProperty("JWT_SECRET");
      else System.setProperty("JWT_SECRET", previous);
    }
  }

  @Test
  void cryptoRoundTripsEncryptedDataAndProducesStableHashes() {
    String oldAes = System.getProperty("AES_KEY");
    String oldHmac = System.getProperty("HMAC_KEY");
    String key = java.util.Base64
      .getEncoder()
      .encodeToString(new byte[32]);
    System.setProperty("AES_KEY", key);
    System.setProperty("HMAC_KEY", key);
    try {
      Crypto crypto = new Crypto();
      String ciphertext = crypto.encrypt("Sensitive consultation note");
      assertNotEquals("Sensitive consultation note", ciphertext);
      assertEquals("Sensitive consultation note", crypto.decrypt(ciphertext));
      assertEquals(crypto.hash("Patient@Example.test"), crypto.hash(" patient@example.test "));
    } finally {
      if (oldAes == null) System.clearProperty("AES_KEY");
      else System.setProperty("AES_KEY", oldAes);
      if (oldHmac == null) System.clearProperty("HMAC_KEY");
      else System.setProperty("HMAC_KEY", oldHmac);
    }
  }
}
