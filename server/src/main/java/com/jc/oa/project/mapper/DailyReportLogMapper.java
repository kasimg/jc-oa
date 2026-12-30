package com.jc.oa.project.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.project.entity.DailyReportLogEntity;
import org.apache.ibatis.annotations.Mapper;

/** daily_report_log mapper (append-only, 仅 insert/查询) */
@Mapper
public interface DailyReportLogMapper extends BaseMapper<DailyReportLogEntity> {
}
