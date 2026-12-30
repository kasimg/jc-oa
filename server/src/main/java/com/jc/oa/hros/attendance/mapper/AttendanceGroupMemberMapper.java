package com.jc.oa.hros.attendance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * hros_att_group_member mapper —— 单表 wrapper 为主; 组分页计成员数走一条聚合
 * (红线 D19: 聚合 = @Select, 禁 Java 内存拼大表)。
 */
@Mapper
public interface AttendanceGroupMemberMapper extends BaseMapper<AttendanceGroupMemberEntity> {

    /** 组成员计数行 */
    record GroupCountRow(long groupId, long cnt) {
    }

    /** 全组在挂成员计数 (未删行; 软删口径写死 SQL, 一次查回 Java 拼列) */
    @Select("""
        select group_id, count(*) as cnt
        from hros_att_group_member
        where deleted = false
        group by group_id
        """)
    List<GroupCountRow> countByGroup();

    /** 组在挂成员 id (未删行; 月报列表 groupId 筛选 = 该组当前成员集, 红线 D19 单表投影) */
    @Select("""
        select employee_id
        from hros_att_group_member
        where group_id = #{groupId} and deleted = false
        """)
    List<Long> employeeIdsOfGroup(@Param(AttendanceConstants.GROUP_ID) Long groupId);
}
