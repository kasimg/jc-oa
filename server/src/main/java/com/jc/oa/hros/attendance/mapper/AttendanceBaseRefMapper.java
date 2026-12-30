package com.jc.oa.hros.attendance.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 基地与操作账号只读反查投影 (ticket 02; 红线 D19b: 跨域只读走消费域 *RefMapper,
 * 单表投影 + 写死 deleted 过滤, 禁写禁聚合):
 * ① base_info 基地列表与经营开关 → 考勤组纯净单基地归属校验;
 * ② sys_user 账号显示名 → 月报确认人姓名展示 (员工自助/人事代确认)。
 */
@Mapper
public interface AttendanceBaseRefMapper {

    /** 基地主档投影行 */
    record BaseRow(long id, Long deptId, String name, boolean operatingEnabled) {
    }

    /** 系统账号投影行 */
    record UserRow(long id, String nickname, String username) {
    }

    @Select("""
            select id, dept_id, name, operating_enabled
              from base_info
             where deleted = false
            """)
    List<BaseRow> allBases();

    @Select("""
            select id, nickname, username
              from sys_user
             where deleted = false
            """)
    List<UserRow> allUsers();
}
