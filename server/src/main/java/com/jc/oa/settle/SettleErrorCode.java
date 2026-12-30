package com.jc.oa.settle;

import com.jc.oa.common.web.ErrorCode;
import java.util.Map;

/**
 * 结算域错误码 (STL-0001~0031), 语义照契约 §2 逐字 (0009 起为契约外后续增补)。
 * 业务失败一律 HTTP 200 + envelope code, 不用 4xx 表达。
 */
public enum SettleErrorCode implements ErrorCode {

    /** STL-0001 结算单/申请不存在 (两族单据共用对象不存在语义, 契约逐字) */
    NOT_FOUND("STL-0001", "结算单/申请不存在"),

    /** STL-0002 当前状态不允许该操作 (pass 非链上态 / 重复驳回 / bill 状态闸) */
    BAD_STATE("STL-0002", "当前状态不允许该操作"),

    /** STL-0003 驳回意见为必填 */
    REJECT_NOTE_REQUIRED("STL-0003", "驳回意见为必填"),

    /** STL-0004 打款月份不得早于结算周期 */
    PAY_MONTH_EARLIER("STL-0004", "打款月份不得早于结算周期"),

    /** STL-0005 表单校验失败 (项目/供应商/周期/打款公司必填, 账户/许可查重/who 非本人联系人等) */
    FORM_INVALID("STL-0005", "表单校验失败"),

    /** STL-0006 材料必须盖章件与发票各至少一份 (bill-upload 门户真实 files 校验) */
    FILES_INCOMPLETE("STL-0006", "材料必须盖章件与发票各至少一份"),

    /** STL-0007 商务审批节点行级资格不足 (/L2: 非该项目商务负责人 / 项目没有商务负责人) */


    /** STL-0008 失败原因/处理动作为必填 (/bill-repay, 前端 checkRepay 同判据) */
    REPAY_NOTE_REQUIRED("STL-0008", "请写明失败原因或处理动作，便于对账追溯"),

    /** STL-0009 发号域不认识 (SettleNextCodeContributor 自版发号) */
    CODE_DOMAIN_BAD("STL-0009", "未知发号域: {}"),

    /** STL-0010 该发号域需要结算周期 (YYYY-MM) */
    PERIOD_REQUIRED("STL-0010", "发号域 {} 需要 period (YYYY-MM)"),

    /** STL-0011 明细系数越界 (0~100 整数; 带明细类型) */
    COEF_RANGE("STL-0011", "「{}」的系数要在 0~100 之间"),

    /** STL-0012 没有可生成结算单的已结算申请 */
    NOTHING_TO_GENERATE("STL-0012", "这家公司没有可生成结算单的已结算申请"),

    /** STL-0013 商务审批无负责人 (项目缺商务负责人) */
    BIZ_APPROVE_NOBODY("STL-0013", "这个项目还没有商务负责人 —— 先去项目详情补一位再审批"),

    /** STL-0014 商务审批人不在名单 (带会话名与名单) */
    BIZ_APPROVE_NOT_OWNER("STL-0014", "商务审批只能由该项目的商务负责人操作（{} 不在名单里：{}）"),

    /** STL-0015 在用首张结算单并发撞号 (V34 uk_settle_bill_first 供应商×打款公司×付款月, 已退回豁免) */
    BILL_DUP("STL-0015", "该供应商该打款月的在用结算单已存在，请刷新后重试"),

    /** STL-0016 申请已被其它结算单占用 (uk_settle_bill_apply_apply 一申请只并一单, 并发窗口) */
    APPLY_TAKEN("STL-0016", "所选结算申请已并入其它结算单，请刷新后重试"),

    /** STL-0017 结算申请编号并发撞号 (nextApplyCode 判重与落库间的窗口撞 uk_settle_apply_code) */
    APPLY_CODE_DUP("STL-0017", "结算申请编号生成冲突，请重试"),

    /** STL-0018 催办编号并发撞号 (uk_settle_urge_log_code, V31) */
    URGE_CODE_DUP("STL-0018", "催办编号生成冲突，请重试"),

    /** STL-0019 结算审批节点身份不符 (D2 一格一身份: 节点对应归属/角色点之外的会话不得推进;
     *  admin 基线豁免但留痕记实; 带节点名) */
    NODE_IDENTITY("STL-0019", "「{}」节点须由该节点对应身份操作"),

