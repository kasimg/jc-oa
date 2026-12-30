package com.jc.oa.project.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.project.entity.PrjCustomerLockEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 项目所属客户锁定事实 mapper (V443; append-only: 只 insert/查询, 禁 update/delete) */
@Mapper
public interface PrjCustomerLockMapper extends BaseMapper<PrjCustomerLockEntity> {

    /** 幂等追记锁定事实: 同项目同类型已存在不重复写 (并发安全) */
    @Insert("""
        insert into prj_customer_lock (project_id, lock_type, source, created_by, created_at)
        values (#{projectId}, #{lockType}, #{source}, #{createdBy}, now())
        on conflict (project_id, lock_type) do nothing
        """)
    int insertIfAbsent(@Param("projectId") long projectId, @Param("lockType") String lockType,
            @Param("source") String source, @Param("createdBy") Long createdBy);
}
