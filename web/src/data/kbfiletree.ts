// 公司资料树数据层 (任务计划 2026-12-16 切片4) — GET /api/kbfiletree 读端点 + POST /api/kbfile 五写链:
// dir-add / dir-rename / dir-remove / tree-file-add / tree-file-remove (与扁平 kbfiles 域互不相干, 独立资料区)。
// 行 = kb_dir 目录行 (后端 KbDirView: id/parentId/name/files), files = 该目录直属 kb_dir_file 行集
// (KbDirFileView 七键含 path: 下载直链 fileUrl(path) 消费)。读端点与五个写端点的「写后整树」同形
// (照 ExpTree 先例, 前端整键原地覆写)。
// 序: 服务端恒 id asc (KbTreeQueryService 全量展平), 前端不重排; files 数组同 id asc (老在前, 新在后)。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { makeBoot, unwrap, unwrapVoid, type Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'

/** 目录文件行 (wire 形状 = 后端 KbDirFileView; id/size/createdBy 字符串化 Long 直存) */
export interface KbDirFileRow {
  id: string
  name: string
  /** FileStore 落盘相对路径 (biz=kbfile 通道): 下载直链 fileUrl(path) 消费, 鉴权权威在 FileController */
  path: string
  /** 字节数 (后端 Long→string, 前端归一 number 供 sizeText) */
  size: number
  type: string
  /** 上传人 = sys_user.id; 显示名走服务端下发 createdByName (全员可读, 2026-12-17 追加) */
  createdBy: string
  createdByName: string
  createdAt: string
}

/** 目录行 (wire 形状 = 后端 KbDirView; parentId 空 = 根目录; hasPassword/locked 按所属根推导) */
export interface KbDirRow {
  id: string
  parentId: string
  name: string
  /** 目录创建人 = sys_user.id (所有登录用户可见) */
  createdBy: string
  /** 目录创建人显示名 (服务端解析; 查无归空串, 展示兜「用户 #id」) */
  createdByName: string
  /** 所属根目录已设密码 (根与子树行同值; 树行显 Lock 图标) */
  hasPassword: boolean
  /** 当前查看者对该目录被锁 (有密码 && 非管理员 && 非根创建人 && 本会话未解锁; files 被服务端截断空) */
  locked: boolean
  files: KbDirFileRow[]
}

/** reactive 包一层: 换水原地 splice 不换引用, 视图 computed 自然重算 (kbfiles 同款惯例) */
export const KBFILETREE = reactive<KbDirRow[]>([])

export const KBFILETREE_API_ON = domainOn('kbfiletree')

/** 后端文件行 → 前端行: 逐键归一, 缺键兜底 (size 字符串数字转 number, 全缺归 0) */
function fileRowTo(raw: Record<string, unknown>): KbDirFileRow {
  const s = (v: unknown): string => (v == null ? '' : String(v))
  return {
    id: s(raw.id),
    name: s(raw.name),
    path: s(raw.path),
    size: typeof raw.size === 'number' ? raw.size : Number(raw.size ?? 0) || 0,
    type: s(raw.type),
    createdBy: s(raw.createdBy),
    createdByName: s(raw.createdByName),
    createdAt: s(raw.createdAt),
  }
}

/** 后端目录行 → 前端行: files 非 JSON 数组退化 [] (与后端坏值退化同口径), parentId null (根) 归空串;
 *  hasPassword/locked 非 true 一律 false (缺键兜底) */
export function rowToKbDir(raw: Record<string, unknown>): KbDirRow {
  const s = (v: unknown): string => (v == null ? '' : String(v))
  const files = Array.isArray(raw.files) ? raw.files : []
  return {
    id: s(raw.id),
    parentId: s(raw.parentId),
    name: s(raw.name),
    createdBy: s(raw.createdBy),
    createdByName: s(raw.createdByName),
    hasPassword: raw.hasPassword === true,
    locked: raw.locked === true,
    files: (files as Record<string, unknown>[]).map(fileRowTo),
  }
}

