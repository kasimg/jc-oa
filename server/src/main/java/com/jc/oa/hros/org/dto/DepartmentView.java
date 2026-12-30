package com.jc.oa.hros.org.dto;

import java.time.LocalDate;

/**
 * 部门单行视图 (写端点回读与详情共用; id 等 Long 键由全局 Jackson 序列化成字符串)。
 * code 为迁移期兼容镜像列 (= serialNo, 老前端 /org 页读 code; 前端升级刀后摘除)。
 * 字段名对齐 org.md §7.1 行对象实测键 (serialNo/category/status/shortName/ability/…)。
 */
public record DepartmentView(
        Long id,
        Long parentId,
        String name,
        String serialNo,
        String code,
        Integer category,
        String categoryName,
        Integer status,
        String statusText,
        String shortName,
        String ability,
        String description,
        String remark,
        Boolean isVirtual,
        LocalDate openDate,
        LocalDate closeDate,
        String closeReason,
        String leaderName,
        String branchLeaderName,
        Long leaderEmpId,
        Long branchLeaderEmpId,
        Integer sort) {
}
