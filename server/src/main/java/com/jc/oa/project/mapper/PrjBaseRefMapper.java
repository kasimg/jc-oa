package com.jc.oa.project.mapper;

import com.jc.oa.project.ProjectConstants;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 项目域跨域只读反查基地档案 (base_info; 禁写、无聚合)。
 * 供计价配置候选基地列表、执行计价明细挂载基地校验与锁定态装配共用。
 */
@Mapper
public interface PrjBaseRefMapper {

    /** 基地档案只读投影行 */
    record BaseRef(Long id, String code, String name, Integer status, Boolean operatingEnabled) {
    }

    /** 未删除基地全表投影 (按 id 升序) */
    @Select("""
            select id, code, name, status, operating_enabled as operatingEnabled
            from base_info where deleted = false order by id asc
            """)
    List<BaseRef> allBases();

    /** 单基地投影 (挂载校验) */
    @Select("""
            select id, code, name, status, operating_enabled as operatingEnabled
            from base_info where id = #{id} and deleted = false
            """)
    BaseRef findBase(@Param(ProjectConstants.ID) Long id);

    /** 单基地名称 (缺省返回 null) */
    @Select("select name from base_info where id = #{id} and deleted = false")
    String baseNameOf(@Param(ProjectConstants.ID) Long id);
}
