package lk.medichannel;

import static lk.medichannel.Forms.*;

import java.util.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class Identity {

  final Store db;
  final Crypto c;
  final BCryptPasswordEncoder bcrypt;
  final Tokens tokens;
  final String dummy;

  Identity(Store db, Crypto c, BCryptPasswordEncoder bcrypt, Tokens tokens) {
    this.db = db;
    this.c = c;
    this.bcrypt = bcrypt;
    this.tokens = tokens;
    dummy = bcrypt.encode(UUID.randomUUID().toString());
  }

  void audit(Long actor, String action, String ip) {
    db.run(
      "insert into audit_logs(actor,action,ip) values(?1,?2,?3)",
      actor,
      action,
      ip
    );
  }

  long create(String role, String name, String email, String pw, boolean temp) {
    if (
      pw.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72 ||
      !pw.matches(PW)
    ) throw Fault.invalid(
      "Use 8–64 characters with a letter, number and symbol, within 72 bytes"
    );
    return db.id(
      "insert into users(role,name_enc,email_enc,email_hash,password_hash,temporary) values(?1,?2,?3,?4,?5,?6) returning id",
      role,
      c.encrypt(name),
      c.encrypt(email.strip()),
      c.hash(email),
      bcrypt.encode(pw),
      temp
    );
  }

  long register(Register r) {
    var p = r.profile();
    long id = create("CUSTOMER", p.name(), p.email(), r.password(), false);
    patient(id, p);
    return id;
  }

  void patient(long id, Patient p) {
    db.run(
      "insert into patients(id,nic_hash,nic_enc,dob_enc,gender_enc,phone_enc,address_enc) values(?1,?2,?3,?4,?5,?6,?7) on conflict(id) do update set nic_hash=excluded.nic_hash,nic_enc=excluded.nic_enc,dob_enc=excluded.dob_enc,gender_enc=excluded.gender_enc,phone_enc=excluded.phone_enc,address_enc=excluded.address_enc",
      id,
      c.hash(p.nic()),
      c.encrypt(p.nic().toUpperCase(Locale.ROOT)),
      c.encrypt(p.dob().toString()),
      c.encrypt(p.gender()),
      c.encrypt(p.phone()),
      c.encrypt(p.address())
    );
  }

  void update(Actor a, Patient p) {
    a.require("CUSTOMER");
    db.run(
      "update users set name_enc=?1,email_enc=?2,email_hash=?3 where id=?4",
      c.encrypt(p.name()),
      c.encrypt(p.email()),
      c.hash(p.email()),
      a.id()
    );
    patient(a.id(), p);
  }

  Map<String, Object> me(Actor a) {
    var r = db.one("select name_enc,email_enc from users where id=?1", a.id());
    var out = new LinkedHashMap<String, Object>(
      Map.of(
        "id",
        a.id(),
        "role",
        a.role(),
        "temporary",
        a.temporary(),
        "name",
        c.decrypt(r.get("name_enc")),
        "email",
        c.decrypt(r.get("email_enc"))
      )
    );
    if (a.role().equals("CUSTOMER")) db.one(
      "select nic_enc,dob_enc,gender_enc,phone_enc,address_enc from patients where id=?1",
      a.id()
    ).forEach((k, v) -> out.put(k.replace("_enc", ""), c.decrypt(v)));
    return out;
  }

  @Transactional(noRollbackFor = Fault.class)
  Map<String, Object> login(Login f, String ip) {
    var rows = db.rows(
      "select *,coalesce(locked_until>now(),false) locked from users where email_hash=?1 for update",
      c.hash(f.email())
    );
    var r = rows.isEmpty() ? Map.<String, Object>of() : rows.get(0);
    Long id = (Long) r.get("id");
    boolean ok = bcrypt.matches(
      f.password(),
      (String) r.getOrDefault("password_hash", dummy)
    );
    if (
      !ok ||
      id == null ||
      !Boolean.TRUE.equals(r.get("active")) ||
      Boolean.TRUE.equals(r.get("locked"))
    ) {
      if (id != null && !Boolean.TRUE.equals(r.get("locked"))) db.run(
        "update users set locked_until=case when failures>=4 then now()+interval '15 minutes' else null end,failures=mod(failures+1,5) where id=?1",
        id
      );
      audit(id, "LOGIN_FAILED", ip);
      throw new Fault(401, "Invalid email or password");
    }
    db.run("update users set failures=0,locked_until=null where id=?1", id);
    audit(id, "LOGIN", ip);
    Actor a = new Actor(
      id,
      (String) r.get("role"),
      (int) r.get("version"),
      (boolean) r.get("temporary")
    );
    return Map.of(
      "token",
      tokens.issue(a),
      "role",
      a.role(),
      "temporary",
      a.temporary()
    );
  }

  void password(long id, String password, boolean temp) {
    if (
      password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72
    ) throw Fault.invalid("Password too long");
    db.run(
      "update users set password_hash=?1,temporary=?2,version=version+1,locked_until=null,failures=0 where id=?3",
      bcrypt.encode(password),
      temp,
      id
    );
  }

  List<Map<String, Object>> users(String search, int page, boolean staffOnly) {
    var rows = db.rows(
      "select u.id,u.role,u.active,u.name_enc,u.email_enc from users u left join patients p on p.id=u.id where (?1='' or u.email_hash=?2 or p.nic_hash=?2) and (not ?3 or u.role='DOCTOR') order by u.id limit 50 offset ?4",
      search,
      c.hash(search),
      staffOnly,
      Math.max(0, (long) page) * 50
    );
    for (var r : rows) {
      r.put("name", c.decrypt(r.remove("name_enc")));
      if (staffOnly) r.remove("email_enc");
      else r.put("email", c.decrypt(r.remove("email_enc")));
    }
    return rows;
  }
}
