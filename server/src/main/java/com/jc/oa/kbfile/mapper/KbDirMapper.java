package com.jc.oa.kbfile.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.kbfile.KbFileConstants;
import com.jc.oa.kbfile.entity.KbDirEntity;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/** KbDir mapper (单表条件查走 wrapper, 零 XML; 全量读与批量物理删走注解 SQL) */
@Mapper
public interface KbDirMapper extends BaseMapper<KbDirEntity> {

    /**
     * 全量目录行 (显式列禁 SELECT *, order by id = 创建序; 树装配与子树收集共用)。
     * kb_dir 无 deleted 列 (exp_node 形状), 无逻辑删过滤; 驼峰映射靠全局 map-underscore-to-camel-case。
     * password_hash (V324) 只供服务端锁判定, 不进任何 View。
     */
    @Select("""
            select id, parent_id, name, password_hash, created_by, created_at, updated_by, updated_at
            from kb_dir order by id
            """)
    List<KbDirEntity> selectAll();

    /**
     * 根目录密码写 (V324 追加): 专属改写列 —— updateById 的 NOT_NULL 策略会跳过 null 落不了
     * 「清除密码」, 故显式 set 允许 null; updated_by/updated_at 同步 (审计语义同 MetaObjectHandler)。
     * 全 #{} 参数化。
     */
    @Update("""
            update kb_dir set password_hash = #{hash}, updated_by = #{by}, updated_at = now()
            where id = #{id}
            """)
    int updatePassword(@Param(KbFileConstants.PARAM_ID) long id,
            @Param(KbFileConstants.PARAM_HASH) String hash,
            @Param(KbFileConstants.PARAM_BY) Long by);

    /**
     * 子树批量物理删 (删除 = 物理摘行, 无 deleted 列; 子树全空才走到这里, 闸在 KbTreeValidator)。
     * 全 #{} 参数化, foreach 批量 (SysMessageStatusMapper 先例)。
     */
    @Delete("""
            <script>
            delete from kb_dir where id in
            <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>
            </script>
            """)
    int deletePhysically(@Param(KbFileConstants.PARAM_IDS) List<Long> ids);
}