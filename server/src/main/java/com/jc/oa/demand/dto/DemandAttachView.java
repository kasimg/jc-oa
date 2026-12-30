package com.jc.oa.demand.dto;

/**
 * 附件元数据视图 (行内 JSONB 快照 [{id,name,size,type,path}]; 本体 FileStore biz=demand)。
 *
 * <p>id 保留 JSONB 原值转串 (上传回执无 id 时不填); size 数字化, 脏数据容忍为空。</p>
 */
public record DemandAttachView(String id, String name, Long size, String type, String path) {
}