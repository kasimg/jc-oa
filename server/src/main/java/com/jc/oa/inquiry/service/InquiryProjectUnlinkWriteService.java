package com.jc.oa.inquiry.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.inquiry.entity.InquiryQuoteEntity;
import com.jc.oa.inquiry.mapper.InquiryQuoteMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 换客户解除原客户成交询报价与本项目关联 (ticket 06, 项目域窄写窗口调用):
 * 仅清空 project_id, 原记录/原客户归属/状态与历史保持不变.
 */
@Service
@RequiredArgsConstructor
public class InquiryProjectUnlinkWriteService {

    private final InquiryQuoteMapper mapper;

    /** @return 解除关联的询报价数 (同事务, 失败整体回滚) */
    @Transactional
    public int unlinkProject(long customerId, long projectId) {
        List<InquiryQuoteEntity> rows = mapper.selectList(
                Wrappers.<InquiryQuoteEntity>lambdaQuery()
                        .eq(InquiryQuoteEntity::getCustomerId, customerId)
                        .eq(InquiryQuoteEntity::getProjectId, projectId)
                        .orderByAsc(InquiryQuoteEntity::getId));
        for (InquiryQuoteEntity row : rows) {
            row.setProjectId(null);
            mapper.updateById(row);
        }
        return rows.size();
    }
}
