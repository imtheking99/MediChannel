package lk.medichannel;

import jakarta.validation.constraints.*;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.time.LocalDateTime;

class Forms {

  record Login(
    @NotBlank @Email @Size(max = 180) String email,
    @NotBlank @Size(max = 64) String password
  ) {}

  record Register(
    @Valid @NotNull Patient profile,
    @NotBlank @Size(min = 8, max = 64) String password
  ) {}

  record Patient(
    @NotBlank @Size(max = 100) String name,
    @NotBlank @Email @Size(max = 180) String email,
    @NotBlank @Size(max = 12) String nic,
    @NotBlank String dob,
    @NotBlank @Size(max = 32) String gender,
    @NotBlank @Pattern(regexp = "07[0-9]{8}") String phone,
    @NotBlank @Size(max = 350) String address
  ) {}

  record Password(
    @NotBlank @Size(min = 8, max = 64) String password
  ) {}

  record Book(
    @NotNull Long session,
    Long patient,
    @Size(max = 1000) String reason
  ) {}

  record Note(
    @NotBlank @Size(max = 2000) String diagnosis,
    @Size(max = 2000) String advice,
    @Size(max = 2000) String prescription
  ) {}

  record Rating(
    @Min(1) @Max(5) int rating,
    @Size(max = 1000) String comment
  ) {}

  record Session(
    @NotNull Long doctor,
    Long room,
    @NotBlank String kind,
    @NotNull LocalDateTime start,
    @NotNull LocalDateTime end,
    @Min(1) @Max(60) int capacity,
    @Min(5) @Max(30) int minutes,
    @DecimalMin("0.0") BigDecimal fee,
    @NotBlank String status
  ) {}

  record Profile(
    @NotNull Long doctor,
    @NotBlank @Size(max = 100) String name,
    @NotBlank @Size(max = 100) String slmc,
    @NotNull Long spec,
    @NotBlank @Size(max = 1000) String qualifications,
    @DecimalMin("0.0") BigDecimal fee,
    @Size(max = 600) String bio
  ) {}

  record Staff(
    @NotBlank @Size(max = 100) String name,
    @NotBlank @Email @Size(max = 180) String email,
    @NotBlank @Pattern(regexp = "DOCTOR|MANAGER") String role,
    @NotBlank @Size(min = 8, max = 64) String password
  ) {}

  record Text(
    @NotBlank @Size(max = 1000) String text
  ) {}
}
