package com.jc.oa.flow.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 审批实例 (V14 flow_instance)。单据表 (状态可推进 → BaseEntity);
 * nodes 为发起那一刻的快照, 改定义不影响在途。
 * current_seq: 1 起的节点序 (0=无当前节点); 走完 = nodes.length+1 (status=1)。
 */
@Getter
@Setter
@TableName(value = "flow_instance", autoResultMap = true)
public class FlowInstanceEntity extends BaseEntity {

    /** FA-{类型码后缀}-{8位随机数字} (uk 唯一, 服务端生成) */
    private String code;

    private Long formId;

    /** 冗余快照 FM-XXX */
    private String formCode;

    private String formName;

    /** 发起那一刻的 flow_def.version */
    private Integer defVersion;

    /** 流程快照 JSON 串 */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String nodes;

    /** 当前节点合格审批人 username 快照 (会签账; JSON 数组串) */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String nodeApprovers;

    /** 当前节点已通过者 (会签扣账; JSON 数组串) */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String nodePassed;

    /** 表单数据 JSON 对象串; 约定键 _files (附件对象数组 {name,size,type,path}, 前旧档为纯文件名) 读侧剥出, 不下发 */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String data;

    /** 摘要 (首字段值截断) */
    private String title;

    /** 0 审批中 1 已通过 2 已驳回 3 已撤回 */
    private Integer status;

    /** 1 起的节点序; 0=无当前节点 */
    private Integer currentSeq;

    /** 驳回意见 (驳回回发起人回显) */
    private String rejectReason;

    private Long initiatedBy;

    private String initiatorName;

    private LocalDateTime finishedAt;
}
