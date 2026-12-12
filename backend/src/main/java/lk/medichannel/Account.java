package lk.medichannel;

import jakarta.persistence.*;

@Entity
@Table(name = "users")
class Account {

  @Id
  Long id;

  @Column(nullable = false)
  String role;

  @Column(name = "name_enc", nullable = false)
  String nameEnc;

  @Column(name = "email_enc", nullable = false)
  String emailEnc;

  @Column(name = "email_hash", nullable = false)
  String emailHash;

  @Column(name = "password_hash", nullable = false)
  String passwordHash;

  @Column(nullable = false)
  boolean active;

  @Column(nullable = false)
  boolean temporary;

  @Column(nullable = false)
  int failures;


  @Column(nullable = false)
  int version;

  Account() {}
}
