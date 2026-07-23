import type { Metadata } from "next";
import { Geist, Geist_Mono } from "next/font/google";
import { ThemeProvider } from "@/features/settings/theme/ThemeProvider";
import "./globals.css";

const geistSans = Geist({
  variable: "--font-geist-sans",
  subsets: ["latin"],
});

const geistMono = Geist_Mono({
  variable: "--font-geist-mono",
  subsets: ["latin"],
});

export const metadata: Metadata = {
  title: "WASSUB",
  description: "WASSUB - SSAFY 협업 도구 통합 대시보드",
};

const themeBootstrapScript = `
  try {
    var savedTheme = localStorage.getItem("wassub.ui.theme");
    if (savedTheme === null) {
      savedTheme = localStorage.getItem("syncly.ui.theme");
      if (savedTheme !== null) {
        localStorage.setItem("wassub.ui.theme", savedTheme);
      }
    }
    document.documentElement.dataset.theme = savedTheme === "midnight" ? "midnight" : "paper";
  } catch (_) {
    document.documentElement.dataset.theme = "paper";
  }
`;

export default function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) {
  return (
    <html
      lang="ko"
      data-theme="paper"
      suppressHydrationWarning
      className={`${geistSans.variable} ${geistMono.variable} h-full antialiased`}
    >
      <head>
        <script dangerouslySetInnerHTML={{ __html: themeBootstrapScript }} />
      </head>
      <body className="min-h-full flex flex-col">
        <ThemeProvider>{children}</ThemeProvider>
      </body>
    </html>
  );
}
