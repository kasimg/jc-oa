// 项目列表 5 签数据层 (数据域页签权限 2026-12-17 计划档 §3.1/§3.3): 每签一个服务端裁行分支 + 一个权限点。
// 独立同域子模块 (projects.ts 798 行贴巨文件闸 800 线, 新逻辑放新文件); 单向依赖 projects.ts, 不成环。
// 真轨切签/刷新一律 GET /api/projectTabs?tab=<tab>, 行直入按签缓存供视图直渲染 (前端不按人过滤);
// 失败只清本签为空 + 原句挂 BOOT_ERRORS['projects:<tab>'] 并抛原句 (不回落别的签/PROJECTS 种子, D2)。
import { reactive } from 'vue'
import { get } from '@/api/http'
import { BOOT_ERRORS, bootErrorText, logHydrate, stringsOf, unwrap, type Envelope } from '@/data/helpers'
import { sessionName } from '@/utils/format'
import { PROJ_API_ON, PROJECTS, normalizeRow, type Project } from '@/data/projects'
import { projAssistants, projBizOwners, projPms } from '@/data/projectDerived'

/** 签 key (= GET /api/projectTabs?tab= 取值) */
export type ProjTabKey = 'pm' | 'biz' | 'member' | 'assistant' | 'all'

interface ProjTabDef {
  key: ProjTabKey
  label: string
}

/** 固定顺序 5 签 (渲染序 = 默认签优先级; 无权签不渲染) */
export const PROJ_TABS: readonly ProjTabDef[] = [
  { key: 'pm', label: '我负责的(项目负责人)' },
  { key: 'biz', label: '我负责的(商务负责人)' },
  { key: 'member', label: '我参与的(项目成员)' },
  { key: 'assistant', label: '我参与的(项目助理)' },
  { key: 'all', label: '全部' },
]

/** 签权限点: `project.tab.<tab>` (词表见 permPoints.ts) */
export function projTabPoint(tab: ProjTabKey): string {
  return `project.tab.${tab}`
}

/** 有权限点的签 (固定顺序; 纯函数, 单测直接喂同形谓词) */
export function visibleProjTabs(hasPoint: (point: string) => boolean): ProjTabDef[] {
  return PROJ_TABS.filter((t) => hasPoint(projTabPoint(t.key)))
}

/** 默认签 = 第一个有权限签 (一个都没有 → null, 页面不出签行也不拉数) */
export function defaultProjTab(hasPoint: (point: string) => boolean): ProjTabKey | null {
  return visibleProjTabs(hasPoint)[0]?.key ?? null
}

/** 按签行缓存: 每签一份互不污染 (失败只清本签为空 — 不回落别的签/种子/旧接口) */
export const PROJ_TAB_ROWS = reactive<Record<ProjTabKey, Project[]>>({ pm: [], biz: [], member: [], assistant: [], all: [] })

/** 按签字段 ACL 隐藏列缓存（projects / projectTabs 同口径） */
export const PROJ_TAB_HIDDEN = reactive<Record<ProjTabKey, string[]>>({ pm: [], biz: [], member: [], assistant: [], all: [] })

/** 本签换水错位槽键 (BOOT_ERRORS 键): 错误原句按当前签上屏 */
export function projTabErrorTag(tab: ProjTabKey): string {
  return `projects:${tab}`
}

const tabInflight: Partial<Record<ProjTabKey, Promise<void>>> = {}
const tabSeq: Record<ProjTabKey, number> = { pm: 0, biz: 0, member: 0, assistant: 0, all: 0 }

/** mock 轨 (=域开关关): 按签在本地 PROJECTS 上裁行 (真轨行一律服务端裁, 前端不按人过滤) */
function fillMockTab(tab: ProjTabKey): void {
  const me = sessionName()
  const hit = (p: Project): boolean => {
    switch (tab) {
      case 'pm': return projPms(p).includes(me)
      case 'biz': return projBizOwners(p).includes(me)
      case 'member': return (p.members ?? []).includes(me)
      case 'assistant': return projAssistants(p).includes(me)
      default: return true
    }
  }
  PROJ_TAB_ROWS[tab].splice(0, PROJ_TAB_ROWS[tab].length, ...PROJECTS.filter(hit))
}

/** 拉一签: 响应行直入按签缓存; 失败清本签 + 挂原句错误槽并抛原句 (迟到响应按 tabSeq 丢弃) */
function fetchProjectTab(tab: ProjTabKey): Promise<void> {
  const tag = projTabErrorTag(tab)
  if (!PROJ_API_ON) {
    fillMockTab(tab)
    PROJ_TAB_HIDDEN[tab].splice(0)
    delete BOOT_ERRORS[tag]
    return Promise.resolve()
  }
  const rows = PROJ_TAB_ROWS[tab]
  const hidden = PROJ_TAB_HIDDEN[tab]
  const n = ++tabSeq[tab]
  const p = get<Envelope<{ rows?: Project[] | null; hiddenColumns?: Record<string, unknown> }>>(`/projectTabs?tab=${encodeURIComponent(tab)}`)
    .then((env) => {
      const d = unwrap(env, '读取项目')
      if (tabSeq[tab] !== n) return
      if (d.rows) rows.splice(0, rows.length, ...d.rows.map(normalizeRow))
      const hc = d.hiddenColumns ?? {}
      const nextHidden = stringsOf(hc.projects ?? hc.projectTabs)
      hidden.splice(0, hidden.length, ...nextHidden)
      delete BOOT_ERRORS[tag]
    })
    .catch((e: unknown) => {
      const msg = bootErrorText(e)
      if (tabSeq[tab] === n) {
        rows.splice(0)
        hidden.splice(0)
        BOOT_ERRORS[tag] = msg
        logHydrate(tag, e)
      }
      throw new Error(msg)
    })
    .finally(() => {
      if (tabInflight[tab] === p) delete tabInflight[tab]
    })
  tabInflight[tab] = p
  return p
}

/** 切签/露面拉某一签 (同签在飞单飞去重; 每切一次真发, 按签缓存行另存供直渲染) */
export function ensureProjectTabBoot(tab: ProjTabKey): Promise<void> {
  return tabInflight[tab] ?? fetchProjectTab(tab)
}

/** 刷新当前签 (页头刷新钮): 作废在飞槽真发一次, 旧响应按 tabSeq 丢弃 */
export function refreshProjectTab(tab: ProjTabKey): Promise<void> {
  return fetchProjectTab(tab)
}
