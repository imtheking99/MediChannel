import Portal from "../../components/Portal";
import { cookies } from "next/headers";
import { notFound, redirect } from "next/navigation";
export default async function Area({ params }) {
  const { area } = await params,
    roles = {
      patient: "CUSTOMER",
      doctor: "DOCTOR",
      manager: "MANAGER",
      admin: "ADMIN",
    };
  if (!["login", "register", "password", ...Object.keys(roles)].includes(area))
    notFound();
  if (roles[area] || area === "password") {
    const token = (await cookies()).get("mc_session")?.value;
    if (!token) redirect("/login");
    const res = await fetch(process.env.API_BASE_URL + "/api/me", {
      headers: { Authorization: "Bearer " + token },
      cache: "no-store",
    });
    if (!res.ok) redirect("/login");
    const me = await res.json();
    if (me.temporary && area !== "password") redirect("/password");
    if (roles[area] && roles[area] !== me.role)
      redirect(
        "/" + (me.role === "CUSTOMER" ? "patient" : me.role.toLowerCase()),
      );
  }
  return <Portal area={area} />;
}
