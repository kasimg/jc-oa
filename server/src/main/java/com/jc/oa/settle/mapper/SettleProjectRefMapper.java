package com.jc.oa.settle.mapper;

import com.jc.oa.common.permission.ProjectTabScopeRules;
import com.jc.oa.common.permission.ScopeRules;
import com.jc.oa.settle.SettleConstants;
import java.math.BigDecimal;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * prj_project / prj_pricing 跨域只读投影 (D-proj 主表 + 计价配置; settle create 校验项目 +
 * 名快照 + 计价闸判据, 禁写状态 —— 结算链不推项目状态, 现金口径支出由前端 costledger 派生)。
 * 钦定投影形态 (*RefMapper 命名 + 全文件无跨域写 + 别域表只出现在无聚合语句, 跨域读免登记)。
 */
@Mapper
public interface SettleProjectRefMapper {

    /** 项目投影行 (byCode, 带名快照; JSONB 列一律 ::text, 先例 ReimProjectMapper) */
    record PrjRef(Long pid, String pcode, String pname, String ppm,
            String ppms, String pmembers, String passistants, String pbiz, String pbiz1) {

        /** 范围四组名直出 (闸侧判据 ScopeRules.People, 两处调用共用) */
        public ScopeRules.People people() {
            return new ScopeRules.People(ppm, ppms, pmembers, passistants);
        }

        /** 页签权限点判据用完整项目人员快照 (含 bizOwner/bizOwners) */
        public ProjectTabScopeRules.ProjectPeople projectPeople() {
            return new ProjectTabScopeRules.ProjectPeople(ppm, ppms, pbiz1, pbiz, pmembers, passistants);
        }
    }

    /** 项目范围行 (byId; pbiz/pbiz1 供商务审批节点行级资格判定,) */
    record BizRef(Long pid, String pcode, String ppm, String ppms,
            String pmembers, String passistants, String pbiz, String pbiz1) {

        /** 范围四组名直出 (同 PrjRef.people) */
        public ScopeRules.People people() {
            return new ScopeRules.People(ppm, ppms, pmembers, passistants);
        }

        /** 页签权限点判据用完整项目人员快照 (含 bizOwner/bizOwners) */
        public ProjectTabScopeRules.ProjectPeople projectPeople() {
            return new ProjectTabScopeRules.ProjectPeople(ppm, ppms, pbiz1, pbiz, pmembers, passistants);
        }
    }

    /** 客户名下项目 id 集 (客户删除同事务清理项目结算周期; 禁写) */
    @Select("select id from prj_project where customer_id = #{customerId}")
    List<Long> projectIdsByCustomer(Long customerId);

    /** id→code 索引行 */
    record PrjCodeRef(Long pid, String pcode) {
    }

    /** 按项目编号定位 (create 写侧校验 + 行级范围闸; 查无返回 null → STL-0005) */
    @Select("""
        select id as pid, code as pcode, name as pname, pm as ppm,
        pms::text as ppms, members::text as pmembers, assistants::text as passistants,
        biz_owners::text as pbiz, biz_owner as pbiz1
        from prj_project where code = #{code} and deleted = false limit 1
        """)
    PrjRef byCode(String code);

    /**
     * id 定位 (行级范围闸 canTouch: 库内申请行的项目归属判定, 批 4;
     * pbiz/pbiz1 供商务审批节点行级资格判定, —— JSONB 列同样必须 {@code ::text})
     */
    @Select("""
        select id as pid, code as pcode, pm as ppm,
        pms::text as ppms, members::text as pmembers, assistants::text as passistants,
        biz_owners::text as pbiz, biz_owner as pbiz1
        from prj_project where id = #{id} and deleted = false limit 1
        """)
    BizRef byId(Long id);

    /** 按 id 集批量取商务负责人投影 (mySettleApplies biz 签裁行; 一次查禁逐行 N+1, 禁写) */
    @Select("""
        <script>
        select id as pid, code as pcode, pm as ppm,
        pms::text as ppms, members::text as pmembers, assistants::text as passistants,
        biz_owners::text as pbiz, biz_owner as pbiz1
        from prj_project where deleted = false
          and id in <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>
        </script>
        """)
    List<BizRef> bizByIds(@Param(SettleConstants.IDS) List<Long> ids);

    /** 主数据存在审批中删除申请 (form_type=2130 status=1; 客户/项目删除在途锁用) */
    @Select("""
        select exists(
          select 1 from hros_approval_form f
           where f.deleted = false and f.form_type = #{formType} and f.status = 1
             and f.ext @> cast(#{probe} as jsonb))
        """)
    boolean pendingMasterDelete(@Param("formType") int formType, @Param("probe") String probe);

    /** 项目自身计价行存在性 (V346: 客户计价行或存量自身计价行任一存在; settle create 计价闸判据, 禁写) */
    @Select("""
        select exists(select 1 from prj_customer_pricing
        where project_id = #{pid} and deleted = false)
        or exists(select 1 from prj_pricing
        where project_id = #{pid} and supplier_id is null and deleted = false)
        """)
    boolean selfPricingExists(Long pid);

