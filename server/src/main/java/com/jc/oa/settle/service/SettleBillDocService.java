package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;
import static com.jc.oa.common.base.OaConstants.SQL_LIMIT_ONE;
import static com.jc.oa.common.base.OaTexts.firstNonBlank;
import static com.jc.oa.common.base.OaTexts.hasText;
import static com.jc.oa.common.base.OaTexts.nvl;
import static com.jc.oa.common.base.OaTexts.text;
import static com.jc.oa.common.base.OaTexts.trim;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleApplyLineEntity;
import com.jc.oa.settle.entity.SettleBillApplyEntity;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.mapper.SettleApplyLineMapper;
import com.jc.oa.settle.mapper.SettleApplyMapper;
import com.jc.oa.settle.mapper.SettleBillApplyMapper;
import com.jc.oa.settle.mapper.SettleBillMapper;
import com.jc.oa.settle.mapper.SettleRefMapper;
import com.jc.oa.settle.util.SettleBillDocUtils;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 结算单 Word 生成 (方案 §2.2): 单据现填模板, 主站与门户共用同一接口 (D1 盖章件单源)。
 *
 * <p>取数: 单据 + 挂单申请 (申请 code 序) + 明细 (id 序) + 供应商档案只读投影 (乙方三行/协议号/
 * 签署日期/主对接人电话, 跨域纯投影走 {@link SettleRefMapper}, 不注 supplier 域 mapper 红线 19d)。
 * 乙方名称/地址/电话取档案; 协议号与签署日期一律取档案当前值 (D13, 老单重下载也印当前值),
 * 档案缺值照实留空不拦下载; 出具日期 = 单据 created_at 日期 (D12)。</p>
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class SettleBillDocService {

    private final SettleBillMapper billMapper;
    private final SettleBillApplyMapper billApplyMapper;
    private final SettleApplyMapper applyMapper;
    private final SettleApplyLineMapper lineMapper;
    private final SettleRefMapper refMapper;
    private final SettleBillDocValidator docValidator;

    /** 生成件 (文件名 + 二进制) */
    public record Doc(String fileName, byte[] bytes) {
    }

    /** 按单号生成 Word: 先验角色/读点再查单; 权限/范围/跨供应商 AUTH-403; 不存在 STL-0001; 已退回 STL-0002 */
    public Doc render(String code) {
        docValidator.checkRequest();
        String key = trim(code);
        SettleBillEntity bill = hasText(key) ? billMapper.selectOne(
                Wrappers.<SettleBillEntity>lambdaQuery()
                        .eq(SettleBillEntity::getCode, key).last(SQL_LIMIT_ONE)) : null;
        docValidator.checkDownloadable(bill);
        List<SettleApplyEntity> applies = appliesOf(bill.getId());
        List<SettleApplyLineEntity> lines = linesOf(applies);
        SettleRefMapper.DocSupRef sup = refMapper.docSupplierById(bill.getSupplierId());
        List<SettleBillDocUtils.DocRow> rows =
                SettleBillDocUtils.buildRows(applies, lines, bill.getAmount(), loadStages());
        byte[] bytes;
        try {
            bytes = SettleBillDocUtils.render(template(), values(bill, sup), rows);
        } catch (IOException e) {
            throw SettleErrorCode.DOC_TEMPLATE_BAD.of();
        }
        return new Doc(fileName(bill, sup), bytes);
    }

    /** 挂单申请 (code 升序 = 生成时序, 与契约 applies 序一致) */
    private List<SettleApplyEntity> appliesOf(Long billId) {
        List<Long> ids = billApplyMapper.selectList(Wrappers.<SettleBillApplyEntity>lambdaQuery()
                        .eq(SettleBillApplyEntity::getBillId, billId)
                        .orderByAsc(SettleBillApplyEntity::getId))
                .stream().map(SettleBillApplyEntity::getApplyId).toList();
        if (ids.isEmpty()) {
            return new ArrayList<>();
        }
        return applyMapper.selectBatchIds(ids).stream()
                .sorted(Comparator.comparing(SettleApplyEntity::getCode)).toList();
    }

    /** 明细按申请 code 序、再按明细 id 序 (首次出现顺序决定纸面行序) */
    private List<SettleApplyLineEntity> linesOf(List<SettleApplyEntity> applies) {
        if (applies.isEmpty()) {
            return new ArrayList<>();
        }
        Map<Long, Integer> order = new LinkedHashMap<>();
        for (int i = 0; i < applies.size(); i++) {
            order.put(applies.get(i).getId(), i);
        }
        List<SettleApplyLineEntity> lines = new ArrayList<>(lineMapper.selectList(
                Wrappers.<SettleApplyLineEntity>lambdaQuery()
                        .in(SettleApplyLineEntity::getApplyId, order.keySet())
                        .orderByAsc(SettleApplyLineEntity::getId)));
        lines.sort(Comparator.comparing((SettleApplyLineEntity l) -> order.getOrDefault(l.getApplyId(), 0))
                .thenComparing(SettleApplyLineEntity::getId));
        return lines;
    }

    /** 明细 stage 载体一次装载 (sys_field_data data={"stage":"标注"}; 无载体 → ""; 打印件方案 B 分组用) */
    private Map<Long, String> loadStages() {
        Map<Long, String> out = new LinkedHashMap<>();
        for (SettleRefMapper.CarrierRef row : refMapper.loadAll()) {
            if (row.bid() == null) {
                continue;
            }
            for (Object value : OaJsonb.readMap(row.data()).values()) {
                if (value != null && hasText(value.toString())) {
                    out.putIfAbsent(row.bid(), value.toString());
                }
            }
        }
        return out;
    }

    /** 占位符值 (正文 + 合计/注行; 数据行由填充器按行写) */
    private Map<String, String> values(SettleBillEntity bill, SettleRefMapper.DocSupRef sup) {
        Map<String, String> values = new LinkedHashMap<>();
        putSupplierValues(values, bill, sup);
        values.put(SettleConstants.PH_TOTAL, SettleBillDocUtils.money(nvl(bill.getAmount())));
        values.put(SettleConstants.PH_ISSUE_DATE, issueDate(bill));
        return values;
    }

    /** 供应商面占位值 (无档案快照 = 空串 / 名称回单据快照名) */
    private void putSupplierValues(Map<String, String> values, SettleBillEntity bill,
            SettleRefMapper.DocSupRef sup) {
        values.put(SettleConstants.PH_SUP_NAME, firstNonBlank(sup == null ? null : sup.sname(),
                bill.getSupplierName()));
        values.put(SettleConstants.PH_SUP_ADDR, sup == null ? EMPTY : text(sup.addr()));
        values.put(SettleConstants.PH_SUP_PHONE, sup == null ? EMPTY : text(sup.phone()));
        values.put(SettleConstants.PH_AGREEMENT_NO, sup == null ? EMPTY : text(sup.ano()));
        LocalDate signed = sup == null ? null : sup.signedOn();
        values.put(SettleConstants.PH_SIGN_YEAR,
                signed == null ? EMPTY : String.valueOf(signed.getYear()));
        values.put(SettleConstants.PH_SIGN_MONTH,
                signed == null ? EMPTY : String.valueOf(signed.getMonthValue()));
        values.put(SettleConstants.PH_SIGN_DAY,
                signed == null ? EMPTY : String.valueOf(signed.getDayOfMonth()));
    }

    /** 开具日期占位值 (建单时刻折模板日期格式; 缺时刻 = 空串) */
    private String issueDate(SettleBillEntity bill) {
        return bill.getCreatedAt() == null ? EMPTY
                : String.format(SettleConstants.FMT_DOC_DATE, bill.getCreatedAt().getYear(),
                        bill.getCreatedAt().getMonthValue(), bill.getCreatedAt().getDayOfMonth());
    }

    /** 文件名 = 单号_供应商名截 12 字_付款月.docx (前端 billDocName 同规则) */
    private String fileName(SettleBillEntity bill, SettleRefMapper.DocSupRef sup) {
        String name = firstNonBlank(sup == null ? null : sup.sname(), bill.getSupplierName());
        String shortName = name.length() <= SettleConstants.DOC_NAME_SUP_MAX ? name
                : name.substring(0, SettleConstants.DOC_NAME_SUP_MAX);
        return String.format(SettleConstants.FMT_DOC_NAME, text(bill.getCode()), shortName,
                text(bill.getPayMonth()));
    }

    /** classpath 模板 (resources/templates/settle/settle-bill.docx) */
    private byte[] template() {
        try (InputStream in = new ClassPathResource(SettleConstants.DOC_TEMPLATE).getInputStream()) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw SettleErrorCode.DOC_TEMPLATE_BAD.of();
        }
    }
}