package com.jc.oa.demand.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.demand.DemandConstants;
import com.jc.oa.demand.entity.DemandMainEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 需求单 mapper (列表/详情读 + 当日发号取已用号原料; 写库走 DemandWriteService)。 */
@Mapper
public interface DemandMainMapper extends BaseMapper<DemandMainEntity> {

    /** 当日前缀下的已用单号 (当日 max+1 发号原料; 软删行不挡号, 与 uk 索引同口径) */
    @Select("""
            select code from demand_main
             where deleted = false
               and code like #{prefix} || '%'
            """)
    List<String> codesByPrefix(@Param(DemandConstants.PARAM_PREFIX) String prefix);
}