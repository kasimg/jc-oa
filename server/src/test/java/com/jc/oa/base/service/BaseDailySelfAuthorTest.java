package com.jc.oa.base.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.jc.oa.base.BaseErrorCode;
import com.jc.oa.base.entity.BaseTaskEntity;
import com.jc.oa.base.mapper.BaseEmployeeRefMapper;
import com.jc.oa.base.mapper.BaseProjectRefMapper;
import com.jc.oa.base.service.support.BaseAccessValidator;
import com.jc.oa.common.web.BizException;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.common.security.LoginPrincipal;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 普通在册成员自填日报当事人闸回归测试 (ADR-0017)：
 * empId 为空表示本人自填，不得误判为 NOT_TASK_LEADER；代填他人仍须为任务负责人。
 */
@Tag("data-safety")
class BaseDailySelfAuthorTest {

    @Test
    void allowsRegularMemberSelfReportWhenTargetEmpIdIsNullAndBlocksProxyForOthers() {
        BaseEmployeeRefMapper empRef = mock(BaseEmployeeRefMapper.class);
        RoleViewSource roles = mock(RoleViewSource.class);
        when(roles.current()).thenReturn(new RoleView("employee", "employee", false, "self", List.of(), "张三"));
        when(empRef.findEmployeeIdBySysUserId(1001L)).thenReturn(55L);
        BaseAccessValidator access = new BaseAccessValidator(mock(BaseProjectRefMapper.class), empRef, roles);

        BaseTaskEntity task = new BaseTaskEntity();
        task.setLeaderEmpId(99L);

        LoginPrincipal actor = new LoginPrincipal(1001L, "zhangsan", "张三", false);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(actor, null, List.of()));
        try {
            assertThatCode(() -> access.requireDailyAuthor(task, null)).doesNotThrowAnyException();
            assertThatCode(() -> access.requireDailyAuthor(task, 55L)).doesNotThrowAnyException();
            assertThatThrownBy(() -> access.requireDailyAuthor(task, 66L))
                    .isInstanceOf(BizException.class)
                    .extracting(e -> ((BizException) e).getErrorCode().code())
                    .isEqualTo(BaseErrorCode.NOT_TASK_LEADER.code());
            assertThat(ActorUtils.idOrNull()).isEqualTo(1001L);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
