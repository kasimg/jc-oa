package com.jc.oa.reconcile.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.reconcile.entity.ReconInvoiceDiffEventEntity;
import org.apache.ibatis.annotations.Mapper;

/** 结算开票差异处理历史 mapper (append-only, 只 insert/select)。 */
@Mapper
public interface ReconInvoiceDiffEventMapper extends BaseMapper<ReconInvoiceDiffEventEntity> {
}