    /** STL-0020 项目未配置计价 (create 数据完整性闸, 一视同仁无 admin 基线豁免; 自身行 =
     *  prj_pricing 里 supplier_id IS NULL 的行, 判据通道照 SettleBizApproveGate 先例) */
    PRICING_NOT_CONFIGURED("STL-0020", "项目尚未配置计价，请先到项目详情 → 编辑 → 计价配置 补录，再进行本操作"),

    /** STL-0021 供应商档案非启用 (create 状态闸: 仅启用可发起结算, 草稿一体; {} = 档案名 /
     * 状态中文照 SupplierMapping 中文映射; 待完善 (2)/停用 (1) 都拒) */
    SUP_NOT_ENABLED("STL-0021", "供应商「{}」{}，需完善信息并通过确认后再发起结算"),

    /** STL-0022 供应商材料已过期 (create 材料闸, 必填与展示统一 B3 定案 5: 判定单源
     *  SupplierMapping.materialExpired 与前端 materialRows 同口径, {} = 档案名; 只拦 create,
     *  在途单不拦 —— 历史事实不卡死) */
    SUP_MATERIAL_EXPIRED("STL-0022", "供应商「{}」材料已过期，更新材料后再发起结算"),

    /** STL-0023 明细数量为负 (带明细类型; 数量空 = 未填落 0 既有语义放行, 只拦负数) */
    LINE_QTY_NEGATIVE("STL-0023", "「{}」的结算数量不能小于 0"),

    /** STL-0024 提交时没有一行数量大于 0 (草稿放行; 文案与 web ProjSettleInitModal check 逐字同源) */
    LINE_QTY_ALL_ZERO("STL-0024", "至少有一行结算数量要大于 0"),

    /** STL-0025 明细计价组合不在该供应商的项目计价里 (create 组合闸, 草稿一体; {} = 明细类型。
     *  一闸两用: 组合 ⊆ 该供应商在该项目计价条目, 供应商未绑定项目 = 组合集为空必拒;
     *  对齐 web 明细只从 settleCombos 展开的 BR-STL-9 口径, 只拦 create 在途不拦 —— 历史事实不卡死) */
    LINE_COMBO_NOT_IN_PRICING("STL-0025", "「{}」的计价组合不在该供应商的项目计价里"),

    /** STL-0026 发起闸: 项目没有可用的商务负责人 (create/draft-submit/resubmit 三口, 草稿一体。
     *  判据 = 名单∩启用账号为空 ({@link SettleBizApproveGate#resolvableOwnerIds}): V178 库闸已保
     *  名单非空, 真哑单形状是名单里的人全停用/失效 —— 单发出来商务格无人能批 (STL-0013 只救审批侧)
     *  且发起时点通知全静默, 没人知道有单。无效业务数据源头拒, 拍板 2026-10-29 不做下游告警) */
    BIZ_OWNER_REQUIRED("STL-0026", "这个项目还没有可用的商务负责人 —— 先去项目详情补一位再发起结算"),

    /** STL-0027 成单资格闸: 供应商账号只能给自己生成结算单 (/bill-generate 的 req.sup ≠ 会话
     *  供应商身份, 2026-11-07 从严刀; admin 无 sid 不设此闸, 修数通路不变) */
    SUP_SELF_ONLY("STL-0027", "结算单只能为本供应商生成（当前登录身份与请求的供应商不一致）"),

    /** STL-0028 催办渠道只认站内消息 (/urge-pm; {} = 收到的渠道名): 企业微信/邮件通知 2026-11-07 拍板不做,
     *  原弹窗两项选了也什么都没发 (本端点只落留痕), 选项已摘, 旧页面或直调带来的其它渠道值从严拒 */
    URGE_CHANNEL_UNSUPPORTED("STL-0028", "催办只走站内消息，不支持「{}」"),

    /** STL-0029 催办对象当月没有未完成申请 (/urge-pm; {} = 项目负责人, 结算周期): 没东西可催,
     *  否则消息会写成「还有 0 张未完成」—— 预览与实发同拒, 不落留痕不发消息 */
    URGE_NOTHING_UNDONE("STL-0029", "{} 在 {} 没有未完成的结算申请，不用催办"),

    /** STL-0030 催办消息发不出去 (/urge-pm; {} = 原因: 找不到被催人的可用账号 / 消息模板或发送路由未配置):
     *  催办即发站内消息 (2026-11-07), 投递不到任何人就整单拒绝, 不落「已催」的假留痕 */
    URGE_UNDELIVERABLE("STL-0030", "催办消息发不出去：{}"),

