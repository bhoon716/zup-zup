package bhoon.sugang_helper.common.persistence;

import java.util.Locale;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.springframework.boot.autoconfigure.orm.jpa.HibernatePropertiesCustomizer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

public final class QueryCountSupport {

    private final ThreadLocal<Counters> activeCounters = new ThreadLocal<>();

    public void start() {
        activeCounters.set(new Counters());
    }

    public Counts stop() {
        Counters counters = activeCounters.get();
        reset();
        return new Counts(counters.selects, counters.writes, counters.other);
    }

    public void reset() {
        activeCounters.remove();
    }

    private String inspect(String sql) {
        Counters counters = activeCounters.get();
        if (counters != null) {
            String statement = sql.stripLeading().toLowerCase(Locale.ROOT);
            while (statement.startsWith("/*")) {
                statement = statement.substring(statement.indexOf("*/") + 2).stripLeading();
            }
            if (statement.startsWith("select ")) {
                counters.selects++;
            } else if (statement.startsWith("insert ") || statement.startsWith("update ")
                    || statement.startsWith("delete ")) {
                counters.writes++;
            } else {
                counters.other++;
            }
        }
        return sql;
    }

    public record Counts(long selects, long writes, long other) {
    }

    private static final class Counters {

        private long selects;
        private long writes;
        private long other;
    }

    @TestConfiguration(proxyBeanMethods = false)
    public static class Configuration {

        @Bean
        QueryCountSupport queryCountSupport() {
            return new QueryCountSupport();
        }

        @Bean
        HibernatePropertiesCustomizer queryCountCustomizer(QueryCountSupport counter) {
            StatementInspector inspector = counter::inspect;
            return properties -> properties.put(AvailableSettings.STATEMENT_INSPECTOR, inspector);
        }
    }
}
