package com.jc.oa.hros.payroll.mapper;

import java.math.BigDecimal;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 社保公积金域只读反查投影 (红线 D19b: 跨域只读走消费域 *RefMapper, 单表投影 + 写死
 * deleted 过滤, 禁写; 照 PayrollEmployeeRefMapper 先例, 不改 social 域代码)。
 * 社保同步开关随 V271 企业设置表退役, 个人缴纳侧生成期预填已零消费 (V248 起), 仅留单位成本聚合。
 */
@Mapper
public interface PayrollSocialRefMapper {

    /** 社保单位成本行 (报表部门成本聚合; 联动+手录都算台账事实) */
    record SocialCompanyRow(long employeeId, int fundKind, BigDecimal companyAmount) {
    }

    /** 指定年月全量单位缴纳 (报表社保单位成本; month=0 = 全年口径) */
    @Select("""
        <script>select employee_id as employee_id, fund_kind as fund_kind, company_amount as company_amount
        from hros_soc_record
        where deleted = false and stat_year = #{statYear}
        <if test="statMonth > 0"> and stat_month = #{statMonth}</if>
        </script>
        """)
    List<SocialCompanyRow> companyAmounts(int statYear, int statMonth);
}
