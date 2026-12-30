package com.jc.oa.hros.payroll.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.entity.PayrollSlipRowEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** hros_sal_slip_row mapper —— 单表 wrapper 为主 (红线 D19); 已发送批行反查走 join 投影。 */
@Mapper
public interface PayrollSlipRowMapper extends BaseMapper<PayrollSlipRowEntity> {

    /**
     * 该组该月已发送工资条批的批行员工 id (D21 解封通知/统计读面判据): 行 group_id = 配置行 id,
     * join 批取年月与状态 = 已发送; 行序升序 (去重由批×员工唯一兜底)。禁写, 只读。
     */
    @Select("""
        <script>
        select r.employee_id
        from hros_sal_slip_row r
        join hros_sal_slip_batch b on b.id = r.batch_id and b.deleted = false
        where r.group_id = #{groupId} and r.deleted = false
          and b.stat_year = #{statYear} and b.stat_month = #{statMonth}
          and b.status = #{sentStatus}
        <if test="zone != null"> and r.zone = #{zone} and b.zone = #{zone}</if>
        <if test="zone != null and zone == 2"> and r.base_id = #{baseId} and b.base_id = #{baseId}</if>
        <if test="zone != null and zone != 2"> and r.base_id is null and b.base_id is null</if>
        order by r.id
        </script>
        """)
    List<Long> sentEmployeeIds(@Param(PayrollConstants.PARAM_GROUP_ID) Long groupId,
            @Param(PayrollConstants.PARAM_STAT_YEAR) int statYear,
            @Param(PayrollConstants.PARAM_STAT_MONTH) int statMonth,
            @Param(PayrollConstants.PARAM_SENT_STATUS) int sentStatus,
            @Param("zone") Integer zone,
            @Param("baseId") Long baseId);
}