package bhoon.sugang_helper.seatalert.notification.controller;

import bhoon.sugang_helper.seatalert.notification.dto.request.OnboardingNotificationTestRequest;
import bhoon.sugang_helper.seatalert.notification.service.UserNotificationTestService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class UserNotificationTestController {

    private final UserNotificationTestService notificationTestService;

    @PostMapping({"/notifications/test", "/users/notifications/test"})
    public ResponseEntity<Void> sendTestNotification() {
        notificationTestService.sendTestNotification();
        return ResponseEntity.ok().build();
    }

    @PostMapping("/users/notifications/test/onboarding")
    public ResponseEntity<Void> sendOnboardingTestNotification(
            @Valid @RequestBody OnboardingNotificationTestRequest request) {
        notificationTestService.sendOnboardingTestNotification(request.notificationEmail(), request.selectedChannels());
        return ResponseEntity.ok().build();
    }
}
