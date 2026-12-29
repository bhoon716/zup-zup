package bhoon.sugang_helper.support.feedback.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.common.redis.RedisService;
import bhoon.sugang_helper.common.util.LocalFileUploadService;
import bhoon.sugang_helper.identity.api.users.UserIdentity;
import bhoon.sugang_helper.identity.user.service.UserDisplayNameQueryService;
import bhoon.sugang_helper.identity.user.service.UserIdentityQueryService;
import bhoon.sugang_helper.seatalert.api.NotificationPublications;
import bhoon.sugang_helper.support.feedback.dto.request.FeedbackCreateRequest;
import bhoon.sugang_helper.support.feedback.entity.Feedback;
import bhoon.sugang_helper.support.feedback.entity.FeedbackAttachment;
import bhoon.sugang_helper.support.feedback.enums.FeedbackType;
import bhoon.sugang_helper.support.feedback.repository.FeedbackAttachmentRepository;
import bhoon.sugang_helper.support.feedback.repository.FeedbackRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;

@ExtendWith(MockitoExtension.class)
@SuppressWarnings("PMD.AvoidDuplicateLiterals")
class FeedbackCreationTest {

    private static final String CLIENT_IP = "203.0.113.1";
    private static final String ERROR_CODE_FIELD = "errorCode";

    @Mock
    private FeedbackRepository feedbackRepository;

    @Mock
    private FeedbackAttachmentRepository feedbackAttachmentRepository;

    @Mock
    private UserIdentityQueryService userIdentityQuery;

    @Mock
    private UserDisplayNameQueryService userDisplayNameQuery;

    @Mock
    private LocalFileUploadService fileUploadService;

    @Mock
    private RedisService redisService;

    @Mock
    private NotificationPublications notificationPublications;

    @Spy
    private FeedbackMetadataNormalizer feedbackMetadataNormalizer = new FeedbackMetadataNormalizer(new ObjectMapper());

    @InjectMocks
    private FeedbackService feedbackService;

    @BeforeEach
    void setUpRateLimits() {
        ReflectionTestUtils.setField(feedbackService, "userRequestsPerMinute", 2L);
        ReflectionTestUtils.setField(feedbackService, "ipRequestsPerMinute", 4L);
        ReflectionTestUtils.setField(feedbackService, "dailyQuota", 5L);
        ReflectionTestUtils.setField(feedbackService, "maximumUploadBytes", 10_485_760L);
    }

    @Test
    @DisplayName("사용자가 이미지를 포함하여 피드백을 등록한다.")
    void createFeedbackWithImages() {

        Long userId = 1L;
        UserIdentity user = new UserIdentity(userId, false);
        given(userIdentityQuery.requireCurrentUser()).willReturn(user);
        FeedbackCreateRequest request = new FeedbackCreateRequest(FeedbackType.BUG, "제목", "내용", "{}");
        MultipartFile mockFile = mock(MultipartFile.class);
        List<MultipartFile> files = List.of(mockFile);

        given(userIdentityQuery.findById(userId)).willReturn(Optional.of(user));
        given(feedbackRepository.save(any(Feedback.class))).willAnswer(invocation -> invocation.getArgument(0));
        given(fileUploadService.uploadImages(anyList())).willReturn(List.of("/uploads/img1.png"));
        given(mockFile.getOriginalFilename()).willReturn("test.png");

        feedbackService.createFeedbackForCurrentUser(request, files, null);

        verify(feedbackRepository).save(any(Feedback.class));
        InOrder storageOrder = inOrder(fileUploadService, feedbackAttachmentRepository);
        storageOrder.verify(fileUploadService).uploadImages(anyList());
        storageOrder.verify(fileUploadService).deleteFilesAfterTransactionRollback(List.of("/uploads/img1.png"));
        storageOrder.verify(feedbackAttachmentRepository).save(any());
    }

    @Test
    @DisplayName("정규화된 이미지의 다운로드 이름은 실제 저장 확장자를 사용한다.")
    void createFeedbackStoresFilenameMatchingSanitizedImage() {

        Long userId = 1L;
        UserIdentity user = new UserIdentity(userId, false);
        given(userIdentityQuery.requireCurrentUser()).willReturn(user);
        FeedbackCreateRequest request = new FeedbackCreateRequest(FeedbackType.BUG, "제목", "내용", "{}");
        MultipartFile image = mock(MultipartFile.class);
        given(userIdentityQuery.findById(userId)).willReturn(Optional.of(user));
        given(feedbackRepository.save(any(Feedback.class))).willAnswer(invocation -> invocation.getArgument(0));
        given(fileUploadService.uploadImages(anyList())).willReturn(List.of("/uploads/normalized.jpg"));
        given(image.getOriginalFilename()).willReturn("canvas.PNG");

        feedbackService.createFeedbackForCurrentUser(request, List.of(image), null);

        ArgumentCaptor<FeedbackAttachment> attachmentCaptor =
                ArgumentCaptor.forClass(FeedbackAttachment.class);
        verify(feedbackAttachmentRepository).save(attachmentCaptor.capture());
        assertThat(attachmentCaptor.getValue().getOriginalName()).isEqualTo("canvas.jpg");
    }

