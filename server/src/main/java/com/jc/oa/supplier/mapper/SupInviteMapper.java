package com.jc.oa.supplier.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.supplier.entity.SupInviteEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** sup_invite mapper (单表查走 wrapper, 零 XML) */
@Mapper
public interface SupInviteMapper extends BaseMapper<SupInviteEntity> {

    /** 行锁重读邀约记录 (激活事务内串行化同一 token 并发核销; 无 deleted 列, append-only 语义) */
    @Select("""
        select id, supplier_id, token, created_by as invite_by, created_at, expires_at, used_at
          from sup_invite
         where token = #{token}
         for update
        """)
    SupInviteEntity selectByTokenForUpdate(@Param("token") String token);
}