    /** STL-0031 催办预览已过期 (/urge-pm 带 expectTitle/expectBody 对账不符): 弹窗展示后数据或模板有变,
     *  本次组装结果与操作人看过的不同 —— 拒发不留痕, 前端重取预览让人再确认 (发出去的必是看过的) */
    URGE_PREVIEW_STALE("STL-0031", "催办消息内容刚刚有变化，请确认新的预览后再发送"),

    /** STL-0032 上传归属闸 (2026-11-07 从严刀): 供应商会话只能为本供应商上传结算材料 (/bill-upload
     *  的单据归属 ≠ 会话供应商身份, 或供应商角色 sid 解析不出 = 身份链断; 与成单资格闸 STL-0027 同判据
     *  RoleView.supplierSession, 内部角色不设此闸); 拒在状态闸之前 —— 别家单子什么状态一律同码同文,
     *  不泄露材料齐套进度; 0029~0031 已被催办批占用, 本码续号查重后取 0032 */
    SUP_SELF_UPLOAD("STL-0032", "只能为本供应商上传结算材料（当前登录身份与该结算单的供应商不一致）"),

    /** STL-0033 批内同一供应商重复发起 (/create-batch): 一批里每家只能一条明细, 否则同一供应商同期
     *  开两张单对账打架; 前端下拉已滤掉其他条目已选的供应商, 本码兜直调 (文案与 web
     *  ProjSettleInitModal check 同源) */
    BATCH_SUP_DUP("STL-0033", "同一供应商在一批里只能有一条明细，请合并或删除重复项"),

    /** STL-0034 成单前置：供应商档案无可用框架协议 */
    AGREEMENT_REQUIRED("STL-0034", "请先在供应商档案维护框架协议号与签署日期，再发起结算单"),
    /** STL-0079 待生成分组与所选框架协议不匹配 */
    AGREEMENT_SELECTION_INVALID("STL-0079", "请刷新待发起结算单，为每张单选择本供应商可用的框架协议"),

    /** STL-0036 打款公司未在字典登记 (create/bill-generate 落 payer_id 用; 字典 payer 行是打款公司唯一
     *  维护入口, 短名查 settle_payer 与字典都无即拒 —— 无任何默认兜底,
     *  否则字典里新加的公司会被静默记成别家; {} = 提交的短名) */
    PAYER_NOT_REGISTERED("STL-0036", "打款公司「{}」不在字典里，先到系统管理 → 字典管理 → 打款公司 添加"),

    /** STL-0035 结算单 Word 模板缺失/损坏 (classpath resources/templates/settle/settle-bill.docx) */
    DOC_TEMPLATE_BAD("STL-0035", "结算单模板加载失败，请联系管理员"),

/** STL-0038 结算页签不合法 (mySettleApplies 缺 tab 或值域外; 数据域页签权限 2026-12-17;
     *  号 0036 被先合入的打款公司未登记占用, 撞号归号改 0038) */
    TAB_INVALID("STL-0038", "结算页签不合法"),

    /** STL-0037 无权查看该页签 (未持对应 act 点; all 签需 act:settle.record.all) */
    TAB_FORBIDDEN("STL-0037", "无权查看该页签"),

    /** STL-0039 成单前置: 收款账户发起时必选且须属本供应商 (/bill-generate; 无账户或账号字面
     *  对不上关系行首条/载体备用账户均拒; 账户唯一维护口 = 供应商档案「我的资料」; 号 0039 避开
     *  main 先合的 0036~0038) */
    ACCT_REQUIRED("STL-0039", "请先在「我的资料」维护收款账户，发起结算单时选择本供应商的收款账户"),

    /** STL-0040 分次付款登记: 本笔金额超出待付 (/bill-pay-register; {} = 当前待付额,
     *  待付 = amount - paid_amount; 前端 checkPayRegister 同判据禁提交) */
    PAY_EXCEEDS_UNPAID("STL-0040", "本笔付款金额超出待付金额 —— 当前待付 {} 元，请核对后再登记"),

    /** STL-0041 客户结算业务闸: 项目商务负责人 (biz_owners)、获项目显式授权的财务及管理员可查看/维护 */
    CUSTOMER_BIZ_ONLY("STL-0041", "仅该项目商务负责人或获授权的财务人员可查看或维护客户结算"),

    /** STL-0042 客户结算月份不得晚于当月 */
    CUSTOMER_MONTH_FUTURE("STL-0042", "客户结算月份不能晚于当月"),

    /** STL-0050 正式提交时正数量明细未填写执行结算单价 (零元是明确价格, 未填价须先填写) */
    LINE_PRICE_REQUIRED("STL-0050", "「{}」有结算数量但未填写执行结算单价，请填写单价后再提交"),

