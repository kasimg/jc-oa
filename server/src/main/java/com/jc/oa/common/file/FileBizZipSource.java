package com.jc.oa.common.file;

import org.springframework.http.ResponseEntity;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * 文件通道按域打包下载 SPI (任务计划 2026-12-15 公司资料分配, 2026-12-16 测后改单):
 * 接口在 common、实现在域内 (钦定协作形态, 照 {@link FileBizReadGate} 同族先例;
 * DomainFacadeTest SPI 实现/继承不在射程)。
 *
 * <p>FileController GET /api/file/zip 按 biz 委托登记实现: 归属行定位 + 会话闸 +
 * 组装 zip 全在域内 (二进制直出不走 envelope, 失败折业务码信封照 download 先例);
 * biz 无登记实现 = AUTH-403。</p>
 */
public interface FileBizZipSource {

    /** 本实现接管的路径首段/业务域 (FileConstants.BIZ_*) */
    String biz();

    /** 归属行 id → zip 流式响应 (行不存在/越权/无附件在实现内、响应开始前折业务码) */
    ResponseEntity<StreamingResponseBody> zip(String id);
}