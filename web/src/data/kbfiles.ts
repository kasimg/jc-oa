// 规章制度数据层 (原公司资料, 2026-12-22 改名 + 权限改造) — GET /api/kbfiles 读端点 +
// GET /api/kbfile/assign-options + POST /api/kbfile/save + /assign + /assign/batch + DELETE /api/kbfile/delete
// 行 = 后端 KbFileRowView (含上传人/上传人当前部门/三维分配/可见提示); 服务端裁行后全量行出,
// 分页/关键字/类目/上传人/上传人部门筛选展示态归视图; 本文件只管换水、行形状归一与写链回灌。
// 附件上传本体走 POST /api/file/upload (biz=kbfile, web/src/api/upload.ts), 本层只收落盘后的元数据数组。
import { reactive } from 'vue'
import { get, http } from '@/api/http'
import { makeBoot, unwrap, unwrapVoid, type Envelope } from '@/data/helpers'
import { ORG_DEPT_TREE, deptSubtreeIds, findDept, type OrgDeptNode } from '@/data/org'
import { PERSON_ACCOUNTS } from '@/data/personSource'
import { domainOn } from '@/utils/apiDomains'
import { reqSeq } from '@/utils/reqSeq'

/** 一条附件 (kb_file.files[] 元素, 后端 KbFileItemView 四键; size 字节数 number) */
export interface KbFileItem {
  path: string
  name: string
  size: number
  type: string
}

/** 下载分配 (kb_file.assign JSONB): 三维已配维度 AND; 三维全空 = 仅上传人/admin 可见 */
interface KbFileAssign {
  /** 分配部门 id (hros_department, 字符串化 Long; 含子树语义在服务端) */
  deptIds: string[]
  /** 分配员工 id (sys_user, 字符串化 Long) */
  userIds: string[]
  /** 分配角色 id (sys_role, 字符串化 Long; 动态判定直接启用角色) */
  roleIds: string[]
}

/** 规章制度行 (wire 形状 = 后端 KbFileRowView; id/createdBy 全局 Jackson Long→string, 前端不回算) */
export interface KbFileRow {
  id: string
  title: string
  /** 类目 = kbfileCat 字典**名称** (CT4 后「单据认名称」口径, 非编码), 老行可能空串 */
  cat: string
  note: string
  files: KbFileItem[]
  /** 下载分配 */
  assign: KbFileAssign
  /** 会话下载提示 (后端按会话算, 权威闸在 FileController; 前端只消费禁自算) */
  canDownload: boolean
  /** 上传人 = sys_user.id (字符串化 Long) */
  createdBy: string
  /** 上传人显示名 (服务端解析, 无则空串; 视图回退账号表现查/id) */
  createdByName: string
  /** 上传人当前部门 id (服务端实时反查 hros; 无部门空串) */
  createdByDeptId: string
  /** 上传人当前部门名 (无部门空串) */
  createdByDeptName: string
  createdAt: string
  updatedAt: string
}

/** reactive 包一层: 换水原地 splice 不换引用, 视图 computed 自然重算 (customers/messages 同款惯例) */
export const KBFILES = reactive<KbFileRow[]>([])

export const KBFILES_API_ON = domainOn('kbfiles')

// ============================== 分配部门可见范围 ==============================

/** 会话账号当前部门 id (PERSON_ACCOUNTS 反查; 无员工档/无部门 = 空串) */
export function accountDeptId(accountId: string | undefined): string {
  const uid = accountId ? String(accountId) : ''
  if (!uid) return ''
  return PERSON_ACCOUNTS.find((r) => r.userId === uid)?.departmentId ?? ''
}

/** 总部人事部名称: 生产组织树叫「人力资源部」, 测试/旧树叫「人事部」 */
const HQ_HR_DEPT_NAMES = new Set(['人事部', '人力资源部'])

/** 总部人事部判定: 部门树根节点直属「人事部」/「人力资源部」及其整棵子树 (按组织树结构/名称, 不写死 id) */
export function isHqHrDept(deptId: string, nodes: OrgDeptNode[] = ORG_DEPT_TREE): boolean {
  if (!deptId) return false
  for (const root of nodes) {
    for (const child of root.children) {
      if (HQ_HR_DEPT_NAMES.has(child.name.trim()) && deptSubtreeIds(child).has(deptId)) return true
    }
  }
  return false
}

/** 规章制度部门树可见节点: admin 或总部人事部 → 完整组织树; 其余按基准部门子树裁剪;
 *  基准部门为空 (任一) → 空树; 多根去嵌套只留顶层 */
export function kbVisibleDeptNodes(baseDeptIds: string[], opts: { admin: boolean, hqHr: boolean }): OrgDeptNode[] {
  if (opts.admin || opts.hqHr) return ORG_DEPT_TREE
  if (!baseDeptIds.length || baseDeptIds.some((id) => !id)) return []
  const roots = [...new Set(baseDeptIds)]
    .map((id) => findDept(id))
    .filter((n): n is OrgDeptNode => n !== null)
  return roots.filter((n) => !roots.some((other) => other.id !== n.id && deptSubtreeIds(other).has(n.id)))
}

