// 系统配置域演示夹具 (2026-10-21 从 src/data/system.seed.ts 清出): 原站 2026-09-21 抓包快照行, 只供单测自带样本用,
// 生产代码不再引用 —— src/data/system.ts 对应数组出厂恒空, 内容一律由后台接口换水灌入。
// 纯字面量, 裸常量出稿 (只 import type, 无运行时模块环)。
import type { FlowLog, MsgTplDef, PayCompany, SysChannel } from '@/data/system'

/** 流转记录全量 (101 条, 2026-09-21 抓自原站弹窗), 键 = 流程名 */
export const FLOW_LOGS_SEED: Record<string, FlowLog[]> = {
  "结算申请": [
    { doc: "SA-2607-055（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-19 16:10:15", note: "—" },
    { doc: "SA-2607-050（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-19 16:00:18", note: "—" },
    { doc: "SA-2607-048（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-19 15:57:48", note: "—" },
    { doc: "SA-2612-012（2026-12 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-19 15:57:48", note: "—" },
    { doc: "SA-2607-043（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-19 15:19:20", note: "—" },
    { doc: "SA-2607-042（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-19 15:17:42", note: "—" },
    { doc: "SA-2607-040（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-19 15:11:31", note: "—" },
    { doc: "SA-2607-039（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-19 15:10:18", note: "—" },
    { doc: "SA-2607-037（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-19 15:08:00", note: "—" },
    { doc: "SA-2607-030（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-19 14:56:25", note: "—" },
    { doc: "SA-2607-027（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-19 14:52:58", note: "—" },
    { doc: "SA-2607-028（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-19 14:52:58", note: "—" },
    { doc: "SA-2607-026（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-19 14:52:15", note: "—" },
    { doc: "SA-2607-025（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-19 14:51:28", note: "—" },
    { doc: "SA-2612-011（2026-12 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-19 14:51:28", note: "—" },
    { doc: "SA-2607-024（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-19 14:44:47", note: "—" },
    { doc: "SA-2612-010（2026-12 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-19 14:44:47", note: "—" },
    { doc: "SA-2607-018（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-19 00:15:13", note: "—" },
    { doc: "SA-2607-017（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-19 00:13:14", note: "—" },
    { doc: "SA-2607-016（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-19 00:13:08", note: "—" },
    { doc: "SA-2607-015（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "财务审批", act: "通过", by: "周敏", at: "2026-09-19 00:08:24", note: "同意" },
    { doc: "SA-2607-015（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "总经办审批", act: "通过", by: "管理员", at: "2026-09-19 00:07:58", note: "同意" },
    { doc: "SA-2607-015（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "供应商确认", act: "通过", by: "R. Cruz", at: "2026-09-19 00:07:08", note: "核对无误" },
    { doc: "SA-2607-015（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "商务审批", act: "通过", by: "林川", at: "2026-09-19 00:06:28", note: "同意" },
    { doc: "SA-2607-015（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-19 00:06:03", note: "—" },
    { doc: "SA-2607-014（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "财务审批", act: "通过", by: "周敏", at: "2026-09-19 00:04:30", note: "同意" },
    { doc: "SA-2607-014（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "总经办审批", act: "通过", by: "管理员", at: "2026-09-19 00:04:05", note: "同意" },
    { doc: "SA-2607-014（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "供应商确认", act: "通过", by: "R. Cruz", at: "2026-09-19 00:03:26", note: "核对无误" },
    { doc: "SA-2607-014（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "商务审批", act: "通过", by: "林川", at: "2026-09-19 00:03:05", note: "同意" },
    { doc: "SA-2607-014（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-19 00:02:39", note: "—" },
    { doc: "SA-2607-013（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "财务审批", act: "通过", by: "周敏", at: "2026-09-19 00:02:08", note: "同意" },
    { doc: "SA-2607-013（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "总经办审批", act: "通过", by: "管理员", at: "2026-09-19 00:01:50", note: "同意" },
    { doc: "SA-2607-013（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "供应商确认", act: "通过", by: "R. Cruz", at: "2026-09-19 00:01:23", note: "核对无误" },
    { doc: "SA-2607-013（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "商务审批", act: "通过", by: "林川", at: "2026-09-19 00:01:09", note: "同意" },
    { doc: "SA-2607-013（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-19 00:00:55", note: "—" },
    { doc: "SA-2607-012（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "财务审批", act: "通过", by: "周敏", at: "2026-09-18 23:59:50", note: "同意" },
    { doc: "SA-2607-012（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "总经办审批", act: "通过", by: "管理员", at: "2026-09-18 23:59:35", note: "同意" },
    { doc: "SA-2607-012（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "供应商确认", act: "通过", by: "R. Cruz", at: "2026-09-18 23:59:09", note: "核对无误" },
    { doc: "SA-2607-012（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "商务审批", act: "通过", by: "林川", at: "2026-09-18 23:58:58", note: "同意" },
    { doc: "SA-2607-012（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-18 23:58:43", note: "—" },
    { doc: "SA-2607-010（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "财务审批", act: "通过", by: "周敏", at: "2026-09-18 23:56:58", note: "同意" },
    { doc: "SA-2607-010（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "总经办审批", act: "通过", by: "管理员", at: "2026-09-18 23:56:41", note: "同意" },
    { doc: "SA-2607-010（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "供应商确认", act: "通过", by: "R. Cruz", at: "2026-09-18 23:56:15", note: "核对无误" },
    { doc: "SA-2607-010（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "商务审批", act: "通过", by: "林川", at: "2026-09-18 23:55:56", note: "同意" },
    { doc: "SA-2607-010（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-18 23:55:31", note: "—" },
    { doc: "SA-2607-009（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-18 23:53:33", note: "—" },
    { doc: "SA-2612-009（2026-12 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-18 23:52:37", note: "—" },
    { doc: "SA-2607-008（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-18 23:52:25", note: "—" },
    { doc: "SA-2612-008（2026-12 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-18 23:50:47", note: "—" },
    { doc: "SA-2607-007（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-18 23:50:37", note: "—" },
    { doc: "SA-2612-007（2026-12 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-18 23:47:50", note: "—" },
    { doc: "SA-2607-006（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "管理员", at: "2026-09-18 22:35:56", note: "—" },
    { doc: "SA-2607-004（2026-07 · 成都云标数据服务有限公司）", node: "供应商确认", act: "通过", by: "张云", at: "2026-08-06 10:01:32", note: "核对无误" },
    { doc: "SA-2607-005（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "总经办审批", act: "回退", by: "王建国", at: "2026-08-04 16:30", note: "付款方式与框架协议不符，改为月末全付后重提" },
    { doc: "SA-2607-005（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "供应商确认", act: "通过", by: "马尼拉", at: "2026-08-04 15:40", note: "—" },
    { doc: "SA-2607-005（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "商务审批", act: "通过", by: "林川", at: "2026-08-04 15:00", note: "通过" },
    { doc: "SA-2607-005（2026-07 · 马尼拉 BPO Data Services Inc.）", node: "PM 提交", act: "通过", by: "孙晓", at: "2026-08-04 14:00", note: "—" },
    { doc: "SA-2607-004（2026-07 · 成都云标数据服务有限公司）", node: "商务审批", act: "通过", by: "林川", at: "2026-08-03 11:20", note: "通过" },
    { doc: "SA-2607-004（2026-07 · 成都云标数据服务有限公司）", node: "PM 提交", act: "通过", by: "孙晓", at: "2026-08-03 09:00", note: "—" },
    { doc: "SA-2607-003（2026-07 · 西安数联标注科技有限公司）", node: "PM 提交", act: "通过", by: "赵一凡", at: "2026-08-02 10:10", note: "7 月量已核" },
    { doc: "SA-2607-002（2026-07 · 黄敏（个人））", node: "财务审批", act: "通过", by: "周敏", at: "2026-08-02 08:52", note: "通过" },
    { doc: "SA-2607-001（2026-07 · 成都云标数据服务有限公司）", node: "财务审批", act: "通过", by: "周敏", at: "2026-08-02 08:50", note: "通过" },
    { doc: "SA-2607-002（2026-07 · 黄敏（个人））", node: "总经办审批", act: "通过", by: "王建国", at: "2026-08-02 08:20", note: "同意" },
    { doc: "SA-2607-002（2026-07 · 黄敏（个人））", node: "供应商确认", act: "通过", by: "黄敏", at: "2026-08-01 20:00", note: "—" },
    { doc: "SA-2607-001（2026-07 · 成都云标数据服务有限公司）", node: "总经办审批", act: "通过", by: "王建国", at: "2026-08-01 17:40", note: "同意" },
    { doc: "SA-2607-001（2026-07 · 成都云标数据服务有限公司）", node: "供应商确认", act: "通过", by: "张云", at: "2026-08-01 15:10", note: "核对无误" },
    { doc: "SA-2607-002（2026-07 · 黄敏（个人））", node: "商务审批", act: "通过", by: "林川", at: "2026-08-01 09:12", note: "通过" },
    { doc: "SA-2607-001（2026-07 · 成都云标数据服务有限公司）", node: "商务审批", act: "通过", by: "林川", at: "2026-08-01 09:10", note: "口径无误" },
    { doc: "SA-2607-002（2026-07 · 黄敏（个人））", node: "PM 提交", act: "通过", by: "赵一凡", at: "2026-07-31 18:35", note: "—" },
    { doc: "SA-2607-001（2026-07 · 成都云标数据服务有限公司）", node: "PM 提交", act: "通过", by: "赵一凡", at: "2026-07-31 18:20", note: "7 月结算" },
  ],
  "结算单": [
    { doc: "SB-2607-S001（2026-07）", node: "付款结果", act: "—", by: "管理员", at: "2026-08-06 09:59:22", note: "支付成功；成本计入「生产成本-项目成本 / 外协采购」" },
    { doc: "SB-2607-S001（2026-07）", node: "财务确认", act: "—", by: "周敏", at: "2026-08-03 09:10", note: "材料核对无误，进入待付款，拆批：月中 115,500 / 月末 115,500" },
    { doc: "SB-2607-S003（2026-07）", node: "发起结算单申请", act: "—", by: "周敏", at: "2026-08-02 19:35", note: "状态 → 待供应商上传确认" },
    { doc: "SB-2607-S003（2026-07）", node: "生成结算单", act: "—", by: "黄敏", at: "2026-08-02 19:30", note: "聚合 1 张已完成申请" },
    { doc: "SB-2607-S001（2026-07）", node: "上传材料并确认", act: "—", by: "张云", at: "2026-08-02 15:40", note: "盖章件 1 份 + 发票 1 份，状态 → 待财务确认" },
    { doc: "SB-2607-S001（2026-07）", node: "发起结算单申请", act: "—", by: "周敏", at: "2026-08-02 10:25", note: "状态 → 待供应商上传确认" },
    { doc: "SB-2607-S001（2026-07）", node: "生成结算单", act: "—", by: "张云", at: "2026-08-02 10:20", note: "聚合 1 张已完成申请" },
    { doc: "SB-2606-S002（2026-06）", node: "付款完成", act: "—", by: "周敏", at: "2026-07-15 16:00", note: "银行流水回传匹配，支付成功" },
    { doc: "SB-2606-S002（2026-06）", node: "财务确认", act: "—", by: "周敏", at: "2026-07-05 09:00", note: "材料核对无误，进入待付款" },
    { doc: "SB-2606-S002（2026-06）", node: "上传材料并确认", act: "—", by: "孙毅", at: "2026-07-04 10:12", note: "盖章件 1 份 + 发票 1 份" },
    { doc: "SB-2606-S002（2026-06）", node: "生成结算单", act: "—", by: "孙毅", at: "2026-07-03 10:00", note: "—" },
  ],
  "报销": [
    { doc: "BXMU9NHRQN（管理员）", node: "总经办审批通过，生成付款待办", act: "—", by: "管理员", at: "2026-09-20 18:06:11", note: "—" },
    { doc: "BXMU9NHRQN（管理员）", node: "财务审批通过 · 打款备注=费用报销", act: "—", by: "管理员", at: "2026-09-20 17:59:34", note: "—" },
    { doc: "BXMU9NHRQN（管理员）", node: "发起报销申请", act: "—", by: "管理员", at: "2026-09-20 17:59:34", note: "—" },
    { doc: "BXMU41XQJZ（陈珊）", node: "发起报销申请", act: "—", by: "陈珊", at: "2026-09-16 20:03:13", note: "—" },
    { doc: "BXMU41IW1T（陈珊）", node: "发起报销申请", act: "—", by: "陈珊", at: "2026-09-16 19:51:41", note: "—" },
    { doc: "BXMU3YPI9Q（演示助理乙）", node: "发起报销申请", act: "—", by: "演示助理乙", at: "2026-09-16 18:22:25", note: "—" },
  ],
  "请假": [
    { doc: "LR-2609-001（孙黎）", node: "提交", act: "提交", by: "孙黎", at: "2026-09-16", note: "家中事务, 需回老家一天。" },
    { doc: "LR-2609-001（孙黎）", node: "人事审批", act: "通过", by: "孙黎", at: "2026-09-16", note: "—" },
  ],
  "考勤月报": [
    { doc: "2026-07", node: "财务审批通过，月报落档（阶段二）", act: "—", by: "周敏", at: "2026-08-05 15:20", note: "—" },
    { doc: "2026-07", node: "发起员工确认（阶段一）", act: "—", by: "何华", at: "2026-08-04 09:30", note: "—" },
    { doc: "2026-07", node: "导入企微考勤表并生成月报", act: "—", by: "何华", at: "2026-08-03 10:00", note: "—" },
  ],
  "工资条": [
  ],
  "非研发时间": [
    { doc: "ND-2607-002（2026-07）", node: "发起非研发时间申请", act: "—", by: "赵一凡", at: "2026-07-22 10:00", note: "—" },
    { doc: "ND-2607-001（2026-07）", node: "项目总监审批通过", act: "—", by: "高明", at: "2026-07-09 09:10", note: "—" },
    { doc: "ND-2607-001（2026-07）", node: "发起非研发时间申请", act: "—", by: "胡杨", at: "2026-07-08 16:00", note: "—" },
  ],
  "项目交接": [
  ],
  "供应商变更": [
    { doc: "[UI测试]邀约侦察供应商 · SRmuawappa", node: "商务确认", act: "通过", by: "管理员", at: "2026-09-21 15:01:51", note: "已更新主档" },
    { doc: "[UI测试]邀约侦察供应商 · SRmuawappa", node: "供应商发起", act: "通过", by: "[UI测试]邀约侦察供应商", at: "2026-09-21 14:52:52", note: "33 个字段变更" },
    { doc: "kasim · SRmuaprc44", node: "商务确认", act: "通过", by: "管理员", at: "2026-09-21 11:57:16", note: "已更新主档" },
    { doc: "kasim · SRmuaprc44", node: "供应商发起", act: "通过", by: "kasim", at: "2026-09-21 11:49:12", note: "1 个字段变更" },
    { doc: "kasim · SRmuapdwpo", node: "商务确认", act: "通过", by: "管理员", at: "2026-09-21 11:46:30", note: "已更新主档" },
    { doc: "kasim · SRmuapdwpo", node: "供应商发起", act: "通过", by: "kasim", at: "2026-09-21 11:43:19", note: "32 个字段变更" },
  ],
}

export const PAYER_VALUES_SEED: string[] = ['镇江嘉创', '毕节嘉创', '马鞍山']

export const SYS_CHANNELS_SEED: SysChannel[] = [
  { name: "站内消息", type: "内置", note: "必发，不可关闭", enabled: true },
  { name: "企业微信", type: "企微应用", note: "结算/催收/付款", enabled: true },
  { name: "邮件", type: "SMTP", note: "仅公告", enabled: true },
  { name: "飞书", type: "Webhook", note: "预留", enabled: false },
]

export const TAG_VALUES_SEED: string[] = ["图像标注", "点云标注", "语音转写", "数据采集", "算法外包", "文本标注", "自动驾驶", "短视频", "电商", "医疗影像", "中文", "英文", "方言", "东南亚语种", "24h 排班", "夜班", "千人级", "百人级", "自有团队", "众包平台", "保密协议", "ISO 认证"]


export const PAY_COMPANIES_SEED: PayCompany[] = [
  { short: '镇江嘉创', full: '镇江嘉创网络科技有限公司', addr: '江苏省镇江市京口区学府路 88 号', tel: '0511-8866****' },
  { short: '毕节嘉创', full: '毕节嘉创数据服务有限公司', addr: '贵州省毕节市七星关区碧阳大道 22 号', tel: '0857-8322****' },
  { short: '马鞍山', full: '马鞍山嘉创信息技术有限公司', addr: '安徽省马鞍山市雨山区湖东路 168 号', tel: '0555-2255****' },
]

/** 覆盖文案 (模板编码 → 标题/正文)。演示档「审批待办」= 保存过一次、文案与默认一致 (基准截图上它是「已自定义」) */
export const MSG_TPL_OVERRIDES_SEED: Record<string, Pick<MsgTplDef, 'title' | 'body'>> = {
  'approval.todo': {
    title: '结算申请待{审批角色}审批',
    body: '{单号}（{项目} · {供应商}）待{审批角色}审批，结算周期 {结算周期}，金额 {金额} 元。',
  },
}
