package com.jc.oa.hros.payroll.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.entity.PayrollArchiveEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** hros_sal_archive mapper —— 单表 wrapper 为主 (红线 D19)。 */
@Mapper
public interface PayrollArchiveMapper extends BaseMapper<PayrollArchiveEntity> {

    /**
     * 基准表格改格同日覆盖写协议串行化 (方案 D40): PostgreSQL 事务级 advisory lock,
     * 单 bigint 键 = 员工 id —— 同员工并发的「读版本 → 删同日版 → 插新版」三步在事务内串行,
     * 锁随事务提交/回滚自动释放。
     */
    @Select("select pg_advisory_xact_lock(#{employeeId})")
    Object lockArchiveCell(@Param(PayrollConstants.PARAM_EMPLOYEE_ID) Long employeeId);
}