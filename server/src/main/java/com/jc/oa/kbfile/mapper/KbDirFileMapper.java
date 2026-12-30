package com.jc.oa.kbfile.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.kbfile.KbFileConstants;
import com.jc.oa.kbfile.entity.KbDirFileEntity;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** KbDirFile mapper (单表条件查走 wrapper, 零 XML; 物理删与子树计数走注解 SQL) */
@Mapper
public interface KbDirFileMapper extends BaseMapper<KbDirFileEntity> {

    /**
     * 物理删 (S2 删文件 = 行 + 盘双删, 照 kb_file.deletePhysically 先例): 绕 @TableLogic 走注解 SQL,
     * 只删 live 行, 逻辑删行不被复活触碰。
     */
    @Delete("""
            delete from kb_dir_file where id = #{id} and deleted = false
            """)
    int deletePhysically(@Param(KbFileConstants.PARAM_ID) long id);

    /**
     * 子树文件计数 (目录删除闸口 KBF-0010, S1 即用): 只数 live 行 (deleted 过滤写死,
     * 自定义 SQL 不带 @TableLogic); 全 #{} 参数化, foreach 批量。
     */
    @Select("""
            <script>
            select count(*) from kb_dir_file where deleted = false and dir_id in
            <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>
            </script>
            """)
    long countByDirIds(@Param(KbFileConstants.PARAM_IDS) List<Long> ids);

    /**
     * path 引用计数 (盲审补: tree-file-add 登记前查重, 防借自己行删他人盘文件): 只数 live 行;
     * 全 #{} 参数化。
     */
    @Select("""
            select count(*) from kb_dir_file where deleted = false and path = #{path}
            """)
    long countByPath(@Param(KbFileConstants.PARAM_PATH) String path);

    /**
     * path 反查 live 行所属目录 id (根目录密码下载闸: 树文件 path→dir→根锁判定; 查无 = 非树文件)。
     * 全 #{} 参数化; 树/扁平两域 path 全局唯一 (KbTreeValidator.requireAttachablePath 已查重)。
     */
    @Select("""
            select dir_id from kb_dir_file where deleted = false and path = #{path} limit 1
            """)
    Long dirIdByPath(@Param(KbFileConstants.PARAM_PATH) String path);
}