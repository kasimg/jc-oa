package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/org/department/save 请求体 (新增/编辑合一, id 空 = 新增)。
 * parentId 空串/缺省 = 根节点; 操作人不在 body 内 (一律 session)。
 * serialNo 挂 JsonAlias("code") 为迁移期兼容列 (老前端 /org 页仍传 code, 前端升级刀后摘除);
 * 必填性照实测 §7.1: add 必填仅 name, 编码传了才查重; openDate 缺省落操作当日 (沙箱裁量,
 * 原站落租户账期日不可观测)。
 */
public record DepartmentSaveRequest(
        String id,
        String parentId,
        @NotBlank(message = "部门名称为必填")
        @Size(min = 2, max = 100, message = "部门名称须为 2~100 字") String name,
        @JsonAlias("code") @Size(max = 30, message = "组织编码过长") String serialNo,
        Integer category,
        @Size(max = 15, message = "组织简称过长") String shortName,
        @Size(max = 500, message = "组织职能过长") String ability,
        @Size(max = 500, message = "描述过长") String description,
        @Size(max = 200, message = "备注过长") String remark,
        Boolean isVirtual,
        String openDate,
        @Size(max = 50, message = "负责人姓名过长") String leaderName,
        @Size(max = 50, message = "分管领导姓名过长") String branchLeaderName,
        Integer sort) {
}
