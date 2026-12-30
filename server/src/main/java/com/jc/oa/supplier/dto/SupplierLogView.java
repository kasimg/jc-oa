package com.jc.oa.supplier.dto;

/** 供应商变更留痕出参 ({at,who,field,from,to}, 读侧倒序 id DESC 详情页顶新)。 */
public record SupplierLogView(String at, String who, String field, String from, String to) {
}
