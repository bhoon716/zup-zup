import { coursePath, coursesPath, courseSearchPath } from "@/shared/api/course-path";
import api from "@/shared/api/client";
import type {
  Course,
  CourseSearchCondition,
  SliceResponse,
  SearchDefaultSemesterResponse,
} from "@/shared/types/api";

export const searchCourses = async (
  condition: CourseSearchCondition,
  page = 0,
): Promise<SliceResponse<Course>> => {
  const { data } = await api.post<SliceResponse<Course>>(courseSearchPath, condition, {
    params: { page },
  });
  return data;
};

export const getCourseDetail = async (courseKey: string): Promise<Course> => {
  const { data } = await api.get<Course>(coursePath(courseKey));
  return data;
};

export const getSearchDefaultSemester = async (): Promise<SearchDefaultSemesterResponse> => {
  const { data } = await api.get<SearchDefaultSemesterResponse>(`${coursesPath}/search-default-semester`);
  return data;
};
