package com.jc.oa.wecom.dto;

import java.util.List;

/**
 * 回查群发执行结果回包壳 (get_group_msg_result 透传): detailList = 逐群主执行行。
 * status 0 = 群主未发送 / 1 = 已发送 (已发才真进群); failReason 为上游失败原因原文 (无则空串)。
 */
public record WecomGroupMsgResult(List<Detail> detailList) {

    /** 上游 detail_list 元素 (语义不改名不裁剪) */
    public record Detail(String userid, int status, String failReason) {
    }
}