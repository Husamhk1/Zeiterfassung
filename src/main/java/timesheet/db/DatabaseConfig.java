package timesheet.db;

import java.nio.file.Paths;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Datenbank-Beans für Spring. Pfad aus {@code zeiterfassung.db} (application.properties,
 * {@code --zeiterfassung.db=...} oder Umgebungsvariable {@code ZEITERFASSUNG_DB}).
 */
@Configuration
public class DatabaseConfig {

    /** Die DataSource wird erst herausgegeben, wenn das Schema bereit ist. */
    @Bean
    public DataSource dataSource(@Value("${zeiterfassung.db:" + Database.DEFAULT_PATH + "}") String path) {
        DataSource ds = Database.dataSource(Paths.get(path));
        Database.initSchema(new JdbcTemplate(ds));
        return ds;
    }

    @Bean
    public JdbcTemplate jdbcTemplate(DataSource dataSource) {
        return new JdbcTemplate(dataSource);
    }

    @Bean
    public PlatformTransactionManager transactionManager(DataSource dataSource) {
        return new DataSourceTransactionManager(dataSource);
    }

    @Bean
    public TransactionTemplate transactionTemplate(PlatformTransactionManager transactionManager) {
        return new TransactionTemplate(transactionManager);
    }
}
