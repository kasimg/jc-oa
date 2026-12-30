package com.jc.oa.customer.service;

import com.jc.oa.customer.CustomerErrorCode;
import com.jc.oa.customer.dto.ContractView;
import com.jc.oa.customer.dto.ContractSaveRequest;
import com.jc.oa.customer.entity.CusContractEntity;
import com.jc.oa.customer.mapper.CusContractMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.customer.factory.CustomerFactory;

/**
 * 客户合同写服务 (E3, 契约 customer.md §5-B) —— 本仓自定义动作端点的业务实现,
 * 校验语义逐条照本仓前端 {@code src/data/contracts.ts} 的 saveContract + 合同表单。
 *
 * <p>三件事: ① 编号全局唯一 + 客户档存在性 + 金额/日期形状 (服务端为权威, 前端同规则只为即时反馈);
 * ② 整单覆盖写 (16 列全量 set, 含 terms/files/projectIds 三列 JSONB 原文直透);
 * ③ 状态不落库 —— 只把 endedOn/endedWhy 如实存下, 草稿/生效中/已到期一律前端按日期现算。</p>
 *
 * <p><b>清空可选字段</b>是本域的坑: 文本列走 blankToEmpty 落 "" (MP 默认 NOT_NULL
 * 会跳过 null 使「清备注」静默失效), 四个日期列靠实体上的 {@code FieldStrategy.ALWAYS} 进 SET
 * (见 {@link CusContractEntity})。用例 {@code editingOverwritesWholeRowAndClearsOptionalFields} 钉死。</p>
 *
 * <p>钦定样板 (仓根模板映射表引用): 写端点 service 形状照此 —— 取行 + 委托校验 + 业务动作三段,
 * 多行规则判断外置 {@link ContractSaveValidator} (红线 I-24)。</p>
 */
@Service
@RequiredArgsConstructor
public class ContractWriteService {

    private final CusContractMapper contractMapper;
    private final ContractQueryService queryService;
    private final CustomerFactory factory;
    private final ContractSaveValidator saveValidator;
    private final CustomerDeleteValidator deleteValidator;

    /** 新增 / 编辑合一: id 空 = 插入, 有值 = 整单覆盖 */
    @Transactional
    public ContractView save(ContractSaveRequest req) {
        CusContractEntity current = loadOrNull(req.id());
        CusContractEntity next = factory.contract(req);
        if (current != null) {
            deleteValidator.assertNotPendingDelete(current.getCustomerId());
        }
        deleteValidator.assertNotPendingDelete(next.getCustomerId());
        saveValidator.assertNoUnique(next.getNo(), current);
        if (current == null) {
            contractMapper.insert(next);
        } else {
            next.setId(current.getId());
            contractMapper.updateById(next);
        }
        return queryService.rowOf(next.getId());
    }

    /**
     * id 空 = 新增 (返回 null); id 有值则必须指向未删行 —— 非数字或缺行都折 CUS-0004。
     *
     * <p>这里比客户域 {@code CustomerWriteService.loadOrNull} 严格一档是有意的: 客户「带不存在的 id 保存」
     * 会被当成新增，本域若照抄，前端拿着已删合同的 id 改一次就会静默复制出一张重号合同
     * (编号查重只排自身, 排不到这张新行)。编辑失败就该报错, 不该悄悄建单。</p>
     */
    private CusContractEntity loadOrNull(String id) {
        if (!OaTexts.hasText(id)) {
            return null;
        }
        long pk;
        try {
            pk = Long.parseLong(OaTexts.trim(id));
        } catch (NumberFormatException e) {
            throw CustomerErrorCode.CONTRACT_NOT_FOUND.of();
        }
        return CustomerErrorCode.CONTRACT_NOT_FOUND.require(contractMapper.selectById(pk));
    }

}
