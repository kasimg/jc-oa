package com.jc.oa.settle.service;

import com.jc.oa.settle.SettleConstants;
import com.jc.oa.common.web.DupKeyGuard;
import com.jc.oa.msg.service.NotifyWriteService;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.dto.SettleUrgeRequest;
import com.jc.oa.settle.dto.SettleUrgeResultView;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleUrgeLogEntity;
import com.jc.oa.settle.mapper.SettleUrgeLogMapper;
import com.jc.oa.settle.notify.SettleUrgeNotifyTemplateSource.UrgeVars;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static com.jc.oa.common.base.OaTexts.trim;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.settle.mapping.SettleMapping;
import com.jc.oa.settle.factory.SettleFactory;

/**
 * 催促看板动作面 (契约 §2 /urge-pm, urgePm): 给被催项目负责人发站内信 (路由另挂 App 推送) + settle_urge_log 留痕。
 *
 * 正文单源 (2026-11-07): 服务端按库内模板 (settle_urge) 与本次现算变量组装, 前端只提供「催办说明」这一个变量,
 * 从不发前端传来的正文; preview=true 走同一 {@link #compose} 只组装不发, 弹窗预览因此与实发一字不差,
 * 实发时再拿弹窗带回的预览原文逐字对账 (STL-0031)。渠道恒落站内消息 (企业微信/邮件拍板不做, STL-0028 拒)。
 */
@Service
@RequiredArgsConstructor
public class SettleUrgeService {

    private final SettleUrgeLogMapper urgeMapper;
    private final SettleQueryService queryService;
    private final SettleFactory factory;
    private final SettleUrgeValidator validator;
    private final SettleUrgeNotifier notifier;

    /** 一次催办的组装结果: 变量集 + 收件账号 + 将发出的标题正文 (预览与实发同一份) */
    private record Composed(UrgeVars vars, List<Long> receivers, NotifyWriteService.Rendered message) {
    }

    /** /urge-pm preview=true: 只组装不发送不留痕 (弹窗预览) */
    @Transactional(readOnly = true)
    public SettleUrgeResultView preview(SettleUrgeRequest req) {
        Composed composed = compose(req);
        return new SettleUrgeResultView(composed.message().title(), composed.message().body(), null);
    }

    /** /urge-pm: 预览对账 → 留痕 → 发信; 一条都没投出去 STL-0030 整单回滚 */
    @Transactional
    public SettleUrgeResultView urgePm(SettleUrgeRequest req) {
        Composed composed = compose(req);
        validator.checkExpected(req, composed.message().title(), composed.message().body());
        SettleUrgeLogEntity row = factory.urge(SettleMapping.nextUrgeCode(urgeMapper), trim(req.month()), trim(req.pm()),
                OaJsonb.write(List.of(SettleConstants.URGE_CHANNEL_INAPP)), trim(req.note()));
        DupKeyGuard.guard(() -> urgeMapper.insert(row), SettleErrorCode.DUP_UKS);
        validator.checkSent(notifier.send(composed.vars(), composed.receivers()));
        return new SettleUrgeResultView(composed.message().title(), composed.message().body(),
                queryService.urgeRowOf(row.getId()));
    }

    /** 组装 (预览与实发共用): 入参闸 → 未完成申请与收件账号 → 对象闸 → 变量 → 库内模板渲染 */
    private Composed compose(SettleUrgeRequest req) {
        validator.checkUrge(req);
        String pm = trim(req.pm());
        String month = trim(req.month());
        List<SettleApplyEntity> undone = notifier.undoneOf(pm, month);
        List<Long> receivers = notifier.receiversOf(pm, undone);
        validator.checkTarget(pm, month, undone.size(), receivers.size());
        UrgeVars vars = notifier.varsOf(month, undone, trim(req.note()));
        NotifyWriteService.Rendered message = notifier.render(vars)
                .orElseThrow(() -> SettleErrorCode.URGE_UNDELIVERABLE.of(SettleConstants.URGE_NO_ROUTE));
        return new Composed(vars, receivers, message);
    }
}
