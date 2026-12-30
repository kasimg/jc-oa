package com.jc.oa.report.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.report.entity.ReportSettleRowEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 日报结算人月行 mapper (单表 CRUD 走 wrapper 链; 唯一索引 settle_id+employee_id 兜底)。
 */
@Mapper
public interface ReportSettleRowMapper extends BaseMapper<ReportSettleRowEntity> {
}