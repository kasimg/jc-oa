package com.jc.oa.hros.social.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 社保公积金缴纳记录行 (V123 hros_soc_record; 台账桩: 无缴费/申报对接)。
 * 员工×年月×险种 未删行内唯一 (写侧 SOC-1002 + partial unique 兜底);
 * 三金额 BigDecimal NUMERIC(12,2) (红线 5, 负数入口拒 SOC-1005);
 * status 3 已停缴 = /stop 专属终态 (SOC-1007)。
 */
@Getter
@Setter
@TableName("hros_soc_record")
public class SocialRecordEntity extends BaseEntity {

    /** 员工 id (hros_employee 逻辑外键, 写侧 SOC-1006) */
    private Long employeeId;

    /** 缴纳年 (1970~2100) */
    private Integer statYear;

    /** 缴纳月 (1~12) */
    private Integer statMonth;

    /** 险种 1 社保 / 2 公积金 */
    private Integer fundKind;

    /** 缴纳基数 */
    private BigDecimal baseAmount;

    /** 公司部分金额 */
    private BigDecimal companyAmount;

    /** 个人部分金额 */
    private BigDecimal personalAmount;

    /** 状态 1 正常 / 2 欠缴 / 3 已停缴 */
    private Integer status;

    /** 来源 1 手录 / 2 计薪生成联动 (V227; 联动只写自己的行, 手录行不碰) */
    private Integer source;
}
