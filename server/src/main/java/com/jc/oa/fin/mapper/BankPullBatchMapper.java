package com.jc.oa.fin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.fin.entity.BankPullBatchEntity;
import com.jc.oa.fin.FinConstants;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * bank_pull_batch mapper (E4 导入批次写 + 读)。
 */
@Mapper
public interface BankPullBatchMapper extends BaseMapper<BankPullBatchEntity> {

    /** 同月批次号已用量 → 新号 NNN = +1 (并发撞号由 uk_bank_pull_batch_code 在库侧兜住) */
    @Select("select count(*) from bank_pull_batch where code like #{prefix} || '%'")
    int countByCodePrefix(@Param(FinConstants.PREFIX) String prefix);
}
