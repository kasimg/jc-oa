package com.jc.oa.fin.service;

import com.jc.oa.fin.FinConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.fin.FinErrorCode;
import com.jc.oa.fin.dto.FinFlowRowView;
import com.jc.oa.fin.dto.WriteOffRequest;
import com.jc.oa.fin.entity.BankFlowMatchEntity;
import com.jc.oa.fin.entity.BankFlowEntity;
import com.jc.oa.fin.mapper.BankFlowMapper;
import com.jc.oa.fin.mapper.BankFlowMatchMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.jc.oa.fin.mapping.FinMapping.idOfCode;
import static com.jc.oa.common.base.OaTexts.hasText;
import static com.jc.oa.common.base.OaTexts.trim;
import com.jc.oa.fin.factory.BankFactory;

/**
 * 流水核销写服务 (E4 + , 契约 fin.md §2) —— /bank 页「支出核销」确认动作: 给一笔待核销流水
 * 挂一条 live 核销关系 (V19 bank_flow_match), 流水行的 state/writeOffTo/proj 全部由读侧现算,
 * 故这里既不改流水也不新增流水。
 *
 * <p>候选由前端现算 (结算链: 对方户名→供应商→待付款结算单; 报销链: 户名+金额+日期窗),
 * 服务端只认「这笔流水挂上这张单据」这个事实: 流水须真实存在、最多一条活关系
 * (uk_bank_flow_match_live, 应用层先拦成 FIN-0007 而非裸 23505)。
 * 起加「无单据核销」kind (前端 confirmWriteOffNoDoc 强制表态): doc_code 出空 → 读侧
 * writeOffTo '', 手工指定项目才有 alloc (金额取流水额)、空挂即「非项目支出」语义 (V19 mode
 * 兜底·非项目支出); 已剔除 (excluded≠0) 的流水两 kind 一律拒 FIN-0008 (剔除与核销互斥)。
 * 解除核销 (voided=true 留痕) 在前端无入口, 本单元不做端点。</p>
 */
@Service
@RequiredArgsConstructor
public class BankMatchWriteService {

    private final BankFlowMapper flowMapper;
    private final BankFlowMatchMapper matchMapper;
    private final FinQueryService queryService;
    private final BankFactory factory;

    /** 核销确认: kind 决定 V19 kind 数值与 mode 文案, 返回写后回读的流水行 (与 bankFlows 读键同形) */
    @Transactional
    public FinFlowRowView writeOff(WriteOffRequest req) {
        BankFlowEntity flow = loadFlow(req.flowId());
        long flowId = flow.getId();
        if (hasLiveMatch(flowId)) {
            throw FinErrorCode.FLOW_MATCHED.of();
        }
        if (flow.getExcluded() != null && flow.getExcluded() != 0) {
            throw FinErrorCode.FLOW_EXCLUDED.of();
        }
        String kind = trim(req.kind());
        boolean noDoc = FinConstants.KIND_NO_DOC.equals(kind);
        if (!noDoc && !hasText(req.docId())) {
            throw FinErrorCode.DOC_REQUIRED.of();
        }
        matchMapper.insert(factory.match(flow, req));
        return queryService.bankFlowRow(flowId);
    }

    private BankFlowEntity loadFlow(String code) {
        Long pk = idOfCode(code);
        return FinErrorCode.FLOW_NOT_FOUND.require(pk == null ? null : flowMapper.selectById(pk));
    }

    /** 一笔流水最多一条活关系 (与 uk_bank_flow_match_live 的 WHERE voided=false 同口径) */
    private boolean hasLiveMatch(long flowId) {
        return matchMapper.selectCount(Wrappers.<BankFlowMatchEntity>lambdaQuery()
                .eq(BankFlowMatchEntity::getFlowId, flowId)
                .eq(BankFlowMatchEntity::getVoided, false)) > 0;
    }
}
