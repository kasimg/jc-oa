// 权限功能点目录树 mock 轨演示种子 (Q24 外置二批, 2026-10-14): 原站 GET /api/sys/roles 的 tree,
// 2026-09-21 快照 (224 节点) 只住这里, perm-tree.ts 只留类型/索引逻辑。纯字面量裸常量出稿。
// KB2 (2026-10-19): 尾追 4 节点 (grp:G6 末尾 menu:kbfiles → page:kbfile → act:kbfile.upload/
// act:kbfile.deleteAny, 与后端 V65 sys_menu 1226-1229 同值同位——行政组收尾, 固定资产之后),
// 220→224; f122 钉数 220→224 同批校准。
// 公司资料树 (2026-12-16 公司资料树刀 S3): 行政组收尾再追 2 节点 (menu:kbfiletree → page:kbfiletree,
// 与后端 V323 同值同位, kbfiles 之后; 复用 act 点不新造), 现值 223→225 (V292 退役 act:att.archive
// 后 224→223); f122 钉数同批校准。
// 4 级: grp(分组) → menu(菜单) → page(页面) → act(操作); k 值与 SYS_ROLES.points 一一对应。
// 注意: 树含人事域节点属原站事实目录, 不随本仓菜单裁剪截断 (见 AGENTS.md)。
import type { PermNode } from '@/data/perm-tree'

