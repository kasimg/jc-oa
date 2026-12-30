package com.jc.oa.reconcile.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.reconcile.entity.ReconInvoiceDiffEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 逐票结算开票差异当前状态 mapper (单表查走 wrapper, 零 XML)。 */
@Mapper
public interface ReconInvoiceDiffMapper extends BaseMapper<ReconInvoiceDiffEntity> {

    /** 按发票主键加事务级咨询锁: 串行化首插/更新, 互不阻塞上游写事务回滚 */
    @Select("select pg_advisory_xact_lock(#{key})")
    Object lockByInvoice(@Param("key") long key);
}
