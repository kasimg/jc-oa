package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollOpLogRowView;
import com.jc.oa.hros.payroll.entity.PayrollOpLogEntity;
import com.jc.oa.hros.payroll.enums.PayrollOpModuleEnum;
import com.jc.oa.hros.payroll.mapper.PayrollOpLogMapper;
import com.jc.oa.hros.payroll.mapping.PayrollMapping;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 薪酬操作记录读服务 (原设置层读服务收窄: 企业设置单行/最低工资台账随 V271 两表退役,
 * 操作记录分页保留)。module 筛选值非法同「未筛选」(同域读口径)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PayrollOpLogQueryService {

    private final PayrollOpLogMapper opLogMapper;

    /** 操作记录分页 (module 等值过滤, 非法折未筛选; id 倒序 = 最新在前) */
    public PageView<PayrollOpLogRowView> opLogPage(String rawModule, long page, long size) {
        Long moduleId = OrgIdUtils.parseOrNull(rawModule);
        Integer module = moduleId != null && moduleId <= Integer.MAX_VALUE ? moduleId.intValue() : null;
        Page<PayrollOpLogEntity> result = opLogMapper.selectPage(
                PageSupport.of(page, size),
                PayrollZoneSqlSupport.query(Wrappers.<PayrollOpLogEntity>lambdaQuery()
                        .eq(module != null && PayrollOpModuleEnum.ofCode(module) != null,
                                PayrollOpLogEntity::getModule, module)
                        .orderByDesc(PayrollOpLogEntity::getId), PayrollOpLogEntity::getZone));
        List<PayrollOpLogRowView> rows = result.getRecords().stream()
                .map(PayrollMapping::opLogRow).toList();
        return PageView.of(result.getTotal(), result.getCurrent(), result.getSize(), rows);
    }
}