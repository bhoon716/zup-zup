package bhoon.sugang_helper.campus.announcement.controller;

import bhoon.sugang_helper.campus.announcement.dto.request.AnnouncementRequest;
import bhoon.sugang_helper.campus.announcement.dto.response.AnnouncementDetailResponse;
import bhoon.sugang_helper.campus.announcement.service.AnnouncementService;
import bhoon.sugang_helper.common.api.web.PageableGuard;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PagedModel;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/announcements")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminAnnouncementController {

    private static final int ANNOUNCEMENTS_PER_PAGE = 5;

    private final AnnouncementService announcementService;

    @GetMapping
    public ResponseEntity<PagedModel<AnnouncementDetailResponse>> getAnnouncements(
            Pageable pageable) {
        Pageable fixedPageable = PageableGuard.fixedSize(pageable.getPageNumber(), ANNOUNCEMENTS_PER_PAGE, Sort.unsorted());
        Page<AnnouncementDetailResponse> response = announcementService.getAdminAnnouncements(fixedPageable);
        return ResponseEntity.ok(new PagedModel<>(response));
    }

    @PostMapping
    public ResponseEntity<AnnouncementDetailResponse> createAnnouncement(
            @Valid @RequestBody AnnouncementRequest request) {
        AnnouncementDetailResponse response = announcementService.createAnnouncement(request);
        return ResponseEntity.ok(response);
    }

    @PutMapping("/{id}")
    public ResponseEntity<AnnouncementDetailResponse> updateAnnouncement(
            @PathVariable Long id,
            @Valid @RequestBody AnnouncementRequest request) {
        AnnouncementDetailResponse response = announcementService.updateAnnouncement(id, request);
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/{id}/restore")
    public ResponseEntity<AnnouncementDetailResponse> restoreAnnouncement(@PathVariable Long id) {
        return ResponseEntity.ok(announcementService.restoreAnnouncement(id));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteAnnouncement(@PathVariable Long id) {
        announcementService.deleteAnnouncement(id);
        return ResponseEntity.ok().build();
    }
}
