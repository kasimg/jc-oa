package com.jc.oa.demand.dto;

/**
 * 需求附件元数据项 (与 FileController 上传回执同族形状 + id 槽; 本体 FileStore biz=demand)。
 *
 * <p>落库快照 {@code [{id,name,size,type,path}]}; path 必填, 其余可空 (size 为原始字节数)。</p>
 */
public record DemandAttachRequest(String id, String name, Long size, String type, String path) {
}