// 三组多人的人员候选 (0924-01 负责人/商务负责人 + 0925-01 项目助理, diff-R12 §1.2)
//
// 候选口径的家在这里: 新建弹窗与维护抽屉是两张表单, 各写一遍「谁算商务负责人」迟早分叉。
// 原站判据来自服务端通讯录 (directory 带 canBePm / roleName / displayName)。
// 2026-10-15 (UI1/UI5): 项目负责人/客户商务负责人候选 = directory 全员
// (D1 bootstrap 下发 = 启用内部账号)。
// 2026-11-06: 项目助理候选数据源同归 directory, 判据仍是角色代理 (§2.4: 角色码 pa
// 或角色名「项目助理」) —— 原判据走账号表 (SYS_ACCOUNTS), 而账号表的水合只挂在
// 系统管理页/岗位弹窗三个入口, 模块自挂那一路在登录前 401 失败后无人重试, PM 路径
// 打开表单时账号表恒空 → 助理候选恒空 (槽1/生产同现); 目录全员自挂换水, 后端只发
// 启用内部账号 (DirectoryQuery), 与账号表那半边 filter 同判。
// (资产领用人池 assetPeople 已随 2026-10-20 手工流转弹窗退役删除 —— 领用人现在由归还/领用申请单发起人自报)
// 2026-11-08 SYS_ACCOUNTS 退役刀: approverPersons/supplierPersons 换源 APPROVAL_USERS
// (V162 候选端点行扩 role/roleName/type/supplierId), biz 层账号表借道清零, 守卫
// datasource-single 钉 biz 禁复活。
// 2026-11-07 人员入口统一刀: pm/custBiz 两池从 directory 全员收窄为 PERSON_ACCOUNTS
// (personSource 账号域 = 绑定且启用的在册真人); 昵称即显示名, 与 directory.displayName 同源
// sys_user.nickname, labelOf 按 displayName==nickname 命中不变; assistantOptions 仍吃 directory
// (按角色筛的名册, 不是动作候选)。换水由调用方挂 ensurePersonBoot (ProjNewModal/ProjEditDrawer/
// CustomerDrawer 打开即拉)。
import type { Customer } from '@/data/customers'
import { APPROVAL_USERS } from '@/data/approval'
import { DIRECTORY } from '@/data/directory'
import { PERSON_ACCOUNTS } from '@/data/personSource'
import { nameList } from '@/utils/format'
import type { PersonCandidateRow } from '@/data/personSource'

/** 客户的商务负责人 (显示名数组) —— 判「是不是负责人」一律走这里, 不要直接读 bizOwners
 *  (2026-10 自 data/customers 上提 biz: 纯派生规则归 biz, 名单归一走 utils/nameList) */
export const custBizOwners = (c?: Pick<Customer, 'bizOwners'> | null): string[] =>
  (c ? nameList(c.bizOwners) : [])

export type PersonOption = {
  v: string
  t: string
  /** 已选标签显示名: 人员只放姓名 (优先档案姓名); 缺省时组件回落 t */
  name?: string
  /** 悬停详情: 姓名 · 部门/岗位/角色/账号等已有区分信息 */
  detail?: string
}

/** 人员详情拼装: 姓名 + 已有区分字段 (空段与重复姓名略过); 没附加信息时只剩姓名 */
export function personDetail(name: string, extras: (string | false | null | undefined)[]): string {
  return [name, ...extras.filter((x): x is string =>
    typeof x === 'string' && x.trim() !== '' && x !== name)].join(' · ')
}

/** 优先员工档案姓名, 缺档案名再折显示名/账号 (已选标签只显示这一项) */
export function personArchiveName(r: Pick<PersonCandidateRow, 'empName' | 'nickname' | 'userId' | 'employeeId'>): string {
  return r.empName.trim() || r.nickname.trim() || r.userId || r.employeeId
}

/** 人员候选行的详情: 姓名 + 部门/岗位/不同显示名/账号编号 (只用当前已有字段) */
export function personRowDetail(r: PersonCandidateRow, name: string): string {
  return personDetail(name, [
    r.departmentName,
    r.jobPositionName,
    r.nickname && r.nickname !== name ? `显示名 ${r.nickname}` : '',
    r.userId ? `账号 #${r.userId}` : '',
  ])
}

