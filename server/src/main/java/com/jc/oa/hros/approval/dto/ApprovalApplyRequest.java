package com.jc.oa.hros.approval.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * POST /api/approval/form/apply 请求体 (发起审批单; V145 刀2 扩路由形态)。
 * approverUserIds V145 起可空: 命中路由规则时链由路由节点链物化, 请求链仅在
 * 「路由含申请人自选节点」时被消耗 / 「无任何路由」时整体兜底 (此时缺链 APR-1072)。
 * ccUserIds 申请人自选抄送 (与路由 cc 节点合并); ext 类型扩展 JSON 原文
 * (补卡 workDate/punchType 必填闸 APR-1082, punchedAt 服务端按当日排班落值不收前端;
 * 出差·外出 place 可选), 合法 JSON 对象闸在 Factory (OaJsonb 解析失败即拒)。
 * leaveType/startSlot/endSlot 为 V117 请假可选扩展, 值域闸在 ApprovalFactory;
 * amount V158 单据金额 (可空; 路由金额维条件匹配 + 薪酬审批型载荷 + 自定义型通用表单)。
 * attachments 本刀全类型通用附件 (元数据快照; 文件本体先走 /api/file/upload?biz=approval 落盘),
 * 闸在 ApprovalFactory (个数 + path 首段须 approval/)。
 * applicantUserId/applyTime/importBatch 仅 /api/approval/form/backfill (管理员补录, 企微导入试点
 * V277 D4) 消费: 原申请人 + 原发起时间 (ISO yyyy-MM-ddTHH:mm) + 导入批次 (非空 = 全链静默);
 * 普通 /apply 一律忽略这三键 (申请人与时刻取会话/服务端时钟)。
 */
public record ApprovalApplyRequest(
        @NotNull(message = "审批类型为必填") Integer formType,
        @Size(max = 10, message = "审批链至多 10 级")
        List<String> approverUserIds,
        /** 单人节点发起选定 (刀①: 范围解析多人时每个此类节点须在范围内选 1 人;
         *  与 approverUserIds 队列分离 —— 单人选定不吃自选追加语义) */
        @Size(max = 10, message = "单人节点至多 10 个")
        List<String> singleUserIds,
        /** 申请事由 (内置型必填 —— 闸在 Factory; 自定义型可空, 要事由就在模板里加多行输入) */
        @Size(max = 500, message = "申请事由过长") String reason,
        /** 开始日期 (内置型必填 —— 闸在 Factory; 自定义型可空) */
        @Size(max = 20, message = "开始日期过长") String startDate,
        @Size(max = 20, message = "结束日期过长") String endDate,
        Integer leaveType,
        Integer startSlot,
        Integer endSlot,
        @Size(max = 20, message = "抄送人至多 20 人")
        List<String> ccUserIds,
        @Size(max = 2000, message = "扩展字段过长") String ext,
        BigDecimal amount,
        @Size(max = 10, message = "附件至多 10 个")
        List<AttachmentInput> attachments,
        /** 补录: 原申请人 sys_user id (仅 /backfill; 见类注释) */
        Long applicantUserId,
        /** 补录: 原发起时间 ISO 原文 (仅 /backfill) */
        @Size(max = 30, message = "原发起时间过长") String applyTime,
        /** 补录: 导入批次标记 (仅 /backfill; 非空 = 全链静默) */
        @Size(max = 64, message = "导入批次过长") String importBatch) {

    /** 附件元数据项 (与 settle 附件项同形; id 前端随机串, path = FileStore 相对路径) */
    public record AttachmentInput(
            String id,
            String name,
            String type,
            Long size,
            String at,
            String by,
            String path) {
    }
}
