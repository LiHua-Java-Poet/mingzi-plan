package com.minzi.plan.common;

import com.minzi.common.utils.DateUtils;
import com.minzi.plan.model.entity.RequestLogEntity;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 请求日志独立写入日志库 tip_log.request_log，不参与主业务库事务与路由。
 */
@Component
public class RequestLogRepository {

    private static final String INSERT_SQL = "INSERT INTO request_log "
            + "(request_time, request_method, request_url, request_params, request_headers, request_body, "
            + "response_status, response_data, response_time, duration_time, client_ip, create_time) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

    private final HikariDataSource dataSource;
    private final JdbcTemplate jdbcTemplate;

    public RequestLogRepository(@Value("${app.request-log-db.jdbc-url}") String jdbcUrl,
                                @Value("${app.request-log-db.username}") String username,
                                @Value("${app.request-log-db.password}") String password,
                                @Value("${app.request-log-db.driver-class-name}") String driverClassName) {
        HikariConfig config = new HikariConfig();
        config.setPoolName("request-log-pool");
        config.setJdbcUrl(jdbcUrl);
        config.setUsername(username);
        config.setPassword(password);
        config.setDriverClassName(driverClassName);
        config.setMaximumPoolSize(5);
        config.setMinimumIdle(1);
        config.setConnectionTimeout(10000);
        // 在数据库入口回收空闲连接前主动保活并轮换连接，避免日志消费偶发连接失效。
        config.setIdleTimeout(20000);
        config.setMaxLifetime(45000);
        config.setKeepaliveTime(30000);
        this.dataSource = new HikariDataSource(config);
        this.jdbcTemplate = new JdbcTemplate(this.dataSource);
    }

    public void insert(RequestLogEntity log) {
        if (log.getCreateTime() == null) log.setCreateTime(DateUtils.currentDateTime());
        jdbcTemplate.update(INSERT_SQL,
                log.getRequestTime(), log.getRequestMethod(), log.getRequestUrl(), log.getRequestParams(),
                log.getRequestHeaders(), log.getRequestBody(), log.getResponseStatus(), log.getResponseData(),
                log.getResponseTime(), log.getDurationTime(), log.getClientIp(), log.getCreateTime());
    }

    @PreDestroy
    public void close() {
        dataSource.close();
    }
}
