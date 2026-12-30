package com.jc.oa.settle.dto;

/**
 * 结算单附件输入 (门户 File 元信息): name/size/type; id/at/by 服务端生成 (契约 §1 形状)。
 * path = {@code /api/file/upload} 落盘后的相对路径 (E5), 缺省空串 = 只有元数据无实体件 (演示代点档)。
 */
public record SettleBillFileRequest(String name, Object size, String type, String path) {
}
