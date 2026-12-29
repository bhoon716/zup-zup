import type { Metadata } from "next";
import { SITE_URL } from "@/shared/seo/branding";

export const metadata: Metadata = {
  title: "서비스 이용약관 | 줍줍",
  description: "줍줍 서비스 이용약관 및 면책 조항입니다.",
  alternates: { canonical: `${SITE_URL}/terms` },
  openGraph: {
    title: "서비스 이용약관 | 줍줍",
    description: "줍줍 서비스 이용약관 및 면책 조항입니다.",
    url: `${SITE_URL}/terms`,
  },
};

export default function Layout({ children }: { children: React.ReactNode }) {
  return <>{children}</>;
}
