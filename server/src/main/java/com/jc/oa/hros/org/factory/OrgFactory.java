package com.jc.oa.hros.org.factory;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.DepartmentSaveRequest;
import com.jc.oa.hros.org.entity.OrgChangeHistoryEntity;
import com.jc.oa.hros.org.entity.OrgDepartmentEntity;
import com.jc.oa.hros.org.entity.OrgJobCategoryEntity;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.stereotype.Component;

/**
 * 组织架构域写路径实体造行单源 (红线 E20: new + set 住 factory/)。
 * 文本 trim + 可空列 blankToNull + 数值缺省/非负闸全部在这里收口, 写服务只管编排与查重。
 * 返回实体不带 id, 更新场景由 WriteService 补 id 后 updateById。
 */
@Component
public class OrgFactory {

    /**
     * 部门实体 (parentId 已由写服务解析校验后传入, null = 根)。
     * 名称禁「/」与简称长度带照实测 §7.1/§2.1; serial_no 可空 (add 必填仅 name, 传了才查重);
     * category 缺省 = 部门 (is_default), 合法性守卫在写服务。
     */
    public OrgDepartmentEntity department(DepartmentSaveRequest req, Long parentId) {
        String name = norm(req.name());
        if (name.contains(OrgConstants.NAME_FORBIDDEN_CHAR)) {
            throw OrgErrorCode.DEPARTMENT_NAME_FORBIDDEN.of();
        }
        String shortName = nullable(req.shortName());
        if (shortName != null
                && (shortName.length() < OrgConstants.DEPT_SHORT_MIN_LEN
                || shortName.length() > OrgConstants.DEPT_SHORT_MAX_LEN)) {
            throw OrgErrorCode.DEPARTMENT_SHORT_NAME_INVALID.of();
        }
        OrgDepartmentEntity e = new OrgDepartmentEntity();
        e.setParentId(parentId);
        e.setName(name);
        e.setSerialNo(shortText(req.serialNo()));
        e.setShortName(shortName);
        e.setCategory(req.category() == null ? OrgConstants.ORG_TYPE_DEPARTMENT : req.category());
        e.setAbility(nullable(req.ability()));
        e.setDescription(nullable(req.description()));
        e.setRemark(nullable(req.remark()));
        e.setIsVirtual(req.isVirtual() != null && req.isVirtual());
        e.setLeaderName(nullable(req.leaderName()));
        e.setBranchLeaderName(nullable(req.branchLeaderName()));
        e.setSort(req.sort() == null ? OrgConstants.DEFAULT_SORT : req.sort());
        return e;
    }

    /** 停用日期必填解析 (§7.1 close_date 必填; 非法/空同码 ORG-1017) */
    public static LocalDate closeDate(String raw) {
        LocalDate date = OaTime.parseDate(raw);
        if (date == null) {
            throw OrgErrorCode.DEPARTMENT_CLOSE_DATE_INVALID.of();
        }
        return date;
    }

    /** 还原启用日期必填解析 (ORG-1019) */
    public static LocalDate openDate(String raw) {
        LocalDate date = OaTime.parseDate(raw);
        if (date == null) {
            throw OrgErrorCode.DEPARTMENT_OPEN_DATE_INVALID.of();
        }
        return date;
    }

    /**
     * 还原名称一致性闸: 任务书口径 name 必须与当前名一致 (原站「还原时可改名」不复刻),
     * 前端把停用前名称回填到表单, 不一致即拒。
     */
    public static void requireSameName(String requested, String current) {
        if (!OaTexts.trim(requested).equals(OaTexts.text(current))) {
            throw OrgErrorCode.DEPARTMENT_REOPEN_NAME_MISMATCH.of();
        }
    }

    /** 变更留痕行造行 (append-only; 同一停用动作多节点共用同一个时间戳) */
    public static OrgChangeHistoryEntity changeHistory(Long departmentId, String content, LocalDateTime at) {
        OrgChangeHistoryEntity e = new OrgChangeHistoryEntity();
        e.setDepartmentId(departmentId);
        e.setContent(content);
        e.setCreatedAt(at);
        return e;
    }

    /** 可空短文本: trim 后空串落 null (编码族列允许未填) */
    private static String shortText(String value) {
        return OaTexts.blankToNull(OaTexts.trim(value));
    }

    /** 岗位类别实体 (批量 add 只带 title/上级; code 是骨架列无原站对应, 落空串见 V132) */
    public OrgJobCategoryEntity category(String title, Long parentId) {
        OrgJobCategoryEntity e = new OrgJobCategoryEntity();
        e.setParentId(parentId);
        e.setName(norm(title));
        e.setCode(OaConstants.EMPTY);
        e.setSort(OrgConstants.DEFAULT_SORT);
        return e;
    }

    /** 必填文本: trim 后回原值 (空值已由请求体 @NotBlank 拦) */
    private static String norm(String value) {
        return OaTexts.text(OaTexts.trim(value));
    }

    /** 可选文本: 空串落 null (库列可空, 读侧 OaTexts.text 归一回 "") */
    private static String nullable(String value) {
        return OaTexts.blankToNull(OaTexts.trim(value));
    }
}
