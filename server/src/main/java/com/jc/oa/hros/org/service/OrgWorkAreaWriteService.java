package com.jc.oa.hros.org.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.WorkAreaBulkDeleteRequest;
import com.jc.oa.hros.org.dto.WorkAreaCreateRequest;
import com.jc.oa.hros.org.dto.WorkAreaRenameRequest;
import com.jc.oa.hros.org.dto.WorkAreaView;
import com.jc.oa.hros.org.entity.OrgWorkAreaEntity;
import com.jc.oa.hros.org.factory.OrgWorkAreaFactory;
import com.jc.oa.hros.org.mapper.OrgWorkAreaHistoryMapper;
import com.jc.oa.hros.org.mapper.OrgWorkAreaMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工作区域写服务: 新建 (层级 ≤3, 第 4 级拦 10208 语义)、改名、批量删除 (连带子树)。
 * 新建/改名各落一条中文留痕 (hros_work_area_history); 删除不写留痕 (原站未观测删除留痕)。
 */
@Service
@RequiredArgsConstructor
public class OrgWorkAreaWriteService {

    private final OrgWorkAreaMapper areaMapper;
    private final OrgWorkAreaHistoryMapper historyMapper;
    private final OrgWorkAreaQueryService queryService;
    private final OrgWorkAreaFactory factory;

    /** 新建: 层级 = 上级层级 + 1 (无上级 = 1); 超 3 级即 ORG-1074 */
    @Transactional
    public WorkAreaView create(WorkAreaCreateRequest req) {
        Long parentId = requireParentId(req.parentId());
        OrgWorkAreaEntity parent = parentId == null ? null
                : OrgErrorCode.WORK_AREA_NOT_FOUND.require(queryService.findOrNull(parentId));
        int level = parent == null ? 1 : parent.getLevel() + 1;
        if (level > OrgConstants.WORK_AREA_MAX_LEVEL) {
            throw OrgErrorCode.WORK_AREA_LEVEL_LIMIT.of();
        }
        OrgWorkAreaEntity entity = factory.area(req.name(), parentId, level);
        areaMapper.insert(entity);
        String actor = ActorUtils.nicknameOrSystem();
        record(entity.getId(), actor, OrgConstants.WORK_AREA_ACTION_CREATE,
                String.format(OrgConstants.HISTORY_WORK_AREA_CREATE, actor,
                        OaTexts.text(entity.getName())));
        return queryService.toView(requireRow(entity.getId()));
    }

    /** 改名: 挂载关系不动; 同值幂等不写留痕 */
    @Transactional
    public WorkAreaView update(WorkAreaRenameRequest req) {
        Long id = requireAreaId(req.id());
        OrgWorkAreaEntity current = OrgErrorCode.WORK_AREA_NOT_FOUND.require(
                queryService.findOrNull(id));
        String name = OaTexts.text(OaTexts.trim(req.name()));
        String oldName = OaTexts.text(current.getName());
        if (name.equals(oldName)) {
            return queryService.toView(current);
        }
        OrgWorkAreaEntity patch = new OrgWorkAreaEntity();
        patch.setId(id);
        patch.setName(name);
        areaMapper.updateById(patch);
        String actor = ActorUtils.nicknameOrSystem();
        record(id, actor, OrgConstants.WORK_AREA_ACTION_RENAME,
                String.format(OrgConstants.HISTORY_WORK_AREA_RENAME, actor, oldName, name));
        return queryService.toView(requireRow(id));
    }

    /** 批量删除: 先全量核存在, 再按子树连带逻辑删 (原站 bulk_delete 语义) */
    @Transactional
    public void bulkDelete(WorkAreaBulkDeleteRequest req) {
        Set<Long> ids = parseIds(req.ids());
        List<OrgWorkAreaEntity> all = queryService.allSorted();
        Map<Long, OrgWorkAreaEntity> byId = new LinkedHashMap<>();
        Map<Long, List<Long>> childIds = new LinkedHashMap<>();
        for (OrgWorkAreaEntity row : all) {
            byId.put(row.getId(), row);
            if (row.getParentId() != null) {
                childIds.computeIfAbsent(row.getParentId(), key -> new ArrayList<>())
                        .add(row.getId());
            }
        }
        for (Long id : ids) {
            if (!byId.containsKey(id)) {
                throw OrgErrorCode.WORK_AREA_NOT_FOUND.of();
            }
        }
        for (Long id : collectSubtree(ids, childIds)) {
            areaMapper.deleteById(id);
        }
    }

    /** 子树 id 收集 (含根; 去重防同一批里父子同传) */
    private static Set<Long> collectSubtree(Set<Long> roots, Map<Long, List<Long>> childIds) {
        Set<Long> doomed = new LinkedHashSet<>();
        Deque<Long> queue = new ArrayDeque<>(roots);
        while (!queue.isEmpty()) {
            Long id = queue.poll();
            if (!doomed.add(id)) {
                continue;
            }
            queue.addAll(childIds.getOrDefault(id, List.of()));
        }
        return doomed;
    }

    /** 留痕一行 (append-only) */
    private void record(Long areaId, String actor, String actionType, String content) {
        historyMapper.insert(factory.history(areaId, content, actionType, actor));
    }

    /** 可空上级: 空 = 根; 非数字与查无同折 ORG-1073 */
    private static Long requireParentId(String rawParentId) {
        if (!OaTexts.hasText(rawParentId)) {
            return null;
        }
        Long parentId = OrgIdUtils.parseOrNull(rawParentId);
        if (parentId == null) {
            throw OrgErrorCode.WORK_AREA_NOT_FOUND.of();
        }
        return parentId;
    }

    /** ids 归一: 非数字与查无同折 ORG-1073, 去重保序 */
    private static Set<Long> parseIds(List<String> rawIds) {
        Set<Long> ids = new LinkedHashSet<>();
        for (String raw : rawIds) {
            ids.add(requireAreaId(raw));
        }
        return ids;
    }

    private static Long requireAreaId(String raw) {
        Long id = OrgIdUtils.parseOrNull(raw);
        if (id == null) {
            throw OrgErrorCode.WORK_AREA_NOT_FOUND.of();
        }
        return id;
    }

    /** 回读单行 (插入/更新后取审计列与库内真值) */
    private OrgWorkAreaEntity requireRow(Long id) {
        return OrgErrorCode.WORK_AREA_NOT_FOUND.require(areaMapper.selectById(id));
    }
}
