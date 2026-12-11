package lk.medichannel;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;

class Forms {

  static final String PW =
    "^(?=.*[A-Za-z])(?=.*[0-9])(?=.*[^A-Za-z0-9\\s]).{8,64}$";

  record Patient(
    @NotBlank @Size(max = 100) String name,
    @NotBlank @Email @Size(max = 180) String email,
    @NotBlank @Pattern(regexp = "([0-9]{9}[VvXx]|[0-9]{12})") String nic,
    @NotNull @Past LocalDate dob,
    @NotBlank @Size(max = 32) String gender,
    @NotBlank @Pattern(regexp = "07[0-9]{8}") String phone,
    @NotBlank @Size(max = 350) String address
  ) {}

  record Register(
    @jakarta.validation.Valid @NotNull Patient profile,
    @NotBlank @Pattern(regexp = PW) String password
  ) {}

  record Login(
    @NotBlank @Email @Size(max = 180) String email,
    @NotBlank @Size(max = 128) String password
  ) {}

  record Password(@NotBlank @Pattern(regexp = PW) String password) {}

  record Staff(
    @NotBlank @Size(max = 100) String name,
    @NotBlank @Email @Size(max = 180) String email,
    @NotBlank @Pattern(regexp = "DOCTOR|MANAGER") String role,
    @NotBlank @Pattern(regexp = PW) String password
  ) {}

  record Book(
    @Positive long session,
    @Size(max = 800) String reason,
    Long patient
  ) {}

  record Session(
    @Positive long doctor,
    Long room,
    @NotNull LocalDateTime start,
    @NotNull LocalDateTime end,
    @NotBlank @Pattern(regexp = "PHYSICAL|ONLINE") String kind,
    @Min(1) @Max(60) int capacity,
    @Min(5) @Max(30) int minutes,
    @NotNull
    @DecimalMin("0")
    @Digits(integer = 10, fraction = 2)
    BigDecimal fee,
    @NotBlank @Pattern(regexp = "OPEN|SCHEDULED") String status
  ) {}

  record Profile(
    @Positive long doctor,
    @NotBlank @Size(max = 100) String name,
    @NotBlank @Size(max = 30) String slmc,
    @Positive long spec,
    @NotBlank @Size(max = 150) String qualifications,
    @NotNull
    @DecimalMin("0")
    @Digits(integer = 10, fraction = 2)
    BigDecimal fee,
    @Size(max = 600) @NotNull String bio
  ) {}

  record Text(@NotBlank @Size(max = 1000) String text) {}

  record Note(
    @NotBlank @Size(max = 2000) String diagnosis,
    @Size(max = 2000) @NotNull String advice,
    @Size(max = 2000) @NotNull String prescription
  ) {}

  record Rating(
    @Min(1) @Max(5) int rating,
    @NotNull @Size(max = 500) String comment
  ) {}
}
