package com.jc.oa.report.dto;

import java.util.List;

/**
 * 确认结果: confirmed=false 时两个名单 = 需用户再看一眼的「还在放假将记漏交」与
 * 「兜底重算后数字变了」的人; message = 前端确认框一句话。
 */
public record ReportSettleConfirmView(boolean confirmed, List<String> leaveMissNames,
        List<String> changedNames, String message) {
}