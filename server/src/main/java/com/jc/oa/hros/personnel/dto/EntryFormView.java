package com.jc.oa.hros.personnel.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 门户匿名打开登记表时的完整回面: state = valid / submitted / expired / invalid。
 * fields = 单值字段预填 (valid) 或已提交值 (submitted); blockRows = 多行段 (键 = 段号)。
 */
public record EntryFormView(
        String state,
        String employeeName,
        LocalDateTime expiresAt,
        LocalDateTime submittedAt,
        List<EntrySignFieldBlockView> blocks,
        Map<String, String> fields,
        Map<String, List<Map<String, String>>> blockRows,
        Map<String, List<EntryOptionView>> options) {
}
