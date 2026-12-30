package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.JobLevelBulkAddRequest;
import com.jc.oa.hros.org.dto.JobLevelBulkAddResultView;
import com.jc.oa.hros.org.dto.JobLevelSaveRequest;
import com.jc.oa.hros.org.dto.JobLevelTemplateRequest;
import com.jc.oa.hros.org.dto.JobLevelTemplateResultView;
import com.jc.oa.hros.org.dto.JobLevelView;
import com.jc.oa.hros.org.dto.OrgIdRequest;
import com.jc.oa.hros.org.entity.OrgJobChannelEntity;
import com.jc.oa.hros.org.entity.OrgJobGroupEntity;
import com.jc.oa.hros.org.entity.OrgJobLevelEntity;
import com.jc.oa.hros.org.entity.OrgPositionEntity;
import com.jc.oa.hros.org.factory.OrgJobLevelFactory;
import com.jc.oa.hros.org.mapper.OrgJobChannelMapper;
import com.jc.oa.hros.org.mapper.OrgJobLevelMapper;
import com.jc.oa.hros.org.mapper.OrgPositionMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 职级写服务: 新增/编辑 (通道/分组/职等归位)、按职等批量建级、模板套用、删除引用拦截。
 * 旧「序列 × 档级」调用方按 seriesName 自动落/建通道; 新口必须显式挂通道 (ORG-1064)。
 */
@Service
@RequiredArgsConstructor
public class OrgJobLevelWriteService {

    private final OrgJobLevelMapper jobLevelMapper;
    private final OrgJobChannelMapper channelMapper;
    private final OrgPositionMapper positionMapper;
    private final OrgJobLevelQueryService queryService;
    private final OrgJobChannelQueryService channelQueryService;
    private final OrgJobLevelFactory factory;

    /** 新增/编辑合一: id 空 = 插入; 回读带通道/分组名的行视图 */
    @Transactional
    public JobLevelView save(JobLevelSaveRequest req) {
        Long selfId = OrgIdUtils.parseOrNull(req.id());
        OrgJobLevelEntity current = selfId == null ? null
                : OrgErrorCode.JOB_LEVEL_NOT_FOUND.require(queryService.findOrNull(selfId));
        OrgJobChannelEntity channel = resolveChannel(req);
        OrgJobGroupEntity group = resolveGroup(req.groupId(), channel.getId());
        int grade = resolveGrade(req);
        assertCodeUnique(req.code(), current);
        Long groupId = group == null ? null : group.getId();
        OrgJobLevelEntity entity = factory.level(req, channel.getId(), groupId, grade);
        if (current == null) {
            jobLevelMapper.insert(entity);
        } else {
            entity.setId(current.getId());
            jobLevelMapper.updateById(entity);
        }
        return queryService.toView(
                OrgErrorCode.JOB_LEVEL_NOT_FOUND.require(jobLevelMapper.selectById(entity.getId())));
    }

    /**
     * 删除: 岗位任一职级键引用 (默认/上限/下限) → ORG-1067 (原站 10208 语义); 全空才逻辑删。
     */
    @Transactional
    public void delete(OrgIdRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        OrgErrorCode.JOB_LEVEL_NOT_FOUND.require(queryService.findOrNull(id));
        if (positionMapper.selectCount(Wrappers.<OrgPositionEntity>lambdaQuery()
                .and(w -> w.eq(OrgPositionEntity::getDefaultJobLevelId, id)
                        .or().eq(OrgPositionEntity::getJobLevelTopId, id)
                        .or().eq(OrgPositionEntity::getJobLevelFloorId, id))) > 0) {
            throw OrgErrorCode.JOB_LEVEL_POSITION_OCCUPIED.of();
        }
        jobLevelMapper.deleteById(id);
    }

    /**
     * 按职等批量建级: 命名「分组名-职等」, 无分组按通道名; 已占用职等跳过 (重复点击幂等,
     * 属沙箱裁量 —— 原站是否允许同通道重复职等未观测)。
     */
    @Transactional
    public JobLevelBulkAddResultView bulkAdd(JobLevelBulkAddRequest req) {
        Long channelId = OrgIdUtils.parseOrNull(req.channelId());
        OrgJobChannelEntity channel = OrgErrorCode.JOB_CHANNEL_NOT_FOUND.require(
                channelQueryService.findChannelOrNull(channelId));
        OrgJobGroupEntity group = resolveGroup(req.groupId(), channel.getId());
        String prefix = group == null ? OaTexts.text(channel.getName()) : OaTexts.text(group.getName());
        Set<Integer> grades = normalizedGrades(req.grades());
        Set<Integer> used = queryService.usedGrades(channel.getId());
        List<OrgJobLevelEntity> created = new ArrayList<>();
        for (Integer grade : grades) {
            if (used.contains(grade)) {
                continue;
            }
            String name = String.format(OrgConstants.JOB_LEVEL_BULK_NAME, prefix, grade);
            OrgJobLevelEntity entity = factory.bulkLevel(name, channel.getId(),
                    group == null ? null : group.getId(), grade);
            jobLevelMapper.insert(entity);
            created.add(entity);
        }
        return new JobLevelBulkAddResultView(created.size(), queryService.toViews(created));
    }

