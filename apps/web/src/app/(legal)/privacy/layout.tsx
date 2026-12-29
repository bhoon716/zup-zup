import type { Metadata } from "next";
import { SITE_URL } from "@/shared/seo/branding";

export const metadata: Metadata = {
  title: "개인정보 처리방침 | 줍줍",
  description: "줍줍 서비스의 개인정보 수집 및 이용에 관한 안내입니다.",
  alternates: { canonical: `${SITE_URL}/privacy` },
  openGraph: {
    title: "개인정보 처리방침 | 줍줍",
    description: "줍줍 서비스의 개인정보 수집 및 이용에 관한 안내입니다.",
    url: `${SITE_URL}/privacy`,
  },
};

export default function Layout({ children }: { children: React.ReactNode }) {
  return <>{children}</>;
}
