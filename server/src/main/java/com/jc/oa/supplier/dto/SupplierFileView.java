package com.jc.oa.supplier.dto;

/** 供应商附件出参 ({name,size,path}, size 字节转 KB int; path 空串 = 历史行无实体件)。 */
public record SupplierFileView(String name, int size, String path) {
}
