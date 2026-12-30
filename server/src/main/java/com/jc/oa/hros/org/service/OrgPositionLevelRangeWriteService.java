package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.PositionLevelRangeRequest;
import com.jc.oa.hros.org.dto.PositionLevelRangeResultView;
import com.jc.oa.hros.org.entity.OrgPositionEntity;
import com.jc.oa.hros.org.mapper.OrgPositionMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 岗位职级范围联动写服务 (原站 job_title/update 三键, §7.3 seq=181~200)。
 * 入参一律数组 (单值原站报 "value is not a valid list", 由 Jackson 反序列化直接拦成 COMMON-0001);
 * 每个元素都必须是存在的职级 (ORG-1031)。本仓岗位三键为单值列, 数组按序去重后取首元素落库 ——
 * 原站此三键写路径自身有缺陷 (top 首元素被归一成通道 id、default 数组未存值), 按规格裁量
 * 「数组入、岗位侧存」自拟, 并在响应里把落库值包回数组与入参形状对齐。
 * relatedCount = 该岗位在职员工数 (试用/正式/待离职), 即原站 related_count 的可自动变更口径;
 * 员工在职计数口径属人事域, 经 OrgHeadcountQuery 咨询端口取数 (2026-11-07 数据域清欠期② K 型)。
 */
@Service
@RequiredArgsConstructor
public class OrgPositionLevelRangeWriteService {

    private final OrgPositionMapper positionMapper;
    private final OrgPositionQueryService positionQueryService;
    private final OrgJobLevelQueryService jobLevelQueryService;
    private final OrgHeadcountQuery headcountQuery;
    private final OrgPositionHistoryWriteService historyWriteService;

    /** POST /api/org/position/level-range: 全量覆盖三键并回显 + 关联员工数 */
    @Transactional
    public PositionLevelRangeResultView update(PositionLevelRangeRequest req) {
        OrgPositionEntity position = OrgErrorCode.POSITION_NOT_FOUND.require(
                positionQueryService.findOrNull(OrgIdUtils.parseOrNull(req.id())));
        Long id = position.getId();
        Long defaultLevelId = firstOrNull(resolveLevels(req.defaultJobLevelId()));
        Long topLevelId = firstOrNull(resolveLevels(req.jobLevelTopId()));
        Long floorLevelId = firstOrNull(resolveLevels(req.jobLevelFloorId()));
        positionMapper.update(null, Wrappers.<OrgPositionEntity>lambdaUpdate()
                .eq(OrgPositionEntity::getId, id)
                .set(OrgPositionEntity::getDefaultJobLevelId, defaultLevelId)
                .set(OrgPositionEntity::getJobLevelTopId, topLevelId)
                .set(OrgPositionEntity::getJobLevelFloorId, floorLevelId));
        historyWriteService.record(id, String.format(OrgConstants.HISTORY_POSITION_LEVEL_RANGE,
                ActorUtils.nicknameOrSystem()));
        long relatedCount = headcountQuery.activeCountOfPosition(id);
        return new PositionLevelRangeResultView(id, asList(defaultLevelId), asList(topLevelId),
                asList(floorLevelId), relatedCount);
    }

    /** 数组元素归一: 非数字/查无同折 ORG-1031, 去重保序 */
    private List<Long> resolveLevels(List<String> rawIds) {
        Set<Long> ids = new LinkedHashSet<>();
        for (String raw : rawIds == null ? List.<String>of() : rawIds) {
            Long id = OrgIdUtils.parseOrNull(raw);
            if (id == null) {
                throw OrgErrorCode.JOB_LEVEL_NOT_FOUND.of();
            }
            OrgErrorCode.JOB_LEVEL_NOT_FOUND.require(jobLevelQueryService.findOrNull(id));
            ids.add(id);
        }
        return List.copyOf(ids);
    }

    private static Long firstOrNull(List<Long> ids) {
        return ids.isEmpty() ? null : ids.get(0);
    }

    private static List<Long> asList(Long id) {
        return id == null ? List.of() : List.of(id);
    }
}
