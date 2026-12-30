package com.jc.oa.wecom.dto;

import java.util.List;

/**
 * 客户群列表回包壳 (groupchat/list + groupchat/get): groups 逐群 chatId/name/owner/status。
 *
 * <p>owner = 群主企微 userid, 可直接作为 /api/wecom/broadcast 的 sender; 群名/群主变更受 300s
 * 内存缓存影响; chatId/status 取列表项, name/owner 取详情, 缺字段落空串/0。</p>
 */
public record WecomGroupListResult(List<Group> groups) {

    /** 单群信息 (status 0 正常 / 1 跟进人离职 / 2 离职继承中 / 3 离职继承完成) */
    public record Group(String chatId, String name, String owner, int status) {
    }
}