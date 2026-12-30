package com.jc.oa.ai.service;

import com.jc.oa.ai.dto.AiProjectOptionsView;
import com.jc.oa.ai.mapper.AiProjectOptionsRefMapper;
import com.jc.oa.ai.mapping.AiProjectOptionsMapping;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.project.ProjectConstants;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目业务选项服务 (纯读, 零副作用): 客户环节 live 行 + dataType/unit 字典启用行实时读取,
 * 整形后过 pricingConfig 读键收窄链 (不可读整键不发 → AI-0008)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AiProjectOptionsService {

    private final AiProjectOptionsRefMapper optionRefs;
    private final AiAccessValidator access;

    /** 选项三组实时读取并过闸; 不可读时 access 抛 AI-0008 (HTTP 403 FORBIDDEN) */
    public AiProjectOptionsView options() {
        AiProjectOptionsView view = AiProjectOptionsMapping.viewOf(
                optionRefs.customerStages(),
                optionRefs.dictOptions(ProjectConstants.DICT_TYPE_DATA_TYPE),
                optionRefs.dictOptions(ProjectConstants.DICT_TYPE_UNIT));
        return access.readable(BootstrapKeys.PRICING_CONFIG, view);
    }
}
