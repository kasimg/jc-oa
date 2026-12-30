package com.jc.oa.hros.org.dto;

/**
 * 部门/岗位同步导出结果 (原站报表导出 {@code {data:{url}}} 形态)。
 * url = 本服务受控下载地址, 前端直接打开即得 xlsx。
 */
public record OrgExportView(String url) {
}
