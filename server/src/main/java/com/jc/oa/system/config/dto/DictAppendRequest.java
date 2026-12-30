package com.jc.oa.system.config.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 字典项快捷新增入参 (CT5 二期 T1, 照 DictSaveRequest 样式): label=显示名,
 * ident=英文标识 (plain 可空=不设, 抽屉可补填; keyed 必填=资产编号拼接要用, 缺 = SYS-0057)。
 * 逐项非空/查重/格式由 service 校验 (与前端 dictAppend/keyedDictNext 同语义)。
 */
public record DictAppendRequest(
        @NotBlank(message = "字典编码不能为空") String code,
        @NotBlank(message = "名称不能为空") String label,
        String ident) {
}
