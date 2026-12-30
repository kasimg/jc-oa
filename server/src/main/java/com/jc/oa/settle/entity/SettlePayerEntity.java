package com.jc.oa.settle.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 打款公司字典行 (V15 settle_payer)。**唯一维护入口是字典 payer 行** (系统管理 → 字典管理 →
 * 「打款公司」卡); 本表只在结算域首次用到某个字典短名时由 {@code SettlePayerWriteService}
 * 惰性登记一行 (code = DICT + 字典行 id), 命中的 id 落 settle_apply/settle_bill.payer_id。
 */
@Getter
@Setter
@TableName("settle_payer")
public class SettlePayerEntity extends BaseEntity {

    /** 编码 (uk; 种子 ZJJC/BJJC/MAS, 惰性登记 = DICT{字典行 id}) */
    private String code;

    /** 短名 (字典 dict_label 逐字; 结算申请提交/快照的就是它) */
    private String name;

    /** 工商全称 (字典 ext_json 的 full) */
    private String fullName;

    /** 注册地址 (字典 ext_json 的 addr; 可空) */
    private String address;

    /** 联系电话 (字典 ext_json 的 tel; 可空) */
    private String tel;

    /** 启用 (
     *  惰性登记恒 true) */
    private Boolean enabled;
}
