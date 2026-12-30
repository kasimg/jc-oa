package com.jc.oa.settle.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.settle.dto.OperatingSavedViewRowView;
import com.jc.oa.settle.dto.OperatingViewDeleteRequest;
import com.jc.oa.settle.dto.OperatingViewSaveRequest;
import com.jc.oa.settle.entity.OperatingSavedViewEntity;
import com.jc.oa.settle.mapper.OperatingSavedViewMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 经营看板个人常用视图服务 (ticket 09): 新增/重命名/删除/列表全部按会话用户 id 隔离,
 * 前端传的 id 必须归属当前用户, 越权统一 AUTH-403; 名称非空且个人内唯一.
 */
@Transactional
@Service
@RequiredArgsConstructor
public class OperatingSavedViewWriteService {

    private final OperatingSavedViewMapper mapper;
    private final SettleOperatingBoardValidator validator;

    @Transactional(readOnly = true)
    public List<OperatingSavedViewRowView> list() {
        Long uid = requireUser();
        List<OperatingSavedViewRowView> out = new ArrayList<>();
        for (OperatingSavedViewEntity row : mapper.selectList(Wrappers.<OperatingSavedViewEntity>lambdaQuery()
                .eq(OperatingSavedViewEntity::getUserId, uid)
                .orderByDesc(OperatingSavedViewEntity::getUpdatedAt)
                .orderByDesc(OperatingSavedViewEntity::getId))) {
            out.add(rowOf(row));
        }
        return out;
    }

    public OperatingSavedViewRowView save(OperatingViewSaveRequest request) {
        Long uid = requireUser();
        OperatingViewSaveRequest req = validator.requireSave(request);
        String name = validator.requireName(req.name());
        String json = OaJsonb.write(validator.normalizeFilters(req.filters()));
        OperatingSavedViewEntity row = req.id() == null ? null : owned(req.id(), uid);
        if (req.id() != null) {
            row = validator.requireOwned(row);
        }
        OperatingSavedViewEntity dup = mapper.selectOne(Wrappers.<OperatingSavedViewEntity>lambdaQuery()
                .eq(OperatingSavedViewEntity::getUserId, uid)
                .eq(OperatingSavedViewEntity::getName, name)
                .last("limit 1"));
        validator.requireNameFree(dup, row);
        return rowOf(upsert(row, uid, name, json));
    }

    private OperatingSavedViewEntity upsert(OperatingSavedViewEntity row, Long uid, String name,
            String json) {
        if (row == null) {
            OperatingSavedViewEntity created = new OperatingSavedViewEntity();
            created.setUserId(uid);
            created.setName(name);
            created.setFiltersJson(json);
            mapper.insert(created);
            return created;
        }
        row.setName(name);
        row.setFiltersJson(json);
        mapper.updateById(row);
        return row;
    }

    public void delete(OperatingViewDeleteRequest request) {
        Long uid = requireUser();
        OperatingViewDeleteRequest req = validator.requireDelete(request);
        OperatingSavedViewEntity row = validator.requireOwned(owned(req.id(), uid));
        mapper.deleteById(row.getId());
    }

    private OperatingSavedViewEntity owned(Long id, Long uid) {
        OperatingSavedViewEntity row = mapper.selectById(id);
        if (row == null || !uid.equals(row.getUserId())) {
            return null;
        }
        return row;
    }

    private Long requireUser() {
        return validator.requireUser(ActorUtils.idOrNull());
    }

    private static OperatingSavedViewRowView rowOf(OperatingSavedViewEntity row) {
        Map<String, String> filters = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : OaJsonb.readMap(row.getFiltersJson()).entrySet()) {
            if (e.getValue() != null) {
                filters.put(e.getKey(), String.valueOf(e.getValue()));
            }
        }
        return new OperatingSavedViewRowView(String.valueOf(row.getId()), row.getName(), filters,
                row.getUpdatedAt() == null ? "" : row.getUpdatedAt().toString());
    }
}
