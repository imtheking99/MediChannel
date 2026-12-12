import { randomBytes } from "node:crypto";
import { writeFileSync } from "node:fs";
const secret = () => randomBytes(32).toString("base64");
const password = () => randomBytes(16).toString("hex") + "Aa!";
const data = {
  DB_PASSWORD: password(),
  DB_USERNAME: "medichannel",
  DATABASE_URL: "jdbc:postgresql://localhost:5432/medichannel",
  FRONTEND_URL: "http://localhost:3000",
  API_BASE_URL: "http://localhost:8180",
  NEXT_PUBLIC_WS_URL: "ws://localhost:8180/live",
  AES_KEY: secret(),
  HMAC_KEY: secret(),
  JWT_SECRET: secret(),
  ADMIN_EMAIL: "admin@example.test",
  ADMIN_PASSWORD: password(),
  SEED_DEMO: "true",
  DEMO_PASSWORD: password(),
};
try {
  writeFileSync(
    new URL("../.env", import.meta.url),
    Object.entries(data)
      .map(([k, v]) => k + "=" + v)
      .join("\n") + "\n",
    { flag: "wx", mode: 0o600 },
  );
  console.log(
    "Created .env. Find your local passwords there. Start with docker compose up --build.",
  );
} catch (e) {
  if (e.code !== "EEXIST") throw e;
  console.log("Your existing .env has been preserved.");
}