/** 账号域人员候选 (值 = userId): 候选 t 保原显示名, 已选标签优先档案姓名, 详情带部门/岗位/账号 */
export function accountPersonOption(r: PersonCandidateRow): PersonOption {
  const name = personArchiveName(r)
  return { v: r.userId, t: r.nickname, name, detail: personRowDetail(r, name) }
}

/** 考勤员工候选 (值 = 员工档案 id): 候选/t 保姓名, 标签只显姓名, 详情补部门 */
export function attendancePersonOption(
  e: { id: string; name: string; departmentName?: string },
): PersonOption {
  return { v: e.id, t: e.name, name: e.name, detail: personDetail(e.name, [e.departmentName]) }
}

/** 目录里认人的角色名 (按显示名相等, 沿用既有 labelOf 规则) */
function roleOf(name: string): string {
  return DIRECTORY.find((d) => d.displayName === name)?.roleName ?? ''
}

/** 显示名 → 「名字（角色名）」; 目录里认不出的 (存量脏值) 就只给名字 */
function labelOf(name: string): string {
  const role = roleOf(name)
  return role ? `${name}（${role}）` : name
}

/** 按显示名键的候选 (pm/custBiz/biz): 池内唯一对应到账号行时优先档案姓名与详情,
 *  同名多行/池外 keep 不猜归属, 保持原显示名与既有角色后缀 */
function namePersonOptions(names: string[], keep: string[]): PersonOption[] {
  const byNick: Map<string, PersonCandidateRow[]> = new Map()
  for (const r of PERSON_ACCOUNTS) {
    const key = r.nickname || r.empName
    if (!key) continue
    const arr = byNick.get(key) ?? []
    arr.push(r)
    byNick.set(key, arr)
  }
  return withKeep(names.filter(Boolean), keep).map((n) => {
    const matches = byNick.get(n) ?? []
    const row = matches.length === 1 ? matches[0] : undefined
    if (row) {
      const name = personArchiveName(row)
      return { v: n, t: labelOf(n), name, detail: personRowDetail(row, name) }
    }
    return { v: n, t: labelOf(n), name: n, detail: personDetail(n, [roleOf(n)]) }
  })
}

function withKeep(names: string[], keep: string[]): string[] {
  const list = [...new Set(names.filter(Boolean))]
  return [...new Set([...keep.filter((n) => n && !list.includes(n)), ...list])]
}

const byZh = (a: string, b: string): number => a.localeCompare(b, 'zh')

/**
 * 项目负责人候选 —— UI1 (2026-10-15) 口径放开: 全员可选, 先靠人为控制。
 * 池 = PERSON_ACCOUNTS (2026-11-07 收敛: 绑定且启用的在册真人, 昵称即显示名);
 * 池未落位时显式空池不回落 (L23), keep 兜住原值。
 * keep = 编辑态原值: 那人后来不在候选里了也不许一保存就悄悄摘掉 (项目就没人跟了)。
 */
export function pmOptions(keep: string[] = []): PersonOption[] {
  return namePersonOptions(PERSON_ACCOUNTS.map((r) => r.nickname), keep)
}

/**
 * 按账号 id 键的人员候选 (任务计划 2026-12-15 公司资料分配): 池/标签与 pmOptions 同源
 * (PERSON_ACCOUNTS + labelOf), 但值 = userId —— 分配落库认 id 不认显示名, 同名同姓不串。
 * keep = 编辑态原 id 集: 停用/离职账号不在候选也保住原值不悄悄摘掉 (照 pmOptions keep 语义)。
 */
export function personIdOptions(keep: string[] = []): PersonOption[] {
  const pool = PERSON_ACCOUNTS.map((r) => {
    const name = personArchiveName(r)
    return { v: r.userId, t: labelOf(r.nickname), name, detail: personRowDetail(r, name) }
  })
  const known = new Set(pool.map((x) => x.v))
  const kept = [...new Set(keep.filter((id) => id && !known.has(id)))]
    .map((id) => {
      const fallback = `用户 #${id}`
      return { v: id, t: fallback, name: fallback, detail: fallback }
    })
  return [...kept, ...pool]
}

/**
 * 客户商务负责人候选 —— UI5 (2026-10-15) 口径放开: 全员可选, 先靠人为控制 (后端 bizOwners 本就无范围校验)。
 * 池与形态同 pmOptions (UI1 同型; 2026-11-07 同刀收敛 PERSON_ACCOUNTS); 池未落位时显式空池不回落 (L23), keep 兜住原值。
 */
