package com.jc.oa.inquiry.mapper;

import com.jc.oa.inquiry.InquiryConstants;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 项目编号/名称只读投影 (跨域反查走消费域 RefMapper, 禁写) */
@Mapper
public interface InquiryProjectRefMapper {

    @Select("select id, code, name from prj_project where code = #{code} and deleted = false limit 1")
    ProjectRefRow byCode(@Param(InquiryConstants.PARAM_CODE) String code);

    @Select("select id, code, name from prj_project where id = #{id} and deleted = false limit 1")
    ProjectRefRow byId(@Param(InquiryConstants.PARAM_ID) Long id);

    @Select("""
            <script>
            select id, code, name from prj_project
            where deleted = false and id in
            <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>
            </script>
            """)
    List<ProjectRefRow> byIds(@Param(InquiryConstants.PARAM_IDS) List<Long> ids);

    record ProjectRefRow(Long id, String code, String name) {
    }
}
