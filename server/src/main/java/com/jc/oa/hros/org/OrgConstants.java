package com.jc.oa.hros.org;

import java.util.Set;

/**
 * 组织架构域常量 (读键 / 写权限点 / 域内文案), 收编散落字面量 (红线 C21)。
 * 读键名 = permission-policy.json readAcl 键 (生成器扫 @PolicyKey 单源), 改键 = 改前端契约。
 */
public final class OrgConstants {

    // ==== 读键 (GET /api/org/* 响应壳 @PolicyKey 引用) ====
    public static final String KEY_DEPARTMENTS = "orgDepartments";
    public static final String KEY_ORG_CHART = "orgChart";
    public static final String KEY_JOB_CATEGORIES = "orgJobCategories";
    public static final String KEY_POSITIONS = "orgPositions";
    public static final String KEY_POSITION_OPTIONS = "orgPositionOptions";
    public static final String KEY_JOB_LEVELS = "orgJobLevels";
    public static final String KEY_JOB_CHANNELS = "orgJobChannels";
    public static final String KEY_JOB_POSITIONS = "orgJobPositions";
    public static final String KEY_EMPLOYEE_LABELS = "orgEmployeeLabels";
    public static final String KEY_WORK_AREAS = "orgWorkAreas";
    public static final String KEY_WORK_PLACES = "orgWorkPlaces";
    public static final String KEY_ORG_TYPES = "orgOrgTypes";
    public static final String KEY_ORG_SWITCH = "orgSwitch";
    public static final String KEY_ORG_SCOPE = "orgScope";

    // ==== 写权限点 (@RequiresPoint 引用; 一期仅 admin 基线持有, PointGate admin 恒通) ====
    public static final String DEPARTMENT_EDIT_POINT = "org.department.edit";
    public static final String CATEGORY_EDIT_POINT = "org.category.edit";
    public static final String POSITION_EDIT_POINT = "org.position.edit";
    /** 权限点: 岗位对应角色维护 (刀2 联动 2026-11-01) —— 载体树点 act:org.position.role (V191,
     *  挂 page:hrorg 下) 的 can 形; 与 SysadminConstants.POST_ROLE_POINT 同词 (门面留痕单源),
     *  仅管理员+总经办持有, 岗位编辑权 (POSITION_EDIT_POINT) 不含本动作 */
    public static final String POSITION_ROLE_POINT = "org.position.role";
    public static final String JOB_LEVEL_EDIT_POINT = "org.level.edit";
    public static final String JOB_SYSTEM_EDIT_POINT = "org.jobsystem.edit";
    public static final String EMPLOYEE_LABEL_EDIT_POINT = "org.empTags.edit";
    public static final String WORKPLACE_EDIT_POINT = "org.workplace.edit";

    // ==== 架构图口径 (原站 §7.10; 根 id 为字符串 "0", 类型 1=公司/2=部门/4=管理机构) ====
    public static final long COMPANY_SINGLETON_ID = 1L;
    public static final String COMPANY_ROOT_ID = "0";
    public static final String COMPANY_DEFAULT_NAME = "公司";
    public static final int CHART_TYPE_COMPANY = 1;
    public static final int CHART_TYPE_DEPARTMENT = 2;
    public static final int CHART_TYPE_AGENCY = 4;

    /** 管理机构创建缺省排序 (原站 create 未传 sort, §7.10) */
    public static final int AGENCY_DEFAULT_SORT = 0;

    /** 管理机构名称长度带 (沿用组织名称列宽 100) */
    public static final int AGENCY_NAME_MAX_LEN = 100;

    // ==== 租户开关 (V135 hros_org_switch; 原站 7 键只读, 键名照样本 snake_case) ====
    public static final String SWITCH_USED_CONTRACT_COMPANY = "used_contract_company";
    public static final String SWITCH_USED_EMP_NO = "used_emp_no";
    public static final String SWITCH_USED_JOB_GROUP = "used_job_group";
    public static final String SWITCH_USED_JOB_LEVEL = "used_job_level";
    public static final String SWITCH_USED_WORK_CITY = "used_work_city";
    public static final String SWITCH_USED_WORK_PLACE = "used_work_place";
    public static final String SWITCH_USED_WORK_TYPE = "used_work_type";

    /** 在职状态 (试用/正式/待离职 = 1/2/3, 另 -1 待入职/4 已离职; 与人事域口径一致) */
    public static final Set<Integer> ACTIVE_WORK_STATUSES = Set.of(1, 2, 3);

