package lk.medichannel;

import static lk.medichannel.Forms.*;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
class Api {

  final Clinic clinic;
  final Identity identity;
  final Operations ops;
  final Store db;
  final Live live;

  Api(Clinic clinic, Identity identity, Operations ops, Store db, Live live) {
    this.clinic = clinic;
    this.identity = identity;
    this.ops = ops;
    this.db = db;
    this.live = live;
  }

  @GetMapping("/health")
  Object health() {
    db.one("select 1 healthy");
    return Map.of("status", "UP");
  }

  @PostMapping("/api/login")
  Object login(@Valid @RequestBody Login f, HttpServletRequest req) {
    return identity.login(f, req.getRemoteAddr());
  }

  @PostMapping("/api/register")
  @ResponseStatus(HttpStatus.CREATED)
  Object register(@Valid @RequestBody Register f) {
    return Map.of("id", identity.register(f));
  }

  @GetMapping("/api/me")
  Object me(@AuthenticationPrincipal Actor a) {
    return identity.me(a);
  }

  @PostMapping("/api/profile")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void profile(
    @AuthenticationPrincipal Actor a,
    @Valid @RequestBody Patient f
  ) {
    identity.update(a, f);
  }

  @PostMapping("/api/password")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Transactional
  void password(
    @AuthenticationPrincipal Actor a,
    @Valid @RequestBody Password f,
    HttpServletRequest req
  ) {
    identity.password(a.id(), f.password(), false);
    identity.audit(a.id(), "PASSWORD_CHANGED", req.getRemoteAddr());
  }

  @PostMapping("/api/ticket")
  Object ticket(@RequestHeader("Authorization") String auth) {
    if (auth == null || !auth.startsWith("Bearer ") || auth.length() <= 7) {
      throw Fault.unauthorised();
    }
    String token = auth.substring(7).trim();
    if (token.isEmpty()) throw Fault.unauthorised();
    Actor actor = identity.tokens.read(token);
    identity.requireActive(actor);
    if (actor.temporary()) throw Fault.denied();
    return Map.of("ticket", live.ticket(token));
  }

  @GetMapping("/api/public/catalog/{name}")
  ResponseEntity<?> catalog(@PathVariable String name) {
    return ResponseEntity.ok()
      .cacheControl(CacheControl.noCache())
      .body(ops.catalog(name));
  }

  @GetMapping("/api/public/sessions")
  Object sessions(
    @RequestParam(defaultValue = "") String name,
    @RequestParam(defaultValue = "") String spec,
    @RequestParam(defaultValue = "") String date,
    @RequestParam(defaultValue = "") String kind,
    @RequestParam(defaultValue = "0") int page
  ) {
    return clinic.sessions(name, spec, date, kind, page, null);
  }

  @GetMapping("/api/public/notices")
  Object notices(@RequestParam(defaultValue = "0") int page) {
    return db.rows(
      "select * from notices order by id desc limit 50 offset ?1",
      Clinic.offset(page)
    );
  }

  @GetMapping("/api/public/feedback")
  Object feedback() {
    return db.rows(
      "select d.name doctor,f.rating,f.comment from feedback f join appointments a on a.id=f.appointment join sessions s on s.id=a.session_id join doctors d on d.id=s.doctor where f.status='APPROVED' order by f.id desc limit 50"
    );
  }

  @GetMapping("/api/doctor/sessions")
  Object own(
    @AuthenticationPrincipal Actor a,
    @RequestParam(defaultValue = "0") int page
  ) {
    a.require("DOCTOR");
    return clinic.sessions("", "", "", "", page, a);
  }

  @PostMapping("/api/appointments")
  @ResponseStatus(HttpStatus.CREATED)
  Object book(@AuthenticationPrincipal Actor a, @Valid @RequestBody Book f) {
    return Map.of("id", clinic.book(a, f));
  }

  @GetMapping("/api/appointments")
  Object mine(
    @AuthenticationPrincipal Actor a,
    @RequestParam(defaultValue = "0") int page,
    @RequestParam(defaultValue = "All") String period
  ) {
    return clinic.mine(a, page, period);
  }

