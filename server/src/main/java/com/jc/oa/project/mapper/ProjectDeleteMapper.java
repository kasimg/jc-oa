package com.jc.oa.project.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 项目删除的遗留表清理写口: rd_non_dev 逻辑删 + kb_doc.project_id 置空 (文档保留)。
 * 两表为已裁/遗留表, 仓内无 Java 实体依赖 (跨域 SQL 表映射自动推导不覆盖),
 * 归属跨域写在此收单点并由任务计划 §四 登记例外。
 */
@Mapper
public interface ProjectDeleteMapper {

    @Update("update rd_non_dev set deleted = true where project_id = #{projectId} and deleted = false")
    int deleteRdNonDev(@Param("projectId") long projectId);

    @Update("update kb_doc set project_id = null, updated_at = now() "
            + "where project_id = #{projectId} and project_id is not null")
    int clearKbDocProject(@Param("projectId") long projectId);
}