package com.jc.oa.supplier.dto;

/** 供应商联系人出参 ({name,title,phone,email,wechat,role,main}, id ASC)。 */
public record SupplierContactView(String name, String title, String phone, String email,
        String wechat, String role, boolean main) {
}
