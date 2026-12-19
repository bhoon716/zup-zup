package bhoon.sugang_helper.identity.auth.service;

import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.identity.user.dto.result.AuthenticatedUser;
import bhoon.sugang_helper.identity.user.service.UserIdentityQueryService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.session.web.http.HttpSessionIdResolver;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserIdentityQueryService userIdentityQuery;
    private final SecurityContextRepository securityContextRepository;
    private final CsrfTokenRepository csrfTokenRepository;
    private final HttpSessionIdResolver sessionIdResolver;

    public void login(HttpServletRequest request, HttpServletResponse response, Long userId, String email) {
        AuthenticatedUser user = userIdentityQuery.findAuthenticatedUser(userId, email)
                .orElseThrow(() -> new CustomException(ErrorCode.AUTHENTICATION_REQUIRED));
        HttpSession session = request.getSession(false);
        if (session != null) {
            request.changeSessionId();
        }
        csrfTokenRepository.saveToken(null, request, response);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new SessionPrincipal(user.id(), user.email()).authentication(user.roleKey()));
        securityContextRepository.saveContext(context, request, response);
        SecurityContextHolder.setContext(context);
    }

    public void logout(HttpServletRequest request, HttpServletResponse response) {
        SecurityContextHolder.clearContext();
        invalidateSession(request);
        sessionIdResolver.expireSession(request, response);
    }

    public void logoutAfterWithdrawal(HttpServletRequest request, HttpServletResponse response) {
        SecurityContextHolder.clearContext();
        try {
            invalidateSession(request);
        } catch (DataAccessException exception) {
            log.atWarn().addKeyValue("event", "withdrawal_current_session_cleanup_failed")
                    .addKeyValue("exceptionType", exception.getClass().getSimpleName())
                    .log("[SESSION] 탈퇴 후 현재 세션 정리 실패.");
        } finally {
            sessionIdResolver.expireSession(request, response);
        }
    }

    private void invalidateSession(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }
}
