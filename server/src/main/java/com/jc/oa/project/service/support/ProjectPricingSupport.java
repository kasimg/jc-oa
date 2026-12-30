package com.jc.oa.project.service.support;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.dto.ProjectDailyAddRequest;
import com.jc.oa.project.dto.ProjectPartyRequest;
import com.jc.oa.project.dto.ProjectSaveRequest;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.entity.PrjProjectEntity;
import com.jc.oa.project.mapper.PrjPricingMapper;
import com.jc.oa.project.mapper.PrjProjectMapper;
import com.jc.oa.project.mapper.PrjSupplierRefMapper;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.mapping.ProjectMapping;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.jc.oa.common.base.OaConstants.EMPTY;

/**
 * 项目写服务共享小件 (checkstyle 300 行上限倒逼的拆分): 项目按 code 定位、
 * 供应商编号反解、档案名反查、计价组合键、计价配置闸。域内 package-private。
 */
public final class ProjectPricingSupport {

    private ProjectPricingSupport() {
    }

    /** 项目 id = code (契约 §1: 前端拿 code 调写端点), 按 code 查; 不存在 → PRJ-0001 */
    public static PrjProjectEntity require(PrjProjectMapper mapper, String id) {
        if (!OaTexts.hasText(id)) {
            throw ProjectErrorCode.NOT_FOUND.of();
        }
        return ProjectErrorCode.NOT_FOUND.require(mapper.selectOne(Wrappers.<PrjProjectEntity>lambdaQuery()
                .eq(PrjProjectEntity::getCode, OaTexts.trim(id))));
    }

    /** 供应商编号 → id, 非法 (非 S-xxxx/数字) → COMMON-0001 */
    public static Long parseSup(String sup) {
        Long id = ProjectMapping.parseSup(sup);
        if (id == null) {
            throw ProjectErrorCode.SUP_CODE_BAD.of(sup);
        }
        return id;
    }

    /** 供应商显示名 (档案不在则回退编号 —— 过渡态口径, 契约 §3) */
    public static String supName(PrjSupplierRefMapper mapper, Long supId) {
        String name = mapper.supNameOf(supId);
        return name == null ? ProjectMapping.supNo(supId) : name;
    }

    /** 组合键 (type|unit|stage, 空串归一) —— 计价条目配对唯一口径 */
    public static String comboKey(String type, String unit, String stage) {
        return OaTexts.text(type) + ProjectConstants.SEP_BAR + OaTexts.text(unit) + ProjectConstants.SEP_BAR + OaTexts.text(stage);
    }

    /** 项目自身计价行 (supplier_id IS NULL); 一行没有 = 未配置计价 → PRJ-0033 (让号: 分支原占 0023) (party-add/pricing-save/daily-add 三写口单源闸) */
    public static List<PrjPricingEntity> requireSelfRows(PrjPricingMapper mapper, long projectId) {
        List<PrjPricingEntity> rows = mapper.selectList(Wrappers.<PrjPricingEntity>lambdaQuery()
                .eq(PrjPricingEntity::getProjectId, projectId)
                .isNull(PrjPricingEntity::getSupplierId));
        if (rows.isEmpty()) {
            throw ProjectErrorCode.PRICING_NOT_CONFIGURED.of();
        }
        return rows;
    }

    /** 条目组合 ⊆ 自身行组合集合 (V297: comboId 优先, 缺省按 legacy 组合键); 越界 → PRJ-0024 */
    public static void assertCombosInSelf(List<PrjPricingEntity> selfRows,
            List<ProjectPartyRequest.Item> items) {
        for (ProjectPartyRequest.Item item : items) {
            resolveCombo(selfRows, item);
        }
    }

    /** 条目定位组合行: comboId 命中优先, 缺省按 type|unit|stage legacy 键; 越界 → PRJ-0024 */
    public static PrjPricingEntity resolveCombo(List<PrjPricingEntity> selfRows, ProjectPartyRequest.Item item) {
        String id = OaTexts.trim(item.comboId());
        if (!id.isEmpty()) {
            for (PrjPricingEntity row : selfRows) {
                if (id.equals(String.valueOf(row.getId()))) {
                    return row;
                }
            }
            throw ProjectErrorCode.PRICING_COMBO_OUTSIDE.of(id);
        }
        String key = comboKey(item.type(), item.unit(), item.stage());
        for (PrjPricingEntity row : selfRows) {
            if (rowKey(row).equals(key)) {
                return row;
            }
        }
        throw ProjectErrorCode.PRICING_COMBO_OUTSIDE.of(key);
    }

