package com.jc.oa.system.config.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 新建字典类型入参 (CT1②「新建字典类型」入口, 端点挂现成 dict 写点不新增种子):
 * dictName=中文名 (前端字典列表行名), dictType=编码 (bootstrap DICT 键名, 全表唯一)。
 */
public record DictTypeCreateRequest(
        @NotBlank(message = "字典名称不能为空") String dictName,
        @NotBlank(message = "字典编码不能为空") String dictType) {
}
