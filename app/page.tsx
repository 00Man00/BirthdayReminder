import type { Metadata } from "next";
import { BirthdayApp } from "./BirthdayApp";

export const metadata: Metadata = {
  title: "念念 · 生日提醒",
  description: "记住重要的人，也从容准备每一份心意。",
};

export default function Home() {
  return <BirthdayApp />;
}
