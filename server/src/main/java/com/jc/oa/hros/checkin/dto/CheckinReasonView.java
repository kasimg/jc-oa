package com.jc.oa.hros.checkin.dto;

/**
 * 判定原因视图 (code = 落库码, text = 当前词面; 前端按列表逐条展示, 不拼接)。
 */
public record CheckinReasonView(String code, String text) {
}
