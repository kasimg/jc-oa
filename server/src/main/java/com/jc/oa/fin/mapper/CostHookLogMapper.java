package com.jc.oa.fin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.fin.entity.CostHookLogEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * cost_hook_log mapper (append-only: 本 mapper 只用 insert, 排序取最新 N 条走 wrapper)。
 */
@Mapper
public interface CostHookLogMapper extends BaseMapper<CostHookLogEntity> {
}