/**
 * 触发一次换水 (已开启域开关才有意义)。模块 import 时自动跑一次; 视图露面真重拉走 refreshKbfiletree。
 * rows=null (denyBases 整键不发, supplier 基线) 保持现值不清空; [] 合法真空态照常清空 (OPT-18)。
 */
export const { boot: ensureKbfiletreeBoot, reset: resetKbfiletreeBoot } = makeBoot(KBFILETREE_API_ON, async () => {
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] | null }>>('/kbfiletree'), '读取云盘')
  if (!shell.rows) return
  KBFILETREE.splice(0, KBFILETREE.length, ...shell.rows.map(rowToKbDir))
}, 'kbfiletree')

/** 露面真重拉 (K1 同 refreshKbfiles): 作废 boot 备忘再换水, 失败静默走 BOOT_ERRORS */
export async function refreshKbfiletree(): Promise<void> {
  resetKbfiletreeBoot()
  await ensureKbfiletreeBoot()
}

void ensureKbfiletreeBoot()

// ============================== 写轨 (五链, D4 自闭环) ==============================

/**
 * 写链一次 POST 共用判码: 业务失败折原句抛出; 成功回 data = 写后的整棵树 (List<KbDirView>,
 * 与读键 rows 逐字同形) —— 原地 splice 整键覆写 KBFILETREE, 视图写完不手动补拉 (D4①)。
 */
async function writeTree(path: string, body: Record<string, unknown>, action: string): Promise<void> {
  const env = await post<Envelope<Record<string, unknown>[] | null>>(path, body)
  unwrapVoid(env, action)
  const rows = env.data
  if (!Array.isArray(rows)) return // data=null 的成功不覆写 (保持现值, 不清空)
  KBFILETREE.splice(0, KBFILETREE.length, ...rows.map(rowToKbDir))
}

/** 新增目录/子目录 (parentId 空 = 根)。同名同层/父非法/名超长由服务端拒 (KBF-0006~0009) 原句上抛 */
export async function dirAdd(input: { parentId: string, name: string }): Promise<void> {
  await writeTree('/kbfile/dir-add', input, '新增目录')
}

/** 目录重命名 (同层重名排除自身, 服务端拒 KBF-0008) */
export async function dirRename(input: { id: string, name: string }): Promise<void> {
  await writeTree('/kbfile/dir-rename', input, '重命名目录')
}

/** 删除目录: 子树内有文件拒删带数量 (KBF-0010 零副作用), 空子树连带物理删; 写后回整树覆写 */
export async function dirRemove(input: { id: string }): Promise<void> {
  await writeTree('/kbfile/dir-remove', input, '删除目录')
}

/**
 * 登记文件到目录 (上传本体走 FileController biz=kbfile 通道, 本层只收落盘后的元数据数组):
 * files = [{path,name,size,type}], 空数组/元数据残缺由服务端拒 (KBF-0013/0014)。
 */
export async function treeFileAdd(input: { dirId: string, files: { path: string, name: string, size: number, type: string }[] }): Promise<void> {
  await writeTree('/kbfile/tree-file-add', input, '上传文件')
}

/** 删除目录文件 (双语义: 删自己无需点/删他人要 kbfile.deleteAny, 后端方法内动态判 AUTH-403) */
export async function treeFileRemove(input: { id: string }): Promise<void> {
  await writeTree('/kbfile/tree-file-remove', input, '删除文件')
}

// ---- 根目录密码 (2026-12-17 追加) ----

/** 设置/修改根目录密码 (仅根目录 + 创建人/管理员; 4–20 位; 失败原句 KBF-0017~0019 上抛) */
export async function dirSetPwd(input: { id: string, password: string }): Promise<void> {
  await writeTree('/kbfile/dir-set-pwd', input, '设置目录密码')
}

/** 清除根目录密码 (仅根目录 + 创建人/管理员) = 回无密码全员可见 */
export async function dirClearPwd(input: { id: string }): Promise<void> {
  await writeTree('/kbfile/dir-clear-pwd', input, '清除目录密码')
}

