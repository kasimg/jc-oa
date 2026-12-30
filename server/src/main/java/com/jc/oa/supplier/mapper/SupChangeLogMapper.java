package com.jc.oa.supplier.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.supplier.entity.SupChangeLogEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * sup_change_log mapper (单表查走 wrapper)。
 * 留痕 who 的 sys_user 昵称反查 2026-11-07 迁 {@link SupplierAccountRefMapper#nicknames} (含已删人)。
 */
@Mapper
public interface SupChangeLogMapper extends BaseMapper<SupChangeLogEntity> {
}
