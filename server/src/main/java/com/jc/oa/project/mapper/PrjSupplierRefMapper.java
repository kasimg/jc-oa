package com.jc.oa.project.mapper;

import com.jc.oa.project.ProjectConstants;
import java.time.LocalDate;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 项目域跨域只读反查 (sup_supplier; 禁写)。消费: 计价/区间/日报留痕 detail 的供应商显示名
 * (ProjectPricingSupport.supName), party-add 档案存在性+状态闸+材料过期闸 (ProjectPricingService)。
 * 2026-11-07 数据域清欠期② 自 PrjPricingMapper.supNameOf / supProfileOf 原样搬入 (SQL 不变)。
 */
@Mapper
public interface PrjSupplierRefMapper {

    /** 供应商档案投影行 (party-add 存在性+状态闸+材料过期闸用: teamType 与四材料日期列供
     *  OaExpiryUtils.materialExpired —— 证件有效期企业取 legalIdExpiry/个人取 personIdExpiry;
     *  与 supNameOf 同表同口径) */
    record SupProfile(String name, Integer status, Integer teamType, LocalDate licenseExpiry,
            LocalDate legalIdExpiry, LocalDate personIdExpiry, LocalDate creditReportExpiry) {
    }

    /** 供应商名 (新增供应商/催办/日报留痕 detail 用); 档案不存在返回 null → 调用侧回退编号 */
    @Select("select name from sup_supplier where id = #{id} and deleted = false")
    String supNameOf(@Param(ProjectConstants.ID) Long id);

    /** 供应商档案名+状态+材料四日期列 (party-add 闸: 查无 → null, 非启用拒, 材料过期拒);
     *  照 supNameOf 同表扩投影 */
    @Select("""
            select name, status, team_type, license_expiry, legal_id_expiry, person_id_expiry,
            credit_report_expiry from sup_supplier where id = #{id} and deleted = false
            """)
    SupProfile supProfileOf(@Param(ProjectConstants.ID) Long id);
}
