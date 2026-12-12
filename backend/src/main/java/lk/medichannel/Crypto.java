package lk.medichannel;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.*;
import org.springframework.stereotype.Component;

@Component
class Crypto {

  private final SecretKeySpec aes;
  private final SecretKeySpec hmac;
  private final SecureRandom random = new SecureRandom();

  Crypto() {
    aes = new SecretKeySpec(loadKey("AES_KEY", "AES_ENCRYPTION_KEY"), "AES");
    hmac = new SecretKeySpec(
      loadKey("HMAC_KEY", "HMAC_SECRET_KEY"),
      "HmacSHA256"
    );
  }

  private static byte[] loadKey(String primary, String fallback) {
    String value = first(
      System.getenv(primary),
      System.getenv(fallback),
      System.getProperty(primary),
      System.getProperty(fallback)
    );
    if (value == null || value.isBlank()) {
      throw new IllegalStateException(
        "Missing required environment variable " + primary
      );
    }
    try {
      byte[] key = Base64.getDecoder().decode(value);
      if (key.length != 32) throw new IllegalArgumentException(
        "Key must be 32 bytes"
      );
      return key;
    } catch (RuntimeException e) {
      throw new IllegalStateException(primary + " must be Base64-encoded 32-byte key", e);
    }
  }

  private static String first(String... values) {
    for (String value : values) if (value != null && !value.isBlank()) return value;
    return null;
  }

  String encrypt(String plaintext) {
    if (plaintext == null) return "";
    try {
      byte[] iv = new byte[12];
      random.nextBytes(iv);
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.ENCRYPT_MODE, aes, new GCMParameterSpec(128, iv));
      byte[] encrypted = cipher.doFinal(
        plaintext.getBytes(StandardCharsets.UTF_8)
      );
      ByteBuffer buffer = ByteBuffer.allocate(iv.length + encrypted.length);
      buffer.put(iv).put(encrypted);
      return Base64.getEncoder().encodeToString(buffer.array());
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Encryption failed", e);
    }
  }

  String decrypt(Object value) {
    if (value == null) return "";
    String encoded = value.toString();
    if (encoded.isBlank()) return "";
    try {
      byte[] data = Base64.getDecoder().decode(encoded);
      if (data.length < 29) throw new IllegalArgumentException("Invalid ciphertext");
      byte[] iv = new byte[12];
      byte[] encrypted = new byte[data.length - iv.length];
      System.arraycopy(data, 0, iv, 0, iv.length);
      System.arraycopy(data, iv.length, encrypted, 0, encrypted.length);
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.DECRYPT_MODE, aes, new GCMParameterSpec(128, iv));
      return new String(
        cipher.doFinal(encrypted),
        StandardCharsets.UTF_8
      );
    } catch (GeneralSecurityException | IllegalArgumentException e) {
      throw new IllegalStateException("Decryption failed", e);
    }
  }

  String hash(String value) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(hmac);
      return Base64
        .getUrlEncoder()
        .withoutPadding()
        .encodeToString(
          mac.doFinal((value == null ? "" : value.trim().toLowerCase(java.util.Locale.ROOT)).getBytes(StandardCharsets.UTF_8))
        );
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Hashing failed", e);
    }
  }
}
