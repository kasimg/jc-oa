package com.jc.oa.kbfile.dto;

import java.util.List;

/**
 * POST /api/kbfile/save 请求体 (新增/编辑合一, id 空 = 新增 —— KB4, 任务计划 2026-10-19 刀④)。
 *
 * <p>校验在 service 判 (DTO 不挂 Bean Validation 免 COMMON-0001 抢文案, CoAcct/Asset 先例);
 * 操作人不在 body 内, 一律从会话取 (OaMetaObjectHandler 自动填充)。</p>
 *
 * @param id 主键; 空 = 新增, 非空 = 编辑 (created_by/created_at 不改)
 * @param title 标题 (必填 ≤200, 与 V64 列宽同源)
 * @param cat 类目 (必填, 存 kbfileCat 字典名称 —— CT4 后「单据认名称」口径)
 * @param note 说明 (选填)
 * @param files 附件元数据数组 [{path,name,size,type}], 前端带全量新数组 (可后补 = 编辑时整组换水)
 */
public record KbFileSaveRequest(String id, String title, String cat, String note,
        List<KbFileItemView> files) {
}