/** 权限树演示档(原 perm-tree.ts PERM_TREE_RAW 原样搬迁, 不改一字) */
export const PERM_TREE_SEED: PermNode[] = [  { k: "grp:G1", t: "主业务", group: true, children: [
    { k: "menu:mine", t: "员工中心", children: [
      { k: "page:mine", t: "我的信息 / 我要办 / 我的假期 / 开具证明", children: [
        { k: "act:profile.apply", t: "提交本人资料变更申请（v21）" },
        { k: "act:cert.apply", t: "申请开具在职 / 收入证明（v21）" },
      ] },
    ] },
    { k: "menu:dashboard", t: "工作台", children: [
      { k: "page:dashboard", t: "工作台首页" },
    ] },
    { k: "menu:customers", t: "客户管理", children: [
      { k: "page:customers", t: "客户列表" },
      { k: "page:customer", t: "客户详情", children: [
        { k: "act:customer.edit", t: "新建 / 编辑客户" },
      ] },
    ] },
    { k: "menu:contracts", t: "客户合同", children: [
      { k: "page:contracts", t: "合同台账 / 要盯的合同", children: [
        { k: "act:contract.edit", t: "新建 / 编辑客户合同与收款节点（状态由日期算，不手改）" },
      ] },
    ] },
    { k: "menu:projects", t: "项目管理", children: [
      { k: "page:projects", t: "项目列表", children: [
        { k: "act:project.create", t: "新建项目" },
      ] },
      { k: "page:project", t: "项目详情", children: [
        { k: "act:project.price", t: "维护计价配置" },
        { k: "act:project.party", t: "维护供应商与计价明细" },
        { k: "act:project.qty", t: "维护量" },
        { k: "act:project.daily", t: "填报日报" },
        { k: "act:project.stages", t: "维护验收环节 / 基础信息" },
        { k: "act:project.accuracy", t: "维护要求的准确率" },
        { k: "act:status.exec", t: "状态：试标中 → 执行中 / 终止" },
        { k: "act:status.accept", t: "状态：执行中 → 已验收" },
        { k: "act:status.recon", t: "状态：已验收 → 已对账" },
        { k: "act:status.invoice", t: "状态：已对账 → 已开票" },
        { k: "act:status.paid", t: "状态：已开票 → 已收款" },
      ] },
    ] },
    { k: "menu:board", t: "项目进度看板", children: [
      { k: "page:board", t: "进度看板" },
    ] },
    { k: "menu:boardfin", t: "项目收支看板", children: [
      { k: "page:boardfin", t: "收支看板" },
    ] },
    { k: "menu:suppliers", t: "供应商管理", children: [
      { k: "page:suppliers", t: "供应商列表" },
      { k: "page:supplier", t: "供应商详情", children: [
        { k: "act:supplier.edit", t: "维护供应商主档" },
        { k: "act:supplier.selfEdit", t: "供应商自助维护" },
        { k: "act:contract.start", t: "发起合同" },
        { k: "act:contract.supConfirm", t: "合同：供应商确认" },
        { k: "act:contract.hrConfirm", t: "合同：人事确认" },
      ] },
    ] },
    { k: "menu:settle", t: "结算管理", children: [
      { k: "page:settle", t: "结算申请 / 结算单", children: [
        { k: "act:settle.apply", t: "发起结算申请" },
        { k: "act:settle.bizApprove", t: "结算申请：商务审批" },
        { k: "act:settle.confirm", t: "结算申请：供应商确认" },
        { k: "act:settle.approve", t: "结算申请：总经办审批" },
        { k: "act:settle.finApprove", t: "结算申请：财务审批" },
        { k: "act:settle.reject", t: "驳回" },
        { k: "act:settle.pay", t: "执行付款" },
        { k: "act:settle.urge", t: "催促" },
        { k: "act:bill.gen", t: "结算单：生成" },
        { k: "act:bill.upload", t: "结算单：上传盖章件 / 发票" },
        { k: "act:bill.confirm", t: "结算单：财务确认" },
        { k: "act:bill.note", t: "待付款备注" },
      ] },
    ] },
    { k: "menu:kb", t: "知识库", children: [
      { k: "page:kb", t: "知识条目 / 判例问答 / 阅读追踪", children: [
        { k: "act:kb.edit", t: "写规范与发版本（已发布的版本不可改，只能发新版）" },
        { k: "act:kb.answer", t: "回答判例并定论（定论会被拿去判质检）" },
      ] },
    ] },
  ] },
  { k: "grp:G2", t: "财务", group: true, children: [
    { k: "menu:ar", t: "收款管理 AR", children: [
      { k: "page:ar", t: "收款管理", children: [
        { k: "act:ar.entry", t: "录入应收" },
        { k: "act:ar.invoice", t: "开票登记" },
        { k: "act:ar.receipt", t: "回款登记" },
        { k: "act:dunning", t: "催收" },
      ] },
    ] },
    { k: "menu:ap", t: "付款管理 AP", children: [
      { k: "page:ap", t: "付款管理", children: [
        { k: "act:ap.pay", t: "执行付款" },
      ] },
    ] },
    { k: "menu:bank", t: "银行流水", children: [
      { k: "page:bank", t: "银行流水", children: [
        { k: "act:bank.pull", t: "拉取流水" },
        { k: "act:bank.classify", t: "流水解析：退款确认 / 贷款拆分 / 双分类确认" },
        { k: "act:bank.rule", t: "维护银行解析规则" },
        { k: "act:bank.import", t: "导入批次：上传 / 确认剔除 / 落表" },
        { k: "act:flow.match", t: "支出核销：候选确认 / 补挂 / 解除（v12）" },
      ] },
    ] },
    { k: "menu:cost", t: "成本管理", children: [
      { k: "page:cost", t: "成本管理", children: [
        { k: "act:cost.edit", t: "维护成本" },
      ] },
    ] },
    { k: "menu:invoices", t: "票据管理", children: [
      { k: "page:invoices", t: "票据中心" },
    ] },
    { k: "menu:finboard", t: "财务看板", children: [
      { k: "page:finboard", t: "财务看板" },
    ] },
    { k: "menu:reim", t: "报销管理", children: [
      { k: "page:reim", t: "报销申请 / 审批", children: [
        { k: "act:reim.apply", t: "发起报销（必须上传发票）" },
        { k: "act:reim.finance", t: "报销：财务审批（定用途 + 打款备注）" },
        { k: "act:reim.gm", t: "报销：总经办审批" },
        { k: "act:reim.pay", t: "报销：标记已打款" },
      ] },
    ] },
    { k: "menu:exptree", t: "支出分类", children: [
      { k: "page:exptree", t: "分类树 / 备注映射", children: [
        { k: "act:exp.tree", t: "维护支出分类树" },
        { k: "act:exp.map", t: "维护备注映射" },
      ] },
    ] },
    { k: "menu:coacct", t: "公司账户", children: [
      { k: "page:coacct", t: "公司账户维护", children: [
        { k: "act:coacct.edit", t: "维护公司账户" },
      ] },
    ] },
    { k: "menu:payroll", t: "工资条", children: [
      { k: "page:payroll", t: "工资表 / 工资条", children: [
        { k: "act:salary.edit", t: "维护工资表（固定 / 可变）" },
        { k: "act:salary.import", t: "工资表模板导入" },
        { k: "act:salary.send", t: "批量发送工资条" },
        { k: "act:payslip.approve", t: "本人工资条审批" },
        { k: "act:salary.pay", t: "工资代付款：生成记录 / 确认打款结果（v13）" },
        { k: "act:pay.grade", t: "维护薪酬带宽（序列 × 职级 的下限/中位/上限）" },
        { k: "act:salary.adjust", t: "办理调薪（改基本工资/岗位津贴/绩效，强制留痕）" },
        { k: "act:pay.item", t: "维护薪资项与算薪公式（受控表达式，不是脚本）" },
      ] },
    ] },
    { k: "menu:rdproj", t: "研发项目", children: [
      { k: "page:rdproj", t: "研发项目 / 工时 / 研发工资", children: [
        { k: "act:rd.proj", t: "维护研发项目与组长" },
        { k: "act:rd.staff", t: "维护研发人员基础信息" },
        { k: "act:rd.nondev.start", t: "发起非研发时间申请" },
        { k: "act:rd.nondev.approve", t: "非研发时间：项目总监审批" },
        { k: "act:rd.close", t: "立项批准与结题验收" },
      ] },
    ] },
  ] },
  { k: "grp:G4", t: "人事", group: true, children: [
    { k: "menu:hrtodo", t: "人事待办", children: [
      { k: "page:hrtodo", t: "合同 / 试用期到期待办" },
    ] },
    { k: "menu:hr", t: "员工档案", children: [
      { k: "page:hr", t: "花名册 / 人事异动 / 数据缺口", children: [
        { k: "act:hr.edit", t: "维护员工档案（部门 / 职位 / 状态 / 入离职）" },
        { k: "act:hr.change", t: "办理人事异动（入职 / 转正 / 调岗 / 离职）" },
      ] },
    ] },
    { k: "menu:hrorg", t: "组织架构", children: [
      { k: "page:hrorg", t: "部门树 / 岗位职级", children: [
        { k: "act:hr.post", t: "维护组织架构与岗位职级（v19）" },
      ] },
    ] },
    { k: "menu:attend", t: "考勤管理", children: [
      { k: "page:attend", t: "月报列表 / 假勤明细", children: [
        { k: "act:att.rule", t: "维护考勤规则与人员绑定" },
        { k: "act:att.import", t: "导入企微考勤表（过渡手段，v26 起以系统自采集为准）" },
        { k: "act:att.group", t: "维护考勤组（班制 / 打卡地点 / 休息日 / 弹性）" },
        { k: "act:att.punch", t: "出勤打卡（v26，人人可有）" },
        { k: "act:att.calc", t: "按打卡自动核算月报（只产草稿，不落档）" },
        { k: "act:att.edit", t: "编辑月报（草稿态）" },
        { k: "act:att.flow", t: "发起月报审批流程" },
        { k: "act:leave.apply", t: "发起请假申请（v19，人人可有）" },
        { k: "act:leave.approve", t: "审批请假申请（通过即写回假勤明细）" },
      ] },
    ] },
    { k: "menu:hrleave", t: "假期管理", children: [
      { k: "page:hrleave", t: "请假审批 / 假期额度", children: [
        { k: "act:leave.quota", t: "维护假期类型与年度额度（v19）" },
        { k: "act:leave.autoquota", t: "按司龄自动核算年假额度（v24）" },
      ] },
    ] },
    { k: "menu:hrshift", t: "排班管理", children: [
      { k: "page:hrshift", t: "班次字典 / 月度排班表", children: [
        { k: "act:shift.edit", t: "维护班次与月度排班（v23）" },
      ] },
    ] },
    { k: "menu:hrhire", t: "招聘管理", children: [
      { k: "page:hrhire", t: "职位 / 候选人 / 招聘分析", children: [
        { k: "act:hire.edit", t: "维护招聘职位与候选人（v22）" },
        { k: "act:hire.onboard", t: "候选人转员工档案（分配工号）（v22）" },
      ] },
    ] },
    { k: "menu:hrtrain", t: "培训管理", children: [
      { k: "page:hrtrain", t: "课程 / 培训班 / 上岗合格 / 讲师 / 培训计划", children: [
        { k: "act:train.edit", t: "维护培训课程、培训班、讲师档案与培训计划（v23 / v28）" },
        { k: "act:train.score", t: "录入参训成绩（v23）" },
        { k: "act:exam.edit", t: "维护题库与试卷（v29）" },
        { k: "act:exam.grade", t: "阅卷（只改问答题）与查看带答案的答卷（v29）" },
      ] },
    ] },
    { k: "menu:hrperf", t: "绩效考核", children: [
      { k: "page:hrperf", t: "考核周期 / 评分 / 绩效档案", children: [
        { k: "act:perf.edit", t: "维护考核周期与指标模板（v23）" },
        { k: "act:perf.score", t: "绩效评分与面谈记录（v23）" },
      ] },
    ] },
    { k: "menu:hrsi", t: "社保公积金", children: [
      { k: "page:hrsi", t: "参保名单 / 增减员台账", children: [
        { k: "act:si.edit", t: "维护参保名单与缴纳基数（v22）" },
        { k: "act:si.policy", t: "维护社保费率方案（v24）" },
      ] },
    ] },
    { k: "menu:hrdoc", t: "规章制度", children: [
      { k: "page:hrdoc", t: "制度库 / 已读回执", children: [
        { k: "act:doc.edit", t: "发布与作废规章制度（v22）" },
      ] },
    ] },
    { k: "menu:hrservice", t: "员工服务", children: [
      { k: "page:hrservice", t: "资料变更审核 / 证明开具", children: [
        { k: "act:profile.review", t: "审核员工资料变更申请（v21）" },
        { k: "act:cert.issue", t: "开具在职 / 收入证明（v21）" },
      ] },
    ] },
    { k: "menu:hrstat", t: "人事统计", children: [
      { k: "page:hrstat", t: "人员结构 / 异动分析 / 人力成本" },
    ] },
    { k: "menu:hrwecom", t: "企微同步", children: [
      { k: "page:hrwecom", t: "通讯录差异比对与落库", children: [
        { k: "act:wecom.sync", t: "同步企业微信通讯录（v20）" },
      ] },
    ] },
  ] },
  { k: "grp:G6", t: "行政", group: true, children: [
    { k: "menu:adminres", t: "资源预定", children: [
      { k: "page:adminres", t: "会议室 / 车辆预定", children: [
        { k: "act:admin.res", t: "维护资源（建会议室 / 录车辆）" },
        { k: "act:admin.book", t: "预定资源（人人可有）" },
      ] },
    ] },
    { k: "menu:adminstock", t: "物资台账", children: [
      { k: "page:adminstock", t: "物品字典 / 出入库流水", children: [
        { k: "act:admin.stock", t: "维护物品与出入库（库存由流水累加，不手改）" },
      ] },
    ] },
    { k: "menu:adminseal", t: "用印登记", children: [
      { k: "page:adminseal", t: "印章字典 / 用印记录", children: [
        { k: "act:admin.seal", t: "维护印章与用印登记" },
      ] },
    ] },
    { k: "menu:adminvisit", t: "访客登记", children: [
      { k: "page:adminvisit", t: "来访登记与签离", children: [
        { k: "act:admin.visit", t: "登记来访 / 签离" },
      ] },
    ] },
    { k: "menu:assets", t: "固定资产", children: [
      { k: "page:assets", t: "资产台账 / 按人查看 / 流转记录", children: [
        { k: "act:asset.edit", t: "资产建档与流转（持有人由流转记录算出，不手改）" },
      ] },
    ] },
    { k: "menu:kbfiles", t: "规章制度", children: [
      { k: "page:kbfile", t: "规章制度页（证照 / 制度 / 合同模板等公司级文件）", children: [
        { k: "act:kbfile.upload", t: "上传与编辑规章制度文件（含附件补传）" },
        { k: "act:kbfile.deleteAny", t: "删除任意人的规章制度文件" },
      ] },
    ] },
    { k: "menu:kbfiletree", t: "云盘", children: [
      { k: "page:kbfiletree", t: "云盘页（目录树上传下载）" },
    ] },
  ] },
  { k: "grp:G5", t: "流程审批", group: true, children: [
    { k: "menu:flowtodo", t: "待我审批", children: [
      { k: "page:flowtodo", t: "待我审批（十条流程合并）" },
    ] },
    { k: "menu:flowform", t: "审批表单", children: [
      { k: "page:flowform", t: "发起审批 / 我的申请", children: [
        { k: "act:flow.apply", t: "发起通用审批单（用章 / 采购 / 出差…）" },
        { k: "act:flow.form", t: "维护审批表单定义" },
      ] },
    ] },
    { k: "menu:flowtpl", t: "模版库", children: [
      { k: "page:flowtpl", t: "内置审批模板（一键复制成本公司的表单 + 流程）" },
    ] },
    { k: "menu:flowdef", t: "自定义流程", children: [
      { k: "page:flowdef", t: "流程与表单编辑器", children: [
        { k: "act:flow.def", t: "编辑通用审批的节点与字段" },
      ] },
    ] },
    { k: "menu:flowagent", t: "审批代理", children: [
      { k: "page:flowagent", t: "审批代理（委托期 + 范围）", children: [
        { k: "act:flow.agent.any", t: "替别人设置代理（管理员）" },
      ] },
    ] },
    { k: "menu:flowrec", t: "审批记录", children: [
      { k: "page:flowrec", t: "全局流转记录" },
    ] },
  ] },
  { k: "grp:G3", t: "组织与配置", group: true, children: [
    { k: "menu:messages", t: "消息中心", children: [
      { k: "page:messages", t: "消息列表", children: [
        { k: "act:notice", t: "发布公告" },
      ] },
    ] },
    { k: "menu:sysadmin", t: "系统管理", children: [
      { k: "page:sysadmin", t: "账号 / 角色 / 权限", children: [
        { k: "act:dict", t: "字典管理" },
        { k: "act:channel", t: "渠道管理" },
        { k: "act:tag", t: "标签管理" },
        { k: "act:user.manage", t: "系统账号维护" },
        { k: "act:role", t: "角色维护与权限配置" },
        { k: "act:menu.edit", t: "菜单树维护（增删改 / 排序 / 层级）" },
        { k: "act:wecom.config", t: "维护企业微信对接凭据（CorpId / Secret / AgentId）" },
      ] },
    ] },
  ] },
]
