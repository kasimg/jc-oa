package com.jc.oa.base.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jc.oa.base.mapper.BaseTaskDailyMapper;
import com.jc.oa.base.mapper.BaseTaskMemberMapper;
import com.jc.oa.base.mapper.BaseTaskOperatingSettleRefMapper;
import com.jc.oa.base.mapper.BaseTaskRefMapper;
import com.jc.oa.base.mapper.BaseTaskSettleLogMapper;
import com.jc.oa.base.mapper.BaseTaskSettleMapper;
import com.jc.oa.base.mapper.BaseTaskSettleRowMapper;
import com.jc.oa.base.service.support.BaseAccessValidator;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * tab=mine 跨基地临时支援可见性测试 (ADR-0017)：
 * 1) mine 视图不再叠加组织子树过滤 (deptCsv=null)；
 * 2) 未绑定员工档案直接返回空集，防止 SQL 中 memberEmpId IS NULL 放行全部任务。
 */
@Tag("data-safety")
class BaseTaskMineScopeTest {

    @Test
    void mineViewSkipsOrgDeptScopeForCrossBaseSupport() {
        BaseTaskRefMapper refMapper = mock(BaseTaskRefMapper.class);
        BaseAccessValidator access = mock(BaseAccessValidator.class);
        OrgDataScopeService dataScope = mock(OrgDataScopeService.class);
        BaseTaskValidator validator = mock(BaseTaskValidator.class);
        BaseTaskQueryService service = new BaseTaskQueryService(
                refMapper,
                mock(BaseTaskMemberMapper.class),
                mock(BaseTaskDailyMapper.class),
                mock(BaseTaskSettleMapper.class),
                mock(BaseTaskOperatingSettleRefMapper.class),
                mock(BaseTaskSettleRowMapper.class),
                mock(BaseTaskSettleLogMapper.class),
                validator, access, dataScope);

        when(validator.checkTabFilter("mine")).thenReturn("mine");
        when(access.currentEmpIdOrNull()).thenReturn(77L);
        when(refMapper.search(isNull(), isNull(), isNull(), isNull(), any(), isNull(), isNull()))
                .thenReturn(List.of());

        assertThat(service.tasks("mine", null, null, null)).isEmpty();
        verify(dataScope, never()).visibleDeptIdsOrNull();
        verify(refMapper).search(null, null, null, null, 77L, null, null);
    }

    @Test
    void mineViewReturnsEmptyWhenUserHasNoEmployeeRecord() {
        BaseTaskRefMapper refMapper = mock(BaseTaskRefMapper.class);
        BaseAccessValidator access = mock(BaseAccessValidator.class);
        BaseTaskValidator validator = mock(BaseTaskValidator.class);
        BaseTaskQueryService service = new BaseTaskQueryService(
                refMapper,
                mock(BaseTaskMemberMapper.class),
                mock(BaseTaskDailyMapper.class),
                mock(BaseTaskSettleMapper.class),
                mock(BaseTaskOperatingSettleRefMapper.class),
                mock(BaseTaskSettleRowMapper.class),
                mock(BaseTaskSettleLogMapper.class),
                validator, access, mock(OrgDataScopeService.class));

        when(validator.checkTabFilter("mine")).thenReturn("mine");
        when(access.currentEmpIdOrNull()).thenReturn(null);

        assertThat(service.tasks("mine", null, null, null)).isEmpty();
        verify(refMapper, never()).search(any(), any(), any(), any(), any(), any(), any());
    }
}
