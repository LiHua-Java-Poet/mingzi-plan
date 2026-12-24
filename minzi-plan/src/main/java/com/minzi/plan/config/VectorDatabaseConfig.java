package com.minzi.plan.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * pgvector 独立数据源配置。
 *
 * <p>业务主库是 MySQL；Spring AI 的 PgVectorStore 自动配置需要一个 JdbcTemplate。
 * 这里提供专用于 PostgreSQL 的 JdbcTemplate，避免自动配置误用 MySQL 主数据源。</p>
 */
@Configuration
public class VectorDatabaseConfig {

    @Bean(destroyMethod = "close")
    @Primary
    public VectorPgJdbcTemplate vectorPgJdbcTemplate(
            @Value("${app.vector-db.jdbc-url}") String jdbcUrl,
            @Value("${app.vector-db.username}") String username,
            @Value("${app.vector-db.password}") String password,
            @Value("${app.vector-db.driver-class-name:org.postgresql.Driver}") String driverClassName) {
        HikariConfig config = new HikariConfig();
        config.setPoolName("pgvector-pool");
        config.setJdbcUrl(jdbcUrl);
        config.setUsername(username);
        config.setPassword(password);
        config.setDriverClassName(driverClassName);
        config.setMaximumPoolSize(5);
        config.setMinimumIdle(1);
        config.setConnectionTimeout(10000);
        config.setIdleTimeout(20000);
        config.setMaxLifetime(45000);
        config.setKeepaliveTime(30000);
        return new VectorPgJdbcTemplate(new HikariDataSource(config));
    }

    /**
     * 封闭 PostgreSQL 连接池的 JdbcTemplate，Spring 销毁 Bean 时会关闭连接池。
     */
    public static class VectorPgJdbcTemplate extends JdbcTemplate implements AutoCloseable {

        private final HikariDataSource dataSource;

        VectorPgJdbcTemplate(HikariDataSource dataSource) {
            super(dataSource);
            this.dataSource = dataSource;
        }

        @Override
        public void close() {
            dataSource.close();
        }
    }
}
