import "./style.css";
export const metadata = {
  title: "MediChannel | Lanka Care Hospital",
  description: "Book and follow your hospital consultation",
};
export default function Layout({ children }) {
  return (
    <html lang="en">
      <body>{children}</body>
    </html>
  );
}