    /** 缺省排序值 (新增未传 sort 时落此, 同值再按 id 升序稳定) */
    public static final int DEFAULT_SORT = 0;

    /** 职级通道新建默认排序 (原站行 sort=99 尾置, §7.5) */
    public static final int JOB_CHANNEL_DEFAULT_SORT = 99;

    /** 旧「序列名」兜底建通道的排序 (排在显式新建通道之前, 存量迁移行同档 90) */
    public static final int JOB_CHANNEL_LEGACY_SORT = 90;

    /** 职等值域 (原站 grade 1..100, grade/list 恒回该区间, §7.5) */
    public static final int JOB_GRADE_MIN = 1;
    public static final int JOB_GRADE_MAX = 100;

    /** 按职等批量建级命名模板 (原站 bulk_add 自动「分组名-职等」, 无分组按通道名, §7.5) */
    public static final String JOB_LEVEL_BULK_NAME = "%s-%d";

    /** 职级下拉展示名 (原站 tree 行 select_name = 「通道/职级」) */
    public static final String JOB_LEVEL_SELECT_NAME = "%s/%s";

    /** 模板库: 原站三枚举只采到 solo 套载荷 (管理通道 6 级), 其余 id 明拒 (裁量见写服务注释) */
    public static final String JOB_LEVEL_TEMPLATE_SOLO = "default_solo_template";
    public static final String JOB_LEVEL_TEMPLATE_CHANNEL = "管理通道";
    public static final String[] JOB_LEVEL_TEMPLATE_SOLO_NAMES = {
        "助理", "专员", "主管", "经理", "总监", "总经理"
    };

    /** 职等开关只读观测口头 (原站 grade/status GET 只读, 写口不可观测, §7.5) */
    public static final String JOB_GRADE_STATUS_MSG = "职等维度已启用（沙箱只读观测口）";

    /** 职务 sort_text 定宽 (原站 sort_text 形如 "000", §7.4) */
    public static final int JOB_POSITION_SORT_WIDTH = 3;

    /** 工作区域层级上限 (原站实测 3 级, 第 4 级拦 10208, §7.7) */
    public static final int WORK_AREA_MAX_LEVEL = 3;

    /** 工作区域树空态虚拟根 (原站回 id=unknown_group / name=未分类, 虚拟节点不入库) */
    public static final String WORK_AREA_UNKNOWN_ID = "unknown_group";
    public static final String WORK_AREA_UNKNOWN_NAME = "未分类";

    /** 工作区域树 sort_text 定宽 (原站行形如 "000") */
    public static final int WORK_AREA_SORT_WIDTH = 3;

    /** 工作区域留痕动作类型 (原站 action_type 值型不可观测, 沙箱自定口径) */
    public static final String WORK_AREA_ACTION_CREATE = "create";
    public static final String WORK_AREA_ACTION_RENAME = "rename";

    /** 分页缺省 (岗位分页列表用) */
    public static final long PAGE_DEFAULT_SIZE = 20;

    /** mapper @Param / 条件参数名 (#{} 引用同名) */
    public static final String DEPARTMENT_ID = "departmentId";

    /** 组织名称禁含的分隔符 (原站实测: 含「/」拦, §7.1 30028 同款) */
    public static final String NAME_FORBIDDEN_CHAR = "/";

    /** 建节点缺省组织类型键 = 部门 (hros_org_type.type_key=2, is_default) */
    public static final int ORG_TYPE_DEPARTMENT = 2;

    /**
     * 数据域边界类型集 (hros_org_type: 分支机构5/子公司6/分公司7) —— 边界节点子树即分公司
     * 数据域 (permission-governance §12.3); 不变式 = 边界节点的祖先链不得再有边界节点
     * (写口守卫 ORG-1105), 保证各边界子树互不重叠、数据域手动清单并集无歧义。
     */
    public static final Set<Integer> BOUNDARY_CATEGORIES = Set.of(5, 6, 7);

    /** 组织名称长度带 (原站 basicForm 校验: 2~100 字, §2.1) */
    public static final int DEPT_NAME_MIN_LEN = 2;
    public static final int DEPT_NAME_MAX_LEN = 100;

    /** 组织简称长度带 (原站 basicForm 校验: 2~15 字, §2.1) */
    public static final int DEPT_SHORT_MIN_LEN = 2;
    public static final int DEPT_SHORT_MAX_LEN = 15;

