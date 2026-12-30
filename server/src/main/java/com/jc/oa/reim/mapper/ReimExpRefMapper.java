package com.jc.oa.reim.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 支出分类树跨域只读反查 (exp_node; 禁写)。
 * fin 域自有实体 (2026-11-06 数据域清欠期②簇C 拍板), reim 消费面只剩一处纯投影:
 * 全量 id→code (读侧 node 反查, ReimQueryService 语义; 定档写侧 code→id 随写端点退役)。
 * 注意: exp_node 无 deleted 列 (V18 DDL), 语义与搬迁前逐一对齐 → 不拼 deleted 过滤;
 * 不继承 BaseMapper (本域无 fin 实体, 纯 @Select 零 XML)。
 */
@Mapper
public interface ReimExpRefMapper {

    /** 节点投影行 (codeIndex) */
    record IdCodeRef(Long id, String code) {
    }

    /** 全量 id→E 编码索引 (读侧 node 显示格; 节点量级小, 一次装载) */
    @Select("select id, code from exp_node")
    List<IdCodeRef> codeIndex();
}
