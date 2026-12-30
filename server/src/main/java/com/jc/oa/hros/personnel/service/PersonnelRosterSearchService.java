package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.PersonnelFieldConstants;
import com.jc.oa.hros.personnel.dto.PersonnelRosterRowView;
import com.jc.oa.hros.personnel.dto.PersonnelRosterSearchRequest;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.mapper.PersonnelEmployeeMapper;
import com.jc.oa.hros.personnel.util.PersonnelQueryUtils;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 花名册高级搜索: 条件装配走 {@link PersonnelQueryUtils}, 行视图复用
 * {@link PersonnelRosterQueryService#rows} (27 键口径与普通分页一致)。
 * 组织数据域闸与普通分页同款 (governance §12) —— 高级搜索是独立查询面, 不裁即旁路。
 */
@Service
@RequiredArgsConstructor
public class PersonnelRosterSearchService {

    private final PersonnelEmployeeMapper employeeMapper;
    private final PersonnelRosterQueryService rosterQueryService;
    private final OrgDataScopeService dataScope;

    /** 条件 + tab 码分页 (空条件 = 等价 tab 筛选; type -2 放弃入职一期直接空页) */
    @Transactional(readOnly = true)
    public PageView<PersonnelRosterRowView> search(PersonnelRosterSearchRequest req) {
        long size = req.size() == null ? PersonnelConstants.PAGE_DEFAULT_SIZE : req.size();
        long page = req.page() == null ? 1 : req.page();
        Page<PersonnelEmployeeEntity> paging = PageSupport.of(page, size);
        if (Integer.valueOf(PersonnelFieldConstants.TYPE_GIVE_UP).equals(req.type())) {
            return PageView.of(0, paging.getCurrent(), paging.getSize(), List.of());
        }
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return PageView.of(0, paging.getCurrent(), paging.getSize(), List.of());
        }
        Page<PersonnelEmployeeEntity> result = employeeMapper.selectPage(paging,
                PersonnelQueryUtils.rosterQuery(req.type(), req.conditions())
                        .in(visible != null, PersonnelEmployeeEntity::getId, visible));
        return PageView.of(result.getTotal(), result.getCurrent(), result.getSize(),
                rosterQueryService.rows(result.getRecords()));
    }
}
