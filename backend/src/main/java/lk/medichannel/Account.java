package lk.medichannel;

import jakarta.persistence.*;

@Entity
@Table(name = "users")
class Account {

  @Id
  Long id;

  String role;
  boolean active, temporary;
  int version;
}
