package com.jc.oa.hros.approval;

import java.util.List;
import java.util.Set;

/**
 * 通用控件实例形状与文案 (多实例刀; 同域第二 Constants 先例: attendance/payroll 三件套):
 * 实例 id = <type> 首例 (与存量键一致) / <type>#<n> 续例, # 前段 = 类型 (分派单源
 * ApprovalCustomTypeMapping.typeOf)。快照键与绑定三件类型键仍在 ApprovalConstants。
 */
public final class ApprovalCtrlConstants {

    /** 实例 id 序号分隔符 (# 前段 = 类型) */
    public static final String INSTANCE_SEP = "#";
    /** 实例序号上限 (形状闸: 序号 2..99 规范十进制, 防垃圾 id 入库; web 词表不设上限, 超限服务端拒) */
    public static final int INSTANCE_SEQ_MAX = 99;
    /** 恒单实例类型续例保存拒 (金额走列 / 假期类型条件维按键取值) */
    public static final String TEXT_CTRL_SINGLE_INSTANCE = "「%s」控件每张表单只能放一个";

    // ==== 控件化刀1 段 B: 新五件类型键 ====
    /** 字典单选 → sys_dict (props.dictType 绑类型编码, 值存选项文本) */
    public static final String CUSTOM_CONTROL_DICT_PICK = "dictPick";
    /** 附件控件 (值仍落 form.attachments, 不进 ctrls 快照; props.maxFiles 数量上限) */
    public static final String CUSTOM_CONTROL_ATTACH = "attach";
    /** 明细容器 (ext 顶层新键 lines; props.children 子控件配置) */
    public static final String CUSTOM_CONTROL_LINES = "lines";
    /** 项目 → prj_project (业务组件控件, 值 JSON {id,name} 存文本快照) */
    public static final String CUSTOM_CONTROL_PROJECT = "project";
    /** 公司账户 → co_account (业务组件控件, 同 project) */
    public static final String CUSTOM_CONTROL_CO_ACCOUNT = "coAccount";
    /** 基地 → base_info (业务组件控件, 同 project; 单选, 无自动带出/审批后动作) */
    public static final String CUSTOM_CONTROL_BASE = "base";

    /** 控件池 v2 十五件 (通用九 + 段 B 新五 + 基地; 保存值域闸单源, web 词表同集镜像) */
    public static final Set<String> CUSTOM_CONTROL_POOL = Set.of(
            ApprovalConstants.CUSTOM_CONTROL_AMOUNT, ApprovalConstants.CUSTOM_CONTROL_TEXT,
            ApprovalConstants.CUSTOM_CONTROL_TEXTAREA, ApprovalConstants.CUSTOM_CONTROL_NUMBER,
            ApprovalConstants.CUSTOM_CONTROL_DATE, ApprovalConstants.CUSTOM_CONTROL_NOTE,
            ApprovalConstants.CUSTOM_CONTROL_MEMBER, ApprovalConstants.CUSTOM_CONTROL_DEPT,
            ApprovalConstants.CUSTOM_CONTROL_LEAVE_TYPE,
            CUSTOM_CONTROL_DICT_PICK, CUSTOM_CONTROL_ATTACH, CUSTOM_CONTROL_LINES,
            CUSTOM_CONTROL_PROJECT, CUSTOM_CONTROL_CO_ACCOUNT, CUSTOM_CONTROL_BASE);

    /** 恒单实例类型判 (amount 走列 / leaveType 条件维按键 / attach/lines/project/coAccount/base
     *  各自全局唯一位; dictPick 放开多栏 —— 每栏各绑字典类型, 实例键区分) */
    public static boolean singleInstance(String type) {
        return ApprovalConstants.CUSTOM_CONTROL_AMOUNT.equals(type)
                || ApprovalConstants.CUSTOM_CONTROL_LEAVE_TYPE.equals(type)
                || CUSTOM_CONTROL_ATTACH.equals(type)
                || CUSTOM_CONTROL_LINES.equals(type)
                || CUSTOM_CONTROL_PROJECT.equals(type)
                || CUSTOM_CONTROL_CO_ACCOUNT.equals(type)
                || CUSTOM_CONTROL_BASE.equals(type);
    }

    /** 资产选择子件 (刀5 领用明细行): 只进 lines 子件白名单不进顶层控件池; 值 = assetCode
     *  一物一码 (候选 = 台账 live 行按领用型 allowedFrom 收紧, 前端 ApprovalLinesField 同口径);
     *  行键与 asset 域 AssetConstants.FIELD_ASSET 同字面 —— 跨域 import 禁双向依赖, 同值由
     *  集成测试钉 (领用 ext.lines 行键 → 回写 requireAsset)。 */
    public static final String LINES_CHILD_ASSET = "asset";

