package com.jc.oa.hros.payroll.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * 定薪/调薪请求 (刀2; 两动作同形状分 source): 员工 + 生效日 + 逐项目固定月额明细 +
 * 原因 + 备注。版本只增不改 (调薪 = 落新版), id 不收。
 */
public record PayrollArchiveSaveRequest(
        String employeeId,
        @NotBlank(message = "生效日期为必填") String enableDate,
        Integer source,
        @NotEmpty(message = "定薪明细至少一项") List<ArchiveItemInput> items,
        @Size(max = 100, message = "原因不能超过 100 字") String reason,
        @Size(max = 200, message = "备注不能超过 200 字") String remark) {

    /** 明细输入 (itemId 字符串契约, 服务端折 Long; amount 字符串/数字皆收) */
    public record ArchiveItemInput(String itemId, BigDecimal amount) {
    }
}
