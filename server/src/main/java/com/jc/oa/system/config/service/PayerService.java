package com.jc.oa.system.config.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.system.config.SysConfigErrorCode;
import com.jc.oa.system.config.dto.PayerSaveRequest;
import com.jc.oa.system.config.dto.PayerView;
import com.jc.oa.system.config.entity.SysDictDataEntity;
import com.jc.oa.system.config.entity.SysDictTypeEntity;
import com.jc.oa.system.config.mapper.SysDictDataMapper;
import com.jc.oa.system.config.mapper.SysDictTypeMapper;
import com.jc.oa.system.SystemConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.system.config.service.DictService;
import com.jc.oa.common.base.OaTexts;

/**
 * 打款公司服务 (系统配置-字典管理页签底部「打款公司」卡; 契约 docs/api-contracts/system.md §2)。
 *
 * <p>一行 = payer 字典一行: 简称=dict_label (标识符, 结算申请上选的就是它),
 * 全称/地址/电话=sys_dict_data.ext_json (结算单上的甲方信息取自这里)。
 * 读侧派生键见 DictService#payerInfo, 本服务只写。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayerService {

    private final DictService dictService;
    private final DictWriteService dictWriteService;
    private final SysDictTypeMapper typeMapper;
    private final SysDictDataMapper dataMapper;
    private final ObjectMapper objectMapper;

    /**
     * 新增或编辑 (was 留空 = 新增, 简称查重; was 非空 = 编辑, 简称是标识符不可改, 只覆写其余三列)。
     * 返回保存后的 payerInfo 全集, 供前端整卡回灌。
     */
    @Transactional
    public List<PayerView> save(PayerSaveRequest req) {
        String code = payerCode();
        String shortName = clean(req.shortName());
        String was = clean(req.was());
        if (shortName.isEmpty()) {
            throw SysConfigErrorCode.PAYER_SHORT_REQUIRED.of();
        }
        if (clean(req.full()).isEmpty()) {
            throw SysConfigErrorCode.PAYER_NAME_REQUIRED.of();
        }
        String ext = writeExt(req);
        List<SysDictDataEntity> rows = dictService.enabledRows().getOrDefault(code, List.of());
        if (was.isEmpty()) {
            if (rows.stream().anyMatch(row -> shortName.equals(row.getDictLabel()))) {
                throw SysConfigErrorCode.PAYER_SHORT_EXISTS.of();
            }
            int sort = rows.isEmpty() ? DictService.SORT_STEP
                    : rows.get(rows.size() - 1).getDictSort() + DictService.SORT_STEP;
            dictWriteService.insertValue(code, shortName, shortName, sort, ext, null);
        } else {
            SysDictDataEntity row = rows.stream()
                    .filter(item -> was.equals(item.getDictLabel()))
                    .findFirst()
                    .orElseThrow(() -> SysConfigErrorCode.PAYER_NOT_FOUND.of());
            if (!shortName.equals(was)) {
                throw SysConfigErrorCode.PAYER_SHORT_LOCKED.of();
            }
            row.setExtJson(ext);
            dataMapper.updateById(row);
        }
        log.info(SystemConstants.LOG_PAYER_SAVE, was.isEmpty() ? SystemConstants.PAYER_ACTION_NEW : SystemConstants.PAYER_ACTION_EDIT, shortName);
        return dictService.payerInfo(dictService.enabledRows());
    }

    /** payer 编码 (V5 遗留 pay_company 在时同样可用, 与 DictService#payerInfo 同判据) */
    private String payerCode() {
        for (String code : List.of(DictService.PAYER_CODE, DictService.PAYER_LEGACY_CODE)) {
            if (typeMapper.selectCount(Wrappers.<SysDictTypeEntity>lambdaQuery()
                    .eq(SysDictTypeEntity::getDictType, code)) > 0) {
                return code;
            }
        }
        throw SysConfigErrorCode.DICT_TYPE_NOT_FOUND.of();
    }

    private String writeExt(PayerSaveRequest req) {
        Map<String, Object> ext = new LinkedHashMap<String, Object>();
        ext.put(SystemConstants.PAYER_FULL, clean(req.full()));
        ext.put(SystemConstants.PAYER_ADDR, clean(req.addr()));
        ext.put(SystemConstants.PAYER_TEL, clean(req.tel()));
        try {
            return objectMapper.writeValueAsString(ext);
        } catch (JsonProcessingException e) {
            throw SysConfigErrorCode.PAYER_JSON_BAD.of(e.getMessage());
        }
    }

    private String clean(String raw) {
        return raw == null ? EMPTY : OaTexts.trim(raw);
    }
}
