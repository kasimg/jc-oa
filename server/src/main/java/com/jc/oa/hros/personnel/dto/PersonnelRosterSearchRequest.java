package com.jc.oa.hros.personnel.dto;

import java.util.List;

/**
 * 花名册高级搜索请求: type 为 tab 码 (同 /roster, 缺省 = 在册), conditions 之间 AND 组合,
 * 空条件 = 等价 tab 筛选; page 从 1 起, size 上限走 OaConstants.PAGE_MAX_SIZE。
 */
public record PersonnelRosterSearchRequest(Integer type, List<Condition> conditions,
        Long page, Long size) {

    /**
     * 单条搜索条件 (沙箱自定义契约; 原站 query_format 恒 HTTP500 不可用):
     * field = 系统字段键或 field_NNNNNN 自定义字段键, op ∈ contains/eq/gte/lte, value 一律按字符串传。
     */
    public record Condition(String field, String op, String value) {
    }
}
