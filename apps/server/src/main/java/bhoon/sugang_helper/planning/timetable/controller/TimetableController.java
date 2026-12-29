package bhoon.sugang_helper.planning.timetable.controller;

import bhoon.sugang_helper.planning.timetable.dto.request.CustomScheduleRequest;
import bhoon.sugang_helper.planning.timetable.dto.request.TimetableCourseRequest;
import bhoon.sugang_helper.planning.timetable.dto.request.TimetableRequest;
import bhoon.sugang_helper.planning.timetable.dto.response.TimetableDetailResponse;
import bhoon.sugang_helper.planning.timetable.dto.response.TimetableResponse;
import bhoon.sugang_helper.planning.timetable.service.TimetableService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/timetables")
@RequiredArgsConstructor
public class TimetableController {

    private final TimetableService timetableService;

    @PostMapping
    public ResponseEntity<TimetableResponse> createTimetable(@Valid @RequestBody TimetableRequest request) {
        return ResponseEntity.ok(timetableService.createTimetable(request));
    }

    @GetMapping
    public ResponseEntity<List<TimetableResponse>> getMyTimetables() {
        return ResponseEntity.ok(timetableService.getMyTimetables());
    }

    @GetMapping("/{timetableId}")
    public ResponseEntity<TimetableDetailResponse> getTimetableDetail(@PathVariable Long timetableId) {
        return ResponseEntity.ok(timetableService.getTimetableDetail(timetableId));
    }

    @PostMapping("/{timetableId}/courses")
    public ResponseEntity<Void> addCourse(
            @PathVariable Long timetableId,
            @Valid @RequestBody TimetableCourseRequest request) {
        timetableService.addCourse(timetableId, request.getCourseKey());
        return ResponseEntity.ok().build();
    }

    @DeleteMapping("/{timetableId}/courses/{courseKey}")
    public ResponseEntity<Void> deleteCourse(
            @PathVariable Long timetableId,
            @PathVariable String courseKey) {
        timetableService.deleteCourse(timetableId, courseKey);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{timetableId}/custom-schedules")
    public ResponseEntity<Void> addCustomSchedule(
            @PathVariable Long timetableId,
            @Valid @RequestBody CustomScheduleRequest request) {
        timetableService.addCustomSchedule(timetableId, request);
        return ResponseEntity.ok().build();
    }

    @DeleteMapping("/{timetableId}/custom-schedules/{scheduleId}")
    public ResponseEntity<Void> deleteCustomSchedule(
            @PathVariable Long timetableId,
            @PathVariable Long scheduleId) {
        timetableService.deleteCustomSchedule(timetableId, scheduleId);
        return ResponseEntity.ok().build();
    }

    @PatchMapping("/{timetableId}/primary")
    public ResponseEntity<Void> setPrimary(@PathVariable Long timetableId) {
        timetableService.setPrimary(timetableId);
        return ResponseEntity.ok().build();
    }

    @DeleteMapping("/{timetableId}")
    public ResponseEntity<Void> deleteTimetable(@PathVariable Long timetableId) {
        timetableService.deleteTimetable(timetableId);
        return ResponseEntity.ok().build();
    }
}
