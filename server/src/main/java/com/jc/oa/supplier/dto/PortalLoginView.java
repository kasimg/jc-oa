package com.jc.oa.supplier.dto;

/** 门户登录出参 ({user,name,sid,mustChangePassword}; user=s00xx, sid=S-00xx 档案编号)。
 *  mustChangePassword 实值下发 (F7/T-915): true=管理员重置过, 门户须先改密 (全局 filter 拦业务接口)。 */
public record PortalLoginView(String user, String name, String sid, boolean mustChangePassword) {
}
