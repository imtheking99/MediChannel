package lk.medichannel;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import org.springframework.stereotype.Component;

@Component
class Crypto {

  static byte[] key(String name) {
    var b = Base64.getDecoder().decode(
      Objects.requireNonNull(System.getenv(name), name)
    );
    if (b.length != 32) throw new IllegalStateException(
      name + " must decode to 32 bytes"
    );
    return b;
  }

  private final byte[] aes = key("AES_KEY"),
    hmac = key("HMAC_KEY");
  private final SecureRandom rng = new SecureRandom();

  String encrypt(String s) {
    try {
      byte[] iv = new byte[12];
      rng.nextBytes(iv);
      Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
      c.init(
        Cipher.ENCRYPT_MODE,
        new SecretKeySpec(aes, "AES"),
        new GCMParameterSpec(128, iv)
      );
      return (
        Base64.getEncoder().encodeToString(iv) +
        "." +
        Base64.getEncoder().encodeToString(
          c.doFinal(s.getBytes(StandardCharsets.UTF_8))
        )
      );
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException();
    }
  }

  String decrypt(Object value) {
    try {
      String[] p = value.toString().split("\\.");
      Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
      c.init(
        Cipher.DECRYPT_MODE,
        new SecretKeySpec(aes, "AES"),
        new GCMParameterSpec(128, Base64.getDecoder().decode(p[0]))
      );
      return new String(
        c.doFinal(Base64.getDecoder().decode(p[1])),
        StandardCharsets.UTF_8
      );
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException();
    }
  }

  String hash(String s) {
    try {
      Mac m = Mac.getInstance("HmacSHA256");
      m.init(new SecretKeySpec(hmac, "HmacSHA256"));
      return HexFormat.of().formatHex(
        m.doFinal(
          s.strip().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)
        )
      );
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException();
    }
  }
}
