package com.jc.oa.fin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.fin.entity.CoAccountEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * co_account mapper (零 XML, wrapper 查询; 起本域有公司账户写端点)。
 */
@Mapper
public interface CoAccountMapper extends BaseMapper<CoAccountEntity> {
}
