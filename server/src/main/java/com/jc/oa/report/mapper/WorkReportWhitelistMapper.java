package com.jc.oa.report.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.report.entity.WorkReportWhitelistEntity;
import org.apache.ibatis.annotations.Mapper;

/** 工作汇报白名单 mapper (单表 CRUD 走 wrapper 链)。 */
@Mapper
public interface WorkReportWhitelistMapper extends BaseMapper<WorkReportWhitelistEntity> {
}