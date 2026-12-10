package lk.medichannel;

import static lk.medichannel.Forms.*;

import java.time.*;
import java.util.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

record Change(Long recipient, String kind, Long appointment) {}

@Service
@Transactional
class Clinic {

  final Store db;
  final Crypto c;
  final Identity identity;
  final ApplicationEventPublisher events;
  static final ZoneId ZONE = ZoneId.of("Asia/Colombo");

  Clinic(
    Store db,
    Crypto c,
    Identity identity,
    ApplicationEventPublisher events
  ) {
    this.db = db;
    this.c = c;
    this.identity = identity;
    this.events = events;
  }

  void changed() {
    events.publishEvent(new Change(null, "availability", null));
  }

  void direct(long user, String kind, Long appt) {
    events.publishEvent(new Change(user, kind, appt));
  }

  void notify(long user, long appt, String message) {
    if (
      db.run(
        "insert into notifications(recipient,appointment,message) values(?1,?2,?3) on conflict do nothing",
        user,
        appt,
        message
      ) > 0
    ) direct(user, "notification", appt);
  }

  static final String SESSION =
    "select s.*,d.name doctor_name,sp.name specialty,r.name room_name,s.capacity-s.issued numbers_left from sessions s join doctors d on s.doctor=d.id join specialisations sp on sp.id=d.spec left join rooms r on r.id=s.room ";

  List<Map<String, Object>> sessions(
    String name,
    String spec,
    String date,
    String kind,
    int page,
    Actor doctor
  ) {
    return db.rows(
      SESSION +
        "where lower(d.name) like lower(?1) and (?2='' or sp.name=?2) and (?3='' or to_char(s.start_at at time zone 'Asia/Colombo','YYYY-MM-DD')=?3) and (?4='' or s.kind=?4) and (?5=0 or s.doctor=?5) order by case when s.status='OPEN' and s.start_at>now() then 0 when s.status='IN_PROGRESS' then 1 else 2 end,s.start_at,s.id limit 50 offset ?6",
      "%" + name + "%",
      spec,
      date,
      kind,
      doctor == null ? 0L : doctor.id(),
      offset(page)
    );
  }

  static long offset(int p) {
    return Math.max(0, (long) p) * 50;
  }

  static int integer(Object value) {
    if (value instanceof Number number) return number.intValue();
    throw Fault.conflict("Invalid clinic counter");
  }

  static long identifier(Object value) {
    if (value instanceof Number number) return number.longValue();
    throw Fault.conflict("Invalid clinic identifier");
  }

  Map<String, Object> lock(long id) {
    return db.one(
      "select *,start_at-now()>=(case when kind='PHYSICAL' then interval '1 hour' else interval '30 min' end) bookable,start_at-now()>=interval '3 hours' cancellable from sessions where id=?1 for update",
      id
    );
  }

  long book(Actor actor, Book f) {
    actor.require("CUSTOMER", "MANAGER");
    long patient = actor.role().equals("CUSTOMER")
      ? actor.id()
      : Objects.requireNonNullElse(f.patient(), 0L);
    db.one(
      "select id from users where id=?1 and active and role='CUSTOMER'",
      patient
    );
    var s = lock(f.session());
    if (
      !s.get("status").equals("OPEN") || !((boolean) s.get("bookable"))
    ) throw Fault.conflict("Booking has closed");
    if (integer(s.get("issued")) >= integer(s.get("capacity"))) throw Fault.conflict(
      "All appointment numbers have been issued"
    );
    if (
      actor.role().equals("MANAGER") && !s.get("kind").equals("PHYSICAL")
    ) throw Fault.invalid("Choose a physical session for a walk-in");
    String reason = actor.role().equals("CUSTOMER")
      ? Objects.requireNonNullElse(f.reason(), "")
      : "";
    if (
      actor.role().equals("CUSTOMER") && reason.isBlank()
    ) throw Fault.invalid("Enter a reason for the visit");
    int n = integer(s.get("issued")) + 1;
    long id = db.id(
      "insert into appointments(session_id,patient,number,ref,reason_enc,amount) values(?1,?2,?3,?4,?5,?6) returning id",
      f.session(),
      patient,
      n,
      "MC-" + UUID.randomUUID().toString().toUpperCase(Locale.ROOT),
      c.encrypt(reason),
      s.get("fee")
    );
    db.run("update sessions set issued=?1 where id=?2", n, f.session());
    changed();
    direct(patient, "appointment", id);
    return id;
  }

