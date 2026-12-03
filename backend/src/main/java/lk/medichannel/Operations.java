package lk.medichannel;

import static lk.medichannel.Forms.*;

import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.*;

@Service
@Transactional
class Operations {

  final Store db;
  final Clinic clinic;
  final Identity identity;

  Operations(Store db, Clinic clinic, Identity identity) {
    this.db = db;
    this.clinic = clinic;
    this.identity = identity;
  }

  record Cache(Instant until, Object data) {}

  private final Map<String, Cache> cache = new HashMap<>();

  synchronized Object catalog(String name) {
    var hit = cache.get(name);
    if (hit != null && hit.until().isAfter(Instant.now())) return hit.data();
    Object result = switch (name) {
      case "doctors" -> db.rows(
        "select d.*,s.name specialty from doctors d join specialisations s on d.spec=s.id join users u on u.id=d.id where u.active and s.active order by d.name"
      );
      case "specialisations" -> db.rows(
        "select id,name from specialisations where active order by name"
      );
      default -> throw Fault.missing();
    };
    cache.put(name, new Cache(Instant.now().plusSeconds(60), result));
    return result;
  }

  void invalidate() {
    TransactionSynchronizationManager.registerSynchronization(
      new TransactionSynchronization() {
        public void afterCommit() {
          synchronized (Operations.this) {
            cache.clear();
          }
        }
      }
    );
    clinic.changed();
  }

  void directory(Actor a, String group, Long id, String name, boolean active) {
    a.require("MANAGER");
    if (
      !List.of("rooms", "specialisations").contains(group)
    ) throw Fault.missing();
    String table = group.equals("rooms") ? "rooms" : "specialisations";
    if (name.isBlank() || name.length() > 100) throw Fault.invalid(
      "Name must be 1–100 characters"
    );
    if (id == null) db.run("insert into " + table + "(name) values(?1)", name);
    else if (
      db.run(
        "update " + table + " set name=?1,active=?2 where id=?3",
        name,
        active,
        id
      ) == 0
    ) throw Fault.missing();
    invalidate();
  }

  void profile(Actor a, Profile f) {
    a.require("MANAGER");
    db.one(
      "select id from users where id=?1 and role='DOCTOR' and active",
      f.doctor()
    );
    db.one("select id from specialisations where id=?1 and active", f.spec());
    db.run(
      "insert into doctors(id,name,slmc,spec,qualifications,fee,bio) values(?1,?2,?3,?4,?5,?6,?7) on conflict(id) do update set name=excluded.name,slmc=excluded.slmc,spec=excluded.spec,qualifications=excluded.qualifications,fee=excluded.fee,bio=excluded.bio",
      f.doctor(),
      f.name(),
      f.slmc(),
      f.spec(),
      f.qualifications(),
      f.fee(),
      f.bio()
    );
    invalidate();
  }

  long session(Actor a, Long id, Session f) {
    a.require("MANAGER");
    if (
      !f.end().isAfter(f.start()) ||
      f.kind().equals("PHYSICAL") != (f.room() != null)
    ) throw Fault.invalid("Check time range and room");
    db.one(
      "select d.id from doctors d join users u on u.id=d.id where d.id=?1 and u.active",
      f.doctor()
    );
    if (f.room() != null) db.one(
      "select id from rooms where id=?1 and active",
      f.room()
    );
    Object[] args = {
      f.doctor(),
      f.room(),
      f.start().atZone(Clinic.ZONE).toInstant(),
      f.end().atZone(Clinic.ZONE).toInstant(),
      f.kind(),
      f.capacity(),
      f.minutes(),
      f.fee(),
      f.status(),
    };
    if (id == null) id = db.id(
      "insert into sessions(doctor,room,start_at,end_at,kind,capacity,minutes,fee,status) values(?1,?2,?3,?4,?5,?6,?7,?8,?9) returning id",
      args
    );
    else {
      var s = clinic.lock(id);
      if (
        Clinic.integer(s.get("issued")) > 0 ||
        !List.of("OPEN", "SCHEDULED").contains(s.get("status"))
      ) throw Fault.conflict("Use delay or cancel after the first booking");
      var edit = Arrays.copyOf(args, 10);
      edit[9] = id;
      db.run(
        "update sessions set doctor=?1,room=?2,start_at=?3,end_at=?4,kind=?5,capacity=?6,minutes=?7,fee=?8,status=?9 where id=?10",
        edit
      );
    }
    clinic.changed();
    return id;
  }

  Map<String, Object> reports(Actor a) {
    a.require("MANAGER", "ADMIN");
    return Map.of(
      "daily",
      db.rows(
        "select (s.start_at at time zone 'Asia/Colombo')::date as day,count(*) appointments,count(*) filter(where kind='ONLINE') online,count(*) filter(where kind='PHYSICAL') physical,coalesce(sum(amount) filter(where payment='PAID'),0) revenue,round(100.0*count(*) filter(where a.status='NO_SHOW')/nullif(count(*) filter(where a.status in ('COMPLETED','NO_SHOW')),0),1) no_show_pct from appointments a join sessions s on s.id=a.session_id group by 1 order by 1 desc limit 90"
      ),
      "doctors",
      db.rows(
        "select d.name,count(a.id) bookings,round(avg(f.rating),2) average_rating from doctors d left join sessions s on s.doctor=d.id left join appointments a on a.session_id=s.id left join feedback f on f.appointment=a.id and f.status='APPROVED' group by d.id order by bookings desc limit 50"
      ),
      "today",
      db.rows(
        Clinic.SESSION +
          "where (start_at at time zone 'Asia/Colombo')::date=(now() at time zone 'Asia/Colombo')::date order by start_at"
      )
    );
  }

  void rating(Actor a, long id, Rating f) {
    a.require("CUSTOMER");
    var r = clinic.appointment(id);
    clinic.owner(a, r);
    if (!r.get("status").equals("COMPLETED")) throw Fault.conflict(
      "Feedback opens after completion"
    );
    if (!db.rows("select id from feedback where appointment=?1", id).isEmpty()) {
      throw Fault.conflict("Feedback has already been submitted");
    }
    db.run(
      "insert into feedback(appointment,rating,comment) values(?1,?2,?3)",
      id,
      f.rating(),
      f.comment()
    );
  }
}
