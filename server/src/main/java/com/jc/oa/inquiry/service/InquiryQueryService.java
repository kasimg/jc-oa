package com.jc.oa.inquiry.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.inquiry.InquiryErrorCode;
import com.jc.oa.inquiry.dto.InquiryView;
import com.jc.oa.inquiry.entity.InquiryQuoteEntity;
import com.jc.oa.inquiry.mapper.InquiryProjectRefMapper;
import com.jc.oa.inquiry.mapper.InquiryProjectRefMapper.ProjectRefRow;
import com.jc.oa.inquiry.mapper.InquiryQuoteMapper;
import com.jc.oa.inquiry.mapper.InquiryUserRefMapper;
import com.jc.oa.inquiry.mapping.InquiryMapping;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 询报价读服务: 列表 (按项目编号/状态/客户/关键字/记录 id 过滤) 与单行回读同源,
 * 项目编号/项目名称与操作人显示名由本域只读投影补全.
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class InquiryQueryService {

    private final InquiryQuoteMapper mapper;
    private final InquiryProjectRefMapper projectRef;
    private final InquiryUserRefMapper userRef;

    public List<InquiryView> list(String project, Integer status, String customer, String keyword, Long id) {
        List<InquiryQuoteEntity> entities = mapper.selectList(Wrappers.<InquiryQuoteEntity>lambdaQuery()
                .orderByDesc(InquiryQuoteEntity::getBizDate).orderByDesc(InquiryQuoteEntity::getId));
        String projCode = OaTexts.trim(project);
        String cust = OaTexts.trim(customer);
        String kw = OaTexts.trim(keyword);
        return viewsOf(entities).stream()
                .filter(v -> matches(v, id, status, projCode, cust, kw))
                .toList();
    }

    public InquiryView viewOf(Long id) {
        InquiryQuoteEntity entity = InquiryErrorCode.NOT_FOUND.require(mapper.selectById(id));
        return viewsOf(List.of(entity)).get(0);
    }

    private List<InquiryView> viewsOf(List<InquiryQuoteEntity> entities) {
        if (entities.isEmpty()) {
            return List.of();
        }
        Map<Long, ProjectRefRow> projects = projectRefs(entities);
        Map<Long, String> users = userNames(entities);
        List<InquiryView> out = new ArrayList<>(entities.size());
        for (InquiryQuoteEntity e : entities) {
            ProjectRefRow project = e.getProjectId() == null ? null : projects.get(e.getProjectId());
            out.add(InquiryMapping.view(e, project, users.getOrDefault(e.getCreatedBy(), ""),
                    users.getOrDefault(e.getUpdatedBy(), "")));
        }
        return out;
    }

    private Map<Long, ProjectRefRow> projectRefs(List<InquiryQuoteEntity> entities) {
        Set<Long> ids = new LinkedHashSet<>();
        for (InquiryQuoteEntity e : entities) {
            if (e.getProjectId() != null) {
                ids.add(e.getProjectId());
            }
        }
        Map<Long, ProjectRefRow> out = new LinkedHashMap<>();
        if (!ids.isEmpty()) {
            for (ProjectRefRow row : projectRef.byIds(new ArrayList<>(ids))) {
                out.put(row.id(), row);
            }
        }
        return out;
    }

    private Map<Long, String> userNames(List<InquiryQuoteEntity> entities) {
        Set<Long> ids = new LinkedHashSet<>();
        for (InquiryQuoteEntity e : entities) {
            if (e.getCreatedBy() != null) {
                ids.add(e.getCreatedBy());
            }
            if (e.getUpdatedBy() != null) {
                ids.add(e.getUpdatedBy());
            }
        }
        Map<Long, String> out = new LinkedHashMap<>();
        if (!ids.isEmpty()) {
            for (InquiryUserRefMapper.UserRefRow row : userRef.byIds(new ArrayList<>(ids))) {
                out.put(row.id(), OaTexts.text(row.nickname()));
            }
        }
        return out;
    }

    private static boolean matches(InquiryView v, Long id, Integer status, String projCode,
            String cust, String keyword) {
        return (id == null || String.valueOf(id).equals(v.id()))
                && (status == null || v.status() == status)
                && (!OaTexts.hasText(projCode) || projCode.equals(v.projectCode()))
                && (!OaTexts.hasText(cust) || cust.equals(v.customerId()) || v.customerName().contains(cust))
                && (!OaTexts.hasText(keyword) || keywordMatch(v, keyword));
    }

    private static boolean keywordMatch(InquiryView v, String keyword) {
        String[] fields = {v.customerName(), v.stage(), v.dataType(), v.unit(), v.queue(),
                v.rawNote(), v.source(), v.lostReason(), v.projectCode(), v.projectName()};
        for (String field : fields) {
            if (contains(field, keyword)) {
                return true;
            }
        }
        return false;
    }

    private static boolean contains(String value, String keyword) {
        return OaTexts.text(value).contains(keyword);
    }

    /** 供写服务取关联项目投影 (留痕 doc 项目快照) */
    public ProjectRefRow projectRefOf(Long projectId) {
        return projectId == null ? null : projectRef.byId(projectId);
    }
}
