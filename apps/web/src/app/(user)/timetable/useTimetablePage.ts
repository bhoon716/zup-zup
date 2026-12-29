"use client";

import { useMemo, useState } from "react";
import { toast } from "sonner";
import type { Course } from "@/shared/types/api";
import { useTimetableActions } from "@/features/timetable/hooks/useTimetableActions";
import { exportTimetableImage } from "@/features/timetable/lib/export-timetable";
import {
  getTotalCredits,
  getSidebarCourses,
  toCourseDetail,
  type SidebarCourseSource,
} from "@/features/timetable/lib/sidebar-course";
import {
  useAddCourseToTimetable,
  useRemoveCourseFromTimetable,
  useTimetableDetail,
  useTimetables,
} from "@/features/timetable/hooks/useTimetable";
import { useWishlist } from "@/features/wishlist/hooks/useWishlist";

export const useTimetablePage = () => {
  const [selectedTimetableId, setSelectedTimetableId] = useState<number | null>(null);
  const [sidebarTab, setSidebarTab] = useState<"schedule" | "wishlist">("schedule");
  const [customDialogOpen, setCustomDialogOpen] = useState(false);
  const [selectedSidebarCourse, setSelectedSidebarCourse] = useState<Course | null>(null);
  const [sidebarCourseDialogOpen, setSidebarCourseDialogOpen] = useState(false);

  const { data: timetablesData, isLoading: isListLoading } = useTimetables();
  const timetables = useMemo(() => timetablesData ?? [], [timetablesData]);
  const { data: wishlistData, isLoading: isWishlistLoading } = useWishlist(sidebarTab === "wishlist");
  const wishlist = wishlistData ?? [];

  const activeTimetableId = useMemo(() => {
    if (selectedTimetableId !== null) {
      return selectedTimetableId;
    }

    if (timetables.length === 0) {
      return null;
    }

    const primary = timetables.find((timetable) => timetable.primary);
    return primary ? primary.id : timetables[0].id;
  }, [selectedTimetableId, timetables]);

  const { data: timetableDetail, isLoading: isDetailLoading } = useTimetableDetail(activeTimetableId);

  const actions = useTimetableActions(timetables.length === 0, setSelectedTimetableId);
  const totalCredits = useMemo(() => getTotalCredits(timetableDetail), [timetableDetail]);
  const timetableCourses = useMemo(() => getSidebarCourses(timetableDetail), [timetableDetail]);

  const handleSidebarCourseClick = (course: SidebarCourseSource) => {
    setSelectedSidebarCourse(toCourseDetail(course));
    setSidebarCourseDialogOpen(true);
  };

  const addCourseMutation = useAddCourseToTimetable();
  const removeCourseMutation = useRemoveCourseFromTimetable();

  const handleAddCourse = (courseKey: string) => {
    if (!activeTimetableId) {
      toast.error("강의를 추가할 시간표를 먼저 선택해주세요.");
      return;
    }

    addCourseMutation.mutate({
      timetableId: activeTimetableId,
      courseKey,
    });
  };

  const handleRemoveCourse = (courseKey: string) => {
    if (activeTimetableId === null || removeCourseMutation.isPending) return;

    removeCourseMutation.mutate({ timetableId: activeTimetableId, courseKey });
  };

  return {
    main: {
      ...actions,
      timetables,
      isListLoading,
      activeTimetableId,
      timetableDetail,
      isDetailLoading,
      setSelectedTimetableId,
      handleExportImage: exportTimetableImage,
      onOpenCustomDialog: () => setCustomDialogOpen(true),
    },
    sidebar: {
      sidebarTab,
      setSidebarTab,
      totalCredits,
      timetableCourses,
      wishlist,
      isWishlistLoading,
      timetableDetail,
      activeTimetableId,
      handleSidebarCourseClick,
      handleAddCourse,
      handleRemoveCourse,
      isRemovingCourse: removeCourseMutation.isPending,
      pendingAddCourseKey: addCourseMutation.isPending
        ? (addCourseMutation.variables?.courseKey ?? null)
        : null,
      isAddingCourse: addCourseMutation.isPending,
    },
    customDialog: {
      timetableId: activeTimetableId,
      open: customDialogOpen,
      onOpenChange: setCustomDialogOpen,
    },
    courseDialog: {
      surface: sidebarTab === "wishlist" ? ("wishlist" as const) : ("timetable" as const),
      course: selectedSidebarCourse,
      open: sidebarCourseDialogOpen,
      onOpenChange: setSidebarCourseDialogOpen,
    },
  };
};

export type TimetablePageModel = ReturnType<typeof useTimetablePage>;
