package com.jc.oa.base.mapper;

import com.jc.oa.base.BaseConstants;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * prj_project / prj_pricing 只读反查投影 (红线 D19b; 禁注入 project 域 mapper/entity)。
 * 基地域消费: ①任务建/编时的项目存在性; ②项目侧权限判定 (pm 文本 + pms JSONB 姓名,
 * 照 ScopeRules.People.mine 显示名口径, 重名闸 SYS-0118 兜唯一); ③计价组合 ⊆ self 行
 * (supplier_id IS NULL 的组合模板, 同供应商分配先例)。
 */
@Mapper
public interface BaseProjectRefMapper {

    /** 项目投影行 (存在性 + 项目侧判定) */
    record ProjectRow(long id, String name, String pm, String pms) {
    }

    /** 项目行 (pms = JSONB 数组原文, Java 侧解析; 禁写) */
    @Select("""
        select id, name, pm, pms::text as pms
        from prj_project
        where deleted = false and id = #{projectId}
        """)
    ProjectRow findProject(@Param(BaseConstants.PARAM_PROJECT_ID) long projectId);

    /** 项目编号 → 内部序号 (接口收发编号, base_task 存序号; 查无返回 null; 禁写) */
    @Select("""
        select id
        from prj_project
        where deleted = false and code = #{projectCode}
        """)
    Long findIdByCode(@Param(BaseConstants.PARAM_PROJECT_CODE) String projectCode);

    /** 项目行集 (任务创建候选下拉; 禁写) */
    @Select("""
        select id, name, pm, pms::text as pms
        from prj_project
        where deleted = false
        order by id desc
        """)
    List<ProjectRow> allProjects();

    /** 计价 self 行组合 (supplier_id IS NULL = 项目自营可执行声明; 组合键可空段 COALESCE 口径) */
    record ComboRow(String dataType, String unit, String stage) {
    }

    /** 项目声明的可执行组合集 (基地任务单位行 ⊆ 此集; 禁写) */
    @Select("""
        select data_type as dataType, unit, stage
        from prj_pricing
        where deleted = false and project_id = #{projectId} and supplier_id is null
        """)
    List<ComboRow> selfCombos(@Param(BaseConstants.PARAM_PROJECT_ID) long projectId);
}