/** 输入目录密码解锁当前登录会话 (错密码 KBF-0020 上抛; 成功回整树 = 解锁视图, 原地覆写) */
export async function dirUnlock(input: { id: string, password: string }): Promise<void> {
  await writeTree('/kbfile/dir-unlock', input, '解锁目录')
}

/** 密码管理权限 (纯函数, vitest 钉): 目录创建人 (createdBy = 当前账号 id) 或管理员才能设/改/清密码
 *  (对标后端 KbTreeValidator.requirePwdManageAllowed; 前端只管显钮, 权威闸在后端) */
export function canManageDirPwd(dir: Pick<KbDirRow, 'createdBy'>, meId: string, admin: boolean): boolean {
  return admin || (meId !== '' && dir.createdBy === meId)
}

// ============================== 纯函数 (视图树渲染 / 删除预检, vitest 钉) ==============================

/** 树节点 = 目录行 + 嵌套 children (视图自绘树渲染形态, orgworkplace areaRows 同款消费) */
export interface KbDirNode {
  id: string
  parentId: string
  name: string
  createdBy: string
  createdByName: string
  hasPassword: boolean
  locked: boolean
  files: KbDirFileRow[]
  children: KbDirNode[]
}

/**
 * 扁平目录行 → 嵌套树 (视图左树渲染单源): parentId 建层, 原序 (服务端 id asc) 保层内稳定。
 * 坏值防御: 指向不存在父的行 (悬空 parentId) 挂根兜底不丢行; parentId 环走不进任何子槽时
 * 同样落根 (孤儿收集), 页面不因坏数据炸/丢行 —— 与后端「库侧 uk 保证无环」不冲突, 只是读侧兜底。
 */
export function buildTree(rows: KbDirRow[]): KbDirNode[] {
  const nodes = new Map<string, KbDirNode>()
  const roots: KbDirNode[] = []
  for (const r of rows) {
    nodes.set(r.id, {
      id: r.id, parentId: r.parentId, name: r.name,
      createdBy: r.createdBy, createdByName: r.createdByName,
      hasPassword: r.hasPassword, locked: r.locked,
      files: r.files, children: [],
    })
  }
  const placed = new Set<string>()
  for (const r of rows) {
    const node = nodes.get(r.id)
    const parent = r.parentId ? nodes.get(r.parentId) : undefined
    if (node && parent && !placed.has(r.id) && !isAncestor(nodes, r.id, r.parentId)) {
      parent.children.push(node)
      placed.add(r.id)
    }
  }
  for (const r of rows) {
    const node = nodes.get(r.id)
    if (node && !placed.has(r.id)) roots.push(node) // 根行 (parentId 空) + 悬空/成环行兜底落根
  }
  return roots
}

/** id 是否是 pid 的祖先/自身 (环检测: 2→1→2 中 2 挂 1 会被拒, 由 isAncestor(2,1) 链到 1 的父 2 判出) */
function isAncestor(nodes: Map<string, KbDirNode>, id: string, pid: string): boolean {
  let cur: string | undefined = pid
  let guard = 0
  while (cur !== undefined && cur !== '' && guard++ < 100) {
    if (cur === id) return true
    cur = nodes.get(cur)?.parentId || undefined
  }
  return false
}

/** 目录子树内文件总数 (删除预检提示用): 自身 files + 全部后代 files 递归求和; 找不到目录 = 0 */
export function subtreeFileCount(tree: KbDirNode[], id: string): number {
  const node = findNode(tree, id)
  if (!node) return 0
  let sum = node.files.length
  const walk = (n: KbDirNode): void => {
    for (const c of n.children) {
      sum += c.files.length
      walk(c)
    }
  }
  walk(node)
  return sum
}

function findNode(tree: KbDirNode[], id: string): KbDirNode | null {
  for (const n of tree) {
    if (n.id === id) return n
    const hit = findNode(n.children, id)
    if (hit) return hit
  }
  return null
}
