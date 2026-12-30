package com.jc.oa.hros.personnel.dto;

import java.util.List;
import java.util.Map;

/** 门户提交入职登记表: fields = 单值字段, blockRows = 多行段 (键 = 段号)。 */
public record EntrySubmitRequest(
        Map<String, String> fields,
        Map<String, List<Map<String, String>>> blockRows) {
}