    /** lines 子控件白名单八件 (通用五值件 + 字典单选 + 附件 + 资产选择; 刀5 领用明细行接) */
    public static final Set<String> LINES_CHILD_POOL = Set.of(
            ApprovalConstants.CUSTOM_CONTROL_TEXT, ApprovalConstants.CUSTOM_CONTROL_TEXTAREA,
            ApprovalConstants.CUSTOM_CONTROL_NUMBER, ApprovalConstants.CUSTOM_CONTROL_AMOUNT,
            ApprovalConstants.CUSTOM_CONTROL_DATE,
            CUSTOM_CONTROL_DICT_PICK, CUSTOM_CONTROL_ATTACH, LINES_CHILD_ASSET);

    /** 明细子件恒单例三件 (只认裸实例键): 金额走明细合计 / 数量是领用行闸的键 / 资产一物一码
     *  回写只认裸键; 其余五件同型可重复 (实例 key 区分) */
    public static final Set<String> LINES_CHILD_SINGLETON = Set.of(
            ApprovalConstants.CUSTOM_CONTROL_AMOUNT, ApprovalConstants.CUSTOM_CONTROL_NUMBER,
            LINES_CHILD_ASSET);

    // ==== 段 B 实体候选读键 (GET /api/approval/{project,coaccount,base}/candidates; 登录即可读,
    //      生成器默认 readRoles=["*"] scope=all —— 表单候选不等于数据权限, 只投影 id+name) ====
    public static final String KEY_PROJECT_CANDIDATES = "approvalProjectCandidates";
    public static final String KEY_CO_ACCOUNT_CANDIDATES = "approvalCoAccountCandidates";
    public static final String KEY_BASE_CANDIDATES = "approvalBaseCandidates";

    // ==== 段 B RefMapper @Param 名 (照 ApprovalConstants.LEAVE_TYPE_CODE 先例收编) ====
    public static final String PARAM_DICT_TYPE = "dictType";
    public static final String PARAM_LABEL = "label";
    public static final String PARAM_CODE = "code";
    public static final String PARAM_ID = "id";

    // ==== 段 B meta 条目新键 (ext.meta 值对象内; name/required/hint/content 仍在 ApprovalConstants) ====
    /** dictPick 绑定的 sys_dict 类型编码 */
    public static final String CTRL_META_KEY_DICT_TYPE = "dictType";
    /** attach 数量上限 */
    public static final String CTRL_META_KEY_MAX_FILES = "maxFiles";
    /** lines 子控件配置数组 */
    public static final String CTRL_META_KEY_CHILDREN = "children";
    /** lines 子控件条目的类型键 */
    public static final String CTRL_META_KEY_CHILD_TYPE = "t";

    // ==== 段 B 默认控件名 (web 词表同值镜像) ====
    public static final String TEXT_CTRL_NAME_DICT_PICK = "字典单选";
    public static final String TEXT_CTRL_NAME_ATTACH = "附件";
    public static final String TEXT_CTRL_NAME_LINES = "明细";
    public static final String TEXT_CTRL_NAME_PROJECT = "项目";
    public static final String TEXT_CTRL_NAME_CO_ACCOUNT = "公司账户";
    public static final String TEXT_CTRL_NAME_BASE = "基地";

    // ==== 段 B 保存口文案 ====
    public static final String TEXT_CTRL_DICT_TYPE_REQUIRED = "字典单选控件须绑定字典类型";
    public static final String TEXT_CTRL_DICT_TYPE_INVALID = "「%s」绑定的字典类型不存在或已停用";
    public static final String TEXT_CTRL_CHILD_EMPTY = "明细控件「%s」须至少配置一个子控件";
    public static final String TEXT_CTRL_CHILD_UNKNOWN = "明细控件「%s」含未知子控件 %s";
    public static final String TEXT_CTRL_CHILD_DUP = "明细控件「%s」的子控件「%s」重复";
    public static final String TEXT_CTRL_CHILD_SINGLETON = "「%s」列仅可配置一列";
    public static final String TEXT_CTRL_CHILD_NAME_OVER = "明细子控件名过长（至多 %s 字）";
    public static final String TEXT_CTRL_AMOUNT_CONFLICT =
            "明细已含金额列时不能再放金额控件（金额以明细合计为准）";
    public static final String TEXT_CTRL_ATTACH_OVER_RANGE = "附件数量上限须为 1~%s";
    public static final String TEXT_REIM_COLUMNS_LOCKED =
            "内置报销模板的明细列已锁定，不可增删或改动（仅可改明细块名称）";

