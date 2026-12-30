package com.jc.oa.base.factory;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jc.oa.base.BaseConstants;
import com.jc.oa.base.dto.BaseTaskSaveRequest;
import com.jc.oa.base.entity.BaseTaskDailyEntity;
import com.jc.oa.base.entity.BaseTaskDailyLogEntity;
import com.jc.oa.base.entity.BaseTaskEntity;
import com.jc.oa.base.entity.BaseTaskMemberEntity;
import com.jc.oa.base.entity.BaseTaskSettleEntity;
import com.jc.oa.base.entity.BaseTaskSettleLogEntity;
import com.jc.oa.base.entity.BaseTaskSettleRowEntity;
import com.jc.oa.base.entity.BaseInfoEntity;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.base.OaTexts;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.StringJoiner;

/**
 * 基地域造行 Factory (写路径 new+set 单源; 发号/查重留 service)。
 * 量结留痕 content 的 JSONB 形状契约 (V233):
 *   settle_log.content = [{empId, empName, overQty}] (人×任务×单位×当月超量值全量快照)
 */
public final class BaseTaskFactory {

    /** 任务展示标题: 自填优先, 回落「项目名×基地名」 */
    public static String taskTitle(String raw, String projectName, String baseName) {
        String text = OaTexts.blankToNull(OaTexts.trim(raw));
        return text == null ? String.format(BaseConstants.FMT_TASK_TITLE, projectName, baseName) : text;
    }

    /** 新建老任务行 (一任务一条计价配置: 组合三键 + 预估量; 状态进行中。
     *  V238 定案 20: 保底量不随下发 (列默认 0, 负责人后设), est_qty 随下发可空仅参考) */
    public static BaseTaskEntity task(long projectId, long baseId, BaseTaskSaveRequest req,
            String projectName, String baseName) {
        BaseTaskEntity entity = new BaseTaskEntity();
        entity.setProjectId(projectId);
        entity.setBaseId(baseId);
        entity.setTitle(taskTitle(req.title(), projectName, baseName));
        entity.setStatus(1);
        entity.setDataType(OaTexts.blankToNull(OaTexts.trim(req.dataType())));
        entity.setUnit(OaTexts.blankToNull(OaTexts.trim(req.unit())));
        entity.setStage(OaTexts.blankToNull(OaTexts.trim(req.stage())));
        entity.setEstQty(req.estQty());
        entity.setRemark(OaTexts.blankToNull(OaTexts.trim(req.remark())));
        entity.setTaskType(BaseConstants.TASK_TYPE_LEGACY);
        entity.setCalcPerf(Boolean.TRUE);
        return entity;
    }

    /** 新建基地经营任务行 (V457: 绑定执行计价明细 id, 允许同明细多任务, calcPerf 标明是否计算绩效) */
    public static BaseTaskEntity operatingTask(long projectId, long baseId, long pricingDetailId,
            String title, String dataType, String unit, String stage, BigDecimal estQty,
            Long leaderEmpId, String leaderName, boolean calcPerf, String remark,
            String projectName, String baseName) {
        BaseTaskEntity entity = new BaseTaskEntity();
        entity.setProjectId(projectId);
        entity.setBaseId(baseId);
        entity.setPricingDetailId(pricingDetailId);
        entity.setTitle(taskTitle(title, projectName, baseName));
        entity.setStatus(1);
        entity.setDataType(OaTexts.blankToNull(OaTexts.trim(dataType)));
        entity.setUnit(OaTexts.blankToNull(OaTexts.trim(unit)));
        entity.setStage(OaTexts.blankToNull(OaTexts.trim(stage)));
        entity.setEstQty(estQty);
        entity.setLeaderEmpId(leaderEmpId);
        entity.setLeaderName(OaTexts.blankToNull(OaTexts.trim(leaderName)));
        entity.setCalcPerf(calcPerf);
        entity.setRemark(OaTexts.blankToNull(OaTexts.trim(remark)));
        entity.setTaskType(BaseConstants.TASK_TYPE_OPERATING);
        entity.setFloorQty(BigDecimal.ZERO);
        return entity;
    }

