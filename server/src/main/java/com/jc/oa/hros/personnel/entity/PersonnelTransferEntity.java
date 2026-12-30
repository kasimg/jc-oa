package com.jc.oa.hros.personnel.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 异动单轻表 (V102 hros_employee_transfer)。
 * 一期只做任职信息变更 (部门/岗位), 「待生效」唯一位对齐原站 transfer_running 在途禁二次;
 * confirm 即落主档, 不做生效日调度 (偏离登记见 WriteService 注释)。
 */
@Getter
@Setter
@TableName("hros_employee_transfer")
public class PersonnelTransferEntity extends BaseEntity {

    private Long employeeId;

    /** 异动类型枚举码 1调岗/2晋升/3降级 (TransferTaskTypeEnum) */
    private Integer taskType;

    /** 新部门 (NULL = 不改部门) */
    private Long newDepartmentId;

    /** 新岗位 (NULL = 不改岗位) */
    private Long newPositionId;

    /** 旧部门快照 (发起时主档值, 行对象 old/new 成对展示) */
    private Long oldDepartmentId;

    /** 旧岗位快照 */
    private Long oldPositionId;

    /** 旧职级快照 */
    private Long oldJobLevelId;

    /** 新职级 (NULL = 不改职级) */
    private Long newJobLevelId;

    /** 异动单号 (服务端生成) */
    private String taskNumber;

    /** 期望生效日 (一期记录展示用, confirm 时不比对当天) */
    private LocalDate effectiveDate;

    /** 异动原因自由文本 */
    private String changeReason;

    /** 0 待生效 / 1 已生效 / 2 已撤销 (PersonnelConstants.TRANSFER_*) */
    private Integer status;

    /** 生效时刻 */
    private LocalDateTime activatedAt;

    /** 撤销时刻 */
    private LocalDateTime cancelledAt;

    /** 撤销原因 */
    private String cancelReason;

    /** 关联审批单 id (可空; P2 审批发起, 纯展示不闸) */
    private Long approvalFormId;
}
