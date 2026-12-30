package com.jc.oa.hros.payroll.dto;

import java.util.List;

/**
 * 基地薪酬导入回执 (个人定薪导入 / 月度手填项导入共用)。
 */
public record PayrollBaseImportResult(int importedCount, List<String> updatedEmployeeNames) {
}
