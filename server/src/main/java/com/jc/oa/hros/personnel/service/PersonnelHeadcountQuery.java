package com.jc.oa.hros.personnel.service;

import com.jc.oa.hros.org.service.OrgHeadcountQuery;
import com.jc.oa.hros.personnel.mapper.PersonnelEmployeeMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 员工在岗计数只读窗口 (2026-11-07 数据域清欠期② K 型: 岗位 × 在职状态计数口径属人事域,
 * 自 OrgEmployeeRefMapper 原样搬入本域 mapper 后在此开口)。只暴露跨域消费方用到的方法,
 * 不出 entity; 组织域 (共享内核) 岗位列表统计列与 xlsx 导出、职级范围变更关联人数
 * (relatedCount) 经此取数。
 * 2026-11-07 域边界从严刀: 实现组织域咨询端口 {@link OrgHeadcountQuery} (OrgFactHandler
 * 同款翻转) —— org 侧注入接口, 内核反向 import 业务域随 import 消失清账。
 */
@Service
@RequiredArgsConstructor
public class PersonnelHeadcountQuery implements OrgHeadcountQuery {

    private final PersonnelEmployeeMapper employeeMapper;

    /** 全量岗位 × 在职状态计数 (一次分组查询, 禁逐行 N+1; 只读) */
    @Override
    @Transactional(readOnly = true)
    public List<OrgHeadcountQuery.PositionStatusRow> positionStatusCounts() {
        return employeeMapper.positionStatusCounts().stream()
                .map(row -> new OrgHeadcountQuery.PositionStatusRow(
                        row.positionId(), row.workStatus(), row.cnt()))
                .toList();
    }

    /** 该岗位在职员工数 (试用/正式/待离职; 职级范围变更 relatedCount, 随调用方写事务同读) */
    @Override
    @Transactional(readOnly = true)
    public long activeCountOfPosition(long positionId) {
        return employeeMapper.countActiveByPosition(positionId);
    }
}
