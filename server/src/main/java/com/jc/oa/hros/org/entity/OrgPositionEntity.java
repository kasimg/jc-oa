package com.jc.oa.hros.org.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 岗位主档 (V100 hros_position, V131 扩全原站 job_title/info 行全集)。
 * status 1=启用 / 2=停用, 与部门 2=启用/1=停用反向 (OrgPositionStatusEnum);
 * on_duty_count 为 3b 遗留统计列 (前端消费), 原站 8 个统计列由员工表现算。
 * job_level_top_id/floor_id 本段只存列, 联动写口在 3c-2。
 */
@Getter
@Setter
@TableName("hros_position")
public class OrgPositionEntity extends BaseEntity {

    /** 岗位名称 */
    private String name;

    /** 岗位编号 (原站不查重; 沙箱非空值未删行内唯一, 见 V131 头注) */
    private String jobTitleNumber;

    /** 所属部门 id (可空 = 未挂组织) */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long departmentId;

    /** 岗位类别 id (可空 = 未分类) */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long jobTitleGroupId;

    /** 岗位职责 (原站 duty; 可空) */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String duty;

    /** 在职人数统计列 (3b 遗留; 前端消费) */
    private Integer onDutyCount;

    /** 默认职级 id (可空) */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long defaultJobLevelId;

    /** 别名 (原站 job_title_alias) */
    private String alias;

    /** 学历要求 */
    private String educationRequirement;

    /** 任职要求 */
    private String jobTitleRequirement;

    /** 是否管理岗 */
    private Boolean isManagement;

    /** 是否关键岗 */
    private Boolean isKeyRole;

    /** 是否研发岗 */
    private Boolean isDeveloper;

    /** 1=启用 / 2=停用 (与部门反向) */
    private Integer status;

    /** 启用日期 (新增缺省今天; 存量回填建号日) */
    private LocalDate openDate;

    /** 停用日期 (disable 时可选) */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDate closeDate;

    /** 停用原因 (disable 时可选) */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String closeReason;

    /** 职级范围上限 id (3c-2 联动) */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long jobLevelTopId;

    /** 职级范围下限 id (3c-2 联动) */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long jobLevelFloorId;

    /** 汇报关系父岗文本快照 (3c-2 写口) */
    private String parentJobTitleText;

    /** 汇报关系子岗文本快照 (3c-2 写口) */
    private String childrenJobTitleText;

    /** 备注 */
    private String remark;
}
