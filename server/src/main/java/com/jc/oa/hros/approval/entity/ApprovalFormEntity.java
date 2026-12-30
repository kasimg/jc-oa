package com.jc.oa.hros.approval.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 审批单据主表 (V104 hros_approval_form)。
 * status 状态机 1/2/3/4 只随审批动作流转 (approve/reject/undo), 无编辑接口偷改路径;
 * current_step_id / current_approver_user_id 是写侧同事务维护的派生列 (待我审批零 join),
 * 真值在 step 表, 脏了可按 seq 重算 (见 V104 迁移注释)。
 * duration_days 为假期余额/考勤联动预留列 —— 一期不计算不消费 (自研定案, 复刻不预埋逻辑)。
 */
@Getter
@Setter
@TableName("hros_approval_form")
public class ApprovalFormEntity extends BaseEntity {

    /** 单据类型 (ApprovalTypeEnum: 9请假/10公出/12加班) */
    private Integer formType;

    /** 单据状态 (ApprovalStatusEnum: 1审批中/2已通过/3已驳回/4已撤销) */
    private Integer status;

    /** 发起人 (sys_user.id, 会话解析写入, 禁前端传) */
    private Long applicantUserId;

    /** 申请事由 */
    private String reason;

    /** 起始日期 (请假/加班=起始, 公出=唯一必填日期) */
    private LocalDate startDate;

    /** 结束日期 (公出可空 = 单日; 请假/加班写侧必填) */
    private LocalDate endDate;

    /** 时长 (天) 预留列, 一期恒 null */
    private BigDecimal durationDays;

    /**
     * 请假假种 (V117, 1年假/2调休假/3事假/4病假; 可空 = 未归因, 余额派生回退 FIFO)。
     * 仅 form_type=9 请假有意义; 值域单源在 attendance AttendanceLeaveTypeEnum, 本域只存数值码。
     */
    private Integer leaveType;

    /** 起始日半日档 (V117, ApprovalLeaveSlotEnum: 1上午/2下午; 可空 = 全天, 兼容旧整天载荷) */
    private Integer startSlot;

    /** 结束日半日档 (V117, ApprovalLeaveSlotEnum: 1上午/2下午; 可空 = 全天) */
    private Integer endSlot;

    /** 当前待处理节点 step id (终态置 null) */
    private Long currentStepId;

    /** 当前应处理人 sys_user.id (终态置 null) */
    private Long currentApproverUserId;

    /** 撤销原因 (≤50 字, 仅撤销单据有值) */
    private String undoReason;

    /** 抄送人 sys_user id 快照 (V145: 路由 cc 节点 ∪ 申请人自选; JSON 字符串数组) */
    @TableField(value = "cc_user_ids", typeHandler = JsonbTypeHandler.class)
    private String ccUserIds;

    /** 类型扩展字段 JSON (V145: 补卡 workDate/punchType/stageNo/punchedAt; 出差·外出 place) */
    @TableField(value = "ext", typeHandler = JsonbTypeHandler.class)
    private String ext;

    /** 时长小时 (V145: apply 时按班次工时口径折算; 补卡/调班 NULL) */
    private BigDecimal durationHours;

    /** 命中路由规则 id (V145; NULL = 无路由, 申请人自选链兜底) */
    private Long routeId;

    /** 命中流程定义 id (V163 刀A; NULL = 未命中定义, 回退 route/自选链) */
    private Long flowDefId;

    /** 当前节点序 (V145: 或签/会签多人节点指针; 终态 NULL) */
    private Integer currentSeq;

    /** 单据金额 (V158: 路由金额维条件与薪酬审批型共用载荷; 可空 = 不参与金额匹配) */
    private BigDecimal amount;

    /** 重提来源单 id (V162 驳回单重新提交的新单指回旧单; 正常发起 NULL) */
    private Long resubmitFromId;

    /** 附件元数据快照 (本刀 [{id,name,size,type,at,by,path}]; 文件本体 FileStore biz=approval) */
    @TableField(value = "attachments", typeHandler = JsonbTypeHandler.class)
    private String attachments;

    /** 导入批次标记 (V277; NULL = 正常单据; 非空 = 历史补录单, 全链静默不发通知) */
    private String importBatch;
}
