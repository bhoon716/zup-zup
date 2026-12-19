package bhoon.sugang_helper.campus.announcement;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AnnouncementPreviewTextTest {

    @Test
    void omitsEmojiThatCrossesThePreviewLimit() {
        String prefix = "가".repeat(119);

        assertThat(AnnouncementPreviewText.from(prefix + "😀안내")).isEqualTo(prefix + "...");
    }

    @Test
    void keepsEmojiThatFitsWithinThePreviewLimit() {
        String preview = "가".repeat(118) + "😀";

        assertThat(AnnouncementPreviewText.from(preview)).isEqualTo(preview);
        assertThat(AnnouncementPreviewText.from(preview + "안내")).isEqualTo(preview + "...");
    }

    @Test
    void preservesExistingPlainTextAndMarkdownBehavior() {
        assertThat(AnnouncementPreviewText.from("가".repeat(121))).isEqualTo("가".repeat(120) + "...");
        assertThat(AnnouncementPreviewText.from("")).isEmpty();
        assertThat(AnnouncementPreviewText.from("**공지**\n안내")).isEqualTo("공지 안내");
    }
}