  @GetMapping("/api/reception")
  Object list(
    @AuthenticationPrincipal Actor a,
    @RequestParam(defaultValue = "0") long session,
    @RequestParam(defaultValue = "") String q,
    @RequestParam(defaultValue = "0") int page
  ) {
    return clinic.list(a, session, q, page);
  }

  @PostMapping("/api/appointments/{id}/action/{cmd}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void action(
    @AuthenticationPrincipal Actor a,
    @PathVariable long id,
    @PathVariable String cmd,
    @RequestParam(defaultValue = "") String method
  ) {
    clinic.mutate(a, id, cmd, method);
  }

  @GetMapping("/api/appointments/{id}/record")
  Object record(
    @AuthenticationPrincipal Actor a,
    @PathVariable long id,
    HttpServletRequest req
  ) {
    return clinic.record(a, id, req.getRemoteAddr());
  }

  @PostMapping("/api/appointments/{id}/notes")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void notes(
    @AuthenticationPrincipal Actor a,
    @PathVariable long id,
    @Valid @RequestBody Note f
  ) {
    clinic.notes(a, id, f);
  }

  @GetMapping("/api/appointments/{id}/chat")
  Object chat(
    @AuthenticationPrincipal Actor a,
    @PathVariable long id,
    @RequestParam(defaultValue = "0") int page,
    HttpServletRequest req
  ) {
    return clinic.chat(a, id, page, req.getRemoteAddr());
  }

  @PostMapping("/api/appointments/{id}/feedback")
  @ResponseStatus(HttpStatus.CREATED)
  void rate(
    @AuthenticationPrincipal Actor a,
    @PathVariable long id,
    @Valid @RequestBody Rating f
  ) {
    ops.rating(a, id, f);
  }

  @GetMapping("/api/notifications")
  Object notifications(
    @AuthenticationPrincipal Actor a,
    @RequestParam(defaultValue = "0") int page
  ) {
    return db.rows(
      "select * from notifications where recipient=?1 order by id desc limit 50 offset ?2",
      a.id(),
      Clinic.offset(page)
    );
  }

  @PostMapping("/api/sessions/{id}/{cmd}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void workflow(
    @AuthenticationPrincipal Actor a,
    @PathVariable long id,
    @PathVariable String cmd,
    @RequestParam(defaultValue = "0") int delay,
    HttpServletRequest req
  ) {
    clinic.workflow(a, id, cmd, delay, req.getRemoteAddr());
  }

  @GetMapping("/api/reports")
  Object reports(@AuthenticationPrincipal Actor a) {
    return ops.reports(a);
  }

  @PostMapping("/api/manager/session")
  @ResponseStatus(HttpStatus.CREATED)
  Object session(
    @AuthenticationPrincipal Actor a,
    @RequestParam(required = false) Long id,
    @Valid @RequestBody Session f
  ) {
    return Map.of("id", ops.session(a, id, f));
  }

  @GetMapping("/api/manager/directory")
  Object directory(
    @AuthenticationPrincipal Actor a,
    @RequestParam(defaultValue = "0") int page
  ) {
    a.require("MANAGER");
    return Map.of(
      "rooms",
      db.rows(
        "select * from rooms order by id limit 50 offset ?1",
        Clinic.offset(page)
      ),
      "specialisations",
      db.rows(
        "select * from specialisations order by id limit 50 offset ?1",
        Clinic.offset(page)
      ),
      "staff",
      identity.users("", page, true)
    );
  }

  @PostMapping("/api/manager/directory/{group}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void directorySave(
    @AuthenticationPrincipal Actor a,
    @PathVariable String group,
    @RequestParam(required = false) Long id,
    @RequestParam(defaultValue = "true") boolean active,
    @Valid @RequestBody Text f
  ) {
    ops.directory(a, group, id, f.text(), active);
  }

