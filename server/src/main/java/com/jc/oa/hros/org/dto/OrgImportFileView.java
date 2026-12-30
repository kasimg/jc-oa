package com.jc.oa.hros.org.dto;

/**
 * 导入第一步上传结果 (原站 v1/upload/get_token 两段协议的本仓等价物)。
 * filePath 是服务端生成的相对路径, 第二步原样回传即可; fileName 只作展示/审计。
 */
public record OrgImportFileView(String fileName, String filePath, long size) {
}
