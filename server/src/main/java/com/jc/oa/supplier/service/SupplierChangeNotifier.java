package com.jc.oa.supplier.service;

import com.jc.oa.supplier.SupplierConstants;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.service.NotifyWriteService;
import com.jc.oa.supplier.entity.SupSupplierEntity;
import com.jc.oa.supplier.mapper.SupProjectRefMapper;
import com.jc.oa.supplier.mapper.SupplierAccountRefMapper;
import com.jc.oa.supplier.notify.SupplierNotifyTemplateSource;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.supplier.mapping.SupplierMapping;

/**
 * 供应商信息变更 → 商务侧定向通知 (/ 甲方口头①「必须进供应商主页看信息变更页签后的数字, 太不明显」)。
 *
 * <p>投递口径: 收件人 = 商务总监 (seed auth.sql role 7 {@code bdirector}) 的启用账号,
 * 经 NotifyWriteService 基座投递 (V190 收编, 文案在库可改; 原借用 approval_todo /
 * 硬编码「公告」两个 msg_type 退役)。甲方点名的正是这一角色;
 * 「按项目的商务负责人投」要等 把 {@code prj_project.biz_owners} 落列 (现在库里没有这一列,
 * 只有前端数组), 届时在本类里把收件人换成项目商务负责人去重、查不到人再回落到本口径。</p>
 *
 * <p>不阻断纪律: 查不到商务总监账号 → 回 0 不抛 —— 变更单已经落库, 因为「没收到通知」
 * 把供应商的提交整个回滚掉是最糟的失败形状; 只留一行 warn 供运维发现角色被停用。</p>
 *
 * <p>会签/联签不做 (甲方需求线裁定: 不造「部分确认」中间态) —— 消息只负责「让对的人看见」,
 * 「谁能确认」仍是 change-review 的 {@code supplier.edit} 权限点说了算。</p>
 *
 * <p>审批方向的反向投递见 {@link #notifyReviewed} (/ SRC SupplierDetail.vue req 支):
 * confirm/reject 都要发给供应商门户账号, 供应商不主动点开「信息变更」页签就不知道自己被驳了。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SupplierChangeNotifier {

    /** 收件角色 role_key (seed 改名后口径; V4 预置的旧 key business-director 由 db/seed/auth.sql 收敛) */
    static final String BIZ_DIRECTOR_ROLE = SupplierConstants.BIZ_DIRECTOR_ROLE;

    /** 正文里最多列几个项目名 (超出的收成「等 N 个项目」, 免得长档案把浮层一行撑成一段) */
    private static final int PROJECT_MAX = 5;

    /** 空壳档 (新邀约未上项目) 的项目段文案: 甲方要的是「别让人以为漏了项目」, 不是留白 */
    private static final String NO_PROJECT_TEXT = SupplierConstants.NOTIFY_NO_PROJECT;

    private final SupProjectRefMapper projectRefMapper;
    private final SupplierAccountRefMapper accountRefMapper;
    private final NotifyWriteService notifyWriteService;

    /**
     * 变更单落库后投递 (与 submit 同一事务)。
     *
     * @param supplier 提交变更的供应商主档
     * @param reqCode 变更单号 (SR+8 位 base36)
     * @param fields 本次改动的字段集 (正文报数用)
     * @return 实际投递人数; 0 = 没有启用的商务总监账号
     */
    public int notify(SupSupplierEntity supplier, String reqCode, List<SupplierField> fields) {
        List<Long> receivers = bizDirectorIds();
        if (receivers.isEmpty()) {
            log.warn(SupplierConstants.WARN_NO_BIZ_DIRECTOR,
                    BIZ_DIRECTOR_ROLE, reqCode);
            return 0;
        }
        return notifyWriteService.send(SupplierNotifyTemplateSource.SUBMIT,
                new SupplierNotifyTemplateSource.SubmitVars(supplier.getName(), reqCode,
                        String.valueOf(fields.size()), projectsText(supplier.getId()),
                        SupplierMapping.code(supplier.getId())),
                scopeOf(receivers));
    }

    /**
     * 审批结果 → 供应商门户定向通知 (/ SRC SupplierDetail.vue:287-289 req 支):
     * confirm/reject 两条支路都发, 收件人 = 该档全部启用门户账号, 驳回正文带原因 ——
     * SRC 两枚文案逐字: 标题「信息变更已生效 / 信息变更被驳回」、
     * 正文「{单号}：主档已更新 / {单号}：{原因}」。
     *
     * <p>收件人口径: 本仓门户账号 = sys_user.username = s00xx (user_type=1, 一档一号,
     * {@code SupplierPortalService.upsertPortalAccount}); 「全部启用门户账号」在本模型下
     * 按编号精确定位再过 status=0, 停用账号不收 (与 {@link #bizDirectorIds} 同纪律)。</p>
     *
     * <p>不阻断纪律同 submit 方向: 查不到门户账号 → 回 0 不抛 —— 审批动作本身已落库,
     * 「没收到通知」不能让 confirm/reject 跟着回滚; 只留一行 warn 供运维发现。</p>
     *
     * @param supplier 被审批的供应商主档
     * @param reqCode 变更单号 (SR+8 位 base36, 即 SRC 正文里的 t.id)
     * @param confirm true=商务确认生效, false=驳回
     * @param reason 驳回原因 (confirm 分支不消费)
     * @return 实际投递人数; 0 = 该档没有启用的门户账号
     */
    public int notifyReviewed(SupSupplierEntity supplier, String reqCode, boolean confirm, String reason) {
        List<Long> receivers = portalAccountIds(supplier.getId());
        if (receivers.isEmpty()) {
            log.warn(SupplierConstants.WARN_NO_PORTAL,
                    SupplierMapping.code(supplier.getId()), reqCode);
            return 0;
        }
        return notifyWriteService.send(confirm ? SupplierNotifyTemplateSource.APPROVED
                        : SupplierNotifyTemplateSource.REJECTED,
                new SupplierNotifyTemplateSource.ReviewVars(reqCode, OaTexts.text(reason),
                        SupplierMapping.code(supplier.getId())),
                scopeOf(receivers));
    }

    /** RECEIVERS 受众: 收件人由本类现算 (商务总监角色 / 该档门户账号) */
    private Map<String, Object> scopeOf(List<Long> receivers) {
        return Map.of(NotifyConstants.SCOPE_RECEIVER_IDS, receivers);
    }

    /** 该档全部启用门户账号 id (s00xx 精确匹配 + user_type=1 供应商 + status=0 启用, 按 id 升序;
     *  投影在 {@link SupplierAccountRefMapper#portalAccountIds}) */
    private List<Long> portalAccountIds(long supplierId) {
        return accountRefMapper.portalAccountIds(SupplierMapping.account(supplierId));
    }

    /** 商务总监启用账号 id (按 id 升序, 让集成测试断言有稳定顺序; 三跳投影在
     *  {@link SupplierAccountRefMapper#activeRoleUserIds}) */
    private List<Long> bizDirectorIds() {
        return accountRefMapper.activeRoleUserIds(BIZ_DIRECTOR_ROLE);
    }

    /**
     * 该供应商参与的项目名 (计价条目 supplier_id 反查 —— 本仓「项目挂了哪家供应商」的事实载体
     * 是 prj_pricing, 没有 prj_project.parties 列)。无项目 = 新邀约待完善档, 正文如实说。
     */
    private String projectsText(Long supplierId) {
        List<String> names = supplierId == null ? List.of() : projectNames(supplierId);
        if (names.isEmpty()) {
            return NO_PROJECT_TEXT;
        }
        if (names.size() <= PROJECT_MAX) {
            return String.join(SupplierConstants.SEP_DUNHAO, names);
        }
        return String.format(SupplierConstants.NOTIFY_PROJECTS_MORE_FMT,
                String.join(SupplierConstants.SEP_DUNHAO, names.subList(0, PROJECT_MAX)), names.size());
    }

    private List<String> projectNames(long supplierId) {
        return projectRefMapper.projectsOfSupplier(supplierId).stream()
                .map(SupProjectRefMapper.PrjRef::name).toList();
    }
}
