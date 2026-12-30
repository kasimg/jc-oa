package com.jc.oa.settle.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.service.NotifyWriteService;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.SettleNotifyConstants;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.mapper.SettleApplyMapper;
import com.jc.oa.settle.mapper.SettleRefMapper;
import com.jc.oa.settle.notify.SettleUrgeNotifyTemplateSource;
import com.jc.oa.settle.notify.SettleUrgeNotifyTemplateSource.UrgeVars;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 结算催办通知入口 (2026-11-07 起真发站内信): 被催人 = 催促看板的一行 (项目负责人显示名 × 结算周期)。
 * 未完成口径与看板 urgeRows 同 —— 仅统计已入链的在途申请 (待商务~待财务, ADR-0022 不计草稿), 已结算/已回退不算。
 * 正文只由这里的变量 + 库内模板组装 ({@link #render}), 预览与实发同函数同输入。
 */
@Component
@RequiredArgsConstructor
public class SettleUrgeNotifier {

    /** 未完成 = 待商务/待供应商/待总经办/待财务 (ADR-0022: 不计草稿; 已结算 5、已回退 6 不算) */
    private static final List<Integer> UNDONE_STATUSES = List.of(
            SettleConstants.APPLY_STATUS_BIZ, SettleConstants.APPLY_STATUS_SUP, SettleConstants.APPLY_STATUS_GM,
            SettleConstants.APPLY_STATUS_FIN);

    private final NotifyWriteService notifyWriteService;
    private final SettleApplyMapper applyMapper;
    private final SettleRefMapper refMapper;

    /** 被催人该结算周期的未完成申请 (按 id 正序, 供应商名的出现顺序因此固定) */
    public List<SettleApplyEntity> undoneOf(String pm, String month) {
        return applyMapper.selectList(Wrappers.<SettleApplyEntity>lambdaQuery()
                .eq(SettleApplyEntity::getInitiatorName, pm)
                .eq(SettleApplyEntity::getPeriod, month)
                .in(SettleApplyEntity::getStatus, UNDONE_STATUSES)
                .orderByAsc(SettleApplyEntity::getId));
    }

    /**
     * 收件人 = 被催人的可用账号: 未完成申请的发起账号 (created_by) 中的启用者;
     * 一个都对不上 (老行没记发起账号 / 账号已停) 才按显示名反查启用账号 (重名全收 —— 与 INITIATOR
     * 受众的昵称回落口径不同, 后者昵称歧义即不发; 本路径的收件人由催办弹窗预览确认后实发)。
     */
    public List<Long> receiversOf(String pm, List<SettleApplyEntity> undone) {
        Map<Long, String> active = new LinkedHashMap<>();
        for (SettleRefMapper.UserNameRef user : refMapper.activeUserNames()) {
            active.put(user.uid(), OaTexts.text(user.uname()));
        }
        Set<Long> ids = new LinkedHashSet<>();
        for (SettleApplyEntity row : undone) {
            if (row.getCreatedBy() != null && active.containsKey(row.getCreatedBy())) {
                ids.add(row.getCreatedBy());
            }
        }
        if (ids.isEmpty()) {
            active.forEach((uid, name) -> {
                if (name.equals(pm)) {
                    ids.add(uid);
                }
            });
        }
        return new ArrayList<>(ids);
    }

    /** 变量集: 催办人 = 当前会话; 未完成张数与涉及供应商 (去重保序) 由未完成申请现算; 说明原样 */
    public UrgeVars varsOf(String month, List<SettleApplyEntity> undone, String note) {
        Set<String> suppliers = new LinkedHashSet<>();
        for (SettleApplyEntity row : undone) {
            if (OaTexts.hasText(row.getSupplierName())) {
                suppliers.add(OaTexts.trim(row.getSupplierName()));
            }
        }
        String names = suppliers.isEmpty() ? SettleNotifyConstants.URGE_SUPPLIER_NONE
                : String.join(SettleNotifyConstants.URGE_SUPPLIER_SEP, suppliers);
        return new UrgeVars(month, SettleSession.currentName(), String.valueOf(undone.size()), names, note);
    }

    /** 组装将要发出的标题与正文 (模板缺失或变量契约失真 → 空) —— 预览与实发都走它 */
    public Optional<NotifyWriteService.Rendered> render(UrgeVars vars) {
        return notifyWriteService.render(SettleUrgeNotifyTemplateSource.URGE, vars);
    }

    /** 实发: 收件人直接交基座 (RECEIVERS 受众), 返回投递行数 (站内信 + 推送) */
    public int send(UrgeVars vars, List<Long> receivers) {
        Map<String, Object> scope = new LinkedHashMap<>();
        scope.put(NotifyConstants.SCOPE_RECEIVER_IDS, receivers);
        return notifyWriteService.send(SettleUrgeNotifyTemplateSource.URGE, vars, scope);
    }
}