    /** 供应商在该项目的执行计价明细投影 (party 条目 = supplier_id 非空行; create 组合闸 STL-0025 判据, 禁写) */
    record SupComboRef(Long combinationRowId, String dataType, String unit, String stage,
            String queue, String remark, Long customerPricingId, BigDecimal projectRefPrice,
            boolean available) {
    }

    /** 该供应商在该项目已绑定的执行计价明细 (组合字段优先取明细行, 存量挂载行回退自身列; 禁写) */
    @Select("""
        select m.combination_row_id,
        coalesce(nullif(d.data_type, ''), m.data_type) as dataType,
        coalesce(nullif(d.unit, ''), m.unit) as unit,
        coalesce(nullif(l.stage, ''), nullif(d.stage, ''), m.stage) as stage,
        d.queue, d.remark,
        coalesce(d.customer_pricing_id, m.customer_pricing_id) as customerPricingId,
        d.ap_price as projectRefPrice,
        coalesce(d.disabled, false) = false and coalesce(cp.disabled, false) = false as available
        from prj_pricing m
        left join prj_pricing d on d.id = m.combination_row_id and d.supplier_id is null
            and d.deleted = false
        left join prj_pricing_line l on l.id = d.parent_line_id and l.deleted = false
        left join prj_customer_pricing cp on cp.id = coalesce(d.customer_pricing_id, m.customer_pricing_id)
            and cp.deleted = false
        where m.project_id = #{pid} and m.supplier_id = #{sid} and m.deleted = false
        order by m.id
        """)
    List<SupComboRef> supplierCombos(Long pid, Long sid);

    /** 执行计价明细快照投影 (V307/V346 结算行队列/计价备注/归属/阶段快照取数; 只读, 禁写) */
    record ComboMetaRef(Long cid, String dataType, String unit, String stage, String queue,
            String remark, Long customerPricingId, BigDecimal projectRefPrice, boolean available) {
    }

    /** 按执行计价明细 id 批量取快照 (查无由调用方按空处理) */
    @Select("""
        <script>
        select d.id as cid, d.data_type, d.unit,
        coalesce(nullif(l.stage, ''), nullif(d.stage, ''), '') as stage,
        d.queue, d.remark, d.customer_pricing_id, d.ap_price as projectRefPrice,
        coalesce(d.disabled, false) = false and coalesce(cp.disabled, false) = false as available
        from prj_pricing d
        left join prj_pricing_line l on l.id = d.parent_line_id and l.deleted = false
        left join prj_customer_pricing cp on cp.id = d.customer_pricing_id and cp.deleted = false
        where d.deleted = false and d.supplier_id is null
          and d.id in <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>
        </script>
        """)
    List<ComboMetaRef> comboMetas(@Param(SettleConstants.IDS) List<Long> ids);

    /** 客户计价行投影 (V346 客户结算模板与保存快照单一顺序源; disabled 供候选过滤; 禁写) */
    record CustPricingRef(Long id, Long customerStageId, String dataType, String unit, String queue,
            String remark, BigDecimal arPrice, boolean disabled) {
    }

    /** 项目客户计价行 (按块序/行序; 新模型客户侧模板; 含可用性标记供候选判断) */
    @Select("""
        select id, customer_stage_id as customerStageId, data_type, unit, queue, remark, ar_price,
        disabled
        from prj_customer_pricing
        where project_id = #{pid} and deleted = false
        order by sort_no, id
        """)
    List<CustPricingRef> customerPricingRows(Long pid);

    /** 执行计价明细归属投影 (结算行按归属客户计价行合计应付; available = 父行未停用 AND 自身未停用; 禁写) */
    record ExecDetailRef(Long cid, Long customerPricingId, String stage, String dataType, String unit,
            String queue, String remark, BigDecimal projectRefPrice, boolean available) {
    }

    /** 项目全部执行计价明细 (客户对账展开; 含有效可用性; 禁写) */
    @Select("""
        select d.id as cid,
        d.customer_pricing_id as customerPricingId,
        coalesce(nullif(l.stage, ''), nullif(d.stage, ''), '') as stage,
        d.data_type, d.unit, d.queue, d.remark, d.ap_price as projectRefPrice,
        coalesce(d.disabled, false) = false and coalesce(cp.disabled, false) = false as available
        from prj_pricing d
        left join prj_pricing_line l on l.id = d.parent_line_id and l.deleted = false
        left join prj_customer_pricing cp on cp.id = d.customer_pricing_id and cp.deleted = false
        where d.project_id = #{pid} and d.supplier_id is null and d.deleted = false
        order by d.sort_no, d.id
        """)
    List<ExecDetailRef> execDetails(Long pid);

