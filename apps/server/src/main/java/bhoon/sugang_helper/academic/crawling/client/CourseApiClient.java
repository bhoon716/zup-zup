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


        InputStream fetchCourseDataStream(String year, String semester, Query query, Runnable onRequestStart);

        @Override
        void close();
    }
}
