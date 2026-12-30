package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.OrgIdRequest;
import com.jc.oa.hros.org.dto.PositionSaveInput;
import com.jc.oa.hros.org.dto.PositionSaveRequest;
import com.jc.oa.hros.org.dto.PositionView;
import com.jc.oa.hros.org.entity.OrgPositionEntity;
import com.jc.oa.hros.org.enums.OrgPositionStatusEnum;
import com.jc.oa.hros.org.factory.OrgPositionFactory;
import com.jc.oa.hros.org.mapper.OrgPositionMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.LocalDate;
import java.util.Objects;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 岗位写服务: 新增/编辑 (全字段 + 编号唯一 + 维表存在性; add 仅 name 必填)、删除。
 * 编辑合并语义: 请求未出现的键保留原值, 空串清空可空外键/文本 (见 PositionSaveRequest);
 * 生命周期列 (status/closeDate/closeReason) 编辑时按当前行回填, 只由停用/还原改写。
 */
@Service
@RequiredArgsConstructor
public class OrgPositionWriteService {

    private final OrgPositionMapper positionMapper;
    private final OrgPositionQueryService queryService;
    private final OrgJobCategoryQueryService categoryQueryService;
    private final OrgDepartmentQueryService departmentQueryService;
    private final OrgJobLevelQueryService jobLevelQueryService;
    private final OrgPositionFactory factory;
    private final OrgPositionHistoryWriteService historyWriteService;
    private final OrgPositionRelationWriteService relationWriteService;

    /** 新增/编辑合一: id 空 = 插入; 回读全字段行视图 (含统计列) */
    @Transactional
    public PositionView save(PositionSaveRequest req) {
        Long selfId = requireSelfId(req.id());
        OrgPositionEntity current = selfId == null ? null
                : OrgErrorCode.POSITION_NOT_FOUND.require(queryService.findOrNull(selfId));
        PositionSaveInput fields = resolveFields(req, current);
        assertNumberUnique(fields.jobTitleNumber(), current);
        OrgPositionEntity entity = current == null
                ? factory.create(fields) : factory.patch(current.getId(), fields);
        if (current == null) {
            positionMapper.insert(entity);
        } else {
            positionMapper.updateById(entity);
        }
        recordSaveHistory(current, entity);
        return queryService.toView(OrgErrorCode.POSITION_NOT_FOUND.require(
                positionMapper.selectById(entity.getId())));
    }

    /** 删除: 先摘汇报关系边 (对方岗位的快照同步刷新), 再逻辑删 */
    @Transactional
    public void delete(OrgIdRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        OrgErrorCode.POSITION_NOT_FOUND.require(queryService.findOrNull(id));
        relationWriteService.detach(id);
        positionMapper.deleteById(id);
    }

    /** 请求字段解析 + 合并 (名称/编号/维表外键/标记/日期) */
    private PositionSaveInput resolveFields(PositionSaveRequest req, OrgPositionEntity current) {
        String duty = firstPresent(req.duty(), req.description());
        return new PositionSaveInput(
                OaTexts.trim(req.name()),
                resolveNumber(req, current),
                textOr(req.alias(), current == null ? null : current.getAlias()),
                resolveGroup(req, current),
                resolveDepartment(req, current),
                duty == null ? (current == null ? null : current.getDuty())
                        : OaTexts.blankToNull(duty),
                textOr(req.educationRequirement(),
                        current == null ? null : current.getEducationRequirement()),
                textOr(req.jobTitleRequirement(),
                        current == null ? null : current.getJobTitleRequirement()),
                boolOr(req.isManagement(), current == null ? null : current.getIsManagement()),
                boolOr(req.isKeyRole(), current == null ? null : current.getIsKeyRole()),
                boolOr(req.isDeveloper(), current == null ? null : current.getIsDeveloper()),
                current == null ? OrgPositionStatusEnum.OPEN.code() : current.getStatus(),
                resolveOpenDate(req.openDate(), current),
                current == null ? null : current.getCloseDate(),
                current == null ? null : current.getCloseReason(),
                resolveDefaultLevel(req, current),
                resolveTopLevel(req, current),
                resolveFloorLevel(req, current),
                textOr(req.parentJobTitleText(),
                        current == null ? null : current.getParentJobTitleText()),
                textOr(req.childrenJobTitleText(),
                        current == null ? null : current.getChildrenJobTitleText()),
                textOr(req.remark(), current == null ? null : current.getRemark()),
                resolveOnDuty(req, current));
    }

    /** 在职统计列 (旧 web 字段): 缺省 0/保留原值, 负值 ORG-1023 */
    private static int resolveOnDuty(PositionSaveRequest req, OrgPositionEntity current) {
        Integer value = req.onDutyCount() == null
                ? (current == null ? 0 : current.getOnDutyCount()) : req.onDutyCount();
        if (value == null || value < 0) {
            throw OrgErrorCode.POSITION_ON_DUTY_INVALID.of();
        }
        return value;
    }

