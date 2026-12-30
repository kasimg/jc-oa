package com.jc.oa.hros.org.enums;

import java.util.List;
import java.util.Map;

/**
 * 岗位列表 6 个在职口径统计列的映射枚举 (§7.3 paged_list 实测列名)。
 * 原站口径只从 bundle 标签观测到「在职/全职/离职中/待入职」四个中文名, 对应
 * hros_employee.work_status 的精确切分**不可观测** (演示租户 0 岗位数据), 故:
 * 在职 = 1 试用 + 2 正式; 全职 = 2 正式 (沙箱无用工类型列, 以正式近似);
 * 离职中 = 3 待离职; 待入职 = -1 未填写 (入职前的缺省态, 沙箱自定);
 * departing 原站列名对应「已离职」= 4 (沙箱自定; 原站标签未出现在观测样本);
 * sub 兼任: hros_employee 无兼任关系表, 恒 0 (沙箱数据面缺口, 非口径差异)。
 */
public enum OrgPositionEmpStatEnum {

    CURRENT("在职", 1, 2),
    FULL("全职", 2),
    ONLEAVE("离职中", 3),
    DEPARTING("已离职", 4),
    INTENT("待入职", -1),
    SUB("兼任");

    private final String label;
    private final List<Integer> workStatuses;

    OrgPositionEmpStatEnum(String label, Integer... workStatuses) {
        this.label = label;
        this.workStatuses = List.of(workStatuses);
    }

    public String label() {
        return label;
    }

    /** 按 work_status 计数表求和 (查无状态即 0) */
    public long count(Map<Integer, Long> countByStatus) {
        long total = 0;
        for (Integer status : workStatuses) {
            total += countByStatus.getOrDefault(status, 0L);
        }
        return total;
    }
}
