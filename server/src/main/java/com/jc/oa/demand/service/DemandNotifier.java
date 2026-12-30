package com.jc.oa.demand.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.security.LoginPrincipal;
import com.jc.oa.demand.entity.DemandMainEntity;
import com.jc.oa.demand.factory.DemandFactory;
import com.jc.oa.demand.notify.DemandNotifyTemplateSource;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.service.NotifyWriteService;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 需求管理发信单点: 八事件各一枚模板, 收件人一律现算 (不走角色/权限点解析)。
 *
 * <p>受众 = 事件对侧: 提交/代录/改派 → 受理人(新受理人); 受理/驳回/完成 → 提交人;
 * 验收通过/退回 → 受理人; 强制完成 → 提交人 (verified 模板 submitter 位填操作人,
 * 正文语义为「已验收通过」; 强制完成不代填评价); 新留言 → 对方; 撤回不通知。
 * 渠道与跳转由库里的路由决定 (V274: 八枚 site, 深链 {@code /demand/{demandId}})。</p>
 */
@Component
@RequiredArgsConstructor
public class DemandNotifier {

    private final NotifyWriteService notify;

    /** 提交/代录: 受理人收「新需求」 */
    public void submitted(DemandMainEntity demand) {
        notify.send(DemandNotifyTemplateSource.SUBMITTED, new DemandNotifyTemplateSource.SubmittedVars(
                        demand.getId(), OaTexts.text(demand.getCode()), OaTexts.text(demand.getTitle()),
                        OaTexts.text(demand.getSubmitterName())),
                receivers(demand.getHandlerUserId()));
    }

    /** 受理: 提交人收「已受理」 */
    public void accepted(DemandMainEntity demand) {
        notify.send(DemandNotifyTemplateSource.ACCEPTED, new DemandNotifyTemplateSource.HandledVars(
                        demand.getId(), OaTexts.text(demand.getCode()), OaTexts.text(demand.getTitle()),
                        OaTexts.text(demand.getHandlerName())),
                receivers(demand.getSubmitterUserId()));
    }

    /** 驳回: 提交人收「已驳回」(reason 必填) */
    public void rejected(DemandMainEntity demand, String reason) {
        notify.send(DemandNotifyTemplateSource.REJECTED, new DemandNotifyTemplateSource.RejectedVars(
                        demand.getId(), OaTexts.text(demand.getCode()), OaTexts.text(demand.getTitle()),
                        OaTexts.text(demand.getHandlerName()), reason),
                receivers(demand.getSubmitterUserId()));
    }

    /** 完成: 提交人收「待验收」 */
    public void finished(DemandMainEntity demand) {
        notify.send(DemandNotifyTemplateSource.FINISHED, new DemandNotifyTemplateSource.HandledVars(
                        demand.getId(), OaTexts.text(demand.getCode()), OaTexts.text(demand.getTitle()),
                        OaTexts.text(demand.getHandlerName())),
                receivers(demand.getSubmitterUserId()));
    }

    /** 验收通过: 受理人收「已验收」(submitter 位 = 提交人) */
    public void verified(DemandMainEntity demand) {
        notify.send(DemandNotifyTemplateSource.VERIFIED, new DemandNotifyTemplateSource.VerifiedVars(
                        demand.getId(), OaTexts.text(demand.getCode()), OaTexts.text(demand.getTitle()),
                        OaTexts.text(demand.getSubmitterName())),
                receivers(demand.getHandlerUserId()));
    }

    /** 强制完成: 提交人收「已验收」(操作人位 = admin; 无人代填评价) */
    public void forced(DemandMainEntity demand, String operatorName) {
        notify.send(DemandNotifyTemplateSource.VERIFIED, new DemandNotifyTemplateSource.VerifiedVars(
                        demand.getId(), OaTexts.text(demand.getCode()), OaTexts.text(demand.getTitle()),
                        operatorName),
                receivers(demand.getSubmitterUserId()));
    }

    /** 退回: 受理人收「被退回」(reason 必填) */
    public void returned(DemandMainEntity demand, String reason) {
        notify.send(DemandNotifyTemplateSource.RETURNED, new DemandNotifyTemplateSource.ReturnedVars(
                        demand.getId(), OaTexts.text(demand.getCode()), OaTexts.text(demand.getTitle()),
                        OaTexts.text(demand.getSubmitterName()), reason),
                receivers(demand.getHandlerUserId()));
    }

    /** 改派: 新受理人收「已改派」(submitter 位 = 提交人) */
    public void reassigned(DemandMainEntity demand) {
        notify.send(DemandNotifyTemplateSource.REASSIGNED, new DemandNotifyTemplateSource.SubmittedVars(
                        demand.getId(), OaTexts.text(demand.getCode()), OaTexts.text(demand.getTitle()),
                        OaTexts.text(demand.getSubmitterName())),
                receivers(demand.getHandlerUserId()));
    }

    /** 新留言: 对方收「新留言」(提交人留言 → 受理人, 反之亦然; 同一人自留静默) */
    public void commented(DemandMainEntity demand, LoginPrincipal actor) {
        Long other = Objects.equals(actor.userId(), demand.getSubmitterUserId())
                ? demand.getHandlerUserId() : demand.getSubmitterUserId();
        notify.send(DemandNotifyTemplateSource.COMMENTED, new DemandNotifyTemplateSource.CommentedVars(
                        demand.getId(), OaTexts.text(demand.getCode()), OaTexts.text(demand.getTitle()),
                        DemandFactory.nameOf(actor)),
                receivers(other));
    }

    private Map<String, Object> receivers(Long userId) {
        return Map.of(NotifyConstants.SCOPE_RECEIVER_IDS,
                userId == null ? List.of() : List.of(userId));
    }
}