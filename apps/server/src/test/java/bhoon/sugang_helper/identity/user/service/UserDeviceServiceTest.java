package bhoon.sugang_helper.identity.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.common.api.security.SecurityUtil;
import bhoon.sugang_helper.common.api.security.SensitiveDataRedactor;
import bhoon.sugang_helper.identity.user.dto.command.RegisterDeviceCommand;
import bhoon.sugang_helper.identity.user.entity.User;
import bhoon.sugang_helper.identity.user.entity.UserDevice;
import bhoon.sugang_helper.identity.user.repository.UserDeviceRepository;
import bhoon.sugang_helper.identity.user.repository.UserRepository;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;

@ExtendWith(MockitoExtension.class)
@SuppressWarnings("PMD.AvoidDuplicateLiterals")
class UserDeviceServiceTest {

    private static final String TEST_EMAIL = "test@example.com";
    private static final String TOKEN = "https://fcm.googleapis.com/fcm/send/private-test-token";
    private static MockedStatic<SecurityUtil> securityUtil;

    private UserDeviceService userDeviceService;

    @Mock
    private UserDeviceRepository userDeviceRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private User testUser;
    private Logger userDeviceLogger;
    private ListAppender<ILoggingEvent> logAppender;

    @BeforeEach
    void setUp() {
        userDeviceService = new UserDeviceService(userDeviceRepository, userRepository,
                new WebPushEndpointValidator(), eventPublisher);
        securityUtil = mockStatic(SecurityUtil.class);
        testUser = mock(User.class);
        lenient().when(testUser.getId()).thenReturn(1L);
        userDeviceLogger = (Logger) LoggerFactory.getLogger(UserDeviceService.class);
        logAppender = new ListAppender<>();
        logAppender.start();
        userDeviceLogger.addAppender(logAppender);
    }

    @AfterEach
    void tearDown() {
        userDeviceLogger.detachAppender(logAppender);
        logAppender.stop();
        securityUtil.close();
    }

    private void mockUser() {
        given(SecurityUtil.getCurrentUserEmail()).willReturn(TEST_EMAIL);
        given(userRepository.findByEmail(TEST_EMAIL)).willReturn(Optional.of(testUser));
    }

    @Test
    @DisplayName("기존 기기를 갱신하고 로그에는 원문 토큰을 남기지 않는다")
    void registerDevice_Update_Success() {

        mockUser();
        RegisterDeviceCommand request = new RegisterDeviceCommand(
                TOKEN, "NEW_P256DH", "NEW_AUTH", "NewAlias");
        UserDevice existingDevice = UserDevice.builder()
                .userId(1L)
                .token(TOKEN)
                .p256dh(request.p256dh())
                .auth(request.auth())
                .alias("OldAlias")
                .build();
        given(userRepository.findActiveByIdForUpdate(1L)).willReturn(Optional.of(testUser));
        given(userDeviceRepository.findByTokenForUpdate(TOKEN)).willReturn(Optional.of(existingDevice));

        userDeviceService.registerDevice(request);

        assertThat(existingDevice.getUserId()).isEqualTo(1L);
        assertThat(existingDevice.getToken()).isEqualTo(TOKEN);
        assertThat(existingDevice.getP256dh()).isEqualTo("NEW_P256DH");
        assertThat(existingDevice.getAuth()).isEqualTo("NEW_AUTH");
        assertThat(existingDevice.getAlias()).isEqualTo("NewAlias");
        verify(userDeviceRepository, never()).save(any(UserDevice.class));
        verifyNoInteractions(eventPublisher);
        assertRedactedTokenLog("notification_device_updated");
    }

    @Test
    @DisplayName("잘못된 푸시 endpoint는 조회·저장 전에 거부한다")
    void registerDevice_InvalidEndpointIsRejectedBeforeLookupOrSave() {
        String endpoint = "https://untrusted.example.invalid/fixture-web-push-endpoint";

        mockUser();
        RegisterDeviceCommand request = new RegisterDeviceCommand(endpoint, "P256DH", "AUTH", "Alias");

        assertThatThrownBy(() -> userDeviceService.registerDevice(request))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_INPUT);
        verifyNoInteractions(userDeviceRepository, eventPublisher);
    }

    @Test
    @DisplayName("디바이스 신규 등록 로그에 원문 토큰을 남기지 않는다")
    void registerDevice_New_DoesNotLogRawToken() {

        mockUser();
        given(userRepository.findActiveByIdForUpdate(1L)).willReturn(Optional.of(testUser));
        given(userDeviceRepository.findByTokenForUpdate(TOKEN)).willReturn(Optional.empty());

        userDeviceService.registerDevice(
                new RegisterDeviceCommand(TOKEN, "p256", "auth", "Personal phone"));

        verifyNoInteractions(eventPublisher);
        assertRedactedTokenLog("notification_device_registered");
    }

    private void assertRedactedTokenLog(String eventName) {
        assertThat(logAppender.list).singleElement().satisfies(event -> {
            assertThat(event.getFormattedMessage()).doesNotContain(TOKEN);
            assertThat(event.getKeyValuePairs().toString()).doesNotContain(TOKEN);
            assertThat(event.getKeyValuePairs()).extracting(pair -> pair.key, pair -> pair.value)
                    .contains(tuple("event", eventName),
                            tuple("tokenFingerprint", SensitiveDataRedactor.fingerprint(TOKEN)));
        });
    }

    @Test
    @DisplayName("디바이스 등록 - 인증되지 않은 사용자 예외 발생")
    void registerDevice_UserNotFound_ThrowsException() {

        given(SecurityUtil.getCurrentUserEmail()).willReturn(TEST_EMAIL);
        given(userRepository.findByEmail(TEST_EMAIL)).willReturn(Optional.empty());
        RegisterDeviceCommand request = new RegisterDeviceCommand(TOKEN, "P256DH", "AUTH", null);

        assertThatThrownBy(() -> userDeviceService.registerDevice(request))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.USER_UNAUTHORIZED);
        verifyNoInteractions(userDeviceRepository, eventPublisher);
    }

}
