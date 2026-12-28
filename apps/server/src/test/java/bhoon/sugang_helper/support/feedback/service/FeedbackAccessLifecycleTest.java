package bhoon.sugang_helper.support.feedback.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import bhoon.sugang_helper.audit.service.AdminAuditService;
import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.common.redis.RedisService;
import bhoon.sugang_helper.common.util.LocalFileUploadService;
import bhoon.sugang_helper.identity.api.users.UserIdentity;
import bhoon.sugang_helper.identity.user.service.UserDisplayNameQueryService;
import bhoon.sugang_helper.identity.user.service.UserIdentityQueryService;
import bhoon.sugang_helper.seatalert.api.NotificationPublications;
import bhoon.sugang_helper.support.feedback.entity.Feedback;
import bhoon.sugang_helper.support.feedback.entity.FeedbackAttachment;
import bhoon.sugang_helper.support.feedback.repository.FeedbackAttachmentRepository;
import bhoon.sugang_helper.support.feedback.repository.FeedbackRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
@SuppressWarnings("PMD.AvoidDuplicateLiterals")
class FeedbackAccessLifecycleTest {

    private static final String ERROR_CODE_FIELD = "errorCode";

    @Mock
    private FeedbackRepository feedbackRepository;

    @Mock
    private FeedbackAttachmentRepository feedbackAttachmentRepository;

    @Mock
    private AdminAuditService adminAuditRecorder;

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

    @Test
    @DisplayName("타인의 피드백을 상세 조회하려고 하면 예외가 발생한다.")
    void getMyFeedbackDetailUnauthorized() {

        Long userId = 1L;
        given(userIdentityQuery.requireCurrentUser()).willReturn(new UserIdentity(userId, false));
        Long otherUserId = 2L;
        Long feedbackId = 10L;
        Feedback feedback = Feedback.builder().userId(otherUserId).build();

        given(feedbackRepository.findById(feedbackId)).willReturn(Optional.of(feedback));

        assertThatThrownBy(() -> feedbackService.getMyFeedbackDetailForCurrentUser(feedbackId))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue(ERROR_CODE_FIELD, ErrorCode.FEEDBACK_UNAUTHORIZED);
    }

    @Test
    @DisplayName("작성자가 아닌 사용자는 첨부파일을 다운로드할 수 없다.")
    void getAttachment_rejectsNonOwner() {

        Long feedbackId = 10L;
        Long attachmentId = 20L;
        UserIdentity requester = new UserIdentity(1L, false);
        given(userIdentityQuery.requireCurrentUser()).willReturn(requester);
        Feedback feedback = Feedback.builder().userId(2L).build();
        FeedbackAttachment attachment = FeedbackAttachment.builder()
                .feedback(feedback)
                .fileUrl("/uploads/private.png")
                .originalName("private.png")
                .build();

        ReflectionTestUtils.setField(feedback, "id", feedbackId);
        ReflectionTestUtils.setField(attachment, "id", attachmentId);
        given(feedbackAttachmentRepository.findByIdAndFeedbackId(attachmentId, feedbackId)).willReturn(Optional.of(attachment));

        assertThatThrownBy(() -> feedbackService.getAttachmentForCurrentUser(feedbackId, attachmentId))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue(ERROR_CODE_FIELD, ErrorCode.FEEDBACK_UNAUTHORIZED);
        verify(fileUploadService, never()).loadFile(any());
        verify(adminAuditRecorder, never()).recordAttachmentAccess(any(), any(), any());
    }

    @Test
    @DisplayName("작성자도 다른 피드백의 첨부파일 ID를 섞어 다운로드할 수 없다.")
    void getAttachment_rejectsCrossFeedbackAttachment() {

        Long feedbackId = 10L;
        Long attachmentId = 20L;
        UserIdentity owner = new UserIdentity(1L, false);
        given(userIdentityQuery.requireCurrentUser()).willReturn(owner);
        given(feedbackAttachmentRepository.findByIdAndFeedbackId(attachmentId, feedbackId)).willReturn(Optional.empty());

        assertThatThrownBy(() -> feedbackService.getAttachmentForCurrentUser(feedbackId, attachmentId))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue(ERROR_CODE_FIELD, ErrorCode.FEEDBACK_NOT_FOUND);

        verify(fileUploadService, never()).loadFile(any());
        verify(adminAuditRecorder, never()).recordAttachmentAccess(any(), any(), any());
    }

    @Test
    @DisplayName("관리자는 일반 첨부파일 경로로 우회 다운로드할 수 없다.")
    void getAttachment_rejectsAdminBypass() {

        Long feedbackId = 10L;
        Long attachmentId = 20L;
        UserIdentity admin = new UserIdentity(1L, true);
        given(userIdentityQuery.requireCurrentUser()).willReturn(admin);

        assertThatThrownBy(() -> feedbackService.getAttachmentForCurrentUser(feedbackId, attachmentId))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue(ERROR_CODE_FIELD, ErrorCode.FEEDBACK_UNAUTHORIZED);
        verify(fileUploadService, never()).loadFile(any());
        verify(adminAuditRecorder, never()).recordAttachmentAccess(any(), any(), any());
    }

    @Test
    @DisplayName("문의 삭제 시 답변 알림은 숨기고 관리자 보존용 첨부파일은 유지한다.")
    void deleteFeedback_preservesAttachmentsForAdminAudit() {

        Long userId = 1L;
        given(userIdentityQuery.requireCurrentUser()).willReturn(new UserIdentity(userId, false));
        Long feedbackId = 10L;
        Feedback feedback = Feedback.builder().userId(userId).build();
        given(feedbackRepository.findByIdForUpdate(feedbackId)).willReturn(Optional.of(feedback));

        feedbackService.deleteCurrentUsersFeedback(feedbackId);

        assertThat(feedback.getDeletedAt()).isNotNull();
        verify(notificationPublications).hideFeedbackReplies(feedbackId);
        verifyNoInteractions(feedbackAttachmentRepository);
        verify(fileUploadService, never()).deleteFilesAfterTransactionCommit(anyList());
    }
}
