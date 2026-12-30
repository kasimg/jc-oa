package com.jc.oa.hros.org.dto;

/**
 * 职等开关观测视图 (原站 grade/status GET 只读 {is_contain_grade,msg};
 * 租户侧写口不可观测, 沙箱不做启停, 恒 true + 说明见 OrgConstants)。
 */
public record JobGradeStatusView(
        boolean isContainGrade,
        String msg) {
}