    /**
     * 模板库套用: 原站三枚举只采到 default_solo_template 的「管理通道 6 级」载荷,
     * 其余两 id 明拒 (ORG-1066); 直接落库无预览照原站, 同名通道复用、已占职等跳过。
     */
    @Transactional
    public JobLevelTemplateResultView applyTemplate(JobLevelTemplateRequest req) {
        if (!OrgConstants.JOB_LEVEL_TEMPLATE_SOLO.equals(OaTexts.trim(req.id()))) {
            throw OrgErrorCode.JOB_LEVEL_TEMPLATE_NOT_FOUND.of();
        }
        OrgJobChannelEntity channel = channelByNameOrCreate(
                OrgConstants.JOB_LEVEL_TEMPLATE_CHANNEL, false);
        Set<Integer> used = queryService.usedGrades(channel.getId());
        int created = 0;
        for (int i = 0; i < OrgConstants.JOB_LEVEL_TEMPLATE_SOLO_NAMES.length; i++) {
            int grade = i + 1;
            if (used.contains(grade)) {
                continue;
            }
            jobLevelMapper.insert(factory.templateLevel(
                    OrgConstants.JOB_LEVEL_TEMPLATE_SOLO_NAMES[i], channel.getId(), grade));
            created++;
        }
        return new JobLevelTemplateResultView(channel.getId(),
                OaTexts.text(channel.getName()), created);
    }

    /** 通道解析: 显式 channelId 优先; 旧口按 seriesName 查/建通道; 两者皆空即 ORG-1064 */
    private OrgJobChannelEntity resolveChannel(JobLevelSaveRequest req) {
        Long channelId = OrgIdUtils.parseOrNull(req.channelId());
        if (channelId != null) {
            return OrgErrorCode.JOB_CHANNEL_NOT_FOUND.require(
                    channelQueryService.findChannelOrNull(channelId));
        }
        if (OaTexts.hasText(req.seriesName())) {
            return channelByNameOrCreate(req.seriesName(), OaTexts.hasText(req.groupId()));
        }
        throw OrgErrorCode.JOB_LEVEL_CHANNEL_REQUIRED.of();
    }

    /** 同名通道复用, 查无即建 (旧口兼容路径) */
    private OrgJobChannelEntity channelByNameOrCreate(String name, boolean isGroup) {
        OrgJobChannelEntity existing = channelQueryService.findChannelByNameOrNull(name);
        if (existing != null) {
            return existing;
        }
        OrgJobChannelEntity created = factory.channelByName(name, isGroup);
        channelMapper.insert(created);
        return created;
    }

    /** 分组解析: 空 = 直挂通道; 分组必须存在且属于该通道 (ORG-1065) */
    private OrgJobGroupEntity resolveGroup(String rawGroupId, Long channelId) {
        Long groupId = OrgIdUtils.parseOrNull(rawGroupId);
        if (groupId == null) {
            return null;
        }
        OrgJobGroupEntity group = OrgErrorCode.JOB_GROUP_NOT_FOUND.require(
                channelQueryService.findGroupOrNull(groupId));
        if (!OrgJobChannelQueryService.belongsTo(group, channelId)) {
            throw OrgErrorCode.JOB_LEVEL_GROUP_CHANNEL_MISMATCH.of();
        }
        return group;
    }

    /** 职等解析: 新口必填 1..100; 旧口按 levelNo 兼容回填 */
    private static int resolveGrade(JobLevelSaveRequest req) {
        Integer grade = req.grade() != null ? req.grade() : req.levelNo();
        if (grade == null || grade < OrgConstants.JOB_GRADE_MIN
                || grade > OrgConstants.JOB_GRADE_MAX) {
            throw OrgErrorCode.JOB_LEVEL_GRADE_INVALID.of();
        }
        return grade;
    }

    /** 批量职等入参归一: 空/越界即拒, 去重保序 */
    private static Set<Integer> normalizedGrades(List<Integer> grades) {
        Set<Integer> out = new LinkedHashSet<>();
        for (Integer grade : grades) {
            if (grade == null || grade < OrgConstants.JOB_GRADE_MIN
                    || grade > OrgConstants.JOB_GRADE_MAX) {
                throw OrgErrorCode.JOB_LEVEL_GRADE_INVALID.of();
            }
            out.add(grade);
        }
        return out;
    }

    /** 旧编码列仍唯一 (新口可不传; 空值不查重, PG 唯一索引 NULL 互不相撞) */
    private void assertCodeUnique(String code, OrgJobLevelEntity self) {
        String value = OaTexts.text(OaTexts.trim(code));
        if (!OaTexts.hasText(value)) {
            return;
        }
        var q = Wrappers.<OrgJobLevelEntity>lambdaQuery()
                .eq(OrgJobLevelEntity::getCode, value);
        if (self != null) {
            q.ne(OrgJobLevelEntity::getId, self.getId());
        }
        if (jobLevelMapper.selectCount(q) > 0) {
            throw OrgErrorCode.JOB_LEVEL_CODE_EXISTS.of(value);
        }
    }
}
