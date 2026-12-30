package com.jc.oa.hros.recruitment.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * hros_position 只读反查投影 (红线 D19b: 跨域只读走消费域 *RefMapper, 单表投影 +
 * 写死 deleted 过滤, 禁写; 照 AttendanceEmployeeRefMapper / ApprovalUserRefMapper 先例)。
 * 招聘域消费两处:
 * ① 职位分页/候选人分页的岗位名拼列 (维表反查 = 全量单查 + Java 拼, 沙箱演示量级);
 * ② 建招聘职位、候选人挂职位时的岗位存在性校验 (查折 REC-1051)。
 * 〔自研定案〕职位主数据单源在 org 域 hros_position, 招聘侧 hros_rec_job 只建扩展档,
 * 故本 RefMapper 是本域读 org 岗位的唯一数据通道 —— 禁注入 org 域 mapper/entity。
 */
@Mapper
public interface RecruitmentPositionRefMapper {

    /** 岗位投影行 (id + 名称 + 挂靠部门; department_id 供组织数据域岗位→部门两跳归属判, governance §12.2) */
    record PositionRow(long positionId, String name, Long departmentId) {
    }

    /** 全部未删岗位 (沙箱演示量级 = 个位数, 全量单查一次拼 Map; 禁写, 只读) */
    @Select("""
        select id as position_id, name, department_id
        from hros_position
        where deleted = false
        """)
    List<PositionRow> activePositions();

    /**
     * 按 id 反查单行岗位 (可空语义方法: null = 岗位不存在或已删, 调用方折 REC-1051;
     * 禁写, 只读)。
     */
    @Select("""
        select id as position_id, name, department_id
        from hros_position
        where deleted = false and id = #{positionId}
        """)
    PositionRow findPosition(long positionId);
}
