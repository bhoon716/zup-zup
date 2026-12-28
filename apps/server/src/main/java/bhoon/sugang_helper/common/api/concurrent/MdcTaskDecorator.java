package bhoon.sugang_helper.common.api.concurrent;

import java.util.Map;
import java.util.concurrent.Callable;
import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;
import org.springframework.stereotype.Component;

@Component
public class MdcTaskDecorator implements TaskDecorator {

    @Override
    public Runnable decorate(Runnable runnable) {
        Map<String, String> contextMap = MDC.getCopyOfContextMap();
        return () -> runWithContext(runnable, contextMap);
    }

    public <T> Callable<T> decorateCallable(Callable<T> callable) {
        Map<String, String> contextMap = MDC.getCopyOfContextMap();
        return () -> {
            Map<String, String> previousContext = MDC.getCopyOfContextMap();
            try {
                applyContext(contextMap);
                return callable.call();
            } finally {
                applyContext(previousContext);
            }
        };
    }

    private void runWithContext(Runnable runnable, Map<String, String> contextMap) {
        Map<String, String> previousContext = MDC.getCopyOfContextMap();
        try {
            applyContext(contextMap);
            runnable.run();
        } finally {
            applyContext(previousContext);
        }
    }

    private void applyContext(Map<String, String> contextMap) {
        if (contextMap == null || contextMap.isEmpty()) {
            MDC.clear();
            return;
        }
        MDC.setContextMap(contextMap);
    }
}
