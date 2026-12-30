package com.jc.oa.supplier.dto;

/**
 * 邀约落地页三态探测出参 ({supplierName,account,state: valid|used|expired,activated}; 不吐密码)。
 * activated = 账号已设口令 (sys_user 已有该 s00xx 行) —— 链接语义实为重置密码, 落地页文案跟随 (B0-①)。
 */
public record PortalInviteInfoView(String supplierName, String account, String state,
        boolean activated) {
}
