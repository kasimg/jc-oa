package com.jc.oa.reim.mapper;

import com.jc.oa.common.permission.ScopeRules;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * prj_project 跨域只读投影 (D-proj 主表, 禁写): code↔id 反查 + 定档时取项目名快照。
 * 不继承 BaseMapper (本域无 prj 实体, 纯 @Select 零 XML); 别名短字母 (坑见 CusCustomerMapper 注释)。
 * 三组 JSONB 名列一律 {@code ::text} —— 驱动直出的是 PGobject, mine 谓词的数组分支不认它,
 * 漏掉 cast 就等于静默把成员/助理关在报销写闸外 (口径见 ScopeRules.People)。
 * (2026-11-06 数据域清欠期②报销纯投影收编, 自 ReimProjectMapper 整体迁出改名。)
 */
@Mapper
public interface ReimProjectRefMapper {

    /** 项目投影行 (byCode, 带名快照; JSONB 列一律 ::text, 口径见类注释) */
    record PrjRef(Long pid, String pcode, String pname, String ppm,
            String ppms, String pmembers, String passistants) {

        /** 范围四组名直出 (闸侧判据 ScopeRules.People, 两处调用共用) */
        public ScopeRules.People people() {
            return new ScopeRules.People(ppm, ppms, pmembers, passistants);
        }
    }

    /** 项目范围行 (byId, 行级范围闸判定用) */
    record ScopeRef(Long pid, String pcode, String ppm,
            String ppms, String pmembers, String passistants) {

        /** 范围四组名直出 (同 PrjRef.people) */
        public ScopeRules.People people() {
            return new ScopeRules.People(ppm, ppms, pmembers, passistants);
        }
    }

    /** id→code+name 索引行 (B8b 读端点 projName 显示格同源投影) */
    record PrjCodeRef(Long pid, String pcode, String pname) {
    }

    /** 按项目编号定位 (launch/定档写侧 + 行级范围闸; 查无返回 null → REIM-0004) */
    @Select("""
        select id as pid, code as pcode, name as pname, pm as ppm,
        pms::text as ppms, members::text as pmembers, assistants::text as passistants
        from prj_project where code = #{code} and deleted = false limit 1
        """)
    PrjRef byCode(String code);

    /** id 定位 (行级范围闸 canTouch: 库内报销行的项目归属判定, 批 4) */
    @Select("""
        select id as pid, code as pcode, pm as ppm,
        pms::text as ppms, members::text as pmembers, assistants::text as passistants
        from prj_project where id = #{id} and deleted = false limit 1
        """)
    ScopeRef byId(Long id);

    /** id→code+name 全量索引 (读侧 proj/projName 反查; 项目量级小, 一次装载) */
    @Select("select id as pid, code as pcode, name as pname from prj_project where deleted = false")
    List<PrjCodeRef> codeIndex();
}
