package com.jc.oa.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.system.entity.SysUserEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** sys_user mapper (单表简单查走 wrapper, §2.6-8) */
@Mapper
public interface SysUserMapper extends BaseMapper<SysUserEntity> {

    /** 行锁重读未删账号行 (门户登录错密计数/锁定串行化) */
    @Select("""
        select * from sys_user
         where id = #{id} and deleted = false
         for update
        """)
    SysUserEntity selectByIdForUpdate(@Param("id") long id);
}