    /** 组合行 legacy 键 (type|unit|stage 取自旧列; 读侧投影与条目配对同口径) */
    public static String rowKey(PrjPricingEntity row) {
        return comboKey(row.getDataType(), row.getUnit(), row.getStage());
    }

    /** 条目定位键 (comboId 优先, 缺省 legacy 组合键) —— 供应商行重写时旧行回挂配对 */
    public static String itemKey(ProjectPartyRequest.Item item) {
        String id = OaTexts.trim(item.comboId());
        return id.isEmpty() ? comboKey(item.type(), item.unit(), item.stage()) : id;
    }

    /** 组合行定位键 (id 优先) —— itemKey 同口径 */
    public static String comboIdentity(ProjectPartyRequest.Item item) {
        return itemKey(item);
    }

    /** 组合行自身定位键 */
    public static String rowIdentity(PrjPricingEntity row) {
        return row.getId() == null ? rowKey(row) : String.valueOf(row.getId());
    }

    /** 日报条目单位 ⊆ 自身行单位集 (PRJ-0038, 2026-11-01): 与 assertCombosInSelf 同族 ——
     *  单位空 = 行未选单位放行 (既有行为双向放行); 越界 → PRJ-0038 (带首个越界单位) */
    public static void assertUnitsInSelf(List<PrjPricingEntity> selfRows,
            List<ProjectDailyAddRequest.Entry> items) {
        Set<String> units = new HashSet<>();
        for (PrjPricingEntity row : selfRows) {
            String unit = OaTexts.trim(row.getUnit());
            if (!unit.isEmpty()) {
                units.add(unit);
            }
        }
        for (ProjectDailyAddRequest.Entry item : items) {
            String unit = OaTexts.trim(item.unit());
            if (!unit.isEmpty() && !units.contains(unit)) {
                throw ProjectErrorCode.DAILY_UNIT_OUTSIDE.of(unit);
            }
        }
    }

    /** 项目客户环节 id 有序数组: 优先 V306 customer_stage_ids JSONB, 空则回落老单选 customer_stage_id */
    public static List<String> customerStageIds(String json, Long legacyId) {
        List<String> out = new ArrayList<>();
        for (Object item : ProjectMapping.parseList(json)) {
            String id = OaTexts.trim(OaTexts.text(item));
            if (!id.isEmpty() && !out.contains(id)) {
                out.add(id);
            }
        }
        if (out.isEmpty() && legacyId != null) {
            out.add(String.valueOf(legacyId));
        }
        return out;
    }

    /**
     * merged 环节集合 (update 口径): 请求带了用请求的, 漏带保留库里现值 —— 与 factory.jsonPatch
     * 的 null→不 set 同源语义。库值经 JSONB 解析 (坏/空值归 []), 元素按字符串收。
     */
    public static List<String> mergedStages(List<String> reqStages, String dbStagesJson) {
        if (reqStages != null) {
            return reqStages;
        }
        List<String> out = new ArrayList<>();
        for (Object stage : ProjectMapping.parseList(dbStagesJson)) {
            out.add(stage == null ? EMPTY : stage.toString());
        }
        return out;
    }

    /** updateById 默认 NOT_NULL 跳过 null 列: ap/ar/queue/remark 清空 ('' → null) 须显式 SET null;
     *  返回 null = 无需显式清空 (mapper 写仍由调用方 @Transactional 服务发起) */
    public static LambdaUpdateWrapper<PrjPricingEntity> nullUpdates(PrjPricingEntity row,
            ProjectSaveRequest.PricingCombo in) {
        boolean needAp = in.ap() != null && row.getApPrice() == null;
        boolean needAr = in.ar() != null && row.getArPrice() == null;
        boolean needQueue = in.queue() != null && row.getQueue() == null;
        boolean needRemark = in.remark() != null && row.getRemark() == null;
        if (!needAp && !needAr && !needQueue && !needRemark) {
            return null;
        }
        LambdaUpdateWrapper<PrjPricingEntity> wrapper = Wrappers.<PrjPricingEntity>lambdaUpdate()
                .eq(PrjPricingEntity::getId, row.getId());
        if (needAp) {
            wrapper.set(PrjPricingEntity::getApPrice, null);
        }
        if (needAr) {
            wrapper.set(PrjPricingEntity::getArPrice, null);
        }
        if (needQueue) {
            wrapper.set(PrjPricingEntity::getQueue, null);
        }
        if (needRemark) {
            wrapper.set(PrjPricingEntity::getRemark, null);
        }
        return wrapper;
    }
}
