package com.jc.oa.ar.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.ar.entity.FinReceivableEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * fin_receivable mapper (单表查走 wrapper, 零 XML)。
 * code 列 uk 唯一, requireRow 按 code 定位; 排序 (契约 §1: 单号 ASC) 在 service 组装。
 */
@Mapper
public interface FinReceivableMapper extends BaseMapper<FinReceivableEntity> {
}
