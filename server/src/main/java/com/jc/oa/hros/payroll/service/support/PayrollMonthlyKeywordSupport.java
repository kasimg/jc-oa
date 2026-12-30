package com.jc.oa.hros.payroll.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper.EmployeeRow;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 月度计薪单列表员工姓名模糊筛选 (2026-12-22): 纯静态拆分件 (红线 16b 住 service/support/);
 * 员工维表投影全量行由调用方传入, 同档案/结算搜索口径 (Java 内存匹配, 不走跨域 SQL)。
 */
public final class PayrollMonthlyKeywordSupport {

    private PayrollMonthlyKeywordSupport() {
    }

    /** 按员工姓名包含关键词匹配 (先 trim); 可空返回: null = 空关键词未筛选, 空集 = 查无命中 */
    public static Set<Long> matchedEmployeeIdsOrNull(List<EmployeeRow> employees, String keyword) {
        String kw = OaTexts.trim(keyword);
        if (kw.isEmpty()) {
            return null;
        }
        return employees.stream()
                .filter(e -> OaTexts.text(e.empName()).contains(kw))
                .map(EmployeeRow::employeeId)
                .collect(Collectors.toSet());
    }
}