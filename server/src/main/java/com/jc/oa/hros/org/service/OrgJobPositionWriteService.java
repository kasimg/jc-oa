package com.jc.oa.hros.org.service;

import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.JobPositionAddRequest;
import com.jc.oa.hros.org.dto.JobPositionBatchDeleteRequest;
import com.jc.oa.hros.org.dto.JobPositionMergeRequest;
import com.jc.oa.hros.org.dto.JobPositionSortInput;
import com.jc.oa.hros.org.dto.JobPositionSortRequest;
import com.jc.oa.hros.org.dto.JobPositionView;
import com.jc.oa.hros.org.entity.OrgJobPositionEntity;
import com.jc.oa.hros.org.factory.OrgJobPositionFactory;
import com.jc.oa.hros.org.mapper.OrgJobPositionMapper;
import com.jc.oa.hros.org.mapping.OrgJobPositionMapping;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 职务字典写服务: 新增、合并 (源消失)、批量删除、重排。
 * 与原站一致: 职务是扁平独立字典, 写口不校验岗位/职级引用, 也不级联改任何外部数据。
 */
@Service
@RequiredArgsConstructor
public class OrgJobPositionWriteService {

    private final OrgJobPositionMapper jobPositionMapper;
    private final OrgJobPositionQueryService queryService;
    private final OrgJobPositionFactory factory;

    /** 新增职务 (仅 name 必填; 重名不拦, 去重走 merge) */
    @Transactional
    public JobPositionView add(JobPositionAddRequest req) {
        OrgJobPositionEntity entity = factory.jobPosition(req);
        jobPositionMapper.insert(entity);
        return OrgJobPositionMapping.jobPositionView(OrgErrorCode.JOB_POSITION_NOT_FOUND
                .require(jobPositionMapper.selectById(entity.getId())));
    }

    /** 合并: 目标保留, 源对外消失 (主数据禁物理 DELETE, 逻辑删后读口不可见) */
    @Transactional
    public void merge(JobPositionMergeRequest req) {
        Long destId = requireId(req.destId());
        Long srcId = requireId(req.srcId());
        if (destId.equals(srcId)) {
            throw OrgErrorCode.JOB_POSITION_MERGE_SELF.of();
        }
        OrgErrorCode.JOB_POSITION_NOT_FOUND.require(queryService.findOrNull(destId));
        OrgErrorCode.JOB_POSITION_NOT_FOUND.require(queryService.findOrNull(srcId));
        jobPositionMapper.deleteById(srcId);
    }

    /** 批量删除: 先全量核存在, 再逐行逻辑删 (避免半删) */
    @Transactional
    public void delete(JobPositionBatchDeleteRequest req) {
        List<Long> ids = parseIds(req.ids());
        List<OrgJobPositionEntity> rows = jobPositionMapper.selectBatchIds(ids);
        if (rows.size() != ids.size()) {
            throw OrgErrorCode.JOB_POSITION_NOT_FOUND.of();
        }
        for (Long id : ids) {
            jobPositionMapper.deleteById(id);
        }
    }

    /** 重排: 先全量核存在再落 sort (原站 set_sort, 载荷形状沙箱裁量见 DTO) */
    @Transactional
    public void updateSort(JobPositionSortRequest req) {
        Map<Long, Integer> sorts = new LinkedHashMap<>();
        for (JobPositionSortInput item : req.sortList()) {
            Long id = requireId(item.id());
            OrgErrorCode.JOB_POSITION_NOT_FOUND.require(queryService.findOrNull(id));
            sorts.put(id, item.sort());
        }
        for (Map.Entry<Long, Integer> entry : sorts.entrySet()) {
            OrgJobPositionEntity patch = new OrgJobPositionEntity();
            patch.setId(entry.getKey());
            patch.setSort(entry.getValue());
            jobPositionMapper.updateById(patch);
        }
    }

    /** ids 归一: 非数字与查无同折 NOT_FOUND, 去重保序 */
    private List<Long> parseIds(List<String> rawIds) {
        Set<Long> ids = new LinkedHashSet<>();
        for (String raw : rawIds) {
            ids.add(requireId(raw));
        }
        return List.copyOf(ids);
    }

    private Long requireId(String raw) {
        Long id = OrgIdUtils.parseOrNull(raw);
        if (id == null) {
            throw OrgErrorCode.JOB_POSITION_NOT_FOUND.of();
        }
        return id;
    }
}