    /** STL-0051 客户结算提交行标识无法识别或重复 */
    CUSTOMER_LINE_INVALID("STL-0051", "客户结算明细行无法识别或重复"),

    /** STL-0052 财务审批通过时结算单缺少有效收款账户 (与 Web checkBillApprove 同口径) */
    APPROVE_ACCT_REQUIRED("STL-0052", "这张单没有绑定收款账户 —— 请退回，让供应商重新发起并选择账户"),

    /** STL-0043 入链闸: 供应商没有启用的门户账号 (提交态发起/草稿提交/修改重提; {} = 供应商名) */
    ENTRY_SUP_NO_ACCOUNT("STL-0043", "供应商「{}」还没有系统账号（门户账号） —— 结算确认、上传盖章件与发票都要他本人操作"),

    /** STL-0044 入链闸: 金额合计不大于 0 (纯扣罚付不出结算单) */
    ENTRY_AMOUNT_NOT_POSITIVE("STL-0044", "金额合计必须大于 0 —— 扣罚大于结算金额时请线下冲抵或并入下期"),

    /** STL-0045 已结算后驳回前置闸: 批内申请挂在在用结算单上 */
    SETTLED_APPLY_BOUND("STL-0045", "这批申请已挂在结算单上，请先作废结算单再驳回"),

    /** STL-0046 成单存量坏行: 已结算申请金额合计不大于 0 ({} = 申请单号) */
    GEN_BAD_AMOUNT("STL-0046", "结算申请 {} 金额合计不大于 0，无法成单，请先驳回该申请"),

    /** STL-0047 作废闸: 已登记过付款 (净已付非零) 的结算单不能作废 */
    VOID_PAID("STL-0047", "已登记过付款的结算单不能作废"),

    /** STL-0048 批量发起: 一批只能同一个项目 */
    BATCH_CROSS_PROJECT("STL-0048", "一批只能发起同一个项目的结算申请"),

    /** STL-0049 红冲: 冲正原因必填 */
    REVERSE_NOTE_REQUIRED("STL-0049", "请写明冲正原因，便于对账追溯"),

    /** STL-0063 项目×归属月已有有效记录: 不再新建独立记录, 请更正原记录 (原 STL-0052 撞号归号) */
    CUSTOMER_MONTH_OCCUPIED("STL-0063", "该项目该归属月已有客户结算记录（记录 #{}，归属月 {}），请更正原记录"),

    /** STL-0054 更正客户结算金额/日期/归属月必须填写原因 */
    CUSTOMER_CORRECT_REASON("STL-0054", "更正金额、日期或归属月必须填写原因"),

    /** STL-0055 客户结算记录不存在或不属于该项目 */
    CUSTOMER_PERIOD_NOT_FOUND("STL-0055", "客户结算记录不存在或不属于该项目"),

    /** STL-0056 客户结算起止日期无效 (创建必填/格式非法/结束早于开始) */
    CUSTOMER_PERIOD_DATE_INVALID("STL-0056", "客户结算起止日期无效：需填写完整开始与结束日期，且结束日期不能早于开始日期"),

    /** STL-0057 客户结算周期值域/自定义区间非法 */
    CUSTOMER_CYCLE_INVALID("STL-0057", "客户结算周期无效：{}"),

    /** STL-0058 同项目同归属月并发撞唯一索引 (DupKeyGuard 翻译; 预检占用走 STL-0063) */
    CUSTOMER_MONTH_DUP_RACE("STL-0058", "该项目该归属月已有客户结算记录，请刷新后更正原记录"),

    /** STL-0059 客户结算录入方式不合法 (仅支持按明细 detail 或含税总额 gross) */
    CUSTOMER_MODE_INVALID("STL-0059", "客户结算录入方式仅支持按明细或含税总额"),

    /** STL-0060 含税总额缺失/非数字/为负 (含税总额模式必填非负金额) */
    CUSTOMER_GROSS_TOTAL_INVALID("STL-0060", "含税总额须填写大于等于 0 的金额"),

    /** STL-0061 草稿直提或原样重提时, 对应执行计价明细的数据类型或计价单位已变更 (ADR 0011) */
    ENTRY_LINE_SNAPSHOT_STALE("STL-0061", "项目计价明细的数据类型、计价单位或计价条件已变更（{}），请进入编辑表单核对最新配置后再提交"),

    /** STL-0062 客户结算明细模式最终合计小于 0 (零元合法, 负数拒) */
    CUSTOMER_FINAL_NEGATIVE("STL-0062", "客户结算最终合计不能小于 0"),