export function custBizOptions(keep: string[] = []): PersonOption[] {
  return namePersonOptions(PERSON_ACCOUNTS.map((r) => r.nickname), keep)
}

/**
 * 可疑打卡通知接收人候选 (2026-12-16 样式收敛: 与项目负责人同 MultiSelect 壳):
 * 值域 = 账号 id (配置落 sys_user id, 与项目负责人存显示名不同域, 故独立构造不复用 pmOptions);
 * 池 = PERSON_ACCOUNTS (绑定且启用的在册真人), 词面 名（#id）区分重名;
 * 池未落位时显式空池不回落 (L23), keep 兜住原值 (配置里已停用账号不许一保存就悄悄摘掉)。
 */
export function receiverOptions(keep: string[] = []): PersonOption[] {
  return withKeep(PERSON_ACCOUNTS.map((r) => r.userId), keep).map((id) => {
    const row = PERSON_ACCOUNTS.find((r) => r.userId === id)
    if (!row) {
      const fallback = `用户 #${id}`
      return { v: id, t: fallback, name: fallback, detail: fallback }
    }
    const name = personArchiveName(row)
    return { v: id, t: `${row.nickname}（#${id}）`, name, detail: personRowDetail(row, name) }
  })
}

/**
 * 项目商务负责人候选 = **所选客户的商务负责人** (0924-01)。
 * 客户没配则为空 —— 那是要先去客户管理补人, 不是在项目上随手指一个。
 */
export function bizOptions(customer: Customer | null | undefined, keep: string[] = []): PersonOption[] {
  return namePersonOptions([...custBizOwners(customer)].sort(byZh), keep)
}

/**
 * 项目助理候选 (0925-01 第 2 条「只筛选项目助理角色」): 角色可自定义, 所以认两样 ——
 * 角色名就叫「项目助理」, 或角色码是生产上那个 pa; 显示名为空的账号进不了候选。
 * 池 = directory (2026-11-06 换源, 见文件头; 目录行本身即「启用内部账号」, 显示名空
 * 后端照发空串, trim 过滤留在这半边)。
 */
export function assistantOptions(keep: string[] = []): PersonOption[] {
  const paRows = DIRECTORY
    .filter((d) => d.displayName.trim() && (d.role === 'pa' || d.roleName === '项目助理'))
  const held = paRows.map((d) => d.displayName)
  return withKeep([...new Set(held)].sort(byZh), keep).map((n) => {
    const rows = paRows.filter((d) => d.displayName === n)
    const row = rows.length === 1 ? rows[0] : undefined
    return {
      v: n,
      t: labelOf(n),
      name: n,
      detail: personDetail(n, [row?.roleName ?? roleOf(n), row?.username ? `账号 ${row.username}` : '']),
    }
  })
}

/** 审批流节点上的「该由谁处理」(0924-2 第 4 条): 姓名 + 账号，账号用来区分重名。
 *  SRC 的功能点判据（settle.finApprove / settle.approve）本仓没有目录可算，按角色码代理（diff-R12 §2.4）；
 *  无名账号不算候选 —— 说不出名字的人，写在流程上也没法找他。
 *  池 = APPROVAL_USERS (2026-11-08 SYS_ACCOUNTS 退役刀换源: V162 候选端点行扩 role/type
 *  后判据同式平移; 原账号表水合走 /sysadmin/users admin 权限点, 非 admin 403 结构性断水
 *  —— PM 助理断水同构病, 前端兜底救不了; 台账即启用子集, 消费点打开即拉 D4②)。 */
export function approverPersons(role: string): { name: string, acct: string }[] {
  return APPROVAL_USERS
    .filter((a) => a.type === 'internal' && a.role === role && a.name.trim())
    .map((a) => ({ name: a.name, acct: a.username }))
}

/** 供应商确认那一关 = 该供应商自己的账号，别家的不放开（SRC supPeople 同口径; 池同上换源） */
export function supplierPersons(supId: string): { name: string, acct: string }[] {
  return APPROVAL_USERS
    .filter((a) => a.type === 'supplier' && a.supplierId === supId && a.name.trim())
    .map((a) => ({ name: a.name, acct: a.username }))
}
