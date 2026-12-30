package com.jc.oa.asset.service;

import static com.jc.oa.common.base.OaTexts.text;
import static com.jc.oa.common.base.OaTexts.hasText;

import com.jc.oa.asset.AssetConstants;
import com.jc.oa.asset.AssetErrorCode;
import com.jc.oa.asset.dto.AssetIssueRequest;
import com.jc.oa.asset.dto.AssetRepairCloseRequest;
import com.jc.oa.asset.dto.AssetWholeView;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.jc.oa.asset.entity.AssetLogEntity;
import com.jc.oa.asset.entity.AssetRepairEntity;
import com.jc.oa.asset.entity.AssetItemEntity;
import com.jc.oa.asset.enums.AssetKindEnum;
import com.jc.oa.asset.factory.AssetFactory;
import com.jc.oa.asset.mapper.AssetLogMapper;
import com.jc.oa.asset.mapper.AssetItemMapper;
import com.jc.oa.asset.mapper.AssetRepairMapper;
import com.jc.oa.asset.mapping.AssetMapping;
import com.jc.oa.asset.util.AssetHolderUtils;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.security.LoginPrincipal;
import com.jc.oa.common.security.SecuritySessionService;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 资产手工流转登记写服务 (2026-10-22 自 {@link AssetWriteService} 拆出, 类 ≤300 行):
 * 手工流转「分配」方向正规化复活 + 受限登记修复两动作 —— 均为「受限手工直写入口」族:
 * 权限独立闸 (@RequiresPoint 单点) + 同事务落流转 + 面向既定状态机单一方向。
 * 常规流转登记一律走申请单钩子落账 (2026-10-20 收口), 本类是收口拍板「要用再立」的两个兑现口。
 */
@Service
@RequiredArgsConstructor
public class AssetFlowWriteService {

    private final AssetItemMapper itemMapper;
    private final AssetLogMapper logMapper;
    private final AssetRepairMapper repairMapper;
    private final AssetQueryService query;
    private final SecuritySessionService sessionService;
    private final AssetFactory factory;
    private final AssetScopeValidator scopeValidator;

    /** 受限登记修复 (2026-10-20 手工流转收口: /api/asset/flow 退役后维修闭环唯一手工入口): 「维修中」才可修
     *  (其余 AST-0026 指名拒), 同事务落 kind=5 修复一行 + 在修维修记录置已完成 (closeRepairs, AB2);
     *  who/operator = 当前会话人 (登记人即经手人), at = 登记时刻 (无业务日期入参), dueOn/srcInst 恒空 (不经申请单) */
    @Transactional
    public AssetWholeView repairClose(AssetRepairCloseRequest req) {
        AssetItemEntity row = requireLive(req.assetCode());
        scopeValidator.checkVisible(text(row.getOrg())); // 数据范围覆盖闸 (越范围 AST-0036)
        String status = AssetMapping.statusOf(
                query.logsByAsset().getOrDefault(text(row.getCode()), List.of()));
        if (!AssetKindEnum.FIXED.allowedFrom(status)) {
            throw AssetErrorCode.REPAIR_CLOSE_STATE.of(status);
        }
        String who = operator();
        logMapper.insert(factory.log(row.getCode(), AssetKindEnum.FIXED.code(), who,
                OaTexts.trim(req.note()), who, OaTime.now(), null, null));
        closeRepairs(row.getCode(), OaTime.today());
        return wholeKey();
    }

    /** 闲置资产手动分配 (2026-10-22 手工流转「分配」方向正规化复活): 领用语义直写 ——
     *  「闲置」才可分 (与申请单领用钩子同判据 ISSUE.allowedFrom, 两路状态机不打架) 且不在借
     *  (loanOf 现算, 东西物理在借用人手里分不了, 先归还再分); 同事务落 kind=1 领用一行,
     *  dueOn 恒空 = 长期配发 (落了日期会被 loanOf 现算成租借在外), srcInst 恒空 (不经申请单);
     *  who = 手填使用人 (与导入「当前持有人」同轨不匹配 sys_user; 经 AssetHolderUtils 归一 ——
     *  「公共」哨兵落常量, 公共设备分配与真人同路), created_at = 领用日期当日零点
     *  (业务日期语义, 空落今天) */
    @Transactional
    public AssetWholeView issue(AssetIssueRequest req) {
        AssetItemEntity row = requireLive(req.assetCode());
        scopeValidator.checkVisible(text(row.getOrg())); // 数据范围覆盖闸 (越范围 AST-0036)
        List<AssetLogEntity> logs = query.logsByAsset().getOrDefault(text(row.getCode()), List.of());
        String status = AssetMapping.statusOf(logs);
        if (!AssetKindEnum.ISSUE.allowedFrom(status)) {
            throw AssetErrorCode.ISSUE_STATE.of(status);
        }
        AssetLogEntity loan = AssetMapping.loanOf(logs);
        if (loan != null) {
            throw AssetErrorCode.ISSUE_ON_LOAN.of(
                    loan.getDueOn() == null ? OaConstants.EMPTY : loan.getDueOn().toString());
        }
        String who = AssetHolderUtils.normalize(req.who());
        if (who.isEmpty()) {
            throw AssetErrorCode.ISSUE_WHO_EMPTY.of();
        }
        if (who.length() > AssetConstants.HOLDER_MAX) {
            throw AssetErrorCode.ISSUE_WHO_TOO_LONG.of(who);
        }
        LocalDate issueOn = OaTime.parseDate(req.issueOn());
        if (issueOn == null && hasText(req.issueOn())) {
            throw AssetErrorCode.ISSUE_DATE_BAD.of(OaTexts.trim(req.issueOn()));
        }
        logMapper.insert(factory.log(row.getCode(), AssetKindEnum.ISSUE.code(), who,
                OaTexts.trim(req.note()), operator(),
                (issueOn == null ? OaTime.today() : issueOn).atStartOfDay(), null, null));
        return wholeKey();
    }

    /** 维修完成闭环 (批次8 裁决①, AB2): 登记「修复」同事务把该资产全部在修维修记录置已完成+完成日=登记日;
     *  无在修记录静默幂等。维修记录唯一写入口 = AB6 维修申请单钩子落账, 本处是全仓唯一回写点 (消费方 = repairClose) */
    private void closeRepairs(String assetCode, LocalDate doneOn) {
        repairMapper.update(null, new LambdaUpdateWrapper<AssetRepairEntity>()
                .eq(AssetRepairEntity::getAssetCode, assetCode)
                .eq(AssetRepairEntity::getState, AssetConstants.REPAIR_STATE_OPEN)
                .set(AssetRepairEntity::getState, AssetConstants.REPAIR_STATE_DONE)
                .set(AssetRepairEntity::getDoneOn, doneOn));
    }

    /** 编号定位 live 行, 定位不到折 AST-0006 (repairClose/issue 两动作共用) */
    private AssetItemEntity requireLive(String code) {
        return AssetErrorCode.NOT_FOUND.require(query.liveByCode(code));
    }

    /** 「写后整键」两段 (repairClose/issue 返回它; save/remove/saveWarn 同形在 AssetWriteService) */
    private AssetWholeView wholeKey() {
        return new AssetWholeView(query.itemViews(), query.logViews());
    }

    /** 操作人显示名 (会话 nickname, 无会话兜底「系统」保 NOT NULL; CoAcctWriteService 同款口径) */
    private String operator() {
        LoginPrincipal principal = sessionService.current();
        return principal == null ? OaConstants.SYSTEM_NAME : text(principal.nickname());
    }
}
