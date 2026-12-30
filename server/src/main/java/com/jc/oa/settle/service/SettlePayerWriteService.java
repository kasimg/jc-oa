package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.entity.SettlePayerEntity;
import com.jc.oa.settle.factory.SettleFactory;
import com.jc.oa.settle.mapper.SettlePayerMapper;
import com.jc.oa.settle.mapper.SettleRefMapper;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 打款公司窄写窗口 (结算域自持 settle_payer; **打款公司唯一维护入口是字典 payer 行** —— 系统管理 →
 * 字典管理 → 「打款公司」卡, 见 docs/归档/任务计划-打款公司指向字典-2026-12-17.md)。
 *
 * <p>字典里新加一家打款公司后, settle_payer 由本服务惰性登记: 按短名查 settle_payer → 查无则读字典行
 * (sys_dict_data 单表只读投影走 {@link SettleRefMapper}, 不注入别域 bean) → 造行插入再用其 id。
 * 字典也查无 → STL-0036 拒绝, 无任何兜底 (打款公司全流程必填, 2026-12-17 刀 2)。</p>
 */
@Service
@RequiredArgsConstructor
public class SettlePayerWriteService {

    private final SettleRefMapper refMapper;
    private final SettlePayerMapper payerMapper;
    private final SettlePayerValidator payerValidator;
    private final SettleFactory factory;

    /** 提交的短名 → payer_id (必填由上游 Validator 的闸; 命中 settle_payer 或按字典惰性登记, 查无 STL-0036) */
    @Transactional
    public Long payerIdFor(String payer) {
        return ensurePayerId(OaTexts.trim(payer));
    }

    /** 短名 → payer_id (幂等: settle_payer 已有行直接命中; 查无则用字典 payer 行登记一行) */
    @Transactional
    public Long ensurePayerId(String name) {
        Long id = refMapper.payerIdByName(name);
        if (id != null) {
            return id;
        }
        SettleRefMapper.PayerDictRef row = refMapper.payerDictByName(SettleConstants.PAYER_DICT_TYPE, name);
        payerValidator.requireRegistered(row, name);
        Map<String, Object> ext = OaJsonb.readMap(OaTexts.text(row.ext()));
        SettlePayerEntity entity = factory.payer(
                SettleConstants.PAYER_DICT_CODE_PREFIX + row.did(), name,
                firstText(ext, SettleConstants.PAYER_EXT_FULL, name),
                firstText(ext, SettleConstants.PAYER_EXT_ADDR, EMPTY),
                firstText(ext, SettleConstants.PAYER_EXT_TEL, EMPTY));
        payerMapper.insert(entity);
        return entity.getId();
    }

    /** ext_json 取一列 (缺键/空串回落 fallback; 全称缺失时回落短名本身, full_name NOT NULL) */
    private String firstText(Map<String, Object> ext, String key, String fallback) {
        Object v = ext.get(key);
        String text = v == null ? EMPTY : OaTexts.text(String.valueOf(v));
        return text.isEmpty() ? fallback : text;
    }
}
