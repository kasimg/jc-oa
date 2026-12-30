package com.jc.oa.baseoperating.dto;

/**
 * 基地经营台账 CSV 导出结果（带 UTF-8 BOM）。
 */
public record BaseOperatingLedgerExportView(String csvText, int rowCount) {
}
