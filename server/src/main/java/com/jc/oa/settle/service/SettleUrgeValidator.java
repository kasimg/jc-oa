package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaTexts.trim;

import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.dto.SettleUrgeRequest;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 催办闸 (红线 I 节 24: 多行规则判断外置), 预览与实发同序同判:
 * 入参 (pm/month 必填、说明不超列宽 STL-0005; 渠道只认站内消息 STL-0028) →
 * 对象 (当月无未完成申请 STL-0029; 找不到被催人可用账号 STL-0030) →
 * 预览对账 (弹窗带回的预览原文与服务端组装结果不一致 STL-0031) → 投递 (一条都没投出去 STL-0030)。
 */
@Component
public class SettleUrgeValidator {

    /** settle_urge_log.note 列宽 VARCHAR(500) */
    private static final int NOTE_MAX = 500;

    /** /urge-pm 入参闸, 闸序 = 必填 → 列宽 → 渠道 (空白项不算渠道, 照旧忽略) */
    public void checkUrge(SettleUrgeRequest req) {
        if (trim(req.month()).isEmpty() || trim(req.pm()).isEmpty() || trim(req.note()).length() > NOTE_MAX) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        for (String raw : req.channels() == null ? List.<String>of() : req.channels()) {
            String name = trim(raw);
            if (!name.isEmpty() && !SettleConstants.URGE_CHANNEL_INAPP.equals(name)) {
                throw SettleErrorCode.URGE_CHANNEL_UNSUPPORTED.of(name);
            }
        }
    }

    /** 催办对象闸: 没东西可催 / 消息投递不到任何人, 都不落「已催」留痕 */
    public void checkTarget(String pm, String month, int undoneCount, int receiverCount) {
        if (undoneCount == 0) {
            throw SettleErrorCode.URGE_NOTHING_UNDONE.of(pm, month);
        }
        if (receiverCount == 0) {
            throw SettleErrorCode.URGE_UNDELIVERABLE.of(String.format(SettleConstants.FMT_URGE_NO_ACCOUNT, pm));
        }
    }

    /** 预览对账: 带了 expectTitle/expectBody 就与本次组装结果逐字比对 (不 trim), 有变即拒 —— 发出去的必是弹窗看过的 */
    public void checkExpected(SettleUrgeRequest req, String title, String body) {
        boolean titleChanged = req.expectTitle() != null && !req.expectTitle().equals(title);
        boolean bodyChanged = req.expectBody() != null && !req.expectBody().equals(body);
        if (titleChanged || bodyChanged) {
            throw SettleErrorCode.URGE_PREVIEW_STALE.of();
        }
    }

    /** 投递闸: 路由被停用等配置问题导致一条都没投出去, 整单回滚不留痕 */
    public void checkSent(int sent) {
        if (sent == 0) {
            throw SettleErrorCode.URGE_UNDELIVERABLE.of(SettleConstants.URGE_NO_ROUTE);
        }
    }
}
