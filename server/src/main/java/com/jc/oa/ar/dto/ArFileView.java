package com.jc.oa.ar.dto;

/** 结算单附件条目出参 ({id,name,size,at,path}; size 保 JSON number, path 空串=无实体件)。 */
public record ArFileView(String id, String name, Object size, String at, String path) {
}
