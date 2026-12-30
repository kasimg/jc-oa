package com.jc.oa.settle.dto;

/**
 * 结算申请附件入参 (与 FileController 上传回执同族五键 + id 槽; 本体 FileStore biz=settle)。
 * 落库 JSONB 七键 {id,name,size,type,path,at,by} (at/by 服务端盖章, 见 SettleFactory)。
 */
public record SettleAttachRequest(String id, String name, Long size, String type, String path) {
}
