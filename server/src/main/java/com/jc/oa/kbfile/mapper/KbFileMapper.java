package com.jc.oa.kbfile.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.kbfile.KbFileConstants;
import com.jc.oa.kbfile.entity.KbFileEntity;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** KbFile mapper (单表查走 wrapper, 零 XML) */
@Mapper
public interface KbFileMapper extends BaseMapper<KbFileEntity> {

    /**
     * 物理删 (KB4 删除=行+盘文件双删, 软删行不占资源): 绕 @TableLogic 走注解 SQL
     * (SysFieldDataRowMapper.deletePhysically 先例); 只删 live 行, 逻辑删行不被复活触碰。
     */
    @Delete("""
            DELETE FROM kb_file WHERE id = #{id} AND deleted = false
            """)
    int deletePhysically(@Param(KbFileConstants.PARAM_ID) long id);

    /**
     * 行集查询: 关键字 title/note 大小写不敏感模糊 (PG ILIKE) + 类目精确 + id desc。
     * wrapper 链表达不了 ILIKE (总纲19: 链式表达不了的走 @Select; BankPullBatchMapper LIKE 先例),
     * 参数全 #{}; 空 kw/cat 在 SQL 内自愈 = 不筛 (免 <script> 动态串); 自定义 SQL 不带
     * @TableLogic, deleted 过滤写死; 列显式列出 (禁 SELECT *)。jsonb 列读取走 rs.getString
     * 免 handler (JsonbTypeHandler 只为写参), 驼峰映射靠全局 map-underscore-to-camel-case
     * (FinRefMapper 先例)。
     */
    @Select("""
            select id, title, cat, note, files, assign, created_by, created_at, updated_at from kb_file where deleted = false
            and (cast(#{kw} as text) is null or title ilike '%' || #{kw} || '%' or note ilike '%' || #{kw} || '%')
            and (cast(#{cat} as text) is null or cat = #{cat}) order by id desc
            """)
    List<KbFileEntity> search(@Param(KbFileConstants.PARAM_KW) String kw,
            @Param(KbFileConstants.PARAM_CAT) String cat);

    /**
     * path 反查归属行 (下载分配闸, 任务计划 2026-12-15): files @> 单键对象包含
     * (work_report receivers V203 先例, GIN jsonb_path_ops V305); 探针 = [{"path":"..."}]
     * 由闸走 OaJsonb 构造。limit 1 护栏 (一文件归属一行); 查无 = 孤儿 path, 闸保旧语义。
     */
    @Select("""
            select id, title, cat, note, files, assign, created_by, created_at, updated_at
            from kb_file where deleted = false and files @> cast(#{probe} as jsonb) limit 1
            """)
    KbFileEntity selectByFilePath(@Param(KbFileConstants.PARAM_PROBE) String probe);
}
