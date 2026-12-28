package bhoon.sugang_helper.identity.user.dto.response;

import bhoon.sugang_helper.identity.user.dto.result.UserProfileResult;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class UserResponse {
    private final Long id;
    private final String email;
    private final String name;
    private final String role;
    private final String notificationEmail;
    private final boolean emailEnabled;
    private final boolean webPushEnabled;
    private final boolean onboardingCompleted;
    private final String discordId;
    private final boolean discordEnabled;

    public static UserResponse from(UserProfileResult result) {
        return new UserResponse(
                result.id(),
                result.email(),
                result.name(),
                result.role(),
                result.notificationEmail(),
                result.emailEnabled(),
                result.webPushEnabled(),
                result.onboardingCompleted(),
                result.discordId(),
                result.discordEnabled());
    }
}
