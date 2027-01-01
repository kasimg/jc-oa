package com.jc.oa.hros.attendance.dto;

/** 排班导入模板下载 (xlsx base64; 前端转 Blob 下载) */
public record AttendanceScheduleTemplateView(
        String fileName,
        String contentBase64) {
}
