package com.jc.oa.system.config.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 打款公司新增/编辑入参 (载体 sys_dict_data.payer 行的 ext_json):
 * was=编辑时的原简称 (新增留空); 简称是标识符, 编辑态不可改。
 * 请求侧字段名用 shortName 而非 short —— short 是 Java 关键字, record 组件名无法直接取它。
 */
public record PayerSaveRequest(String was,
        @NotBlank(message = "打款公司简称不能为空") String shortName,
        @NotBlank(message = "打款公司全称不能为空") String full,
        String addr,
        String tel) {
}
