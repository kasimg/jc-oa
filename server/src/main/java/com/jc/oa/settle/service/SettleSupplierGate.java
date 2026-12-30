package com.jc.oa.settle.service;

import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.mapper.SettleRefMapper;
import com.jc.oa.supplier.service.SupplierGateQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 结算发起供应商状态闸 (STL-0021, kasim 2026-10-18 定案): 仅启用 (status=0) 的供应商档案
 * 可发起结算, 待完善 (2)/停用 (1) 都拒。与 {@link SettlePricingGate} 同类 —— 数据完整性闸,
 * <b>草稿一体无 admin 基线豁免</b> (照 STL-0020 先例)。闸只挂 create 唯一校验入口, 编辑在途单
 * (/pass /reject /resubmit) 不经本闸 —— 在途单是历史事实, 拦了全卡死 (定案 4)。
 */
@Component
@RequiredArgsConstructor
public class SettleSupplierGate {

    private final SettleRefMapper refMapper;
    private final SupplierGateQuery supplierGateQuery;

    /** 档案查无沿用 STL-0005 既有口径不动; 非启用 → STL-0021 (带档案名+状态中文); 材料过期 →
     * STL-0022 (必填与展示统一 B3 定案 5, 判定单源 SupplierGateQuery.materialExpired 与前端
     * materialRows 同口径)。
     * status 列 NOT NULL DEFAULT 0 (V9), Integer 口径 null 保守拒, 照 SupplierWriteService.toggle 先例。
     * 闸只挂 create 唯一校验入口 —— 在途单 (/pass /reject /resubmit) 不经本闸 (历史事实不卡死)。 */
    public SettleRefMapper.SupRef requireEnabled(Long supId) {
        SettleRefMapper.SupRef sup = supId == null ? null : refMapper.supplierById(supId);
        if (sup == null || sup.sid() == null) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        if (!supplierGateQuery.enabled(sup.status())) {
            throw SettleErrorCode.SUP_NOT_ENABLED.of(sup.sname(), supplierGateQuery.stateText(sup.status()));
        }
        // 合同源暂无后端表 (S 线待裁决), 传 null = 该源不拦, 见 SupplierGateQuery.materialExpired;
        // 证件有效期两列都传, 判定按团队类型取列 (2026-10-30 并轨: 企业=legal_id_expiry)
        if (supplierGateQuery.materialExpired(sup.teamType(), sup.licenseExpiry(), sup.legalIdExpiry(),
                sup.personIdExpiry(), sup.creditReportExpiry(), null)) {
            throw SettleErrorCode.SUP_MATERIAL_EXPIRED.of(sup.sname());
        }
        return sup;
    }
}