    /** 基地档案桩 (V221: 名称自有列必填, deptId 可空 = 未挂接, code 已由 service 定号; V451: operatingEnabled 默认关闭) */
    public static BaseInfoEntity base(Long deptId, String name, String code, Integer status,
            String remark, Boolean operatingEnabled) {
        BaseInfoEntity entity = new BaseInfoEntity();
        entity.setDeptId(deptId);
        entity.setName(OaTexts.trim(name));
        entity.setCode(OaTexts.trim(code));
        entity.setStatus(status);
        entity.setRemark(OaTexts.blankToNull(OaTexts.trim(remark)));
        entity.setOperatingEnabled(Boolean.TRUE.equals(operatingEnabled));
        return entity;
    }

    public static BaseTaskMemberEntity member(long taskId, long empId, String empName,
            LocalDate joinDate) {
        BaseTaskMemberEntity entity = new BaseTaskMemberEntity();
        entity.setTaskId(taskId);
        entity.setEmpId(empId);
        entity.setEmpName(empName);
        entity.setJoinDate(joinDate);
        return entity;
    }

    public static BaseTaskDailyEntity daily(long taskId, long empId, String empName,
            LocalDate reportDate, BigDecimal qty) {
        BaseTaskDailyEntity entity = new BaseTaskDailyEntity();
        entity.setTaskId(taskId);
        entity.setEmpId(empId);
        entity.setEmpName(empName);
        entity.setReportDate(reportDate);
        entity.setQty(qty);
        return entity;
    }

    /** 量变留痕行 (V238 定案 15: 值变即落痕不抵消; 首次填报 oldQty = NULL) */
    public static BaseTaskDailyLogEntity dailyLog(long taskId, long empId, String empName,
            LocalDate reportDate, BigDecimal oldQty, BigDecimal newQty,
            boolean selfFlag, String operatorName) {
        BaseTaskDailyLogEntity entity = new BaseTaskDailyLogEntity();
        entity.setTaskId(taskId);
        entity.setEmpId(empId);
        entity.setEmpName(empName);
        entity.setReportDate(reportDate);
        entity.setOldQty(oldQty);
        entity.setNewQty(newQty);
        entity.setSelfFlag(selfFlag);
        entity.setOperatorName(operatorName);
        return entity;
    }

    public static BaseTaskSettleEntity settle(long taskId, String ym,
            Long settledBy, String settledName, LocalDateTime now) {
        BaseTaskSettleEntity entity = new BaseTaskSettleEntity();
        entity.setTaskId(taskId);
        entity.setYm(ym);
        entity.setSettledBy(settledBy);
        entity.setSettledName(settledName);
        entity.setSettledAt(now);
        return entity;
    }

    public static BaseTaskSettleRowEntity settleRow(long settleId, long empId, String empName,
            BigDecimal overQty) {
        BaseTaskSettleRowEntity entity = new BaseTaskSettleRowEntity();
        entity.setSettleId(settleId);
        entity.setEmpId(empId);
        entity.setEmpName(empName);
        entity.setOverQty(overQty);
        return entity;
    }

    /** 量结留痕快照 (人×任务×单位×当月超量值; append-only, 重结不覆盖) */
    public static BaseTaskSettleLogEntity settleLog(long taskId, String ym,
            List<BaseTaskSettleRowEntity> rows, String operatorName) {
        ArrayNode arr = OaJsonb.mapper().createArrayNode();
        for (BaseTaskSettleRowEntity row : rows) {
            ObjectNode node = arr.addObject();
            node.put(BaseConstants.KEY_EMP_ID, row.getEmpId());
            node.put(BaseConstants.KEY_EMP_NAME, row.getEmpName());
            node.put(BaseConstants.KEY_OVER_QTY, row.getOverQty());
        }
        BaseTaskSettleLogEntity entity = new BaseTaskSettleLogEntity();
        entity.setTaskId(taskId);
        entity.setYm(ym);
        entity.setContent(OaJsonb.write(arr));
        entity.setOperatorName(operatorName);
        return entity;
    }

    /** 组合展示键「类型/单位/工序」(空段省略; 列表行内词面) */
    public static String comboText(String dataType, String unit, String stage) {
        StringJoiner joiner = new StringJoiner(BaseConstants.SEPARATOR_COMBO);
        for (String seg : new String[]{dataType, unit, stage}) {
            String text = OaTexts.text(seg);
            if (!text.isEmpty()) {
                joiner.add(text);
            }
        }
        return joiner.toString();
    }

    private BaseTaskFactory() {
    }
}