  @PostMapping("/api/manager/doctor")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void doctor(@AuthenticationPrincipal Actor a, @Valid @RequestBody Profile f) {
    ops.profile(a, f);
  }

  @GetMapping("/api/manager/patient")
  Object lookup(@AuthenticationPrincipal Actor a, @RequestParam String q) {
    a.require("MANAGER");
    return db.rows(
      "select p.id from patients p join users u on p.id=u.id where u.active and (p.nic_hash=?1 or u.email_hash=?1)",
      identity.c.hash(q)
    );
  }

  @PostMapping("/api/manager/notices")
  @Transactional
  @ResponseStatus(HttpStatus.CREATED)
  void notice(@AuthenticationPrincipal Actor a, @Valid @RequestBody Text f) {
    a.require("MANAGER");
    db.run("insert into notices(body) values(?1)", f.text());
    clinic.changed();
  }

  @GetMapping("/api/manager/feedback")
  Object moderate(
    @AuthenticationPrincipal Actor a,
    @RequestParam(defaultValue = "0") int page
  ) {
    a.require("MANAGER");
    return db.rows(
      "select * from feedback where status<>'DELETED' order by id desc limit 50 offset ?1",
      Clinic.offset(page)
    );
  }

  @PostMapping("/api/manager/feedback/{id}/{status}")
  @Transactional
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void moderate(
    @AuthenticationPrincipal Actor a,
    @PathVariable long id,
    @PathVariable String status
  ) {
    a.require("MANAGER");
    if (
      !List.of("APPROVED", "HIDDEN", "DELETED").contains(status)
    ) throw Fault.invalid("Invalid status");
    if (
      db.run("update feedback set status=?1 where id=?2", status, id) == 0
    ) throw Fault.missing();
    clinic.changed();
  }

  @GetMapping("/api/admin/users")
  Object users(
    @AuthenticationPrincipal Actor a,
    @RequestParam(defaultValue = "") String q,
    @RequestParam(defaultValue = "0") int page
  ) {
    a.require("ADMIN");
    return identity.users(q, page, false);
  }

  @GetMapping("/api/admin/audit")
  Object audit(
    @AuthenticationPrincipal Actor a,
    @RequestParam(defaultValue = "0") int page
  ) {
    a.require("ADMIN");
    return db.rows(
      "select * from audit_logs order by id desc limit 50 offset ?1",
      Clinic.offset(page)
    );
  }

  @PostMapping("/api/admin/staff")
  @ResponseStatus(HttpStatus.CREATED)
  @Transactional
  Object staff(
    @AuthenticationPrincipal Actor a,
    @Valid @RequestBody Staff f,
    HttpServletRequest req
  ) {
    a.require("ADMIN");
    long id = identity.create(
      f.role(),
      f.name(),
      f.email(),
      f.password(),
      true
    );
    identity.audit(a.id(), "STAFF_CREATED " + id, req.getRemoteAddr());
    return Map.of("id", id);
  }

  @PostMapping("/api/admin/users/{id}/active")
  @Transactional
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void activate(
    @AuthenticationPrincipal Actor a,
    @PathVariable long id,
    @RequestParam boolean value,
    HttpServletRequest req
  ) {
    a.require("ADMIN");
    if (a.id() == id) throw Fault.denied();
    if (
      db.run(
        "update users set active=?1,version=version+1 where id=?2",
        value,
        id
      ) == 0
    ) throw Fault.missing();
    identity.audit(a.id(), "ACTIVE_" + value + " " + id, req.getRemoteAddr());
    ops.invalidate();
  }

  @PostMapping("/api/admin/users/{id}/reset")
  @Transactional
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void reset(
    @AuthenticationPrincipal Actor a,
    @PathVariable long id,
    @Valid @RequestBody Password f,
    HttpServletRequest req
  ) {
    a.require("ADMIN");
    db.one(
      "select id from users where id=?1 and role in ('MANAGER','DOCTOR')",
      id
    );
    identity.password(id, f.password(), true);
    identity.audit(a.id(), "PASSWORD_RESET " + id, req.getRemoteAddr());
  }
}
