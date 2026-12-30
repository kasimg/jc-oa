package com.jc.oa.hros.personnel.dto;

/** 导出动作响应 (url 指向受控下载端点, 前端 fetch + blob 落盘)。 */
public record PersonnelExportView(String url) {
}
