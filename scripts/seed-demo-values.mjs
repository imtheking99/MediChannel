import { createCipheriv, createHmac, pbkdf2Sync, randomBytes } from "node:crypto";
import { readFileSync } from "node:fs";

const env = Object.fromEntries(
  readFileSync(new URL("../.env", import.meta.url), "utf8")
    .split(/\r?\n/)
    .filter((line) => line && !line.trimStart().startsWith("#"))
    .map((line) => {
      const separator = line.indexOf("=");
      if (separator < 1) throw new Error("Invalid .env entry");
      return [line.slice(0, separator).trim(), line.slice(separator + 1).trim()];
    }),
);

function key(name) {
  const value = env[name];
  if (!value) throw new Error(`Missing ${name} in the repository .env file`);
  const decoded = Buffer.from(value, "base64");
  if (decoded.length !== 32) throw new Error(`${name} must be a Base64-encoded 32-byte key`);
  return decoded;
}

const aesKey = key("AES_KEY");
const hmacKey = key("HMAC_KEY");
const demoPassword = env.DEMO_PASSWORD;
if (!demoPassword || demoPassword.length < 8 || demoPassword.length > 64) {
  throw new Error("DEMO_PASSWORD in .env must contain 8–64 characters");
}

function encrypt(value) {
  const iv = randomBytes(12);
  const cipher = createCipheriv("aes-256-gcm", aesKey, iv);
  const encrypted = Buffer.concat([cipher.update(value, "utf8"), cipher.final()]);
  return Buffer.concat([iv, encrypted, cipher.getAuthTag()]).toString("base64");
}

function hash(value) {
  return createHmac("sha256", hmacKey)
    .update(value.trim().toLowerCase(), "utf8")
    .digest("base64url");
}

function passwordHash(password) {
  const salt = randomBytes(16);
  const derived = pbkdf2Sync(password, salt, 120_000, 32, "sha256");
  return `PBKDF2:120000:${salt.toString("base64")}:${derived.toString("base64")}`;
}

const doctors = [
  {
    name: "Dr. Amara Perera",
    email: "amara.perera@demo.medichannel.test",
    slmc: "DEMO-SLMC-001",
    specialisation: "Cardiology",
    qualifications: "MBBS, MD (Cardiology)",
    bio: "Consultant cardiologist providing adult heart-care consultations.",
    fee: 8500,
    room: "Consultation Room 1",
    start: "09:00",
    kind: "PHYSICAL",
  },
  {
    name: "Dr. Nimal Jayawardena",
    email: "nimal.jayawardena@demo.medichannel.test",
    slmc: "DEMO-SLMC-002",
    specialisation: "Paediatrics",
    qualifications: "MBBS, MD (Paediatrics)",
    bio: "Consultant paediatrician providing general child-health consultations.",
    fee: 6500,
    room: "Consultation Room 2",
    start: "09:00",
    kind: "PHYSICAL",
  },
  {
    name: "Dr. Ishani Fernando",
    email: "ishani.fernando@demo.medichannel.test",
    slmc: "DEMO-SLMC-003",
    specialisation: "Dermatology",
    qualifications: "MBBS, MD (Dermatology)",
    bio: "Consultant dermatologist providing general skin-care consultations.",
    fee: 7000,
    room: "Consultation Room 3",
    start: "09:00",
    kind: "PHYSICAL",
  },
  {
    name: "Dr. Ravi Senanayake",
    email: "ravi.senanayake@demo.medichannel.test",
    slmc: "DEMO-SLMC-004",
    specialisation: "Orthopaedics",
    qualifications: "MBBS, MS (Orthopaedics)",
    bio: "Consultant orthopaedic surgeon providing musculoskeletal consultations.",
    fee: 8000,
    room: "Consultation Room 4",
    start: "09:00",
    kind: "PHYSICAL",
  },
];

const json = {
  doctors: doctors.map(({ name, email, ...profile }) => ({
    ...profile,
    name,
    email,
    name_enc: encrypt(name),
    email_enc: encrypt(email),
    email_hash: hash(email),
    password_hash: passwordHash(demoPassword),
  })),
  sessions: [
    { email: doctors[0].email, room: doctors[0].room, days_ahead: 1, start_time: "09:00", kind: "PHYSICAL" },
    { email: doctors[1].email, room: doctors[1].room, days_ahead: 1, start_time: "09:00", kind: "PHYSICAL" },
    { email: doctors[2].email, room: doctors[2].room, days_ahead: 1, start_time: "09:00", kind: "PHYSICAL" },
    { email: doctors[3].email, room: doctors[3].room, days_ahead: 1, start_time: "09:00", kind: "PHYSICAL" },
    { email: doctors[0].email, room: null, days_ahead: 2, start_time: "10:00", kind: "ONLINE" },
    { email: doctors[1].email, room: null, days_ahead: 2, start_time: "11:00", kind: "ONLINE" },
  ],
  notices: [
    "Demo notice: Please arrive 15 minutes before your consultation.",
    "Demo notice: Online consultation links are available after booking.",
  ],
};

process.stdout.write(Buffer.from(JSON.stringify(json), "utf8").toString("base64"));
