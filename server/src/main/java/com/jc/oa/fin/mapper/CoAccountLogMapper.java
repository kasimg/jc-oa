package com.jc.oa.fin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.fin.entity.CoAccountLogEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * co_account_log mapper (零 XML, wrapper 查询; append-only 表只有 insert 与 select)。
 */
@Mapper
public interface CoAccountLogMapper extends BaseMapper<CoAccountLogEntity> {
}
