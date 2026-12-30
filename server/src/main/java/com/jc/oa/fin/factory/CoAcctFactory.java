package com.jc.oa.fin.factory;

import com.jc.oa.fin.entity.CoAccountLogEntity;
import com.jc.oa.fin.entity.CoAccountEntity;
import org.springframework.stereotype.Component;
import com.jc.oa.fin.service.CoAcctWriteService;

/**
 * 往来账户域实体初始化出口): live 行 / 覆写 patch / 留痕行的「造行」单点。
 * 纯 setter 填充, 无依赖; 撞号折码与差异留痕计算留在 CoAcctWriteService。
 */
@Component
public class CoAcctFactory {

    /** 往来账户新 live 行 */
    public CoAccountEntity coAccount(CoAcctWriteService.CoAcctSaveInput in) {
        CoAccountEntity row = new CoAccountEntity();
        row.setPayer(in.payer());
        row.setBank(in.bank());
        row.setAcctNo(in.acctNo());
        row.setKind(in.kind());
        return row;
    }

    /** 往来账户全字段覆写 patch */
    public CoAccountEntity coAccountPatch(CoAcctWriteService.CoAcctSaveInput in) {
        CoAccountEntity patch = new CoAccountEntity();
        patch.setId(in.exist().getId());
        patch.setPayer(in.payer());
        patch.setBank(in.bank());
        patch.setAcctNo(in.acctNo());
        patch.setKind(in.kind());
        return patch;
    }

    /** 一行留痕: detail = 三元组 JSON (读侧宽容解析, CoAcctQueryService.logsByAccount) */
    public CoAccountLogEntity acctLog(Long accountId, String detailJson, String who) {
        CoAccountLogEntity log = new CoAccountLogEntity();
        log.setAccountId(accountId);
        log.setDetail(detailJson);
        log.setOperatorName(who);
        return log;
    }
}
