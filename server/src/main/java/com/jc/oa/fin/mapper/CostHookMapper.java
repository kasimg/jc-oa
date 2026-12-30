package com.jc.oa.fin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.fin.entity.CostHookEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * cost_hook mapper (零 XML): 两枚挂点按主键 hook_key 直读直写。
 */
@Mapper
public interface CostHookMapper extends BaseMapper<CostHookEntity> {
}
