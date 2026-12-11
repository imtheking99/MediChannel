package lk.medichannel;

import static lk.medichannel.Forms.*;

import java.math.BigDecimal;
import java.time.*;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class Seed implements CommandLineRunner {

  final Identity ids;
  final Store db;
  final Clinic clinic;
  final Operations ops;

  Seed(Identity ids, Store db, Clinic clinic, Operations ops) {
    this.ids = ids;
    this.db = db;
    this.clinic = clinic;
    this.ops = ops;
  }

  @Transactional
  public void run(String... args) {
    db.rows("select pg_advisory_xact_lock(404050)::text guard");
    if (
      db.rows("select id from users where role='ADMIN'").isEmpty()
    ) ids.create(
      "ADMIN",
      "System administrator",
      System.getenv("ADMIN_EMAIL"),
      System.getenv("ADMIN_PASSWORD"),
      false
    );
    if (
      !"true".equalsIgnoreCase(System.getenv("SEED_DEMO")) ||
      !db.rows("select id from doctors limit 1").isEmpty()
    ) return;
    String pw = System.getenv("DEMO_PASSWORD");
    long m = ids.create(
      "MANAGER",
      "Demo Reception",
      "manager@example.test",
      pw,
      false
    );
    long d = ids.create(
      "DOCTOR",
      "Dr. Maya Senara",
      "doctor@example.test",
      pw,
      false
    );
    var manager = new Actor(m, "MANAGER", 0, false);
    var doctor = new Actor(d, "DOCTOR", 0, false);
    long spec = db.id(
      "insert into specialisations(name) values('General Medicine') returning id"
    );
    long room = db.id(
      "insert into rooms(name) values('Consultation Suite A') returning id"
    );
    ops.profile(
      manager,
      new Profile(
        d,
        "Dr. Maya Senara",
        "DEMO-SLMC-01",
        spec,
        "MBBS · Demonstration profile",
        new BigDecimal("2500"),
        "Fictional consultant for the teaching clinic."
      )
    );
    long p = ids.register(
      new Register(
        new Patient(
          "Nila Sample",
          "patient@example.test",
          "000000000001",
          LocalDate.of(2000, 4, 10),
          "Female",
          "0700000001",
          "1 Example Crescent"
        ),
        pw
      )
    );
    var patient = new Actor(p, "CUSTOMER", 0, false);
    var date = LocalDate.now(Clinic.ZONE).plusDays(2);
    for (int i = 0; i < 7; i++) {
      boolean online = i % 2 == 1;
      var start = date.plusDays(i < 2 ? 0 : i).atTime(online ? 16 : 9, 0);
      long sid = ops.session(
        manager,
        null,
        new Session(
          d,
          online ? null : room,
          start,
          start.plusHours(2),
          online ? "ONLINE" : "PHYSICAL",
          12,
          10,
          new BigDecimal("2500"),
          "OPEN"
        )
      );
      if (i < 2) continue;
      long ap = clinic.book(
        patient,
        new Book(sid, "Fictional follow-up for the demonstration.", null)
      );
      if (i == 2) {
        clinic.mutate(patient, ap, "cancel", "");
      }
      if (i == 3) {
        clinic.workflow(doctor, sid, "start", 0, "demo");
        clinic.workflow(doctor, sid, "next", 0, "demo");
        clinic.notes(
          doctor,
          ap,
          new Note(
            "Sample review completed",
            "See the demonstration handout",
            "No prescription in this example"
          )
        );
        clinic.mutate(doctor, ap, "complete", "");
        clinic.workflow(doctor, sid, "end", 0, "demo");
        clinic.mutate(manager, ap, "payment", "CASH");
        ops.rating(patient, ap, new Rating(5, "The waiting time was clear."));
        db.run(
          "update feedback set status='APPROVED' where appointment=?1",
          ap
        );
      }
      if (i == 4) {
        clinic.mutate(manager, ap, "arrive", "");
        clinic.workflow(doctor, sid, "start", 0, "demo");
        clinic.mutate(doctor, ap, "no-show", "");
        clinic.workflow(doctor, sid, "end", 0, "demo");
      }
      if (i == 5) {
        clinic.workflow(doctor, sid, "start", 0, "demo");
        clinic.workflow(doctor, sid, "next", 0, "demo");
        clinic.message(
          doctor,
          ap,
          "Welcome to your demonstration consultation.",
          false
        );
      }
      if (i == 6) {
        clinic.mutate(manager, ap, "arrive", "");
        clinic.book(
          new Actor(
            ids.register(
              new Register(
                new Patient(
                  "Arun Sample",
                  "second@example.test",
                  "000000000002",
                  LocalDate.of(2001, 6, 3),
                  "Male",
                  "0700000002",
                  "2 Example Crescent"
                ),
                pw
              )
            ),
            "CUSTOMER",
            0,
            false
          ),
          new Book(sid, "Demo visit", null)
        );
      }
    }
    db.run(
      "update sessions set start_at=start_at-interval '15 days',end_at=end_at-interval '15 days' where status='COMPLETED'"
    );
    db.run(
      "update sessions set start_at=((now() at time zone 'Asia/Colombo')::date+time '16:00') at time zone 'Asia/Colombo',end_at=((now() at time zone 'Asia/Colombo')::date+time '18:00') at time zone 'Asia/Colombo' where status='IN_PROGRESS'"
    );
    db.run(
      "insert into notices(body) values('Welcome to Lanka Care Hospital. Please arrive 15 minutes before your physical consultation.')"
    );
  }
}
