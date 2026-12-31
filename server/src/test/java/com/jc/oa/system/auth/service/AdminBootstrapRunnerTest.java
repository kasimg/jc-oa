package com.jc.oa.system.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.jc.oa.common.config.OaProps;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysRoleMapper;
import com.jc.oa.system.mapper.SysUserMapper;
import com.jc.oa.system.mapper.SysUserRoleMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 初始管理员引导口令日志卫生单测: 显式配置 ADMIN_INIT_PASSWORD 时零明文日志,
 * 空库自动生成随机口令时保留一次 WARN 提示且强制首登改密。
 */
class AdminBootstrapRunnerTest {

    private SysUserMapper sysUserMapper;
    private SysRoleMapper sysRoleMapper;
    private SysUserRoleMapper sysUserRoleMapper;
    private PasswordEncoder passwordEncoder;
    private ListAppender<ILoggingEvent> logAppender;
    private Logger targetLogger;

    @BeforeEach
    void setUp() {
        sysUserMapper = mock(SysUserMapper.class);
        sysRoleMapper = mock(SysRoleMapper.class);
        sysUserRoleMapper = mock(SysUserRoleMapper.class);
        passwordEncoder = mock(PasswordEncoder.class);
        when(sysUserMapper.selectCount(null)).thenReturn(0L);
        when(passwordEncoder.encode(any())).thenReturn("$2a$04$hashed");

        targetLogger = (Logger) LoggerFactory.getLogger(AdminBootstrapRunner.class);
        logAppender = new ListAppender<>();
        logAppender.start();
        targetLogger.addAppender(logAppender);
    }

    @AfterEach
    void tearDown() {
        targetLogger.detachAppender(logAppender);
        logAppender.stop();
    }

    @Test
    void doesNotLogPlaintextPasswordWhenEnvPasswordConfigured() {
        String configuredPwd = "ConfiguredSecret123";
        OaProps props = mock(OaProps.class);
        when(props.adminInitPassword()).thenReturn(configuredPwd);

        AdminBootstrapRunner runner = new AdminBootstrapRunner(
                sysUserMapper, sysRoleMapper, sysUserRoleMapper, passwordEncoder, props);
        runner.run(new DefaultApplicationArguments());

        ArgumentCaptor<SysUserEntity> userCaptor = ArgumentCaptor.forClass(SysUserEntity.class);
        verify(sysUserMapper).insert(userCaptor.capture());
        assertThat(userCaptor.getValue().getMustChangePassword()).isTrue();
        assertThat(logAppender.list)
                .noneMatch(event -> event.getFormattedMessage().contains(configuredPwd));
    }

    @Test
    void logsGeneratedPasswordOnceWithWarnWhenEnvBlank() {
        OaProps props = mock(OaProps.class);
        when(props.adminInitPassword()).thenReturn("");

        AdminBootstrapRunner runner = new AdminBootstrapRunner(
                sysUserMapper, sysRoleMapper, sysUserRoleMapper, passwordEncoder, props);
        runner.run(new DefaultApplicationArguments());

        ArgumentCaptor<SysUserEntity> userCaptor = ArgumentCaptor.forClass(SysUserEntity.class);
        verify(sysUserMapper).insert(userCaptor.capture());
        assertThat(userCaptor.getValue().getMustChangePassword()).isTrue();
        assertThat(logAppender.list)
                .filteredOn(event -> event.getLevel() == Level.WARN)
                .hasSize(1)
                .allSatisfy(event -> assertThat(event.getFormattedMessage()).contains("一次性密码"));
    }
}
