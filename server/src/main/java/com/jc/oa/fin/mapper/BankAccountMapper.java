package com.jc.oa.fin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.fin.entity.BankAccountEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * bank_account mapper (单表查走 wrapper, 零 XML)。排序 (契约 §1: id ASC) 在 service 组装。
 */
@Mapper
public interface BankAccountMapper extends BaseMapper<BankAccountEntity> {
}