    // ==== 段 B 发起口文案 ====
    public static final String TEXT_CTRL_DICT_VALUE_INVALID = "「%s」选择的选项不在字典中，请重新选择";
    public static final String TEXT_CTRL_ENTITY_SHAPE_INVALID = "「%s」的值无效，请重新选择";
    public static final String TEXT_CTRL_PROJECT_INVALID = "「%s」选择的项目不存在";
    public static final String TEXT_CTRL_CO_ACCOUNT_INVALID = "「%s」选择的公司账户不存在";
    public static final String TEXT_CTRL_BASE_INVALID = "「%s」选择的基地不存在";
    public static final String TEXT_ATTACH_CTRL_REQUIRED = "请上传「%s」";
    public static final String TEXT_ATTACH_CTRL_OVER = "「%s」至多上传 %s 个附件";
    public static final String TEXT_LINES_EMPTY = "「%s」须至少填写一行明细";
    public static final String TEXT_LINES_OVER = "「%s」明细行数超上限 %s";
    public static final String TEXT_LINES_CELL_REQUIRED = "「%s」第 %s 行的「%s」未填写";
    public static final String TEXT_LINES_CELL_OVER = "「%s」第 %s 行的「%s」过长（至多 %s 字）";
    public static final String TEXT_LINES_CELL_NOT_NUMBER = "「%s」第 %s 行的「%s」须填写数字";
    public static final String TEXT_LINES_CELL_DATE_INVALID = "「%s」第 %s 行的「%s」须为合法日期（yyyy-MM-dd）";
    public static final String TEXT_LINES_CELL_DICT_INVALID = "「%s」第 %s 行的「%s」不在字典中，请重新选择";
    public static final String TEXT_LINES_CELL_ATTACH_INVALID = "「%s」第 %s 行含无效附件，请重新上传";

    // ==== 段 B lines 存储键与上限 ====
    /** 单据 ext 顶层明细快照键 (与 ctrls 并列; 未知顶层键仍拒) */
    public static final String FORM_EXT_KEY_LINES = "lines";
    /** 明细快照条目键: k = 明细实例 id / n = 控件名 / cols = 列头快照 [{t,n}] / rows = 行对象
     *  数组 (行子键 = 子控件类型)。n 与 cols 服务端权威 —— 模板改名删列不影响已交单显示 */
    public static final String LINES_SNAPSHOT_KEY_K = "k";
    public static final String LINES_SNAPSHOT_KEY_N = "n";
    public static final String LINES_SNAPSHOT_KEY_COLS = "cols";
    public static final String LINES_SNAPSHOT_KEY_ROWS = "rows";
    /** 明细行数上限 (防御垃圾载荷; 产品口径行数不限, 100 行演示量级封顶) */
    public static final int LINES_MAX_ROWS = 100;
    /** 行对象子键 = 子控件实例 key (首例裸键 / 续例 <type>#n; 实例 key 唯一由保存口 children
     *  闸保证) */
    public static final String CTRL_CHILD_KEY_T = "t";
    /** 实体控件值 JSON 键 (project/coAccount 快照 v = {"id":..,"name":..} 文本快照) */
    public static final String ENTITY_ID_KEY = "id";
    public static final String ENTITY_NAME_KEY = "name";
    /** 行内附件条目键 (形状同整单附件 AttachmentInput, 必填两键 + size 透传) */
    public static final String ATTACH_KEY_NAME = "name";
    public static final String ATTACH_KEY_PATH = "path";
    public static final String ATTACH_KEY_SIZE = "size";
    /** attach props 默认数量上限 / 上限天花板 (天花板同全局 ATTACH_MAX_FILES) */
    public static final int ATTACH_CTRL_MAX_DEFAULT = 5;
    /** 业务实体控件值长度上限 (project/coAccount 值 = JSON 文本快照, 放宽) */
    public static final int CTRL_ENTITY_VALUE_MAX = 300;

