package lk.medichannel;

import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

class Fault extends RuntimeException {

  final int status;

  Fault(int status, String msg) {
    super(msg);
    this.status = status;
  }

  static Fault missing() {
    return new Fault(404, "Record not found");
  }

  static Fault denied() {
    return new Fault(403, "Access denied");
  }

  static Fault conflict(String m) {
    return new Fault(409, m);
  }

  static Fault invalid(String m) {
    return new Fault(400, m);
  }
}

@RestControllerAdvice
class Errors {

  @ExceptionHandler(Fault.class)
  ResponseEntity<?> fault(Fault e) {
    return ResponseEntity.status(e.status).body(
      Map.of("error", e.getMessage())
    );
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<?> fields(MethodArgumentNotValidException e) {
    var fields = new TreeMap<String, String>();
    e.getBindingResult()
      .getFieldErrors()
      .forEach(f -> fields.putIfAbsent(f.getField(), f.getDefaultMessage()));
    return ResponseEntity.badRequest().body(
      Map.of("error", "Check the highlighted fields", "fields", fields)
    );
  }

  @ExceptionHandler({
    org.springframework.dao.DataIntegrityViolationException.class,
    jakarta.persistence.PersistenceException.class,
  })
  ResponseEntity<?> conflict(Exception e) {
    return fault(
      Fault.conflict(
        "Conflicting record, overlapping session or invalid reference"
      )
    );
  }

  @ExceptionHandler({
    org.springframework.http.converter.HttpMessageNotReadableException.class,
    org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,
  })
  ResponseEntity<?> bad(Exception e) {
    return fault(Fault.invalid("Check request values"));
  }

  @ExceptionHandler(Exception.class)
  ResponseEntity<?> unexpected(Exception e) {
    return fault(new Fault(500, "Request could not be completed"));
  }
}
