package com.jc.oa.settle.service;

import com.jc.oa.common.security.ActorUtils;
import org.springframework.stereotype.Component;

/**
 * settle 域会话工具 (ArLogWriter 同款) —— 操作人 = 会话 nickname (A4),
 * 门户动作的 who 是业务字段 (供应商 main 联系人), 与本工具互补不互斥;
 * 无会话兜底「系统」保留痕 NOT NULL。
 */
@Component
public class SettleSession {

    /** 会话操作人显示名 (留痕 who 缺省); 提取单源 {@link ActorUtils}, 无会话兜底「系统」 */
    public static String currentName() {
        return ActorUtils.nicknameOrSystem();
    }

    /** 会话用户 id (prj_change_log.created_by 跨域留痕用; 无会话 null → SQL 落空) */
    public static Long currentId() {
        return ActorUtils.idOrNull();
    }
}
