package com.jc.oa.system.config.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 字典类型改名入参 (2026-11-12): 只改 dict_name 显示名, dictType=编码是定位键且冻结 ——
 * 字典项/审批控件绑定/业务单据全引编码, 改编码等于级联。
 */
public record DictTypeRenameRequest(
        @NotBlank(message = "字典编码不能为空") String dictType,
        @NotBlank(message = "字典名称不能为空") String dictName) {
}
