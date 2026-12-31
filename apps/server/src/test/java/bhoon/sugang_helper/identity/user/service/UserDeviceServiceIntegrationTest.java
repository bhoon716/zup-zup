package bhoon.sugang_helper.identity.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import bhoon.sugang_helper.identity.api.notifications.NotificationDevice;
import bhoon.sugang_helper.identity.events.WebPushDeviceRemovedEvent;
import bhoon.sugang_helper.identity.user.dto.command.RegisterDeviceCommand;
import bhoon.sugang_helper.identity.user.entity.User;
import bhoon.sugang_helper.identity.user.entity.UserDevice;
import bhoon.sugang_helper.identity.user.enums.Role;
import bhoon.sugang_helper.identity.user.repository.UserDeviceRepository;
import bhoon.sugang_helper.identity.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@DataJpaTest
@RecordApplicationEvents
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({UserDeviceService.class, WebPushEndpointValidator.class})
class UserDeviceServiceIntegrationTest {

    private static final String OWNER_EMAIL = "owner@example.com";

    @Autowired
    private ApplicationEvents events;

    @Autowired
    private UserDeviceService userDeviceService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserDeviceRepository userDeviceRepository;

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
        userDeviceRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    @DisplayName("같은 키를 동기화하면 기기 ID와 별칭이 유지되고 삭제 이벤트가 발행되지 않는다")
    void registersChromiumStagingPushSubscription() {

        User owner = saveUser(OWNER_EMAIL);
        authenticateAs(owner.getEmail());
        String endpoint = "https://jmt17.google.com/fcm/send/client_id:fixture-token_1";
        RegisterDeviceCommand command = new RegisterDeviceCommand(endpoint, "public-key", "auth-key", "브라우저");
        RegisterDeviceCommand refreshed = new RegisterDeviceCommand(endpoint, command.p256dh(), command.auth(), null);
        userDeviceService.registerDevice(command);
        UserDevice before = userDeviceRepository.findByToken(endpoint).orElseThrow();

        userDeviceService.registerDevice(refreshed);

        UserDevice device = userDeviceRepository.findByToken(endpoint).orElseThrow();
        assertThat(device.getId()).isEqualTo(before.getId());
        assertThat(device.getAlias()).isEqualTo(before.getAlias());
        assertThat(device.getUserId()).isEqualTo(owner.getId());
        assertThat(device.getP256dh()).isEqualTo(refreshed.p256dh());
        assertThat(device.getAuth()).isEqualTo(refreshed.auth());
        UserNotificationQueryService recipients = new UserNotificationQueryService(userRepository, userDeviceRepository);
        assertThat(recipients.findDevicesByUserId(owner.getId())).singleElement()
                .extracting(NotificationDevice::registeredAt).isEqualTo(device.getCreatedAt());
        assertThat(events.stream(WebPushDeviceRemovedEvent.class)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"rotated-key,initial-auth", "initial-key,rotated-auth"})
    @DisplayName("토큰이 같아도 공개 키 또는 인증 키가 바뀌면 별칭을 유지하고 새 기기로 등록한다")
    void replacesRotatedSubscription(String publicKey, String auth) {
        User owner = saveUser(OWNER_EMAIL);
        authenticateAs(owner.getEmail());
        String endpoint = "https://fcm.googleapis.com/fcm/send/rotated";
        UserDevice previous = userDeviceRepository.saveAndFlush(UserDevice.builder()
                .userId(owner.getId()).token(endpoint).p256dh("initial-key").auth("initial-auth")
                .alias("기존 기기").build());

        userDeviceService.registerDevice(new RegisterDeviceCommand(endpoint, publicKey, auth, " "));

        UserDevice current = userDeviceRepository.findByToken(endpoint).orElseThrow();
        assertThat(current.getId()).isNotEqualTo(previous.getId());
        assertThat(current.getAlias()).isEqualTo(previous.getAlias());
        assertThat(current.getP256dh()).isEqualTo(publicKey);
        assertThat(current.getAuth()).isEqualTo(auth);
        assertRemoved(previous);
    }

    @Test
    @DisplayName("기기 소유권이 이전되면 이전 사용자의 기기만 삭제하고 새 기기를 등록한다")
    void transfersSubscriptionToNewOwner() {
        User owner = saveUser(OWNER_EMAIL);
        User requester = saveUser("new-owner@example.com");
        String endpoint = "https://fcm.googleapis.com/fcm/send/transferred";
        UserDevice previous = userDeviceRepository.saveAndFlush(UserDevice.builder()
                .userId(owner.getId()).token(endpoint).alias("비공개 별칭").p256dh("key").auth("auth").build());
        authenticateAs(requester.getEmail());

        userDeviceService.registerDevice(new RegisterDeviceCommand(endpoint, "key", "auth", null));

        UserDevice current = userDeviceRepository.findByToken(endpoint).orElseThrow();
        assertThat(current.getUserId()).isEqualTo(requester.getId());
        assertThat(current.getAlias()).isNull();
        assertThat(current.getId()).isNotEqualTo(previous.getId());
        assertRemoved(previous);
    }

