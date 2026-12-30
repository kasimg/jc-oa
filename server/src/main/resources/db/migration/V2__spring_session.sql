-- =====================================================================
-- V2__spring_session.sql — Spring Session JDBC 表 (scaffold-auth-login T1.1)
-- 依据: 工程细化 §2.1 (Spring Session JDBC 存现成 PG, 重启不掉线);
--       DDL 为 spring-session-jdbc 官方 postgresql schema。
-- 会话清理: spring.session.jdbc.cleanup-cron 定时删除过期行 (application.yml)。
-- =====================================================================

CREATE TABLE spring_session (
    primary_id            CHAR(36)     NOT NULL,
    session_id            CHAR(36)     NOT NULL,
    creation_time         BIGINT       NOT NULL,
    last_access_time      BIGINT       NOT NULL,
    max_inactive_interval INT          NOT NULL,
    expiry_time           BIGINT       NOT NULL,
    principal_name        VARCHAR(100),
    CONSTRAINT spring_session_pk PRIMARY KEY (primary_id)
);

CREATE UNIQUE INDEX spring_session_ix1 ON spring_session (session_id);
CREATE INDEX spring_session_ix2 ON spring_session (expiry_time);
CREATE INDEX spring_session_ix3 ON spring_session (principal_name);

CREATE TABLE spring_session_attributes (
    session_primary_id CHAR(36)      NOT NULL,
    attribute_name     VARCHAR(200)  NOT NULL,
    attribute_bytes    BYTEA         NOT NULL,
    CONSTRAINT spring_session_attributes_pk PRIMARY KEY (session_primary_id, attribute_name),
    CONSTRAINT spring_session_attributes_fk FOREIGN KEY (session_primary_id)
        REFERENCES spring_session (primary_id) ON DELETE CASCADE
);

CREATE INDEX spring_session_attributes_ix1 ON spring_session_attributes (session_primary_id);
