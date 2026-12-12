package lk.medichannel;

import static lk.medichannel.Forms.*;

import jakarta.persistence.*;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.KeySpec;
import java.time.Instant;
import java.util.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class Identity {

  final Store db;
  final Crypto c;
  final Tokens tokens;

  Identity(Store db, Crypto c, Tokens tokens) {
    this.db = db;
    this.c = c;
    this.tokens = tokens;
  }

  Map<String, Object> login(Login f, String ip) {
    String hash = c.hash(f.email());
    Map<String, Object> row;
    try {
      row = db.one(
        "select id,role,name_enc,password_hash,active,temporary,failures,locked_until,version from users where email_hash=?1",
        hash
      );
    } catch (Fault e) {
      throw Fault.unauthorised();
    }
    if (
      row.get("locked_until") != null &&
      instant(row.get("locked_until")).isAfter(Instant.now())
    ) throw Fault.unauthorised();
    if (!((boolean) row.get("active"))) throw Fault.unauthorised();
    if (!verifyPassword(f.password(), (String) row.get("password_hash"))) {
      int failures = ((Number) row.get("failures")).intValue() + 1;
      if (failures >= 5) {
        db.run(
          "update users set failures=?1,locked_until=?2 where id=?3",
          failures,
          java.sql.Timestamp.from(Instant.now().plusSeconds(900)),
          row.get("id")
        );
      } else db.run("update users set failures=?1 where id=?2", failures, row.get("id"));
      audit(((Number) row.get("id")).longValue(), "LOGIN_FAILED", ip);
      throw Fault.unauthorised();
    }
    long id = ((Number) row.get("id")).longValue();
    db.run("update users set failures=0,locked_until=null,version=version+1 where id=?1", id);
    audit(id, "LOGIN", ip);
    Actor actor = new Actor(
      id,
      (String) row.get("role"),
      c.decrypt(row.get("name_enc")),
      (boolean) row.get("temporary")
    );
    return Map.of(
      "token",
      tokens.create(actor, actor.temporary() ? 3600 : 28800),
      "actor",
      me(actor)
    );
  }

  long register(Register f) {
    return registerPatient(
      f.profile().name(),
      f.profile().email(),
      f.profile().nic(),
      f.profile().dob(),
      f.profile().gender(),
      f.profile().phone(),
      f.profile().address(),
      f.password()
    );
  }

  long registerPatient(
    String name,
    String email,
    String nic,
    String dob,
    String gender,
    String phone,
    String address,
    String password
  ) {
    if (db.rows("select id from users where email_hash=?1", c.hash(email)).size() > 0) {
      throw Fault.conflict("Email is already registered");
    }
    if (db.rows("select id from patients where nic_hash=?1", c.hash(nic)).size() > 0) {
      throw Fault.conflict("NIC is already registered");
    }
    long id = db.id(
      "insert into users(role,name_enc,email_enc,email_hash,password_hash) values('CUSTOMER',?1,?2,?3,?4) returning id",
      c.encrypt(name),
      c.encrypt(email),
      c.hash(email),
      hashPassword(password)
    );
    db.run(
      "insert into patients(id,nic_hash,nic_enc,dob_enc,gender_enc,phone_enc,address_enc) values(?1,?2,?3,?4,?5,?6,?7)",
      id,
      c.hash(nic),
      c.encrypt(nic),
      c.encrypt(dob),
      c.encrypt(gender),
      c.encrypt(phone),
      c.encrypt(address)
    );
    return id;
  }

  Map<String, Object> me(Actor a) {
    Map<String, Object> row = db.one(
      "select id,role,name_enc,active,temporary from users where id=?1",
      a.id()
    );
    if (!((boolean) row.get("active"))) throw Fault.unauthorised();
    if (a.role().equals("CUSTOMER")) {
      Map<String, Object> patient = db.one(
        "select nic_enc,dob_enc,gender_enc,phone_enc,address_enc from patients where id=?1",
        a.id()
      );
      return Map.of(
        "id",
        a.id(),
        "role",
        a.role(),
        "name",
        c.decrypt(row.get("name_enc")),
        "nic",
        c.decrypt(patient.get("nic_enc")),
        "dob",
        c.decrypt(patient.get("dob_enc")),
        "gender",
        c.decrypt(patient.get("gender_enc")),
        "phone",
        c.decrypt(patient.get("phone_enc")),
        "address",
        c.decrypt(patient.get("address_enc"))
      );
    }
    return Map.of(
      "id",
      a.id(),
      "role",
      a.role(),
      "name",
      c.decrypt(row.get("name_enc")),
      "temporary",
      row.get("temporary")
    );
  }

  void requireActive(Actor actor) {
    if (actor == null) throw Fault.unauthorised();
    Map<String, Object> row = db.rows(
      "select role,active,temporary from users where id=?1",
      actor.id()
    ).stream().findFirst().orElseThrow(Fault::unauthorised);
    if (!((boolean) row.get("active")) ||
      !Objects.equals(row.get("role"), actor.role()) ||
      ((boolean) row.get("temporary")) != actor.temporary()) {
      throw Fault.unauthorised();
    }
  }

  void update(Actor a, Patient f) {
    a.require("CUSTOMER");
    db.run(
      "update users set name_enc=?1,email_enc=?2,email_hash=?3,version=version+1 where id=?4",
      c.encrypt(f.name()),
      c.encrypt(f.email()),
      c.hash(f.email()),
      a.id()
    );
    db.run(
      "update patients set nic_hash=?1,nic_enc=?2,dob_enc=?3,gender_enc=?4,phone_enc=?5,address_enc=?6 where id=?7",
      c.hash(f.nic()),
      c.encrypt(f.nic()),
      c.encrypt(f.dob()),
      c.encrypt(f.gender()),
      c.encrypt(f.phone()),
      c.encrypt(f.address()),
      a.id()
    );
  }

  void password(long id, String password, boolean temporary) {
    db.run(
      "update users set password_hash=?1,temporary=?2,failures=0,locked_until=null,version=version+1 where id=?3",
      hashPassword(password),
      temporary,
      id
    );
  }

  void audit(long actor, String action, String ip) {
    db.run(
      "insert into audit_logs(actor,action,ip) values(?1,?2,?3)",
      actor,
      action,
      ip == null ? "unknown" : ip
    );
  }

  long create(String role, String name, String email, String password, boolean temporary) {
    if (!List.of("MANAGER", "DOCTOR").contains(role)) throw Fault.invalid(
      "Invalid staff role"
    );
    if (db.rows("select id from users where email_hash=?1", c.hash(email)).size() > 0) {
      throw Fault.conflict("Email is already registered");
    }
    return db.id(
      "insert into users(role,name_enc,email_enc,email_hash,password_hash,temporary) values(?1,?2,?3,?4,?5,?6) returning id",
      role,
      c.encrypt(name),
      c.encrypt(email),
      c.hash(email),
      hashPassword(password),
      temporary
    );
  }

  List<Map<String, Object>> users(String q, int page, boolean staffOnly) {
    String sql =
      "select u.id,u.role,u.name_enc,u.email_enc,u.active,u.temporary from users u " +
      "where (?1='' or u.email_hash=?2) " +
      (staffOnly ? "and u.role in ('MANAGER','DOCTOR') " : "") +
      "order by u.id desc limit 50 offset ?3";
    List<Map<String, Object>> rows = db.rows(
      sql,
      q,
      c.hash(q),
      Clinic.offset(page)
    );
    for (var row : rows) {
      row.put("name", c.decrypt(row.remove("name_enc")));
      row.put("email", c.decrypt(row.remove("email_enc")));
    }
    return rows;
  }

  private static String hashPassword(String password) {
    try {
      byte[] salt = new byte[16];
      new SecureRandom().nextBytes(salt);
      PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, 120_000, 256);
      SecretKeyFactory factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
      byte[] hash = factory.generateSecret(spec).getEncoded();
      spec.clearPassword();
      return "PBKDF2:120000:" +
        Base64.getEncoder().encodeToString(salt) +
        ":" +
        Base64.getEncoder().encodeToString(hash);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Password hashing failed", e);
    }
  }

  private static boolean verifyPassword(String password, String stored) {
    try {
      String[] parts = stored.split(":");
      if (parts.length != 4 || !parts[0].equals("PBKDF2")) return false;
      int iterations = Integer.parseInt(parts[1]);
      byte[] salt = Base64.getDecoder().decode(parts[2]);
      byte[] expected = Base64.getDecoder().decode(parts[3]);
      PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, expected.length * 8);
      SecretKeyFactory factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
      byte[] actual = factory.generateSecret(spec).getEncoded();
      spec.clearPassword();
      return MessageDigest.isEqual(expected, actual);
    } catch (RuntimeException | GeneralSecurityException e) {
      return false;
    }
  }

  private static Instant instant(Object value) {
    if (value instanceof java.sql.Timestamp timestamp) return timestamp.toInstant();
    if (value instanceof java.time.OffsetDateTime offset) return offset.toInstant();
    if (value instanceof java.time.Instant instant) return instant;
    if (value instanceof java.util.Date date) return date.toInstant();
    throw Fault.unauthorised();
  }
}
