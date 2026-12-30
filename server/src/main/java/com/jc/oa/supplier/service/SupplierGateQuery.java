package com.jc.oa.supplier.service;

import com.jc.oa.supplier.SupplierConstants;
import com.jc.oa.supplier.mapping.SupplierMapping;
import java.time.LocalDate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 供应商档案口径窗口 (2026-11-07 域边界从严刀期3包G): 档案启用码、状态中文、材料过期
 * 判定三个跨域口径的只读开口 —— 消费域 project (项目供应商闸 PRJ-0032/0034) 与 settle
 * (结算发起闸 STL-0021/0022) 经此取口径, 不再 import supplier 常量/Mapping。
 * 纯委托 {@link SupplierMapping} 与 {@link SupplierConstants} (域内单源不动), 不改语义。
 * 只读, 禁写 —— 写侧一律 supplier 域写服务。
 */
@Service
public class SupplierGateQuery {

    /** 档案启用判定 (仅 status=0 启用; null/其他值 = 非启用, 照 SupplierWriteService.toggle 先例保守拒) */
    @Transactional(readOnly = true)
    public boolean enabled(Integer status) {
        return Integer.valueOf(SupplierConstants.ARCHIVE_STATUS_ENABLED).equals(status);
    }

    /** 档案状态数值 → 中文 (值域外兜底启用; V31 列注释 0 启用 1 停用 2 待供应商完善) */
    @Transactional(readOnly = true)
    public String stateText(Integer status) {
        return SupplierMapping.stateText(status);
    }

    /**
     * 供应商材料过期判定单源 (必填与展示统一 B3 定案 5, 与前端 materialRows 同口径):
     * 任一源到期日早于今天 = 过期拦; null/哨兵 1970-01-01 未维护不拦; 合同源暂无后端表,
     * 调用侧传 null = 该源不拦。委托 {@link SupplierMapping#materialExpired} 不改语义。
     */
    @Transactional(readOnly = true)
    public boolean materialExpired(Integer teamType, LocalDate licenseExpiry, LocalDate legalIdExpiry,
            LocalDate personIdExpiry, LocalDate creditReportExpiry, LocalDate contractExpiry) {
        return SupplierMapping.materialExpired(teamType, licenseExpiry, legalIdExpiry, personIdExpiry,
                creditReportExpiry, contractExpiry);
    }
}