  static final String APPTS = """
  select a.id,a.session_id,a.patient,a.number,a.ref,a.status,a.payment,a.method,a.amount,s.kind,s.serving,s.status session_status,s.start_at,d.name doctor_name,r.name room_name,
  s.start_at+((a.number-1)*s.minutes+s.delay)*interval '1 minute' estimate,
  (select count(*) from appointments b where b.session_id=a.session_id and b.number<a.number and b.status in ('BOOKED','ARRIVED','IN_CONSULTATION')) ahead
  from appointments a join sessions s on s.id=a.session_id join doctors d on d.id=s.doctor left join rooms r on r.id=s.room
  """;

  List<Map<String, Object>> mine(Actor a, int page, String period) {
    a.require("CUSTOMER");
    if (
      !List.of("All", "Upcoming", "Past").contains(period)
    ) throw Fault.invalid("Invalid period");
    return db.rows(
      APPTS +
        "where a.patient=?1 and (?3='All' or (?3='Past')=(s.start_at<now())) order by s.start_at desc,a.number limit 50 offset ?2",
      a.id(),
      offset(page),
      period
    );
  }

  List<Map<String, Object>> list(Actor a, long session, String q, int page) {
    a.require("DOCTOR", "MANAGER");
    if (
      a.role().equals("DOCTOR") &&
      identifier(db
        .one("select doctor from sessions where id=?1", session)
        .get("doctor")) != a.id()
    ) throw Fault.denied();
    var rows = db.rows(
      "select v.*,u.name_enc from (" +
        APPTS +
        ") v join users u on u.id=v.patient join patients p on p.id=v.patient where (?1=0 or v.session_id=?1) and (?1<>0 or (v.start_at at time zone 'Asia/Colombo')::date=(now() at time zone 'Asia/Colombo')::date) and (?2='' or v.ref=?2 or u.email_hash=?3 or p.nic_hash=?3) order by v.start_at,v.number limit 50 offset ?4",
      session,
      q,
      c.hash(q),
      offset(page)
    );
    for (var r : rows) r.put("patient_name", c.decrypt(r.remove("name_enc")));
    return rows;
  }

  Map<String, Object> appointment(long id) {
    return db.one(
      "select a.*,s.doctor,s.kind from appointments a join sessions s on s.id=a.session_id where a.id=?1",
      id
    );
  }

  void owner(Actor a, Map<String, Object> r) {
    if (
      !(
        (a.role().equals("CUSTOMER") && identifier(r.get("patient")) == a.id()) ||
        (a.role().equals("DOCTOR") && identifier(r.get("doctor")) == a.id())
      )
    ) throw Fault.denied();
  }

