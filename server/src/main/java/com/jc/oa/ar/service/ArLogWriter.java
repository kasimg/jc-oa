package com.jc.oa.ar.service;

import com.jc.oa.ar.entity.FinArLogEntity;
import com.jc.oa.ar.mapper.FinArLogMapper;
import com.jc.oa.common.security.ActorUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.ar.enums.ArLogAction;

/**
 * AR 域留痕统一出口 (V16 fin_ar_log, append-only)。
 * 文案与契约 §2 act 逐字 (开票并生成待收款/确认收款到账/记录催收 · {way}/…);
 * 操作人 = 会话 nickname (A4, 禁前端传), 无会话兜底「系统」保 NOT NULL。
 */
@Component
@Transactional
@RequiredArgsConstructor
public class ArLogWriter {

    /** 动作码+文案配对单源见 {@link ArLogAction} (V16 列注释值域 + DUNNING; VARCHAR(50) 无 CHECK) */

    private final FinArLogMapper logMapper;

    /** 留痕一行 (模板文案): 码与文案由动作枚举配对给出, args 填动态段; who/createdAt 由本组件与填充器落 */
    public void add(long receivableId, ArLogAction action, Object... args) {
        addRaw(receivableId, action, action.format(args));
    }

    /** 留痕一行 (计算文案): detail 调用点现算, action 只出码 */
    public void addRaw(long receivableId, ArLogAction action, String detail) {
        FinArLogEntity row = new FinArLogEntity();
        row.setReceivableId(receivableId);
        row.setAction(action.code());
        row.setDetail(detail);
        row.setOperatorName(currentName());
        logMapper.insert(row);
    }

    /** 会话操作人显示名 (留痕 who); 提取单源 {@link ActorUtils}, 无会话兜底「系统」 */
    public static String currentName() {
        return ActorUtils.nicknameOrSystem();
    }

    /** 会话用户 id (prj_change_log.created_by 跨域留痕用; 无会话 null → 上层兜底) */
    public static Long currentId() {
        return ActorUtils.idOrNull();
    }
}
