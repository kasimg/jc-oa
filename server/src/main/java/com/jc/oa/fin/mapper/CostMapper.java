package com.jc.oa.fin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.fin.entity.CostEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * cost mapper (成本台账; 单表查走 wrapper, 零 XML)。
 * 排序 (契约 §1: period ASC, code ASC) 在 service 组装; node_id→E 编码走 FinRefMapper。
 */
@Mapper
public interface CostMapper extends BaseMapper<CostEntity> {
}
