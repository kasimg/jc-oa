package com.jc.oa.demand.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import com.jc.oa.demand.DemandConstants;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 需求单 (V273 demand_main): 一条需求一行, 走 提交 → 受理 → 处理 → 验收 全周期。
 *
 * <p>六态 status (0 待受理 / 1 处理中 / 2 待验收 / 3 已完成 / 4 已驳回 / 5 已取消) 只经状态机
 * 六条合法迁移流转; 终态锁定。提交人/受理人姓名是<b>快照</b> (列表零 join, 改名不回填历史行)。
 * 「逾期未验收」不落库 (读侧按 status=2 与 finished_at 现算); 附件本体 FileStore biz=demand,
 * 行内 attachments 只存元数据快照 [{id,name,size,type,path}] (照工作汇报 V203 形)。</p>
 */
@Getter
@Setter
@TableName(value = DemandConstants.TABLE_MAIN, autoResultMap = true)
public class DemandMainEntity extends BaseEntity {

    /** 单号 XQ-YYYYMMDD-NNN (唯一索引 uk_demand_main_code, 软删不挡键) */
    private String code;

    /** 标题 (≤100) */
    private String title;

    /** 描述正文 (≤2000 服务端校验) */
    private String description;

    /** 分类 (sys_dict_data.dict_type=demandCat 的 dict_value) */
    private String category;

    /** 优先级 1 高 / 2 中 (默认) / 3 低 */
    private Integer priority;

    /** 期望完成日期 (可空; 按时率分母只计有值单) */
    private LocalDate dueDate;

    /** 提交人 sys_user.id (会话解析, 禁前端传) */
    private Long submitterUserId;

    /** 提交人显示名快照 */
    private String submitterName;

    /** 受理人 sys_user.id (提交时必填指定) */
    private Long handlerUserId;

    /** 受理人显示名快照 */
    private String handlerName;

    /** 状态 0 待受理 / 1 处理中 / 2 待验收 / 3 已完成 / 4 已驳回 / 5 已取消 */
    private Integer status;

    /** 提交时刻 (建单即落) */
    private LocalDateTime submittedAt;

    /** 受理时刻 (仅 0→1) */
    private LocalDateTime acceptedAt;

    /** 完成时刻 (仅 1→2; 平均处理时长起点段的终点) */
    private LocalDateTime finishedAt;

    /** 验收时刻 (仅 2→3 验收通过; 强制完成为空) */
    private LocalDateTime verifiedAt;

    /** 关闭时刻 (验收通过/强制完成; 平均生命周期终点) */
    private LocalDateTime closedAt;

    /** 工作量 1 轻 / 2 中 / 3 重 (完成时必填; 统计加权分 = Σ workload) */
    private Integer workload;

    /** 处理说明 (完成时必填, ≤1000) */
    private String handleNote;

    /** 验收意见 (验收通过/强制完成可选, ≤1000) */
    private String acceptNote;

    /** 驳回/撤回/退回/强制完成理由 (≤1000) */
    private String closeReason;

    /** 响应速度评分 (1~5, 仅验收通过) */
    private Integer ratingSpeed;

    /** 专业质量评分 (1~5) */
    private Integer ratingProfessional;

    /** 沟通配合评分 (1~5) */
    private Integer ratingCommunication;

    /** 整体满意度评分 (1~5) */
    private Integer ratingOverall;

    /** 综合分 = 四维均值 (NUMERIC(2,1) 保留 1 位; 未评价单为空) */
    private BigDecimal ratingAvg;

    /** admin 代录标记 (提交人 = 指定员工) */
    private Boolean proxy;

    /** 附件元数据快照 JSONB [{id,name,size,type,path}] (≤5 个) */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String attachments;
}