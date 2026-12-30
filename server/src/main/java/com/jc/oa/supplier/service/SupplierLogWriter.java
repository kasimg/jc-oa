package com.jc.oa.supplier.service;

import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.supplier.entity.SupChangeLogEntity;
import com.jc.oa.supplier.mapper.SupChangeLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 供应商域留痕统一出口 (V9 sup_change_log, append-only)。
 * 文案与契约 §2/侦察清单逐字一致: 创建/重发邀请/状态/逐字段 diff/变更申请已驳回;
 * 操作人 = 会话 nickname (A4, 禁前端传)。空档值 "—"、空附件组 "无" 由调用侧渲染。
 */
@Component
@Transactional
@RequiredArgsConstructor
public class SupplierLogWriter {

    private final SupChangeLogMapper changeLogMapper;

    /** 留痕一行: field=中文 label (或动作名), from/to 为展示串 */
    public void change(long supplierId, String field, String from, String to) {
        SupChangeLogEntity row = new SupChangeLogEntity();
        row.setSupplierId(supplierId);
        row.setFieldKey(field);
        row.setOldValue(from);
        row.setNewValue(to);
        changeLogMapper.insert(row);
    }

    /** 会话操作人显示名 (留痕 who); 提取单源 {@link ActorUtils}, 无会话兜底「系统」 */
    public static String currentName() {
        return ActorUtils.nicknameOrSystem();
    }
}
