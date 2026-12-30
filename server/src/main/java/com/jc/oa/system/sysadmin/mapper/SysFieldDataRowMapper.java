package com.jc.oa.system.sysadmin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.system.sysadmin.SysadminConstants;
import com.jc.oa.system.sysadmin.entity.SysFieldDataEntity;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** sys_field_data 载体行 mapper (本域 biz_object 前缀 sysadmin.) */
@Mapper
public interface SysFieldDataRowMapper extends BaseMapper<SysFieldDataEntity> {

    /** 物理删占位行 (绕过 @TableLogic): 逻辑删行仍占 uk_sys_field_data 物理键, write() 插入前先清 */
    @Delete("""
            DELETE FROM sys_field_data WHERE biz_object = #{bizObject} AND biz_id = #{bizId}
            """)
    int deletePhysically(@Param(SysadminConstants.FIELD_PARAM_BIZ_OBJECT) String bizObject,
            @Param(SysadminConstants.FIELD_PARAM_BIZ_ID) long bizId);
}
