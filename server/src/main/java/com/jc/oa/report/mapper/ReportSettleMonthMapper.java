package com.jc.oa.report.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.report.entity.ReportSettleMonthEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 日报结算月头 mapper (单表 CRUD 走 wrapper 链; 唯一索引 stat_year+stat_month 兜底)。
 */
@Mapper
public interface ReportSettleMonthMapper extends BaseMapper<ReportSettleMonthEntity> {
}