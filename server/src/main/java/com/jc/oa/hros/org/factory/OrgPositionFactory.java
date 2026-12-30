package com.jc.oa.hros.org.factory;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.dto.PositionSaveInput;
import com.jc.oa.hros.org.entity.OrgPositionEntity;
import com.jc.oa.hros.org.entity.OrgPositionHistoryEntity;
import com.jc.oa.hros.org.enums.OrgPositionStatusEnum;
import org.springframework.stereotype.Component;

/**
 * 岗位写路径实体造行单源 (红线 E20: new + set 住 factory/)。
 * create = 新增 (status=启用); patch = 编辑 (只带 id, 生命周期列由调用方按当前行回填,
 * 避免编辑把停用周期冲掉); history = 留痕只插行。
 */
@Component
public class OrgPositionFactory {

    /** 新增岗位行 (state 字段已在写服务解析; openDate 缺省今天) */
    public OrgPositionEntity create(PositionSaveInput f) {
        OrgPositionEntity e = base(f);
        e.setStatus(f.status() == null ? OrgPositionStatusEnum.OPEN.code() : f.status());
        return e;
    }

    /** 编辑岗位行 (id + 全字段; 未变字段由写服务按当前行回填) */
    public OrgPositionEntity patch(Long id, PositionSaveInput f) {
        OrgPositionEntity e = base(f);
        e.setId(id);
        e.setStatus(f.status());
        return e;
    }

    /** 留痕行 (append-only; created_at 即 add_dt 毫秒来源) */
    public OrgPositionHistoryEntity history(Long jobTitleId, String content) {
        OrgPositionHistoryEntity e = new OrgPositionHistoryEntity();
        e.setJobTitleId(jobTitleId);
        e.setContent(content);
        return e;
    }

    /** 共用字段装配 (工厂内唯一 new 点) */
    private OrgPositionEntity base(PositionSaveInput f) {
        OrgPositionEntity e = new OrgPositionEntity();
        applyTexts(e, f);
        applyRefs(e, f);
        applyFlags(e, f);
        e.setOpenDate(f.openDate());
        e.setCloseDate(f.closeDate());
        e.setCloseReason(OaTexts.text(f.closeReason()));
        e.setOnDutyCount(f.onDutyCount());
        return e;
    }

    private static void applyTexts(OrgPositionEntity e, PositionSaveInput f) {
        e.setName(OaTexts.text(f.name()));
        e.setJobTitleNumber(OaTexts.text(f.jobTitleNumber()));
        e.setAlias(OaTexts.text(f.alias()));
        e.setDuty(f.duty());
        e.setEducationRequirement(OaTexts.text(f.educationRequirement()));
        e.setJobTitleRequirement(OaTexts.text(f.jobTitleRequirement()));
        e.setParentJobTitleText(OaTexts.text(f.parentJobTitleText()));
        e.setChildrenJobTitleText(OaTexts.text(f.childrenJobTitleText()));
        e.setRemark(OaTexts.text(f.remark()));
    }

    private static void applyRefs(OrgPositionEntity e, PositionSaveInput f) {
        e.setJobTitleGroupId(f.jobTitleGroupId());
        e.setDepartmentId(f.departmentId());
        e.setDefaultJobLevelId(f.defaultJobLevelId());
        e.setJobLevelTopId(f.jobLevelTopId());
        e.setJobLevelFloorId(f.jobLevelFloorId());
    }

    private static void applyFlags(OrgPositionEntity e, PositionSaveInput f) {
        e.setIsManagement(Boolean.TRUE.equals(f.isManagement()));
        e.setIsKeyRole(Boolean.TRUE.equals(f.isKeyRole()));
        e.setIsDeveloper(Boolean.TRUE.equals(f.isDeveloper()));
    }
}
