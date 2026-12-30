package com.jc.oa.flow;

import java.util.List;

/**
 * 流程域共享常量 (权限点 / JSON 键 / 错误文案), 收编自散落字面量 (改进文档⑥, 2026-10-11 刀)。
 */
public final class FlowConstants {

    /** 权限点: 流程定义维护 */
    /** 权限点: 流程申请 */
    /** 权限点: 审批办理 (V14 sys_menu 222 perms; approve/reject/urge 动作闸, FX6 补闸) */

    public static final String NAME = "name";
    public static final String SIZE = "size";
    public static final String TYPE = "type";
    public static final String PATH = "path";
    /** JSONB 附件组键后缀 (nodeId_files / form_files) */
    public static final String FILES_SUFFIX = "_files";
    /** JSONB 空数组串 (写库缺省) */
    public static final String JSONB_EMPTY = "[]";

    /** flow 域域名标识与三读键 (读端点/留痕共用; flowHooks 钩子 bean 清单 AB5) */
    public static final String DOMAIN = "flow";
    public static final String KEY_FLOW_TYPES = "flowTypes";
    public static final String KEY_FLOW_INSTS = "flowInsts";
    public static final String KEY_FLOW_HOOKS = "flowHooks";

    /** typeRow / instRow 桥键 (前端契约词; code 在 NAME 族外补, id 兼 MyBatis @Param 同值) */
    public static final String ID = "id";
    public static final String CODE = "code";
    public static final String DEF_ID = "defId";
    public static final String DESC = "desc";
    public static final String ENABLED = "enabled";
    public static final String ICO = "ico";
    public static final String FIELDS = "fields";
    public static final String NODES = "nodes";
    public static final String VER = "ver";
    public static final String FORM_ID = "formId";
    public static final String DEF_VER = "defVer";
    public static final String FORM_NAME = "formName";
    public static final String BY = "by";
    public static final String BY_NAME = "byName";
    public static final String DEPT = "dept";
    public static final String AT = "at";
    public static final String DATA = "data";
    public static final String FILES = "files";
    public static final String CUR = "cur";
    public static final String STATE = "state";
    public static final String STEPS = "steps";
    public static final String URGES = "urges";
    public static final String NOTE = "note";

    /** steps[] 元素桥键 (审批步骤行) */
    public static final String NODE = "node";
    public static final String OK = "ok";
    public static final String WHO = "who";
    public static final String ACCT = "acct";
    public static final String ROLE = "role";
    public static final String SKIP = "skip";

    /** 节点模式值域 (mode=all 会签) / 指派 kind 值域 (kind=user 指定人) */
    public static final String MODE_ALL = "all";
    public static final String WHO_USER = "user";

    /** 条件操作符值域 (FlowEngine 谓词; 数字族 >/>=/</<= 单字符族同域不入) */
    public static final String OP_IN = "in";

    /** 编号前缀: 定义 FD- / 实例 FA- (uk 冲突重试族共用) */
    public static final String DEF_CODE_PREFIX = "FD-";
    public static final String INST_CODE_PREFIX = "FA-";

    /** 流程节点词与角色 (发起/撤回留痕 + Steps 角色现算; TYPE 附件与 req 判定共用) */
    public static final String NODE_LAUNCH = "发起";
    public static final String NODE_WITHDRAW = "撤回";
    public static final String TYPE_ATTACHMENT = "附件";
    public static final String ROLE_EMPLOYEE = "员工";

    /** 技术告警与催办标题前缀 */

    /** 条件算子值域 (FlowEngine where 求值) 与载体空数组/路径/目标词 */
    public static final String SEP_COMMA = ",";
    public static final String OPER_EQ = "=";
    public static final String OPER_GT = ">";
    public static final String OPER_GE = ">=";
    public static final String OPER_LT = "<";
    public static final String OPER_LE = "<=";
    public static final String TARGET_ROLE = "role";
    public static final String TARGET_USER = "user";
    public static final String TARGET_LEADER = "leader";
    public static final String JSON_EMPTY = "[]";

    /** 指派 kind 非 role/leader 的显示名 (nodeRole 直译, 前端 flows.ts 同款) */
    public static final String ROLE_LEADER_LABEL = "发起人部门负责人";
    public static final String ROLE_ASSIGNEE_LABEL = "指定人";
    public static final String SEP_DASH = "-";
    public static final String FMT_INST_SEQ = "%08d";

    /** 业务钩子 (HK1): flow_def.hooks 条目键与事件值域 (事件集只两枚, 节点级/sla/notify 挂账不做) */

    /** 演示钩子 LoggingFlowHook 日志模板 (HK3 实测演示用) */
    /** 演示钩子 LoggingFlowHook 的 flowHooks 说明 (AB5, web mock 轨 seed 同文案互指) */

    /** 表单业务分类值域 (AB5, V50 flow_form.cat): 新建必选七值, 双端同值 (web data/flows.ts FORM_CATS 注释互指);
     *  存量 NULL 不回填, 读侧归 {@link #FORM_CAT_OTHER} */
    public static final List<String> FORM_CATS = List.of("固定资产", "行政后勤", "人事考勤",
            "采购用章", "财务结算", "研发管理", "其他");
    /** 存量表单 cat=NULL 读侧归一值 */
    public static final String FORM_CAT_OTHER = "其他";

    /** 资产五张申请单 code (AB6 四单 V52 真轨 seed + 归还单 V70; mock 轨 web flows.seed.ts 同 code
     *  字面量对称): 钩子机制首批真实消费者 —— def.hooks 预配 asset 域钩子 bean, 批完落台账流转。
     *  双端注释互指: web data/assets.ts FLOW_CODE_ASSET_* 同值 (维修单 AB2 先留的常量即此值) */
    /** 归还单 (固定资产刀2, V70): 守卫=在用可还 (含租借在外), 批完资产回「闲置」 */

    private FlowConstants() {
    }
}
