package bhoon.sugang_helper.academic.crawling.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "crawler_term_successes")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CrawlerTermSuccess {

    @Id
    @Column(length = 15, nullable = false)
    private String termKey;

    @Column(nullable = false)
    private LocalDateTime lastSuccessAt;

    public CrawlerTermSuccess(String year, String semester, LocalDateTime lastSuccessAt) {
        this.termKey = keyOf(year, semester);
        this.lastSuccessAt = lastSuccessAt;
    }

    public static String keyOf(String year, String semester) {
        return year + ":" + semester;
    }
}
