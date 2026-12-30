package com.jc.oa.inquiry.dto;

/**
 * 凭证附件元数据视图 (JSONB [{id,name,size,type,path}], 本体 FileStore biz=inquiry).
 */
public record InquiryAttachView(String id, String name, Long size, String type, String path) {
}
