package com.jc.oa.expense.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.expense.entity.ExpenseLogEntity;
import org.apache.ibatis.annotations.Mapper;

/** 费用留痕 mapper (fin_expense_log, append-only 只 insert) */
@Mapper
public interface ExpenseLogMapper extends BaseMapper<ExpenseLogEntity> {
}
