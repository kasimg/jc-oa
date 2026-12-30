package com.jc.oa.report.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.report.entity.ReportSettleAdjustLogEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 日报结算微调留痕 mapper (append-only; 只 insert/select, 禁 UPDATE/DELETE)。
 */
@Mapper
public interface ReportSettleAdjustLogMapper extends BaseMapper<ReportSettleAdjustLogEntity> {
}