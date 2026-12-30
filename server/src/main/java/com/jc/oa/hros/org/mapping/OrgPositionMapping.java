package com.jc.oa.hros.org.mapping;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.OrgChangeHistoryView;
import com.jc.oa.hros.org.dto.OrgPositionOptionView;
import com.jc.oa.hros.org.dto.PositionStatsView;
import com.jc.oa.hros.org.dto.PositionView;
import com.jc.oa.hros.org.entity.OrgPositionEntity;
import com.jc.oa.hros.org.entity.OrgPositionHistoryEntity;
import com.jc.oa.hros.org.enums.OrgPositionStatusEnum;

/**
 * 岗位读映射单源 (红线 E20: 纯函数 entity→view). 统计列与维名由查询侧一次反查后
 * 参数化传入; 旧 web 别名与真值同源复制, 不做二次推导。
 */
public final class OrgPositionMapping {

    private OrgPositionMapping() {
    }

    /** 岗位行视图 (stats 含在职统计列/维名; categoryName 仅旧 web 别名用; postRoleName 刀2 回显) */
    public static PositionView positionView(OrgPositionEntity p, PositionStatsView stats,
            String categoryName, String postRoleName) {
        int status = p.getStatus() == null ? OrgPositionStatusEnum.OPEN.code() : p.getStatus();
        int onDuty = p.getOnDutyCount() == null ? 0 : p.getOnDutyCount();
        return new PositionView(p.getId(), OaTexts.text(p.getName()),
                OaTexts.text(p.getJobTitleNumber()), OaTexts.text(p.getAlias()),
                p.getJobTitleGroupId(), OaTexts.text(stats.jobTitleGroupFullname()),
                p.getDepartmentId(), OaTexts.text(stats.departmentName()),
                OaTexts.text(p.getDuty()), OaTexts.text(p.getEducationRequirement()),
                OaTexts.text(p.getJobTitleRequirement()),
                Boolean.TRUE.equals(p.getIsManagement()),
                Boolean.TRUE.equals(p.getIsKeyRole()),
                Boolean.TRUE.equals(p.getIsDeveloper()), status,
                p.getOpenDate(), p.getCloseDate(), OaTexts.text(p.getCloseReason()),
                p.getDefaultJobLevelId(), p.getJobLevelTopId(), p.getJobLevelFloorId(),
                OaTexts.text(p.getParentJobTitleText()),
                OaTexts.text(p.getChildrenJobTitleText()), OaTexts.text(p.getRemark()),
                sortText(p.getId()), addDt(p),
                stats.currentEmpCount(), stats.fullEmpCount(), stats.onleaveEmpCount(),
                stats.departingEmpCount(), stats.intentEmpCount(), stats.subEmpCount(),
                stats.depSet(),
                OaTexts.text(p.getJobTitleNumber()), p.getJobTitleGroupId(),
                OaTexts.text(categoryName), OaTexts.text(p.getDuty()),
                p.getDefaultJobLevelId(), onDuty, OaTexts.text(postRoleName));
    }

    /** 岗位候选行 (数据源单源刀): 窄投影直投, 维名/统计列不带 —— 下拉只要 id/名称/编号/部门/状态 */
    public static OrgPositionOptionView positionOptionView(OrgPositionEntity p) {
        int status = p.getStatus() == null ? OrgPositionStatusEnum.OPEN.code() : p.getStatus();
        return new OrgPositionOptionView(p.getId(), OaTexts.text(p.getName()),
                OaTexts.text(p.getJobTitleNumber()), p.getDepartmentId(), status);
    }

    /** 留痕行视图 (原站 job_title/history/list 与部门 history 同形: content + add_dt 毫秒) */
    public static OrgChangeHistoryView positionHistoryView(OrgPositionHistoryEntity h) {
        Long millis = h.getCreatedAt() == null ? null
                : h.getCreatedAt().atZone(OaTime.ZONE).toInstant().toEpochMilli();
        return new OrgChangeHistoryView(OaTexts.text(h.getContent()), OaConstants.EMPTY,
                OaConstants.EMPTY, OaConstants.EMPTY, millis);
    }

    /** sort_text 原站 "9999"+8 位数字 (建档自增形态); id 缺失回 12 个 0 的兜底 */
    private static String sortText(Long id) {
        return id == null ? OrgConstants.POSITION_SORT_TEXT_DEFAULT
                : String.format(OrgConstants.POSITION_SORT_TEXT, id);
    }

    /** 建档时间 → 毫秒 (原站 add_dt) */
    private static Long addDt(OrgPositionEntity p) {
        return p.getCreatedAt() == null ? null
                : p.getCreatedAt().atZone(OaTime.ZONE).toInstant().toEpochMilli();
    }
}
