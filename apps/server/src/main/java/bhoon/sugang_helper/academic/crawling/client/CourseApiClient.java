package bhoon.sugang_helper.academic.crawling.client;

import java.io.InputStream;

public interface CourseApiClient {

    InputStream fetchCourseDataStream(String year, String semester, String certDivision);

    Session openSession();

    record Query(String certDivision, String gradeCode) {

        public static Query whole(String certDivision) {
            return new Query(certDivision, "");
        }
    }

    interface Session extends AutoCloseable {

        default InputStream fetchCourseDataStream(String year, String semester, String certDivision) {
            return fetchCourseDataStream(year, semester, Query.whole(certDivision), () -> { });
        }

        /** 간격 제한을 통과해 POST 전송을 시작할 때 콜백을 호출한다. */
        InputStream fetchCourseDataStream(String year, String semester, Query query, Runnable onRequestStart);

        @Override
        void close();
    }
}
