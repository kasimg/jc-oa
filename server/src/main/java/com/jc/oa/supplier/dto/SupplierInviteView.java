package com.jc.oa.supplier.dto;

/** 邀约信息出参 ({id,url,token,expiresAt,account}; invite/resend 共用, 非供应商行不接 echo)。 */
public record SupplierInviteView(String id, String url, String token, String expiresAt,
        String account) {
}
