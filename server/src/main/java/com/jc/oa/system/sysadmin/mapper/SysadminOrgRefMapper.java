package com.jc.oa.system.sysadmin.mapper;

import com.jc.oa.system.sysadmin.SysadminConstants;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 组织部门只读反查投影 (跨域只读走消费域 *RefMapper, 单表投影 + 写死 deleted 过滤, 禁写):
 * 角色权限配置保存工作汇报部门范围前校验节点存在且启用 (status=2 启用)。
 */
@Mapper
public interface SysadminOrgRefMapper {

    /** 给定 id 集中存在且启用的部门 id */
    @Select("""
            select id from hros_department
             where deleted = false
               and status = 2
               and id = any(string_to_array(#{idsCsv}, ',')::bigint[])
            """)
    List<Long> activeDeptIds(@Param(SysadminConstants.PARAM_DEPT_IDS_CSV) String idsCsv);
}