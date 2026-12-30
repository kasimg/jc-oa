package com.jc.oa.accounting.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import com.jc.oa.accounting.entity.AccountingSnapshotEntity;

/** 经营核算重算快照 mapper (accounting 本域表) */
@Mapper
public interface AccountingSnapshotMapper extends BaseMapper<AccountingSnapshotEntity> {
}
