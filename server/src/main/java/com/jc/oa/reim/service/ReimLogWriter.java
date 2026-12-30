package com.jc.oa.reim.service;

import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.reim.entity.ReimLogEntity;
import com.jc.oa.reim.mapper.ReimLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.reim.enums.ReimLogAction;

/**
 * 报销域留痕统一出口 (V18 reim_log, append-only)。
 * 写入方 = 引擎回写 handler (APPROVAL/APPROVAL_REJECT) 与 AP 打款 (PAY);
 * 发起/财务/总经办/驳回/重提各文案随写端点退役, 码值保留作 V18 列值域 (历史行直读)。
 * 操作人 = 会话 nickname (A4, 禁前端传), 无会话兜底「系统」保 NOT NULL。
 */
@Component
@Transactional
@RequiredArgsConstructor
public class ReimLogWriter {

    /** 动作码+文案配对单源见 {@link ReimLogAction} (V18 列注释值域)
     */

    private final ReimLogMapper logMapper;

    /** 留痕一行 (模板文案): 码与文案由动作枚举配对给出, args 填动态段; who/createdAt 由本组件与填充器落 */
    public void add(long reimId, ReimLogAction action, Object... args) {
        addRaw(reimId, action, action.format(args));
    }

    /** 留痕一行 (计算文案): detail 调用点现算, action 只出码 */
    public void addRaw(long reimId, ReimLogAction action, String detail) {
        ReimLogEntity row = new ReimLogEntity();
        row.setReimId(reimId);
        row.setAction(action.code());
        row.setDetail(detail);
        row.setOperatorName(currentName());
        logMapper.insert(row);
    }

    /** 会话操作人显示名 (留痕 who); 提取单源 {@link ActorUtils}, 无会话兜底「系统」 */
    public static String currentName() {
        return ActorUtils.nicknameOrSystem();
    }

    /** 会话用户 id (launch 落 user_id; 无会话 null → 上层兜底) */
    public static Long currentId() {
        return ActorUtils.idOrNull();
    }
}