    /** STL-0064 明细执行结算单价为负 */
    LINE_PRICE_NEGATIVE("STL-0064", "「{}」的执行结算单价不能小于 0"),

    /** STL-0065 明细手填结算金额为负 */
    LINE_AMOUNT_NEGATIVE("STL-0065", "「{}」的结算金额不能小于 0"),

    /** STL-0066 已结算申请不能直接删除 (须先走已结算后驳回) */
    DELETE_SETTLED("STL-0066", "已结算的结算申请不能直接删除，请先由财务执行已结算后驳回退回后再删除"),

    /** STL-0067 已挂在用结算单的申请不能删除 (须先作废结算单) */
    DELETE_APPLY_BOUND("STL-0067", "该结算申请已挂在用结算单上，请先作废结算单后再删除"),

    /** STL-0068 结算单单号并发撞号 (uk_settle_bill_code, 补单并发窗口) */
    BILL_CODE_DUP("STL-0068", "结算单编号生成冲突，请刷新后重试"),

    /** STL-0069 结算申请批次号登记撞号 (uk_settle_apply_batch_code) */
    BATCH_CODE_DUP("STL-0069", "结算申请批次号生成冲突，请重试"),

    /** STL-0070 客户有在途删除申请: 锁定客户结算周期与客户结算编辑 (V327 主数据删除; 0063 归 CUSTOMER_MONTH_OCCUPIED) */
    CUSTOMER_DELETE_PENDING("STL-0070", "该客户有在途删除申请，暂不可编辑客户结算周期"),

    /** STL-0071 客户结算记录版本冲突 (并发更正/静默覆盖拦截) */
    CUSTOMER_VERSION_CONFLICT("STL-0071", "客户结算记录已被修改，请刷新后重试"),

    /** STL-0072 项目有在途删除申请: 禁止新录或修改客户结算 */
    PROJECT_DELETE_PENDING("STL-0072", "该项目有在途删除申请，暂不可录入或修改客户结算"),

    /** STL-0074 草稿直提/重提时明细对应执行计价明细已停用或不可用 (ticket 03): 点名行号与类型·单位 */
    LINE_COMBO_UNAVAILABLE("STL-0074", "第 {} 行「{}」对应的计价明细已停用或不可用，请核对该行并改用有效计价明细后再提交"),

    /** STL-0075 项目结算周期首次并发保存撞唯一索引 (DupKeyGuard 翻译; 预检无行时并发) */
    PROJECT_CYCLE_DUP("STL-0075", "项目结算周期已被其他操作修改，请刷新后重试"),

    /** STL-0076 商务退回行级资格: 仅该项目商务负责人 (admin 豁免) 可操作 */
    BIZ_RETURN_FORBIDDEN("STL-0076", SettleBizReturnConstants.MSG_FORBIDDEN),

    /** STL-0077 商务退回条目清单不合法 (1..200 条且单号必填, 原因长度受控) */
    BIZ_RETURN_ITEMS_INVALID("STL-0077", "商务退回条目必须为 1 至 200 条且单号必填"),

    /** STL-0078 商务退回执行强制每张申请携带状态/版本快照 (AI 网关防误退护栏) */
    BIZ_RETURN_SNAPSHOT_REQUIRED("STL-0078", "每张申请必须携带 expectedStatus 与 expectedVersion 快照"),

    /** STL-0025 新建/草稿创建入口命中已停用计价明细 (与 LINE_COMBO_NOT_IN_PRICING 同码兼容 ticket 02);
     *  文案点名行号与类型·单位, 引导核对后改用有效计价明细 */
    LINE_COMBO_DISABLED("STL-0025", "第 {} 行「{}」对应的计价明细已停用或不可用，请核对该行并改用有效计价明细后再提交");

    /** uk 约束名 → 业务码 (DupKeyGuard 撞号翻译; FX4) */
    public static final Map<String, ErrorCode> DUP_UKS = Map.of(
            "uk_settle_apply_code", APPLY_CODE_DUP,
            "uk_settle_apply_batch_code", BATCH_CODE_DUP,
            "uk_settle_urge_log_code", URGE_CODE_DUP,
            "uk_settle_bill_first", BILL_DUP,
            "uk_settle_bill_code", BILL_CODE_DUP,
            "uk_settle_bill_apply_apply", APPLY_TAKEN,
            "uk_settle_customer_project_month", CUSTOMER_MONTH_DUP_RACE,
            "uk_settle_project_cycle_project", PROJECT_CYCLE_DUP);

    private final String code;
    private final String message;

    SettleErrorCode(String code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}
