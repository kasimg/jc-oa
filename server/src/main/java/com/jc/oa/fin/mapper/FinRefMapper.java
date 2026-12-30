package com.jc.oa.fin.mapper;

import com.jc.oa.fin.FinConstants;
import java.math.BigDecimal;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * fin 域跨表只读反查 (exp_node / prj_project / bank_flow_match, 禁写)。
 * E 编码与项目 code 都是前端消费键 (CostEntry.code / BankFlow.proj);
 * live 核销关系驱动 BankFlow.state/writeOffTo 现算 (契约 §1)。
 */
@Mapper
public interface FinRefMapper {

    /** exp_node 投影行 */
    record NodeRef(Long nid, String code) {
    }

    /** prj_project id→code 索引行 */
    record PrjCodeRef(Long pid, String code) {
    }

    /** prj_project id→name 投影行 */
    record PrjNameRef(Long pid, String pname) {
    }

    /** 项目 code → id + name 行 (核销 alloc 写入) */
    record PrjRef(Long pid, String name) {
    }

    /** live 核销关系行 (别名 snake, 驼峰映射由 map-underscore-to-camel-case 兜) */
    record LiveMatch(Long flowId, String docCode, String alloc, Integer kind, String note) {
    }

    /** exp_node id→code 全量索引 (E 编码; V18 表无 deleted 列, 分类树节点量级小) */
    @Select("select id as nid, code as code from exp_node")
    List<NodeRef> nodeCodes();

    /** prj_project id→code 全量索引 (核销 alloc 的 projectId 反查; 量级小) */
    @Select("select id as pid, code as code from prj_project where deleted = false")
    List<PrjCodeRef> prjCodes();

    /** prj_project id→name 全量投影 (B7a, Q-C 跨域显示铁律: bankFlows 行内 projName 服务端解析进行,
     *  前端禁拉项目主档拼显示); 软删行不进, 悬空 id → 行字段空串 (B5/B6 同律) */
    @Select("select id as pid, name as pname from prj_project where deleted = false")
    List<PrjNameRef> prjNames();

    /** 项目 code → id + name (E4 核销写入把前端候选的项目 code 反解成 alloc.projectId; 查不到出 null) */
    @Select("select id as pid, name as name from prj_project where code = #{code} and deleted = false limit 1")
    PrjRef prjByCode(@Param(FinConstants.CODE) String code);

    /** live 核销关系 (voided=false; 一笔流水最多一条, uk 兜底): doc_code 快照 + alloc JSON
     * + kind/note (/: 无单据表态备注随关系行落 note 列, 读侧只对 kind=3 出 matchNote)。
     */
    @Select("""
        select flow_id as flow_id, doc_code as doc_code, alloc::text as alloc,
        kind as kind, note as note
        from bank_flow_match where voided = false and deleted = false
        """)
    List<LiveMatch> liveMatches();

    /** 按单核销合计 (FinFlowMatchQuery 窄窗口消费; live 关系 join 流水, 方向不限,
     *  已剔除行不进 —— 与 web docMatchedAmt「已核销 + writeOffTo 指向该单」同判据) */
    @Select("""
        select m.doc_code as doc, sum(f.amount) as total
        from bank_flow_match m join bank_flow f on f.id = m.flow_id
        where m.voided = false and m.deleted = false and f.excluded = 0
        group by m.doc_code
        """)
    List<DocTotal> docTotals();

    /** 按单合计投影 (FinFlowMatchQuery 出参) */
    record DocTotal(String doc, BigDecimal total) {
    }
}