    /** 全路径分隔符 (原站 full_name 斜杠全路径, §7.1) */
    public static final String FULL_NAME_SEPARATOR = "/";

    /** 导出下载的查询参数名 (相对路径; 形状校验在 OrgExcelFileStore) */
    public static final String EXCEL_PATH_PARAM = "path";

    // ==== 变更留痕文案模板 (原站 history/list content = 中文一句, 操作人姓名写时落定) ====
    public static final String HISTORY_CREATE = "%s创建了组织「%s」";
    public static final String HISTORY_RENAME = "%s将组织名称「%s」修改为「%s」";
    public static final String HISTORY_TYPE = "%s修改了组织类型，从%s变更为%s";
    public static final String HISTORY_OPEN_DATE = "%s修改了组织启用日期，从%s变更为%s";
    public static final String HISTORY_CLOSE = "%s停用了组织「%s」，停用日期：%s";
    public static final String HISTORY_OPEN = "%s启用了组织「%s」，启用日期：%s";
    public static final String HISTORY_LEADER = "%s将组织负责人由「%s」变更为「%s」";
    public static final String HISTORY_BRANCH_LEADER = "%s将分管领导由「%s」变更为「%s」";

    // ==== 工作区域留痕文案 (§7.7 history 行同职务形态: content 中文一句) ====
    public static final String HISTORY_WORK_AREA_CREATE = "%s创建了工作区域「%s」";
    public static final String HISTORY_WORK_AREA_RENAME = "%s将工作区域名称「%s」修改为「%s」";

    // ==== 岗位留痕文案 (§7.3 history/list 原句: 「kasim创建了岗位探测岗位开发」) ====
    public static final String HISTORY_POSITION_CREATE = "%s创建了岗位%s";
    public static final String HISTORY_POSITION_RENAME = "%s将岗位名称「%s」修改为「%s」";
    public static final String HISTORY_POSITION_DISABLE = "%s停用了岗位%s";
    public static final String HISTORY_POSITION_ENABLE = "%s启用了岗位%s";
    public static final String HISTORY_POSITION_MERGE = "%s将岗位「%s」并入「%s」";
    public static final String HISTORY_POSITION_RELATION = "%s修改了岗位汇报关系";
    public static final String HISTORY_POSITION_LEVEL_RANGE = "%s修改了岗位职级范围";
    /** 对应角色留痕 (刀2): 设值/改值走「X → Y」, 清空走「X → 无」 */
    public static final String HISTORY_POSITION_ROLE_SET = "%s将岗位对应角色「%s」修改为「%s」";
    public static final String HISTORY_POSITION_ROLE_CLEAR = "%s清空了岗位对应角色（原「%s」）";
    /** 清空态回显词 (岗位 history 与视图一致) */
    public static final String POSITION_ROLE_NONE = "无";

    /** 岗位 sort_text 原站形态 ("9999"+8 位建档序号, 如 999900000004) */
    public static final String POSITION_SORT_TEXT = "9999%08d";
    public static final String POSITION_SORT_TEXT_DEFAULT = "999900000000";

    /** 岗位类别空值时原站 fullname 回「未分类」 */
    public static final String POSITION_GROUP_UNCATEGORIZED = "未分类";

    /** 汇报关系文本快照分隔符 (原站展示多值以逗号相连, relation/info 实测) */
    public static final String RELATION_NAME_SEPARATOR = ",";

    // ==== 岗位类别树 (§7.3 job_title_group/tree: 节点 {title,desc,sup_id,level,sort,sort_text,children}) ====
    /** 类别 sort_text 原站形态 (同岗位: "9999"+8 位建档序号, 默认 999900000000) */
    public static final String JOB_CATEGORY_SORT_TEXT = "9999%08d";
    public static final String JOB_CATEGORY_SORT_TEXT_DEFAULT = "999900000000";

    /** 类别名称长度上限 (原站 add 必填仅 title, 长度带未观测; 沙箱沿用 DTO 100) */
    public static final int JOB_CATEGORY_TITLE_MAX_LEN = 100;

    /** 一键生成 partial 校验文案 (原站 error.errmsg; 沙箱给中文校验句, 不抄原站 traceback) */
    public static final String JOB_CATEGORY_TITLE_REQUIRED = "类别名称为必填";
    public static final String JOB_CATEGORY_TITLE_TOO_LONG = "类别名称过长";

    private OrgConstants() {
    }
}