const str = (v: unknown): string => (v == null ? '' : String(v))

/** id 数组归一: 非数组退化 [], 元素字符串化去空 (Long→string 全局口径直存) */
function idList(v: unknown): string[] {
  return Array.isArray(v) ? v.map((x) => (x == null ? '' : String(x))).filter((x) => x !== '') : []
}

/** 后端行 → 前端行: 逐键归一, 缺键兜底 (files 非 JSON 数组时退化 [], 与后端坏值退化同口径) */
export function rowToKbFile(raw: Record<string, unknown>): KbFileRow {
  const files = Array.isArray(raw.files) ? raw.files : []
  const assign = raw.assign != null && typeof raw.assign === 'object' ? raw.assign as Record<string, unknown> : {}
  return {
    id: str(raw.id),
    title: str(raw.title),
    cat: str(raw.cat),
    note: str(raw.note),
    files: (files as Record<string, unknown>[]).map((f) => ({
      path: str(f.path),
      name: str(f.name),
      size: typeof f.size === 'number' ? f.size : Number(f.size ?? 0) || 0,
      type: str(f.type),
    })),
    assign: {
      deptIds: idList(assign.deptIds),
      userIds: idList(assign.userIds),
      roleIds: idList(assign.roleIds),
    },
    canDownload: raw.canDownload !== false,
    createdBy: str(raw.createdBy),
    createdByName: str(raw.createdByName),
    createdByDeptId: str(raw.createdByDeptId),
    createdByDeptName: str(raw.createdByDeptName),
    createdAt: str(raw.createdAt),
    updatedAt: str(raw.updatedAt),
  }
}

/**
 * 触发一次换水 (已开启域开关才有意义)。模块 import 时自动跑一次; 视图 onMounted 再兜一次。
 * rows=null (denyBases 整键不发, supplier 基线) 保持现值不清空; [] 合法真空态照常清空 (OPT-18)。
 */
export const { boot: ensureKbfilesBoot, reset: resetKbfilesBoot } = makeBoot(KBFILES_API_ON, async () => {
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] | null }>>('/kbfiles'), '读取规章制度')
  if (!shell.rows) return
  KBFILES.splice(0, KBFILES.length, ...shell.rows.map(rowToKbFile))
}, 'kbfiles')

/** 露面真重拉 (进页即拉治理刀 2026-11-11): 作废 boot 备忘再换水, 失败静默走 BOOT_ERRORS */
export async function refreshKbfiles(): Promise<void> {
  resetKbfilesBoot()
  await ensureKbfilesBoot()
}

void ensureKbfilesBoot()

// ============================== 分配选项台账 ==============================

/** 启用角色候选 (GET /api/kbfile/assign-options) */
interface KbFileRoleOption {
  id: string
  name: string
}

/** 用户 → 直接启用角色 id 集 (分配抽屉部门联动收窄用) */
interface KbFileUserRoles {
  userId: string
  roleIds: string[]
}

export const KBFILE_ASSIGN_ROLES = reactive<KbFileRoleOption[]>([])
export const KBFILE_USER_ROLES = reactive<KbFileUserRoles[]>([])

const assignOptionsSeq = reqSeq()

/** 分配抽屉打开即拉 (D4②): 启用角色 + 用户直接角色映射; 晚到响应丢弃, 失败抛原句 */
export async function loadKbfileAssignOptions(): Promise<void> {
  if (!KBFILES_API_ON) return
  const my = assignOptionsSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> | null }>>(
    '/kbfile/assign-options'), '读取规章制度分配选项')
  if (!assignOptionsSeq.isLatest(my)) return
  const payload = shell.rows && typeof shell.rows === 'object' ? shell.rows : null
  if (!payload) return
  const rawRoles = Array.isArray(payload.roles) ? payload.roles : []
  const rawMembers = Array.isArray(payload.members) ? payload.members : []
  KBFILE_ASSIGN_ROLES.splice(0, KBFILE_ASSIGN_ROLES.length,
    ...(rawRoles as Record<string, unknown>[])
      .map((r) => ({ id: str(r.id), name: str(r.name) }))
      .filter((r) => r.id !== ''))
  KBFILE_USER_ROLES.splice(0, KBFILE_USER_ROLES.length,
    ...(rawMembers as Record<string, unknown>[])
      .map((m) => ({ userId: str(m.userId), roleIds: idList(m.roleIds) }))
      .filter((m) => m.userId !== ''))
}

// ============================== 写轨 (KB7) ==============================

/** save/delete 一次 POST/DELETE 共用判码: 业务失败折原句抛出 (assets postKey 同款惯例) */
async function writeCall<T>(path: string, init: RequestInit, action: string): Promise<T> {
  const env = await http<Envelope<T>>(path, init)
  unwrapVoid(env, action)
  return env.data as T
}

