package com.jc.oa.accounting.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import com.jc.oa.accounting.entity.AccountingConfirmEntity;

/** 经营核算人工确认项 mapper (accounting 本域 append-only 表) */
@Mapper
public interface AccountingConfirmMapper extends BaseMapper<AccountingConfirmEntity> {
}
