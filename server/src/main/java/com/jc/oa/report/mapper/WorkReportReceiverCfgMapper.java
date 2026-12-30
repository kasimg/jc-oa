package com.jc.oa.report.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.report.entity.WorkReportReceiverCfgEntity;
import org.apache.ibatis.annotations.Mapper;

/** 工作汇报默认汇报对象 mapper (单表 upsert 走 wrapper, 一人一行)。 */
@Mapper
public interface WorkReportReceiverCfgMapper extends BaseMapper<WorkReportReceiverCfgEntity> {
}
