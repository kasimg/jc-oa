package com.jc.oa.project.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.project.entity.PrjChangeLogEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * prj_change_log mapper (单表查走 wrapper)。
 * 留痕 who 的 sys_user 昵称反查 2026-11-07 迁 {@link PrjPersonnelRefMapper#nicknames} (含已删人)。
 */
@Mapper
public interface PrjChangeLogMapper extends BaseMapper<PrjChangeLogEntity> {

    /** 曾有日报填写/删除留痕的项目 id 集 (日报物理删后仍可判锁定; 按给定项目过滤) */
    @Select("""
        <script>
        select distinct project_id from prj_change_log
        where action in (#{fill}, #{del}) and project_id in
        <foreach collection='projectIds' item='pid' open='(' separator=',' close=')'>#{pid}</foreach>
        </script>
        """)
    List<Long> projectIdsWithDailyAction(@Param("fill") String fill, @Param("del") String del,
            @Param("projectIds") List<Long> projectIds);
}
