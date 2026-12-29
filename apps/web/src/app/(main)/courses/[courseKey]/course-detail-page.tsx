"use client";

import { useCourseDetailOpen } from "@/shared/analytics/course-events";
import { useParams } from "next/navigation";
import { CourseDetailContent } from "@/features/course/components/course-detail-content";
import { useCourseDetail } from "@/features/course/hooks/useCourses";
import { Loader2, AlertCircle, ArrowLeft } from "lucide-react";
import { Button } from "@/shared/ui/button";
import Link from "next/link";
import { decodeCourseKey } from "@/shared/lib/course";
import type { PublicPageData } from "@/shared/lib/public-metadata";
import type { Course } from "@/shared/types/api";

export default function CourseDetailPage({
  initialPublicCourse,
}: {
  initialPublicCourse?: PublicPageData<Course> | null;
}) {
  const params = useParams();
  const courseKey = decodeCourseKey(params.courseKey as string);

  const {
    data: course,
    isLoading: isCourseLoading,
    error: courseError,
  } = useCourseDetail(courseKey, initialPublicCourse);

  useCourseDetailOpen(!isCourseLoading && !courseError && !!course, "link", courseKey);
  if (isCourseLoading) {
    return (
      <div className="min-h-screen bg-gray-50 dark:bg-gray-900">
        <main className="container py-8 flex flex-col items-center justify-center min-h-[60vh]">
          <Loader2 className="w-10 h-10 animate-spin text-blue-600 mb-4" />
          <p className="text-muted-foreground">강좌 정보를 불러오는 중...</p>
        </main>
      </div>
    );
  }

  if (courseError || !course) {
    return (
      <div className="min-h-screen bg-gray-50 dark:bg-gray-900">
        <main className="container py-8">
          <div className="max-w-md mx-auto text-center space-y-4 py-12">
            <AlertCircle className="w-16 h-16 text-red-500 mx-auto" />
            <h2 className="text-2xl font-bold">강좌를 찾을 수 없습니다</h2>
            <p className="text-muted-foreground">
              요청하신 강좌 정보가 존재하지 않거나 일시적인 오류가 발생했습니다.
            </p>
            <Link href="/search">
              <Button className="mt-4">강좌 검색으로 돌아가기</Button>
            </Link>
          </div>
        </main>
      </div>
    );
  }

  return (
    <div className="min-h-screen bg-gray-50 dark:bg-gray-900">
      <main className="container py-8 space-y-6">
        <div className="flex items-center gap-4">
          <Link href="/search">
            <Button variant="ghost" size="icon">
              <ArrowLeft className="w-5 h-5" />
            </Button>
          </Link>
          <h1 className="text-3xl font-bold">강좌 상세 정보</h1>
        </div>

        <div className="bg-card border rounded-2xl p-0 overflow-hidden shadow-sm">
          <CourseDetailContent course={course} unmaskPublicCourseInfo />
        </div>
      </main>
    </div>
  );
}