    /** 编号: 新键优先, 旧 code 兜底; 未传 = 保留原值 (空串 = 清空, 不参与唯一闸) */
    private static String resolveNumber(PositionSaveRequest req, OrgPositionEntity current) {
        String raw = firstPresent(req.jobTitleNumber(), req.code());
        return raw == null ? OaTexts.text(current == null ? null : current.getJobTitleNumber())
                : OaTexts.trim(raw);
    }

    private Long resolveGroup(PositionSaveRequest req, OrgPositionEntity current) {
        String raw = firstPresent(req.jobTitleGroupId(), req.categoryId());
        return resolveId(raw, current == null ? null : current.getJobTitleGroupId(),
                OrgErrorCode.CATEGORY_NOT_FOUND, categoryQueryService::findOrNull);
    }

    private Long resolveDepartment(PositionSaveRequest req, OrgPositionEntity current) {
        return resolveId(req.departmentId(), current == null ? null : current.getDepartmentId(),
                OrgErrorCode.DEPARTMENT_NOT_FOUND, departmentQueryService::findOrNull);
    }

    private Long resolveDefaultLevel(PositionSaveRequest req, OrgPositionEntity current) {
        String raw = firstPresent(req.defaultJobLevelId(), req.jobLevelId());
        return resolveId(raw, current == null ? null : current.getDefaultJobLevelId(),
                OrgErrorCode.JOB_LEVEL_NOT_FOUND, jobLevelQueryService::findOrNull);
    }

    private Long resolveTopLevel(PositionSaveRequest req, OrgPositionEntity current) {
        return resolveId(req.jobLevelTopId(),
                current == null ? null : current.getJobLevelTopId(),
                OrgErrorCode.JOB_LEVEL_NOT_FOUND, jobLevelQueryService::findOrNull);
    }

    private Long resolveFloorLevel(PositionSaveRequest req, OrgPositionEntity current) {
        return resolveId(req.jobLevelFloorId(),
                current == null ? null : current.getJobLevelFloorId(),
                OrgErrorCode.JOB_LEVEL_NOT_FOUND, jobLevelQueryService::findOrNull);
    }

    /** 可空外键解析: 未传 (null) 保留原值; 空串清除; 非数字/查无同折该维错误码 */
    private static Long resolveId(String raw, Long fallback, OrgErrorCode error,
            Function<Long, ?> finder) {
        if (raw == null) {
            return fallback;
        }
        Long id = OrgIdUtils.parseOrNull(raw);
        if (id == null && OaTexts.hasText(raw)) {
            throw error.of();
        }
        if (id != null) {
            error.require(finder.apply(id));
        }
        return id;
    }

    /** 启用日期: 传了须合法; 未传编辑保留原值、新增落今天 */
    private static LocalDate resolveOpenDate(String raw, OrgPositionEntity current) {
        if (OaTexts.hasText(raw)) {
            LocalDate date = OaTime.parseDate(raw);
            if (date == null) {
                throw OrgErrorCode.POSITION_OPEN_DATE_INVALID.of();
            }
            return date;
        }
        return current == null || current.getOpenDate() == null
                ? OaTime.today() : current.getOpenDate();
    }

    /** 编号非空时未删行内唯一 (有意偏离原站「不查重」, 见 V131 头注) */
    private void assertNumberUnique(String number, OrgPositionEntity self) {
        if (!OaTexts.hasText(number)) {
            return;
        }
        var q = Wrappers.<OrgPositionEntity>lambdaQuery()
                .eq(OrgPositionEntity::getJobTitleNumber, number);
        if (self != null) {
            q.ne(OrgPositionEntity::getId, self.getId());
        }
        if (positionMapper.selectCount(q) > 0) {
            throw OrgErrorCode.POSITION_CODE_EXISTS.of(number);
        }
    }

    /** 新增写「创建了岗位」; 改名写改名留痕 (其余字段编辑不留痕, 原站未观测) */
    private void recordSaveHistory(OrgPositionEntity current, OrgPositionEntity entity) {
        String actor = ActorUtils.nicknameOrSystem();
        if (current == null) {
            historyWriteService.record(entity.getId(), String.format(
                    OrgConstants.HISTORY_POSITION_CREATE, actor,
                    OaTexts.text(entity.getName())));
        } else if (!Objects.equals(current.getName(), entity.getName())) {
            historyWriteService.record(entity.getId(), String.format(
                    OrgConstants.HISTORY_POSITION_RENAME, actor,
                    OaTexts.text(current.getName()), OaTexts.text(entity.getName())));
        }
    }

    /** id 解析: 空 = 新增; 传了非数字与查无同折 ORG-1021 (不静默当新增) */
    private static Long requireSelfId(String rawId) {
        if (!OaTexts.hasText(rawId)) {
            return null;
        }
        Long id = OrgIdUtils.parseOrNull(rawId);
        if (id == null) {
            throw OrgErrorCode.POSITION_NOT_FOUND.of();
        }
        return id;
    }

    private static String firstPresent(String primary, String legacy) {
        return primary != null ? primary : legacy;
    }

    private static String textOr(String value, String fallback) {
        return value == null ? OaTexts.text(fallback) : OaTexts.trim(value);
    }

    private static Boolean boolOr(Boolean value, Boolean fallback) {
        return value != null ? value : Boolean.TRUE.equals(fallback);
    }
}
