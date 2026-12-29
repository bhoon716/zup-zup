import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { getCourseMetadata, getPublicCourseResult } from "@/shared/lib/public-metadata";
import { decodeCourseKey } from "@/shared/lib/course";
import CourseDetailPage from "./course-detail-page";

interface CoursePageProps {
  params: Promise<{ courseKey: string }>;
}

export async function generateMetadata({ params }: CoursePageProps): Promise<Metadata> {
  const { courseKey } = await params;
  return getCourseMetadata(decodeCourseKey(courseKey));
}

export default async function Page({ params }: CoursePageProps) {
  const { courseKey } = await params;
  const result = await getPublicCourseResult(decodeCourseKey(courseKey));
  if (result.status === "not_found") notFound();
  const initialPublicCourse = result.status === "ok" ? result.value : null;
  return <CourseDetailPage initialPublicCourse={initialPublicCourse} />;
}
