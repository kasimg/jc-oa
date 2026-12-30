package com.jc.oa.report.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.report.entity.WorkReportLogEntity;
import org.apache.ibatis.annotations.Mapper;

/** 工作汇报留痕 mapper (append-only; 只 insert 与 select, 禁 UPDATE/DELETE)。 */
@Mapper
public interface WorkReportLogMapper extends BaseMapper<WorkReportLogEntity> {
}
