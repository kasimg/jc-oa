package com.jc.oa.accounting.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import com.jc.oa.accounting.entity.ForecastOriginalEntity;

/** 原始预估 mapper (accounting 本域表) */
@Mapper
public interface ForecastOriginalMapper extends BaseMapper<ForecastOriginalEntity> {
}
