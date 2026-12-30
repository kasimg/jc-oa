package com.jc.oa.settle.dto;

import java.util.Map;

/** 保存/重命名个人经营视图: id 为空新增, 非空改名并覆盖筛选 (仅本人视图可改) */
public record OperatingViewSaveRequest(Long id, String name, Map<String, String> filters) {
}
