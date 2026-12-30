package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.mapper.SettleRefMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import com.jc.oa.common.base.OaTexts;

/**
 * 门户 who 业务字段校验 (契约 §2 A4 例外显式化): pass/reject/bill-upload 的 who
 * 是供应商对接人名而非操作人 —— 非空时必须 = 该供应商 main 联系人名, 否则 STL-0005;
 * 缺省回落会话昵称 (主站动作不送 who)。悬空档案/无 main 联系人从宽放行 (§5-C4 降级)。
 */
@Component
@RequiredArgsConstructor
public class SettleWhoGuard {

    private final SettleRefMapper refMapper;

    /** 校验并落留痕的操作人名: who 空 → 会话昵称; 非空 → main 联系人比对 (悬空从宽) */
    public String checked(String who, Long supplierId) {
        String raw = who == null ? EMPTY : OaTexts.trim(who);
        if (raw.isEmpty()) {
            return SettleSession.currentName();
        }
        String main = refMapper.mainContactName(supplierId);
        if (main != null && !main.equals(raw)) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        return raw;
    }
}
