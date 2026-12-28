package bhoon.sugang_helper.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import bhoon.sugang_helper.common.api.concurrent.MdcTaskDecorator;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

class MdcTaskDecoratorTest {

    private static final String CORRELATION_ID_KEY = "correlationId";
    private static final String REQUEST_CORRELATION_ID = "request-123";
    private static final String WORKER_ONLY_KEY = "workerOnly";

    private ExecutorService executor;

    @BeforeEach
    void setUp() {
        executor = Executors.newSingleThreadExecutor();
    }

    @AfterEach
    void tearDown() {
        MDC.clear();
        executor.shutdownNow();
    }

    @Test
    @DisplayName("같은 스레드에서 중첩 실행해도 호출자의 로그 문맥을 복원한다")
    void restoresCallerContextAfterInlineExecution() {
        MDC.put(CORRELATION_ID_KEY, REQUEST_CORRELATION_ID);
        Runnable task = new MdcTaskDecorator().decorate(() ->
                assertThat(MDC.get(CORRELATION_ID_KEY)).isEqualTo(REQUEST_CORRELATION_ID));
        MDC.put(CORRELATION_ID_KEY, "outer");

        task.run();

        assertThat(MDC.get(CORRELATION_ID_KEY)).isEqualTo("outer");
    }

    @Test
    @DisplayName("제출 스레드의 문맥을 복사하고 작업자 재사용 전에 제거한다")
    void copiesSubmittingContextAndClearsItBeforeWorkerReuse() throws Exception {

        MdcTaskDecorator decorator = new MdcTaskDecorator();
        AtomicReference<String> observedCorrelationId = new AtomicReference<>();

        MDC.put(CORRELATION_ID_KEY, REQUEST_CORRELATION_ID);


        executor.submit(decorator.decorate(() -> {
            observedCorrelationId.set(MDC.get(CORRELATION_ID_KEY));
            MDC.put(WORKER_ONLY_KEY, "must-be-cleared");
        })).get();
        MDC.clear();


        String leakedCorrelationId = executor.submit(() -> MDC.get(CORRELATION_ID_KEY)).get();
        String leakedWorkerValue = executor.submit(() -> MDC.get(WORKER_ONLY_KEY)).get();

        assertThat(observedCorrelationId).hasValue(REQUEST_CORRELATION_ID);
        assertThat(leakedCorrelationId).isNull();
        assertThat(leakedWorkerValue).isNull();
    }

    @Test
    @DisplayName("반환값을 수집하는 작업에도 제출 문맥을 전달하고 기존 작업자 문맥을 복원한다")
    void decoratedCallableReturnsValueAndRestoresContext() throws Exception {

        var decorator = new MdcTaskDecorator();
        MDC.put(CORRELATION_ID_KEY, REQUEST_CORRELATION_ID);
        var task = decorator.decorateCallable(() -> MDC.get(CORRELATION_ID_KEY));


        String submittedValue = executor.submit(() -> {
            MDC.put(CORRELATION_ID_KEY, "worker-context");
            try {
                String result = task.call();
                assertThat(MDC.get(CORRELATION_ID_KEY)).isEqualTo("worker-context");
                return result;
            } finally {
                MDC.clear();
            }
        }).get();


        assertThat(submittedValue).isEqualTo(REQUEST_CORRELATION_ID);
    }
}
