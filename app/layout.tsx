import type { Metadata, Viewport } from "next";
import { Geist, Geist_Mono } from "next/font/google";
import "./globals.css";

const geistSans = Geist({ variable: "--font-geist-sans", subsets: ["latin"] });
const geistMono = Geist_Mono({ variable: "--font-geist-mono", subsets: ["latin"] });

export const metadata: Metadata = {
  title: { default: "念念 · 生日提醒", template: "%s · 念念" },
  description: "自动记住公历与农历生日，提前准备心意，到时准时提醒。",
  applicationName: "念念",
  manifest: "/manifest.webmanifest",
  openGraph: {
    title: "念念 · 生日提醒",
    description: "记住重要的人，准时送达心意。",
    type: "website",
    locale: "zh_CN",
  },
  twitter: {
    card: "summary",
    title: "念念 · 生日提醒",
    description: "记住重要的人，准时送达心意。",
  },
};

export const viewport: Viewport = {
  themeColor: "#71525f",
  colorScheme: "light",
};

export default function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) {
  return (
    <html lang="zh-CN">
      <body className={`${geistSans.variable} ${geistMono.variable}`}>{children}</body>
    </html>
  );
}
