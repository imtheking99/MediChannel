package lk.medichannel;

record Actor(long id, String role, String name, boolean temporary) {

  void require(String... roles) {
    for (String allowed : roles) {
      if (role.equals(allowed)) return;
    }
    throw Fault.denied();
  }

  boolean equalsId(Object value) {
    return value instanceof Number number && number.longValue() == id;
  }
}
