package ai.netsentinel.backend.telemetry;

import javax.sql.DataSource;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import ai.netsentinel.backend.config.AppProperties;

@Configuration
public class ClickHouseConfig {

    @Bean(name = "clickHouseDataSource", destroyMethod = "close")
    HikariDataSource clickHouseDataSource(AppProperties properties) {
        HikariConfig config = new HikariConfig();
        config.setPoolName("netsentinel-clickhouse");
        config.setJdbcUrl(properties.clickhouseUrl());
        config.setUsername(properties.clickhouseUsername());
        config.setPassword(properties.clickhousePassword());
        config.setMaximumPoolSize(6);
        config.setMinimumIdle(0);
        config.setConnectionTimeout(3_000);
        config.setValidationTimeout(2_000);
        config.setInitializationFailTimeout(-1);
        config.setReadOnly(false);
        return new HikariDataSource(config);
    }

    @Bean(name = "clickHouseJdbcTemplate")
    JdbcTemplate clickHouseJdbcTemplate(DataSource clickHouseDataSource) {
        JdbcTemplate template = new JdbcTemplate(clickHouseDataSource);
        template.setQueryTimeout(20);
        template.setMaxRows(10_000);
        return template;
    }
}
