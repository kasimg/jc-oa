package com.jc.oa.ar.service;

import com.jc.oa.common.base.OaTime;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.jc.oa.ar.ArErrorCode;
import com.jc.oa.ar.dto.ArCustMapView;
import com.jc.oa.ar.dto.ArCustMapSaveRequest;
import com.jc.oa.ar.entity.FinCustMapEntity;
import com.jc.oa.ar.mapper.ArRefMapper;
import com.jc.oa.ar.mapper.FinCustMapLogMapper;
import com.jc.oa.ar.mapper.FinCustMapMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static com.jc.oa.common.base.OaTexts.text;
import static com.jc.oa.common.base.OaTexts.hasText;
import static com.jc.oa.common.base.OaTexts.trim;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.ar.mapping.ArMapping;
import com.jc.oa.ar.factory.ArFactory;
import com.jc.oa.ar.enums.ArCustMapLogAction;

/**
 * 客户名称映射动作面 (契约 §2 /custmap-add /custmap-update)。
 * pdf 非空且查重 (AR-0004, 更新侧排除自身); fin_cust_map 落库 + fin_cust_map_log 留痕
 * (原站「映射变更留痕」); data = 重读后的该行 {pdf, cust}。
 */
@Service
@RequiredArgsConstructor
public class ArCustMapService {

    private final FinCustMapMapper custMapMapper;
    private final FinCustMapLogMapper custMapLogMapper;
    private final ArRefMapper refMapper;
    private final ArQueryService queryService;
    private final ArFactory factory;

    /** /custmap-add: 新增映射 (CREATE 痕) */
    @Transactional
    public ArCustMapView add(ArCustMapSaveRequest req) {
        MapSaveTarget target = validate(req, 0L);
        FinCustMapEntity row = factory.custMap(target);
        custMapMapper.insert(row);
        custMapLogMapper.insert(factory.custMapLog(row.getId(), ArCustMapLogAction.CREATE,
                target.pdf(), target.customerName()));
        return queryService.mapRowOf(row.getId());
    }

    /** /custmap-update: 更新映射 (UPDATE 痕); id 查无 → AR-0001 (对象不存在) */
    @Transactional
    public ArCustMapView update(ArCustMapSaveRequest req) {
        Long id = !hasText(req.id()) ? null : longValue(trim(req.id()));
        FinCustMapEntity current = ArErrorCode.NOT_FOUND.require(id == null ? null : custMapMapper.selectById(id));
        MapSaveTarget target = validate(req, id);
        custMapMapper.update(null, new LambdaUpdateWrapper<FinCustMapEntity>()
                .eq(FinCustMapEntity::getId, id)
                .set(FinCustMapEntity::getPdfName, target.pdf())
                .set(FinCustMapEntity::getCustomerId, target.customerId())
                .set(FinCustMapEntity::getCustomerName, target.customerName())
                .set(FinCustMapEntity::getUpdatedAt, OaTime.now()));
        custMapLogMapper.insert(factory.custMapLog(id, ArCustMapLogAction.UPDATE,
                current.getPdfName(), target.pdf()));
        return queryService.mapRowOf(id);
    }

    // ---------- 内部件 ----------

    /** pdf/cust 必填 + pdf 查重 (excludeId 非空则排除自身, AR-0004) + 客户存在 (AR-0005) */
    private MapSaveTarget validate(ArCustMapSaveRequest req, Long excludeId) {
        String pdf = trim(req.pdf());
        if (pdf.isEmpty()) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        Long dupExclude = excludeId == null ? 0L : excludeId;
        Long count = custMapMapper.selectCount(Wrappers.<FinCustMapEntity>lambdaQuery()
                .eq(FinCustMapEntity::getPdfName, pdf)
                .ne(FinCustMapEntity::getId, dupExclude));
        if (count != null && count > 0) {
            throw ArErrorCode.MAP_EXISTS.of();
        }
        Long custId = ArMapping.custIdValue(req.cust());
        ArRefMapper.CustRef cust = custId == null ? null : refMapper.customerById(custId);
        if (cust == null || cust.cid() == null) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        return new MapSaveTarget(pdf, cust.cid(), text(cust.cname()));
    }

    private static Long longValue(String raw) {
        return OaTexts.longOr(raw, null);
    }


    /** 落库目标 (pdf + 客户 id/名快照); 包级: ArFactory 造行同读 */
    public record MapSaveTarget(String pdf, Long customerId, String customerName) {
    }
}
