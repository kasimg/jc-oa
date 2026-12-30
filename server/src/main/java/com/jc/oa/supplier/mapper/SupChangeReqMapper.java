package com.jc.oa.supplier.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.supplier.entity.SupChangeReqEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * SupChangeReq mapper (单表查走 wrapper, 零 XML)。
 * 审批人 reviewer_id → username 的 sys_user 反查 2026-11-07 迁 {@link SupplierAccountRefMapper#accounts}。
 */
@Mapper
public interface SupChangeReqMapper extends BaseMapper<SupChangeReqEntity> {
}
