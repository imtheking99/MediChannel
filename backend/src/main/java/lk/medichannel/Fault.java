package lk.medichannel;

class Fault extends RuntimeException {

  final int status;

  private Fault(int status, String message) {
    super(message);
    this.status = status;
  }

  static Fault missing() {
    return new Fault(404, "Not found");
  }

  static Fault invalid(String message) {
    return new Fault(422, message);
  }

  static Fault conflict(String message) {
    return new Fault(409, message);
  }

  static Fault denied() {
    return new Fault(403, "Forbidden");
  }

  static Fault unauthorised() {
    return new Fault(401, "Unauthorized");
  }
}