/** 表单载体 = save 入参 (title/cat/note/files 全量; id 空=新增/非空=编辑, 服务端定语义) */
interface KbFileSaveInput {
  id: string
  title: string
  cat: string
  note: string
  files: KbFileItem[]
}

/**
 * 新增/编辑合一 (后端 KbFileWriteController#save, act:kbfile.upload 一把锁; 编辑不改 created_by/at)。
 * 成功用回值 {row} 原地重注 KBFILES: 新行 unshift (保持「新在前」), 编辑行按 id 原位覆写。
 */
export async function saveKbFile(input: KbFileSaveInput): Promise<KbFileRow> {
  const d = await writeCall<{ row?: Record<string, unknown> }>(
    '/kbfile/save',
    { method: 'POST', body: JSON.stringify(input) },
    '保存规章制度',
  )
  const raw = d.row // writeCall 恒回对象, row 可选性留在类型参数上
  if (!raw) throw new Error('保存规章制度失败')
  const row = rowToKbFile(raw)
  const i = KBFILES.findIndex((r) => r.id === row.id)
  if (i >= 0) KBFILES.splice(i, 1, row)
  else KBFILES.unshift(row)
  return row
}

/** 分配载体 = assign 入参 (id 必填只编辑既有行; 三维全空 = 仅上传人/admin 可见) */
interface KbFileAssignInput {
  id: string
  deptIds: string[]
  userIds: string[]
  roleIds: string[]
}

/** 分配写后行回灌: 可见则原位覆写, 分配给他人后自己不可见则移除 (与后端裁行同口径) */
function applyAssignedRow(row: KbFileRow): void {
  const i = KBFILES.findIndex((r) => r.id === row.id)
  if (!row.canDownload) {
    if (i >= 0) KBFILES.splice(i, 1)
    return
  }
  if (i >= 0) KBFILES.splice(i, 1, row)
}

/**
 * 行级下载分配 (后端 KbFileWriteController#assign, 复用 act:kbfile.upload 一把锁)。
 * 成功用回值 {row} 原位覆写 KBFILES (分配只编辑既有行, 不 unshift); 失败抛原句不动数组。
 */
export async function assignKbFile(input: KbFileAssignInput): Promise<KbFileRow> {
  const d = await writeCall<{ row?: Record<string, unknown> }>(
    '/kbfile/assign',
    { method: 'POST', body: JSON.stringify(input) },
    '保存规章制度分配',
  )
  const raw = d.row
  if (!raw) throw new Error('保存规章制度分配失败')
  const row = rowToKbFile(raw)
  applyAssignedRow(row)
  return row
}

/** 批量分配载体 (ids 多个; 覆盖式写入) */
interface KbFileAssignBatchInput {
  ids: string[]
  deptIds: string[]
  userIds: string[]
  roleIds: string[]
}

/**
 * 批量下载分配 (后端 KbFileWriteController#assignBatch, 单事务覆盖):
 * 成功用回值 {rows} 逐行回灌 KBFILES; 失败抛原句不动数组。
 */
export async function assignKbFiles(input: KbFileAssignBatchInput): Promise<KbFileRow[]> {
  const d = await writeCall<{ rows?: Record<string, unknown>[] }>(
    '/kbfile/assign/batch',
    { method: 'POST', body: JSON.stringify(input) },
    '保存规章制度分配',
  )
  if (!Array.isArray(d.rows)) throw new Error('保存规章制度分配失败')
  const rows = d.rows.map(rowToKbFile)
  rows.forEach(applyAssignedRow)
  return rows
}

/**
 * 删除 (双语义物理删: 删自己的无需点 / 删他人要 act:kbfile.deleteAny, 后端方法内动态判)。
 * mock 轨不发请求 —— 本域零种子 (KB6 起), 视图删的都是真轨行, 就地移除数组槽位。
 */
export async function removeKbFile(id: string): Promise<void> {
  if (!KBFILES_API_ON) {
    const i = KBFILES.findIndex((r) => r.id === id)
    if (i >= 0) KBFILES.splice(i, 1)
    return
  }
  await writeCall<unknown>(`/kbfile/delete?id=${encodeURIComponent(id)}`, { method: 'DELETE' }, '删除规章制度')
  const i = KBFILES.findIndex((r) => r.id === id)
  if (i >= 0) KBFILES.splice(i, 1)
}

/** focus 聚焦态判定 (纯函数, vitest 钉): '' / 缺参 = 无聚焦意图, 不炸不提示 */
export function focusIdOf(query: Record<string, unknown>): string {
  return String(query.focus ?? '').trim()
}

/**
 * 聚焦行在筛选+排序后的清单里的落位: 行序号 → 页码 (1-based)。找不到 = null (视图 toast「可能已被删除」)。
 * 行号照「新在前」口径由调用方的 filtered 序决定, 这里只算页码 (KB7 可测面抽纯函数钉)。
 */
export function focusPageOf(index: number, pageSize: number): number | null {
  if (index < 0 || pageSize <= 0) return null
  return Math.floor(index / pageSize) + 1
}