    @Test
    @DisplayName("ID로 기기를 삭제하면 해당 기기의 삭제 이벤트를 발행한다")
    void deletesById() {
        User owner = saveUser(OWNER_EMAIL);
        UserDevice device = userDeviceRepository.saveAndFlush(UserDevice.builder()
                .userId(owner.getId()).token("delete-by-id").build());
        authenticateAs(owner.getEmail());

        userDeviceService.deleteDeviceById(device.getId());

        assertRemoved(device);
    }

    private void assertRemoved(UserDevice device) {
        assertThat(userDeviceRepository.findById(device.getId())).isEmpty();
        assertThat(events.stream(WebPushDeviceRemovedEvent.class))
                .containsExactly(new WebPushDeviceRemovedEvent(device.getUserId(), device.getId()));
    }

    @Test
    @DisplayName("토큰 해제는 다른 사용자의 기기를 삭제하지 않는다")
    void tokenUnregisterDoesNotDeleteAnotherUsersDevice() {

        User requester = saveUser("requester@example.com");
        User owner = saveUser(OWNER_EMAIL);
        UserDevice device = userDeviceRepository.saveAndFlush(UserDevice.builder()
                .userId(owner.getId())
                .token("owner-device-token")
                .alias("Owner browser")
                .build());
        authenticateAs(requester.getEmail());


        assertThatCode(() -> userDeviceService.unregisterDevice(device.getToken()))
                .doesNotThrowAnyException();

        assertThat(userDeviceRepository.findById(device.getId())).isPresent();
        assertThat(events.stream(WebPushDeviceRemovedEvent.class)).isEmpty();
    }

    @Test
    @DisplayName("토큰 해제는 인증된 사용자의 기기를 삭제한다")
    void tokenUnregisterDeletesTheAuthenticatedUsersDevice() {

        User owner = saveUser(OWNER_EMAIL);
        UserDevice device = userDeviceRepository.saveAndFlush(UserDevice.builder()
                .userId(owner.getId())
                .token("owner-device-token")
                .alias("Owner browser")
                .build());
        authenticateAs(owner.getEmail());

        userDeviceService.unregisterDevice(device.getToken());


        assertRemoved(device);
    }

    @Test
    @DisplayName("만료된 구독과 소유자 또는 키가 다르면 삭제 이벤트를 발행하지 않는다")
    void ignoresStaleSubscription() {
        User owner = saveUser(OWNER_EMAIL);
        User other = saveUser("other@example.com");
        UserDevice device = userDeviceRepository.saveAndFlush(UserDevice.builder()
                .userId(owner.getId()).token("stale-test").p256dh("new-key").auth("new-auth").build());
        NotificationDevice stale = new NotificationDevice(device.getId(), owner.getId(), device.getToken(),
                "NEW-key", device.getAuth(), null);
        NotificationDevice wrongOwner = new NotificationDevice(device.getId(), other.getId(), device.getToken(),
                device.getP256dh(), device.getAuth(), null);

        boolean staleDeleted = userDeviceService.deleteInvalidSubscription(stale);
        boolean wrongOwnerDeleted = userDeviceService.deleteInvalidSubscription(wrongOwner);

        assertThat(staleDeleted).isFalse();
        assertThat(wrongOwnerDeleted).isFalse();
        assertThat(userDeviceRepository.findById(device.getId())).isPresent();
        assertThat(events.stream(WebPushDeviceRemovedEvent.class)).isEmpty();
    }

    @Test
    @DisplayName("일치하는 만료 구독을 반복해서 정리하면 삭제 이벤트는 한 번만 발행된다")
    void removesExpiredSubscriptionOnce() {
        User owner = saveUser(OWNER_EMAIL);
        UserDevice device = userDeviceRepository.saveAndFlush(UserDevice.builder()
                .userId(owner.getId()).token("expired").p256dh("expired-key").auth("expired-auth").build());
        NotificationDevice expired = notificationDevice(device);

        boolean deleted = userDeviceService.deleteInvalidSubscription(expired);
        boolean repeated = userDeviceService.deleteInvalidSubscription(expired);

        assertThat(deleted).isTrue();
        assertThat(repeated).isFalse();
        assertRemoved(device);
    }

    private static NotificationDevice notificationDevice(UserDevice device) {
        return new NotificationDevice(device.getId(), device.getUserId(), device.getToken(),
                device.getP256dh(), device.getAuth(), device.getAlias());
    }

    private User saveUser(String email) {
        return userRepository.saveAndFlush(User.builder()
                .name(email)
                .email(email)
                .role(Role.USER)
                .build());
    }

    private void authenticateAs(String email) {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(email, null));
    }
}
