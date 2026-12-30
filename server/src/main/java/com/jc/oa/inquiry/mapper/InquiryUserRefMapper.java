package com.jc.oa.inquiry.mapper;

import com.jc.oa.inquiry.InquiryConstants;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 操作人显示名只读投影 (跨域反查走消费域 RefMapper, 禁写) */
@Mapper
public interface InquiryUserRefMapper {

    @Select("""
            <script>
            select id, nickname from sys_user
            where id in
            <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>
            </script>
            """)
    List<UserRefRow> byIds(@Param(InquiryConstants.PARAM_IDS) List<Long> ids);

    record UserRefRow(Long id, String nickname) {
    }
}
