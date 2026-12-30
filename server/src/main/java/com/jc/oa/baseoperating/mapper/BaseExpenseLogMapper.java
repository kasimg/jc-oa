package com.jc.oa.baseoperating.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.baseoperating.entity.BaseExpenseLogEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 基地支出操作留痕 Mapper（append-only：只允许 insert 与只读查询，禁 UPDATE/DELETE）。
 */
@Mapper
public interface BaseExpenseLogMapper extends BaseMapper<BaseExpenseLogEntity> {
}
