package com.jc.oa.asset.factory;


import com.jc.oa.asset.dto.AssetSaveRequest;
import com.jc.oa.asset.entity.AssetItemEntity;
import com.jc.oa.asset.entity.AssetLogEntity;
import com.jc.oa.common.base.OaTime;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.stereotype.Component;
import com.jc.oa.asset.service.AssetSaveInput;
import com.jc.oa.common.base.OaTexts;

/**
 * 资产域实体初始化出口 (收编 14 列表单覆写): 台账新行 (表单/导入两路) /
 * 全字段覆写 / 流转日志的「造行」单点。编号人工化后编号由调用方传入 (校验在 service)。
 */
@Component
public class AssetFactory {

    /** 台账新行骨架: 编号 (人工输入, service 已过三闸) + 建档人 (表单/导入两路共用尾两件) */
    public AssetItemEntity item(String code, String recordBy) {
        AssetItemEntity row = new AssetItemEntity();
        row.setCode(code);
        row.setRecordBy(recordBy);
        return row;
    }

    /** 全字段覆写 (前端 updateAsset Object.assign 同语义); code/建档事实不动 */
    public void applyForm(AssetItemEntity row, AssetSaveInput in) {
        AssetSaveRequest f = in.req();
        row.setName(in.name());
        row.setOrg(in.orgId());
        row.setCat(in.catId());
        row.setModel(OaTexts.trim(f.model()));
        row.setSn(OaTexts.trim(f.sn()));
        row.setBuyOn(in.buyOn());
        row.setPrice(f.price());
        // AS6: 是否租赁 + 到期时间分两键 (oa-src 2792ce9 ①); warrantyTo 停止读写不借壳
        row.setLease(Boolean.TRUE.equals(f.lease()));
        // AB4: 是否易耗品 null 按 FALSE (存量按否不回填同口径)
        row.setConsumable(Boolean.TRUE.equals(f.consumable()));
        // V330: 是否公共 null 按 FALSE (纯性质标记, 与权限无关)
        row.setIsPublic(Boolean.TRUE.equals(f.isPublic()));
        row.setLeaseTo(OaTime.parseDate(f.leaseTo()));
        row.setUseTo(OaTime.parseDate(f.useTo()));
        row.setPlace(OaTexts.trim(f.place()));
        row.setDept(OaTexts.trim(f.dept()));
        row.setProject(OaTexts.trim(f.project()));
        row.setNote(OaTexts.trim(f.note()));
    }

    /** 流转日志一行 (who 空归 NULL; dueOn 仅领用/调拨传; srcInst=落账来源审批单, 手工登记 null,
     *  申请单钩子落账带 FA-* —— AB6) */
    public AssetLogEntity log(String assetCode, Integer kind, String who, String note,
            String operator, LocalDateTime createdAt, LocalDate dueOn, String srcInst) {
        AssetLogEntity log = new AssetLogEntity();
        log.setAssetCode(assetCode);
        log.setKind(kind);
        log.setWho(OaTexts.blankToNull(who));
        log.setNote(note);
        log.setOperatorName(operator);
        log.setCreatedAt(createdAt);
        log.setDueOn(dueOn);
        log.setSrcInst(srcInst);
        return log;
    }
}
