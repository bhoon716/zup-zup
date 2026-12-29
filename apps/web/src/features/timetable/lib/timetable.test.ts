import { describe, it, expect } from "vitest";
import { getTimeInMinutes, isOverlapping, getRenderingBlocks, mergeAdjacentSchedules } from "./timetable";
import { type TimetableResponse } from "@/shared/types/api";

describe("Timetable Utils", () => {
  describe("getTimeInMinutes", () => {
    it("should convert time string to minutes correctly", () => {
      expect(getTimeInMinutes("09:00")).toBe(540);
      expect(getTimeInMinutes("10:30")).toBe(630);
      expect(getTimeInMinutes("00:00")).toBe(0);
      expect(getTimeInMinutes("23:59")).toBe(1439);
    });
  });

  describe("isOverlapping", () => {
    it("should detect overlap when intervals overlap", () => {
      expect(isOverlapping("09:00", "10:00", "09:30", "10:30")).toBe(true);
      expect(isOverlapping("09:00", "10:00", "08:30", "09:30")).toBe(true);
      expect(isOverlapping("09:00", "10:00", "09:15", "09:45")).toBe(true);
    });

    it("should detect overlap when one interval contains another", () => {
      expect(isOverlapping("09:00", "11:00", "09:30", "10:30")).toBe(true);
      expect(isOverlapping("09:30", "10:30", "09:00", "11:00")).toBe(true);
    });

    it("should NOT detect overlap when intervals are adjacent", () => {
      expect(isOverlapping("09:00", "10:00", "10:00", "11:00")).toBe(false);
      expect(isOverlapping("10:00", "11:00", "09:00", "10:00")).toBe(false);
    });

    it("should NOT detect overlap when intervals are far apart", () => {
      expect(isOverlapping("09:00", "10:00", "11:00", "12:00")).toBe(false);
    });
  });

  describe("getRenderingBlocks", () => {
    const mockTimetable: TimetableResponse = {
      id: 1,
      name: "Test Timetable",
      primary: true,
      courses: [
        {
          courseKey: "COURSE1",
          name: "Java Programming",
          professor: "John Doe",
          classTime: "월 09:00-10:15",
          credits: "3",
          classification: "전공",
          classroom: "공학관 101",
          schedules: [{ dayOfWeek: "월", startTime: "09:00", endTime: "10:15" }],
        },
        {
          courseKey: "COURSE2",
          name: "Database",
          professor: "Jane Smith",
          classTime: "월 10:00-11:15",
          credits: "3",
          classification: "전공",
          classroom: "공학관 102",
          schedules: [{ dayOfWeek: "월", startTime: "10:00", endTime: "11:15" }],
        },
      ],
      customSchedules: [
        {
          id: 1,
          title: "Lunch",
          professor: "Self",
          schedules: [
            { id: 101, dayOfWeek: "화", startTime: "12:00", endTime: "13:00", classroom: "Cafeteria" },
          ],
        },
      ],
    };

    it("should flatten and detect overlaps correctly", () => {
      const blocks = getRenderingBlocks(mockTimetable);

      expect(blocks).toHaveLength(3);

      const course1 = blocks.find((b) => b.id === "COURSE1");
      const course2 = blocks.find((b) => b.id === "COURSE2");
      const lunch = blocks.find((b) => b.id === 1);

      expect(course1?.isOverlap).toBe(true);
      expect(course2?.isOverlap).toBe(true);
      expect(lunch?.isOverlap).toBe(false);
    });

    it("should not detect overlap on different days", () => {
      const differentDayTimetable: TimetableResponse = {
        ...mockTimetable,
        courses: [
          {
            ...mockTimetable.courses[0],
            schedules: [{ ...mockTimetable.courses[0].schedules[0], dayOfWeek: "월" }],
          },
          {
            ...mockTimetable.courses[1],
            schedules: [{ ...mockTimetable.courses[1].schedules[0], dayOfWeek: "화" }],
          },
        ],
      };

      const blocks = getRenderingBlocks(differentDayTimetable);
      expect(blocks.every((b) => !b.isOverlap)).toBe(true);
    });

    it("연속된 일정의 강의실이 다르면 목록과 상세에서 각 강의실을 표시한다", () => {
      const firstSlot = mockTimetable.customSchedules[0].schedules[0];
      const nextSlot = {
        ...firstSlot,
        id: 102,
        startTime: firstSlot.endTime,
        endTime: "14:00",
        classroom: "공학관 101",
      };
      const schedules = [firstSlot, nextSlot];
      const timetable = {
        ...mockTimetable,
        courses: [],
        customSchedules: [{ ...mockTimetable.customSchedules[0], schedules }],
      };

      expect(getRenderingBlocks(timetable).map(({ classroom }) => classroom)).toEqual([
        "Cafeteria",
        "공학관 101",
      ]);
      expect(mergeAdjacentSchedules(schedules)).toEqual(schedules);
    });

    it("should zero-pad overlap times and merge identical overlap regions", () => {
      const paddedOverlapTimetable: TimetableResponse = {
        ...mockTimetable,
        courses: [
          {
            ...mockTimetable.courses[0],
            schedules: [{ dayOfWeek: "월", startTime: "09:05", endTime: "10:00" }],
          },
          {
            ...mockTimetable.courses[1],
            schedules: [{ dayOfWeek: "월", startTime: "09:00", endTime: "09:30" }],
          },
          {
            ...mockTimetable.courses[1],
            courseKey: "COURSE3",
            name: "Operating Systems",
            schedules: [{ dayOfWeek: "월", startTime: "09:00", endTime: "09:30" }],
          },
        ],
      };

      const course1 = getRenderingBlocks(paddedOverlapTimetable).find((b) => b.id === "COURSE1");

      expect(course1?.overlapRegions).toHaveLength(1);
      expect(course1?.overlapRegions?.[0]).toMatchObject({
        startTime: "09:05",
        endTime: "09:30",
      });
      expect(course1?.overlapRegions?.[0].overlappingBlocks).toHaveLength(2);
    });
  });
});
