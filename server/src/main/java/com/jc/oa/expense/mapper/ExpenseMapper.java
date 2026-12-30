package com.jc.oa.expense.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.expense.entity.ExpenseEntity;
import org.apache.ibatis.annotations.Mapper;

/** 费用记录 mapper (fin_expense) */
@Mapper
public interface ExpenseMapper extends BaseMapper<ExpenseEntity> {
}
