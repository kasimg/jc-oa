package com.jc.oa.supplier.dto;

/** 激活入驻出参 ({supplierName,account}; 激活即建会话, 资料走 change_req 商务确认)。 */
public record PortalActivateView(String supplierName, String account) {
}