    // ==== 刀5 领用明细行 (资产领用改版) ====
    /** 资产领用型码位 (V267 起 preset 行 ext = 单 lines 控件; 与 web ASSET_ISSUE_FORM_TYPE 同值) */
    public static final int ASSET_ISSUE_FORM_TYPE = 40;
    /** 资产子件默认名 (不进顶层控件池, defaultName 查表兜底; web LINES_CHILD_NAMES 同值镜像) */
    public static final String TEXT_CTRL_NAME_ASSET = "资产";
    /** 领用明细行数量闸 (行内 number 子键 ≥1; 数量仅单据记录不拆流转, 一物一码不动) */
    public static final String TEXT_ASSET_QTY_UNDER_ONE = "「%s」第 %s 行的「数量」须不小于 1";

    // ==== 刀2 事件与条件维 ====
    /** 自定义型 form_type 动态发号基线 (服务端 2000 起发号; 回写分发器自定义兜底路由判据) */
    public static final int CUSTOM_FORM_TYPE_BASE = 2000;

    // ==== 内置型组件描述字段键 (审批表单与流程整理 v5 切片 C: 发起必填闸白名单消费;
    //      键 = 单据 ext 键, 与 ApprovalComponentEnum 能力表同值。定义住本件而非
    //      ApprovalConstants —— 后者已到 FileLength 300 行上限; *Constants 同属定义文件本体) ====
    public static final String COMPONENT_FIELD_ORIGIN_FORM_ID = "originFormId";
    /** 归还说明 (与控件类型 note 同字面双身份, 照能力表/归一器既有口径) */
    public static final String COMPONENT_FIELD_NOTE = ApprovalConstants.CUSTOM_CONTROL_NOTE;
    public static final String COMPONENT_FIELD_VENDOR = "vendor";
    public static final String COMPONENT_FIELD_FEE = "fee";

    /** 报销内置型码位 (V247 起 preset=TRUE 的域预设行): 明细列锁定与金额维推导按此码判。
     *  与 reim 域 ReimConstants.REIM_FORM_TYPE 同值 —— 跨域 import 闸禁双向依赖, 同值由
     *  ReimEngineVocabularyTest 钉。 */
    public static final int PRESET_REIM_FORM_TYPE = 2100;
    /** 报销明细「费用类型」列绑定的字典类型 (V252 固化形状; 与迁移同字面量) */
    public static final String REIM_FEE_DICT_TYPE = "expense_type";
    /** 报销明细内置列 (V252 固化形状; 保存口比对用 —— 列序/类型/列名/必填/字典绑定全锁,
     *  只放行明细块自己的名与 hint)。改形状 = 同时改本表与迁移, 两处字面量由
     *  ApprovalCtrlPropsValidator 的用例钉住。 */
    public static final List<PresetChild> PRESET_REIM_LINES = List.of(
            new PresetChild(CUSTOM_CONTROL_DICT_PICK, "费用类型",
                    true, REIM_FEE_DICT_TYPE),
            new PresetChild(ApprovalConstants.CUSTOM_CONTROL_DATE, "发生时间", true, null),
            new PresetChild(ApprovalConstants.CUSTOM_CONTROL_AMOUNT, "费用金额", true, null),
            new PresetChild(ApprovalConstants.CUSTOM_CONTROL_TEXTAREA, "费用说明", false, null),
            new PresetChild(CUSTOM_CONTROL_ATTACH, "", true, null));

    /** 内置明细列期望形状 (t/name/required/dictType; maxFiles 不参与比对 —— 明细列面板
     *  不可见, 上限不可改也无从误改) */
    public record PresetChild(String t, String name, boolean required, String dictType) {
    }

    /** 基地支出申请表内置型码位 (V469 preset=TRUE): 必保留核心快照控件键与分类字典绑定 */
    public static final int PRESET_BASE_EXPENSE_FORM_TYPE = 2140;
    public static final String BASE_EXPENSE_CATEGORY_DICT_TYPE = "base_expense_category";
    public static final Set<String> PRESET_BASE_EXPENSE_CONTROLS = Set.of(
            CUSTOM_CONTROL_BASE, CUSTOM_CONTROL_DICT_PICK, ApprovalConstants.CUSTOM_CONTROL_AMOUNT,
            ApprovalConstants.CUSTOM_CONTROL_DATE, ApprovalConstants.CUSTOM_CONTROL_TEXT,
            ApprovalConstants.CUSTOM_CONTROL_TEXTAREA, "text#2", "text#3", "text#4", "text#5",
            "date#2", CUSTOM_CONTROL_ATTACH);
    public static final String TEXT_BASE_EXPENSE_CONTROLS_LOCKED =
            "内置「基地支出申请表」的核心快照控件不可删改（可调整提示语或审批流程）";

    private ApprovalCtrlConstants() {
    }
}