  void mutate(Actor a, long id, String cmd, String method) {
    var first = appointment(id);
    var s = lock(identifier(first.get("session_id")));
    var r = appointment(id);
    String state = (String) r.get("status");
    switch (cmd) {
      case "cancel" -> {
        a.require("CUSTOMER");
        owner(a, r);
        if (
          !state.equals("BOOKED") ||
          !r.get("payment").equals("PENDING") ||
          (!s.get("status").equals("SCHEDULED") &&
           !s.get("status").equals("OPEN")) ||
          !((boolean) s.get("cancellable"))
        ) throw Fault.conflict(
          "Cancellation requires an unpaid booking at least three hours ahead"
        );
        setStatus(id, "CANCELLED");
      }
      case "arrive" -> {
        a.require("MANAGER");
        if (
          !state.equals("BOOKED") || !r.get("kind").equals("PHYSICAL")
        ) throw Fault.conflict("Expected a booked physical appointment");
        setStatus(id, "ARRIVED");
      }
      case "payment" -> {
        a.require("MANAGER");
        if (
          List.of("CANCELLED", "COMPLETED", "NO_SHOW").contains(state) ||
          !List.of("CASH", "CARD", "PENDING").contains(method)
        ) throw Fault.invalid("Invalid payment");
        boolean paid = !method.equals("PENDING");
        db.run(
          "update appointments set payment=?1,method=?2 where id=?3",
          paid ? "PAID" : "PENDING",
          paid ? method : null,
          id
        );
      }
      case "complete", "no-show" -> {
        a.require("DOCTOR");
        owner(a, r);
        if (
          !s.get("status").equals("IN_PROGRESS") ||
          !(cmd.equals("complete")
            ? state.equals("IN_CONSULTATION")
            : List.of("BOOKED", "ARRIVED", "IN_CONSULTATION").contains(state))
        ) throw Fault.conflict("Invalid queue transition");
        setStatus(id, cmd.equals("complete") ? "COMPLETED" : "NO_SHOW");
        if (integer(s.get("serving")) == integer(r.get("number"))) db.run(
          "update sessions set serving=0 where id=?1",
          r.get("session_id")
        );
      }
      default -> throw Fault.invalid("Unknown action");
    }
    changed();
    direct(identifier(r.get("patient")), "appointment", id);
    near(identifier(r.get("session_id")));
  }

  void setStatus(long id, String state) {
    db.run("update appointments set status=?1 where id=?2", state, id);
  }

  void near(long sid) {
    for (var r : db.rows(
      "select v.id,v.patient from (" +
        APPTS +
        ") v where v.session_id=?1 and v.session_status='IN_PROGRESS' and v.ahead=3 and v.status in ('BOOKED','ARRIVED')",
      sid
    ))
      notify(
        identifier(r.get("patient")),
        identifier(r.get("id")),
        "Three patients are ahead of you"
      );
  }

  void workflow(Actor a, long sid, String cmd, int delay, String ip) {
    var s = lock(sid);
    String status = (String) s.get("status");
    if (
      List.of("CANCELLED", "COMPLETED").contains(status)
    ) throw Fault.conflict("Session is closed");
    if (List.of("start", "next", "end").contains(cmd)) {
      a.require("DOCTOR");
      if (identifier(s.get("doctor")) != a.id()) throw Fault.denied();
    } else a.require("MANAGER");
    switch (cmd) {
      case "start" -> {
        if (!List.of("SCHEDULED", "OPEN").contains(status)) throw Fault.conflict(
          "Session cannot be started"
        );
        db.run("update sessions set status='IN_PROGRESS' where id=?1", sid);
      }
      case "next" -> {
        if (
          !status.equals("IN_PROGRESS") || integer(s.get("serving")) != 0
        ) throw Fault.conflict(
          "Start the session and finish the current appointment first"
        );
        var rs = db.rows(
          "select id,patient,number from appointments where session_id=?1 and status=?2 order by number limit 1",
          sid,
          s.get("kind").equals("ONLINE") ? "BOOKED" : "ARRIVED"
        );
        if (rs.isEmpty()) throw Fault.conflict("No eligible patients waiting");
        var r = rs.get(0);
        long id = identifier(r.get("id"));
        setStatus(id, "IN_CONSULTATION");
        db.run(
          "update sessions set serving=?1 where id=?2",
          r.get("number"),
          sid
        );
        notify(identifier(r.get("patient")), id, "You have been called");
        if (s.get("kind").equals("ONLINE")) notify(
          identifier(r.get("patient")),
          id,
          "Your online consultation has started"
        );
      }
      case "end" -> {
        if (
          !status.equals("IN_PROGRESS") ||
          !db
            .rows(
              "select id from appointments where session_id=?1 and status in ('ARRIVED','BOOKED','IN_CONSULTATION') limit 1",
              sid
            )
            .isEmpty()
        ) throw Fault.conflict(
          "Resolve all waiting appointments before ending"
        );
        db.run(
          "update sessions set status='COMPLETED',serving=0 where id=?1",
          sid
        );
      }
      case "delay", "cancel" -> {
        boolean cancel = cmd.equals("cancel");
        if (delay < 0 || delay > 1440) throw Fault.invalid(
          "Delay must be 0–1440 minutes"
        );
        if (cancel) identity.audit(a.id(), "SESSION_CANCELLED " + sid, ip);
        for (var r : db.rows(
          "select id,patient from appointments where session_id=?1 and status in ('BOOKED','ARRIVED','IN_CONSULTATION')",
          sid
        ))
          notify(
            identifier(r.get("patient")),
            identifier(r.get("id")),
            cancel
              ? "Session cancelled"
              : "Session delay is now " + delay + " minutes"
          );
        if (cancel) {
          db.run(
            "update appointments set status='CANCELLED' where session_id=?1 and status in ('BOOKED','ARRIVED','IN_CONSULTATION')",
            sid
          );
          db.run(
            "update sessions set status='CANCELLED',serving=0 where id=?1",
            sid
          );
        } else db.run("update sessions set delay=?1 where id=?2", delay, sid);
      }
      default -> throw Fault.invalid("Unknown action");
    }
    near(sid);
    changed();
  }

