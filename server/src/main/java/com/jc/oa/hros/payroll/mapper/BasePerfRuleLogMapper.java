package com.jc.oa.hros.payroll.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.payroll.entity.BasePerfRuleLogEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 基地项目绩效规则变更日志 Mapper (append-only, 禁 update/delete).
 */
@Mapper
public interface BasePerfRuleLogMapper extends BaseMapper<BasePerfRuleLogEntity> {
}