    @Test
    @DisplayName("손상된 환경 메타데이터는 저장과 요청 카운터 증가 전에 거부한다.")
    void createFeedback_rejectsMalformedMetadataBeforeSaving() {

        Long userId = 1L;
        given(userIdentityQuery.requireCurrentUser()).willReturn(new UserIdentity(userId, false));
        FeedbackCreateRequest request = new FeedbackCreateRequest(FeedbackType.BUG, "제목", "내용", "{");

        Throwable thrown = catchThrowable(() -> feedbackService.createFeedbackForCurrentUser(request, List.of(), null));

        assertThat(thrown)
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue(ERROR_CODE_FIELD, ErrorCode.INVALID_INPUT);
        verify(userIdentityQuery, never()).findById(userId);
        verify(redisService, never()).increment(any(), any());
        verify(feedbackRepository, never()).save(any());
    }

    @Test
    @DisplayName("허용된 환경 메타데이터는 고정된 허용 키 순서로 저장한다.")
    void createFeedback_normalizesAllowedMetadataBeforeSaving() {

        Long userId = 1L;
        UserIdentity user = new UserIdentity(userId, false);
        given(userIdentityQuery.requireCurrentUser()).willReturn(user);
        FeedbackCreateRequest request = new FeedbackCreateRequest(
                FeedbackType.BUG, "제목", "내용", "{\"language\":\"ko-KR\",\"os\":\"MacIntel\"}");
        given(userIdentityQuery.findById(userId)).willReturn(Optional.of(user));
        given(redisService.increment(any(), any())).willReturn(1L);
        given(feedbackRepository.save(any(Feedback.class))).willAnswer(invocation -> invocation.getArgument(0));

        feedbackService.createFeedbackForCurrentUser(request, List.of(), null);

        ArgumentCaptor<Feedback> feedbackCaptor = ArgumentCaptor.forClass(Feedback.class);
        verify(feedbackRepository).save(feedbackCaptor.capture());
        assertThat(feedbackCaptor.getValue().getMetaInfo())
                .isEqualTo("{\"os\":\"MacIntel\",\"language\":\"ko-KR\"}");
    }

    @Test
    @DisplayName("요청 한도를 초과한 사용자는 429 예외를 받는다.")
    void createFeedback_rejectsRateLimitedUser() {

        Long userId = 1L;
        UserIdentity user = new UserIdentity(userId, false);
        given(userIdentityQuery.requireCurrentUser()).willReturn(user);
        FeedbackCreateRequest request = new FeedbackCreateRequest(FeedbackType.BUG, "제목", "내용", "{}");
        given(userIdentityQuery.findById(userId)).willReturn(Optional.of(user));
        given(redisService.increment(any(), any())).willReturn(3L);

        assertThatThrownBy(() -> feedbackService.createFeedbackForCurrentUser(request, List.of(), CLIENT_IP))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue(ERROR_CODE_FIELD, ErrorCode.TOO_MANY_REQUESTS);
    }

    @Test
    @DisplayName("요청 카운터가 만료된 새 윈도우에서는 다시 문의를 작성할 수 있다.")
    void createFeedback_allowsRequestInNewRateLimitWindow() {

        Long userId = 1L;
        UserIdentity user = new UserIdentity(userId, false);
        given(userIdentityQuery.requireCurrentUser()).willReturn(user);
        FeedbackCreateRequest request = new FeedbackCreateRequest(FeedbackType.BUG, "제목", "내용", "{}");
        given(userIdentityQuery.findById(userId)).willReturn(Optional.of(user));
        given(feedbackRepository.save(any(Feedback.class))).willAnswer(invocation -> invocation.getArgument(0));
        given(redisService.increment(any(), any())).willReturn(1L);

        feedbackService.createFeedbackForCurrentUser(request, List.of(), CLIENT_IP);

        verify(redisService).increment("FEEDBACK:RATE:USER:1", Duration.ofMinutes(1));
        verify(redisService).increment("FEEDBACK:RATE:IP:" + CLIENT_IP, Duration.ofMinutes(1));
        verify(redisService).increment("FEEDBACK:RATE:DAILY:1", Duration.ofDays(1));
    }

    @Test
    @DisplayName("첨부파일 총 용량이 제한을 넘으면 저장 전에 차단한다.")
    void createFeedback_rejectsOversizedAttachments() {

        Long userId = 1L;
        UserIdentity user = new UserIdentity(userId, false);
        given(userIdentityQuery.requireCurrentUser()).willReturn(user);
        MultipartFile oversizedFile = mock(MultipartFile.class);
        FeedbackCreateRequest request = new FeedbackCreateRequest(FeedbackType.BUG, "제목", "내용", "{}");
        given(userIdentityQuery.findById(userId)).willReturn(Optional.of(user));
        given(oversizedFile.getSize()).willReturn(10_485_761L);

        assertThatThrownBy(() -> feedbackService.createFeedbackForCurrentUser(
                request, List.of(oversizedFile), CLIENT_IP))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue(ERROR_CODE_FIELD, ErrorCode.MAX_FILE_UPLOAD_SIZE_EXCEEDED);
        verify(fileUploadService, never()).uploadImages(anyList());
    }
}