  Map<String, Object> record(Actor a, long id, String ip) {
    var r = appointment(id);
    owner(a, r);
    identity.audit(a.id(), "RECORD_OPEN " + id, ip);
    var out = new LinkedHashMap<String, Object>();
    out.put("reason", c.decrypt(r.get("reason_enc")));
    out.put("status", r.get("status"));
    out.put("kind", r.get("kind"));
    out.put("reference", r.get("ref"));
    for (var n : db.rows(
      "select diagnosis_enc,advice_enc,prescription_enc from consultations where id=?1",
      id
    ))
      n.forEach((k, v) -> out.put(k.replace("_enc", ""), c.decrypt(v)));
    return out;
  }

  void notes(Actor a, long id, Note n) {
    a.require("DOCTOR");
    var r = appointment(id);
    lock(identifier(r.get("session_id")));
    r = appointment(id);
    owner(a, r);
    if (!r.get("status").equals("IN_CONSULTATION")) throw Fault.conflict(
      "Consultation is closed"
    );
    db.run(
      "insert into consultations values(?1,?2,?3,?4) on conflict(id) do update set diagnosis_enc=excluded.diagnosis_enc,advice_enc=excluded.advice_enc,prescription_enc=excluded.prescription_enc",
      id,
      c.encrypt(n.diagnosis()),
      c.encrypt(n.advice()),
      c.encrypt(n.prescription())
    );
    direct(identifier(r.get("patient")), "record", id);
  }

  Map<String, Object> room(Actor a, long id, boolean write) {
    var r = appointment(id);
    owner(a, r);
    if (
      !r.get("kind").equals("ONLINE") ||
      !(
        r.get("status").equals("IN_CONSULTATION") ||
        (!write && r.get("status").equals("COMPLETED"))
      )
    ) throw Fault.denied();
    return r;
  }

  List<Map<String, Object>> chat(Actor a, long id, int page, String ip) {
    room(a, id, false);
    identity.audit(a.id(), "CHAT_OPEN " + id, ip);
    var rows = db.rows(
      "select id,sender,body_enc,created from chat_messages where appointment=?1 order by id desc limit 50 offset ?2",
      id,
      offset(page)
    );
    for (var r : rows) r.put("body", c.decrypt(r.remove("body_enc")));
    return rows;
  }

  void message(Actor a, long id, String text, boolean typing) {
    var pre = appointment(id);
    lock(identifier(pre.get("session_id")));
    var r = room(a, id, true);
    if (!typing) {
      if (
        text == null || text.isBlank() || text.length() > 1000
      ) throw Fault.invalid("Message must be 1–1000 characters");
      db.run(
        "insert into chat_messages(appointment,sender,body_enc) values(?1,?2,?3)",
        id,
        a.id(),
        c.encrypt(text)
      );
      direct(a.id(), "chat", id);
    }
    direct(
      identifier(r.get(a.role().equals("CUSTOMER") ? "doctor" : "patient")),
      typing ? "typing" : "chat",
      id
    );
  }
}
