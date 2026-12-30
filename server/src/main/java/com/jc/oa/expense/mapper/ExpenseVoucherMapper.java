package com.jc.oa.expense.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.expense.entity.ExpenseVoucherEntity;
import org.apache.ibatis.annotations.Mapper;

/** 费用关联凭证 mapper (fin_expense_voucher) */
@Mapper
public interface ExpenseVoucherMapper extends BaseMapper<ExpenseVoucherEntity> {
}
