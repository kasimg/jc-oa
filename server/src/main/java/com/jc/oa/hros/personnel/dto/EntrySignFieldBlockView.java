package com.jc.oa.hros.personnel.dto;

import java.util.List;

/** 入职登记表字段分块 (title = 中文段名; multiple = 该块可否多行, 对应教育/工作/联系人等重复段)。 */
public record EntrySignFieldBlockView(
        int sort,
        String title,
        boolean multiple,
        List<EntrySignFieldItemView> items) {
}
