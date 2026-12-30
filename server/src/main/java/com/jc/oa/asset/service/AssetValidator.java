package com.jc.oa.asset.service;

import com.jc.oa.asset.AssetConstants;
import com.jc.oa.asset.AssetErrorCode;
import com.jc.oa.asset.dto.AssetSaveRequest;
import com.jc.oa.asset.dto.AssetWarnSaveRequest;
import com.jc.oa.asset.entity.AssetItemEntity;
import com.jc.oa.common.base.OaTexts;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 资产写链规则闸 (红线 I 节 24: 多行规则判断外置): 表单值域/编号三闸/删除流转拦截/预警行。
 * 错误出口全走 AssetErrorCode, 闸序与原 service 方法体内判断顺序一致;
 * 查库解析 (org 部门双认/cat 归一三认/占号预查/流转计数) 走 {@link AssetQueryService}。
 */
@Component
@RequiredArgsConstructor
public class AssetValidator {

    private final AssetQueryService query;

    /** 表单值域闸 + 编辑目标闸: 名称必填 → 编辑带 id 先定位 live 行 (编辑分支 org/cat 留空则保留库内旧值,
     *  修前端编辑不回传 org/cat 的断链) → 使用部门空/认不出分句 (V325 认组织树部门 id/中文名) →
     *  类别空/认不出分句 (S3 归一三认, 行 id 落库) → 返回解析结果供落库段直接使用 */
    public Form requireForm(AssetSaveRequest req) {
        String name = OaTexts.trim(req.name());
        if (name.isEmpty()) {
            throw AssetErrorCode.NAME_EMPTY.of();
        }
        AssetItemEntity exist = query.liveByCode(req.id());
        if (exist == null && OaTexts.hasText(req.id())) {
            throw AssetErrorCode.NOT_FOUND.of();
        }
        String orgRaw = OaTexts.trim(req.org());
        String orgId;
        if (orgRaw.isEmpty() && exist != null) {
            orgId = OaTexts.text(exist.getOrg()); // 编辑留空 = 保留库内旧值 (断链修)
        } else {
            orgId = query.orgIdOf(orgRaw);
            if (orgRaw.isEmpty()) {
                throw AssetErrorCode.ORG_EMPTY.of();
            }
            if (orgId.isEmpty()) {
                throw AssetErrorCode.ORG_BAD.of(orgRaw, query.orgNames());
            }
        }
        String catRaw = OaTexts.trim(req.cat());
        String catId;
        if (catRaw.isEmpty() && exist != null) {
            catId = OaTexts.text(exist.getCat()); // 编辑留空 = 保留库内旧值 (断链修)
        } else {
            catId = query.catIdOf(catRaw);
            if (catRaw.isEmpty()) {
                throw AssetErrorCode.CAT_EMPTY.of();
            }
            if (catId.isEmpty()) {
                throw AssetErrorCode.CAT_BAD.of(catRaw, query.catNames());
            }
        }
        return new Form(name, orgId, catId, exist);
    }

    /** 编号三闸 (编号人工化): 空白拒 → 超列宽 32 拒 → 占号拒 (trim 后精确匹配区分大小写,
     *  预查含软删行与 uk_asset_item_code 同口径; 并发窗口由落库 DupKeyGuard 兜底) */
    public String requireCode(AssetSaveRequest req) {
        String code = OaTexts.trim(req.code());
        if (code.isEmpty()) {
            throw AssetErrorCode.CODE_EMPTY.of();
        }
        if (code.length() > AssetConstants.CODE_MAX) {
            throw AssetErrorCode.CODE_TOO_LONG.of(code);
        }
        if (query.codeTaken(code)) {
            throw AssetErrorCode.CODE_TAKEN.of(code);
        }
        return code;
    }

    /** 删除流转拦截闸: 有流转记录拒删 (拦截句照前端 assetCanDelete 动态拼段, AS5 审核腿已下线) */
    public void checkDeletable(AssetItemEntity row) {
        String label = displayLabel(row);
        long logs = query.logsByAsset().getOrDefault(OaTexts.text(row.getCode()), List.of()).size();
        if (logs > 0) {
            throw AssetErrorCode.HAS_LOGS_DELETE.of(label, logs);
        }
    }

    /** 库存预警配置行闸 (S3 主键 = 字典行 id): 类别必填且归一认得出 + minQty 非负,
     *  认不出照 WARN_BAD 拦 (与留空同句) */
    public void checkWarnRows(List<AssetWarnSaveRequest.AssetWarnRow> rows) {
        for (AssetWarnSaveRequest.AssetWarnRow row : rows) {
            if (!OaTexts.hasText(row.assetCat())
                    || query.catIdOf(row.assetCat()).isEmpty()
                    || (row.minQty() != null && row.minQty() < 0)) {
                throw AssetErrorCode.WARN_BAD.of();
            }
        }
    }

    /** 展示名: 名称空时退编号 (前端 a.name || a.id 同款) */
    private static String displayLabel(AssetItemEntity row) {
        String name = OaTexts.trim(row.getName());
        return name.isEmpty() ? OaTexts.text(row.getCode()) : name;
    }

    /** 表单值域闸解析结果 (名称 + 使用部门 id 文本/类别字典行 id + 编号定位到的既有行, null = 新增) */
    public record Form(String name, String orgId, String catId, AssetItemEntity exist) {
    }
}
