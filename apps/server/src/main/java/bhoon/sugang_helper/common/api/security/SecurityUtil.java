package bhoon.sugang_helper.common.api.security;

import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public final class SecurityUtil {

    private static final String ANONYMOUS_PRINCIPAL = "anonymousUser";

    private SecurityUtil() {
        throw new IllegalStateException("유틸리티 클래스는 인스턴스를 생성할 수 없습니다.");
    }

    public static String getCurrentUserEmail() {
        String email = getCurrentUserEmailOrNull();
        if (email == null) {
            throw new CustomException(ErrorCode.AUTHENTICATION_REQUIRED, "인증 정보가 없습니다.");
        }
        return email;
    }

    public static String getCurrentUserEmailOrNull() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || ANONYMOUS_PRINCIPAL.equals(authentication.getPrincipal())) {
            return null;
        }
        return authentication.getName();
    }
}
