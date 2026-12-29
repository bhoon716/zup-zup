import Link from "next/link";
import { AlertCircle } from "lucide-react";
import { Button } from "@/shared/ui/button";

export default function CourseNotFound() {
  return (
    <div className="min-h-screen bg-gray-50 dark:bg-gray-900">
      <main className="container py-8">
        <div className="max-w-md mx-auto text-center space-y-4 py-12">
          <AlertCircle aria-hidden="true" className="w-16 h-16 text-red-500 mx-auto" />
          <h1 className="text-2xl font-bold">강좌를 찾을 수 없습니다</h1>
          <p className="text-muted-foreground">요청하신 강좌 정보가 존재하지 않습니다.</p>
          <Button asChild className="mt-4">
            <Link href="/search">강좌 검색으로 돌아가기</Link>
          </Button>
        </div>
      </main>
    </div>
  );
}
