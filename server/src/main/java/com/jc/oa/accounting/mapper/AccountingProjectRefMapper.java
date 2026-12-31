package com.jc.oa.accounting.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * prj_project 跨域只读投影 (accounting 消费): 项目归属/状态/范围四组名;
 * 纯投影无聚合 (钦定 *RefMapper 形态), 核算口径计算在 accounting 域内存完成。
 */
@Mapper
public interface AccountingProjectRefMapper {

    /** 项目核算投影 (状态 ≥2 视为工作已结束; 四类业务关系名供写侧范围闸) */
    record ProjectRef(Long pid, String pcode, String pname, Integer status, String ppm,
            String ppms, String pbizOwner, String pbizOwners, String pmembers, String passistants) {
    }

    @Select("""
        select id as pid, code as pcode, name as pname, status, pm as ppm,
        pms::text as ppms, biz_owner as pbizOwner, biz_owners::text as pbizOwners,
        members::text as pmembers, assistants::text as passistants
        from prj_project where code = #{code} and deleted = false limit 1
        """)
    ProjectRef byCode(@Param("code") String code);

    @Select("""
        select id as pid, code as pcode, name as pname, status, pm as ppm,
        pms::text as ppms, biz_owner as pbizOwner, biz_owners::text as pbizOwners,
        members::text as pmembers, assistants::text as passistants
        from prj_project where id = #{id} and deleted = false limit 1
        """)
    ProjectRef byId(@Param("id") Long id);

    @Select("""
        select id as pid, code as pcode, name as pname, status, pm as ppm,
        pms::text as ppms, biz_owner as pbizOwner, biz_owners::text as pbizOwners,
        members::text as pmembers, assistants::text as passistants
        from prj_project where deleted = false order by code, id
        """)
    List<ProjectRef> allActive();
}
