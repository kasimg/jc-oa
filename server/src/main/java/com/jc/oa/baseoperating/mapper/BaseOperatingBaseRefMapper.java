package com.jc.oa.baseoperating.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * base_info 只读投影（红线 19b 跨域只读走消费域 *RefMapper）。
 */
@Mapper
public interface BaseOperatingBaseRefMapper {

    /** 基地档案投影行 */
    record BaseRow(long id, Long deptId, String code, String name, int status, boolean operatingEnabled) {
    }

    /** 全部未删基地档案 */
    @Select("""
        select id, dept_id, code, name, status, operating_enabled
          from base_info
         where deleted = false
         order by id desc
        """)
    List<BaseRow> allBases();

    /** 按 id 查未删基地档案 */
    @Select("""
        select id, dept_id, code, name, status, operating_enabled
          from base_info
         where id = #{baseId} and deleted = false
        """)
    BaseRow findBaseById(long baseId);
}