    /** 项目数据域行 (settleMonths 可见项目口径; 四组名 JSONB 同 byCode ::text 形态) */
    record ScopeRef(Long pid, String pcode, String pname, String ppm,
            String ppms, String pmembers, String passistants) {

        /** 范围四组名直出 (闸侧判据 ScopeRules.People, 与 byCode 同款) */
        public ScopeRules.People people() {
            return new ScopeRules.People(ppm, ppms, pmembers, passistants);
        }
    }

    /** 全量项目数据域行 (settleMonths 按角色 base 判可见项目集 + code→name 反查; 一次装载) */
    @Select("""
        select id as pid, code as pcode, name as pname, pm as ppm,
        pms::text as ppms, members::text as pmembers, assistants::text as passistants
        from prj_project where deleted = false
        """)
    List<ScopeRef> scopeIndex();

    /** id→code 全量索引 (读侧 proj 反查; 项目量级小, 一次装载) */
    @Select("select id as pid, code as pcode from prj_project where deleted = false")
    List<PrjCodeRef> codeIndex();

    /** 客户结算项目投影 (byCode; customer_stage_ids JSONB ::text + 老单选 customer_stage_id 回落;
     *  startMonth = start_on 的 YYYY-MM 投影 (月份列表最早月); 客户/行业/标签/负责人为业务发生时快照来源;
     *  cname/cshort 为 cus_customer 名称与简称 (仅单表非聚合投影, 禁写) */
    record CustomerProjRef(Long pid, String pcode, String pname, String pcss, Long pcs,
            String startMonth, Long customerId, String cname, String cshort, String industry,
            String tags, String ppm, String ppms, String pbiz, String pbiz1) {
    }

    /** 按项目编号取客户结算所需项目主档 + 客户归属快照来源 (查无返回 null → STL-0005) */
    @Select("""
        select p.id as pid, p.code as pcode, p.name as pname,
        p.customer_stage_ids::text as pcss, p.customer_stage_id as pcs,
        coalesce(to_char(p.start_on, 'YYYY-MM'), '') as startMonth,
        p.customer_id as customerId, c.name as cname,
        coalesce(nullif(c.short_name, ''), c.name) as cshort, c.industry,
        p.tags::text as tags, p.pm as ppm, p.pms::text as ppms,
        p.biz_owner as pbiz1, p.biz_owners::text as pbiz
        from prj_project p
        left join cus_customer c on c.id = p.customer_id and c.deleted = false
        where p.code = #{code} and p.deleted = false limit 1
        """)
    CustomerProjRef customerProjectByCode(String code);

    /** 项目客户侧计价组合行投影 (prj_pricing supplier_id IS NULL; 执行环节取一级明细 stage 回落旧列; 禁写) */
    record CustComboRef(Long cid, String dataType, String unit, String stage, String queue,
            String remark, BigDecimal arPrice) {
    }

    /** 项目客户侧计价组合行 (按一级明细块序/组合行序; 客户结算模板与保存快照单一顺序源) */
    @Select("""
        select r.id as cid, r.data_type, r.unit,
        coalesce(nullif(l.stage, ''), r.stage) as stage,
        r.queue, r.remark, r.ar_price
        from prj_pricing r
        left join prj_pricing_line l on l.id = r.parent_line_id and l.deleted = false
        where r.project_id = #{pid} and r.supplier_id is null and r.deleted = false
        order by coalesce(l.sort_no, r.sort_no, 0), coalesce(l.id, r.id), r.id
        """)
    List<CustComboRef> customerCombos(Long pid);

    /** 客户计价行历史投影 (含软删, 供结算汇总还原来源归属, 不因删改/停用丢失历史来源; 禁写) */
    record CustPricingSourceRef(Long id, Long customerStageId, String dataType, String unit,
            String queue, String remark, Integer sortNo, boolean deleted) {
    }

    @Select("""
        select id, customer_stage_id as customerStageId, data_type as dataType, unit,
        queue, remark, sort_no as sortNo, deleted
        from prj_customer_pricing
        where project_id = #{pid}
        order by sort_no, id
        """)
    List<CustPricingSourceRef> customerPricingSources(Long pid);

    /** 执行计价明细来源映射 (含软删, 供历史结算行按 combination_row_id 反查归属客户计价行; 禁写) */
    record ExecDetailSourceRef(Long cid, Long customerPricingId) {
    }

    @Select("""
        select id as cid, customer_pricing_id as customerPricingId
        from prj_pricing
        where project_id = #{pid} and supplier_id is null
        """)
    List<ExecDetailSourceRef> execDetailSources(Long pid);

    /** 客户环节字典投影 (id/name/stages JSONB ::text; 禁写) */
    record CustStageRef(Long csid, String name, String stages) {
    }

    /** 客户环节字典全量行 (项目 customer_stage_ids 引用的 id 取自本表; 量级小一次装载) */
    @Select("select id as csid, name, stages::text as stages from prj_customer_stage where deleted = false")
    List<CustStageRef> customerStages();

    /** 客户环节字典全量行 (含软删, 供历史来源归属显示名称; 禁写) */
    @Select("select id as csid, name, stages::text as stages from prj_customer_stage")
    List<CustStageRef> customerStagesAll();
}
