package com.jc.oa.reim.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.reim.entity.ReimbursementEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * reim_reimbursement mapper (单表查走 wrapper, 零 XML)。
 * code 列 uk 唯一, requireRow 按 code 定位; 排序 (A8) created_at DESC, id DESC 在 service 组装。
 */
@Mapper
public interface ReimMapper extends BaseMapper<ReimbursementEntity> {
}
