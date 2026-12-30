<script setup lang="ts">
// 菜单管理页签 (L01, 2026-10-02) — 只读清单: 侧边栏由代码固定, 本页不提供编辑/启停/排序/留痕
// 依据用户裁决「不要做任何有关停用菜单的逻辑」; 分组/入口/被角色引用均从权限树与角色表现算 (data/sysmenu)
// UI10 (2026-10-14 甲方拍板): 停用的菜单摊到页头汇总 (纯展示, 不加启停 —— L01 只读纪律不动)
// MN1 (2026-10-19): 分组卡片+表格 改拍平树 (grp→menu 两级, 渲染手法照权限树); 折叠复用 perm-tree 的
// collapsedNodes 单源 —— 节点 k 与功能点树同名, 两页折叠态自然一致; 菜单行带挂载权限点计数 (desc 索引现算)。
// MN2 (2026-10-19): 加关键字筛选 (菜单名 t / 路径 url, 大小写不敏感, 两级树组件内现算不强引 filterPermTree):
// 只裁渲染行, 绝不写 collapsedNodes —— 过滤按全树搜索 (收起的分组里也搜得到), 命中 grp 行强制视为展开,
// 清空恢复原折叠态。仍只读: 无复选框/保存/启停/排序 (L01 不动)。
import { computed, ref, type Component } from 'vue'
import {
  AlertTriangle,
  Bell,
  Box,
  ChevronDown,
  ChevronRight,
  Clock,
  Contact,
  FileText,
  Folder,
  FolderTree,
  History,
  GitBranch,
  Landmark,
  LayoutGrid,
  Receipt,
  Search,
  Send,
  Settings,
  Tag,
  Target,
  TrendingUp,
  Truck,
  Users,
  Wallet,
  BookOpen,
} from 'lucide-vue-next'
import { collapsedNodes, collapseAllNodes, expandAllNodes, PERM_TREE, permIndex, toggleNode, type PermNode } from '@/data/perm-tree'
import { disabledMenuNodes, disabledMenuText, pageOf, roleNamesOf } from '@/data/sysmenu'

// 图标名 → 组件 (原站用自有图标集, 本仓取 lucide 近似; 未知名回落 FileText)
const ICONS: Record<string, Component> = {
  grid: LayoutGrid,
  id: Contact,
  users: Users,
  receipt: Receipt,
  folder: Folder,
  'folder-tree': FolderTree, // 公司资料树 (V323 icon=folder-tree 同值; 盲审补, 缺则回落 help)
  history: History, // 业务时间线 (V355 icon=history 同值)
  'book-open': BookOpen, // 项目月度对账台账 (V364 icon=book-open 同值)
  'alert-triangle': AlertTriangle, // 对账异常中心 (V371 icon=alert-triangle 同值)
  target: Target,
  chart: TrendingUp,
  truck: Truck,
  wallet: Wallet,
  send: Send,
  bank: Landmark,
  tag: Tag,
  box: Box,
  bell: Bell,
  clock: Clock,
  flow: GitBranch,
  cog: Settings,
  help: FileText,
}
const iconOf = (key: string): Component | undefined => ICONS[pageOf(key)?.icon ?? ''] ?? ICONS.help

// 拍平树 (照权限树): permIndex rows 已按折叠态裁掉折叠节点的后代, 这里只留 grp/menu 两级 (page/act 行不进本页)
const FLAT = computed(() => permIndex())

/** 树行视图: grp 行 = 分组名 + 入口数; menu 行 = 页面绑定 + 权限点计数 + 被角色引用 (行上无任何写控件) */
interface MenuRowView {
  k: string
  t: string
  depth: number
  grp: boolean
  children: number
  collapsed: boolean
  icon: Component | undefined
  url: string | undefined
  unboundKey: string | undefined
  points: number
  roles: string
}

/** 行视图组装 (拍平行/过滤行共用一份口径); collapsed 照折叠集原判定, 过滤分支另行覆盖 */
function rowView(node: PermNode, depth: number): MenuRowView {
  const grp = node.group === true
  const key = node.k.slice('menu:'.length)
  const page = grp ? undefined : pageOf(key)
  return {
    k: node.k,
    t: node.t,
    depth,
    grp,
    children: node.children?.length ?? 0,
    collapsed: collapsedNodes.has(node.k),
    icon: grp ? undefined : iconOf(key),
    url: page?.url,
    unboundKey: page ? undefined : key,
    points: grp ? 0 : (FLAT.value.desc.get(node.k)?.length ?? 0),
    roles: grp ? '' : roleNamesOf(key),
  }
}

const ROWS = computed<MenuRowView[]>(() =>
  FLAT.value.rows
    .filter((r) => r.node.group === true || r.node.k.startsWith('menu:'))
    .map((r) => rowView(r.node, r.depth)),
)

// MN2 关键字筛选 (照 PF 批语义, 两级树组件内现算): 只裁渲染行, 绝不写 collapsedNodes。与 PF 的差别在行源 ——
// 本树只有两级, 收起一个分组它的菜单行就不在拍平行里了, 按 PF 那样裁拍平行会让「收起全部再搜索」永远空手,
// 故过滤按 PERM_TREE 全树现搜: 命中 menu 行 (t/url 含关键字) + 其 grp 头必现, grp 自身 t 命中整组保留;
// 渲染出的 grp 行强制视为展开 (覆盖判定, 折叠集不动), 清空即回 ROWS 原折叠态
const query = ref('')
const filtering = computed(() => query.value.trim() !== '')
const VIEW_ROWS = computed<MenuRowView[]>(() => {
  if (!filtering.value) return ROWS.value
  const q = query.value.trim().toLowerCase()
  const out: MenuRowView[] = []
  for (const g of PERM_TREE) {
    if (g.group !== true) continue
    const gHit = g.t.toLowerCase().includes(q)
    const kids = (g.children ?? []).filter(
      (m) => m.k.startsWith('menu:')
        && (gHit || m.t.toLowerCase().includes(q) || (pageOf(m.k.slice('menu:'.length))?.url ?? '').toLowerCase().includes(q)),
    )
    if (!gHit && kids.length === 0) continue
    out.push({ ...rowView(g, 0), collapsed: false })
    for (const m of kids) out.push(rowView(m, 1))
  }
  return out
})

// 停用节点摊到页头: 藏在分组卡片里的停用态没人会翻到 (UI10); 空数组 = 现值全启用, 提示不常驻
const disabled = computed(() => disabledMenuNodes())
const disabledText = computed(() => disabledMenuText(disabled.value))
</script>

<template>
  <div class="mt-4">
    <div
      v-if="disabled.length > 0"
      class="mb-4 flex items-start gap-2.5 rounded-sm border border-warn/30 bg-warn-soft px-4 py-3 text-[12.5px] leading-[1.7] text-warn"
    >
      <AlertTriangle class="mt-0.5 h-[15px] w-[15px] shrink-0" />
      <div>
        有 <b>{{ disabled.length }}</b> 个菜单处于<b>停用</b>状态：{{ disabledText }}。
      </div>
    </div>

    <section class="card mb-4 overflow-hidden">
      <div class="flex items-start justify-between gap-3 px-[18px] pb-3 pt-4">
        <div>
          <div class="text-[15px] font-bold">
            菜单树
          </div>
        </div>
        <div class="flex shrink-0 items-center gap-2">
          <div class="relative">
            <Search class="absolute left-[9px] top-1/2 h-[15px] w-[15px] -translate-y-1/2 text-ink-3" />
            <input
              v-model="query"
              class="inp h-9 iw-m rounded-[9px] pl-9 text-[13px]"
              placeholder="搜菜单名/路径"
            >
          </div>
          <button
            class="btn sm"
            @click="expandAllNodes"
          >
            全部展开
          </button>
          <button
            class="btn sm"
            @click="collapseAllNodes"
          >
            全部收起
          </button>
        </div>
      </div>

      <div class="max-h-[560px] overflow-y-auto border-t border-line px-[18px] py-4">
        <div
          v-if="filtering && VIEW_ROWS.length === 0"
          class="py-10 text-center text-[13px] text-ink-3"
        >
          没有匹配的菜单
        </div>
        <div
          v-for="row in VIEW_ROWS"
          :key="row.k"
          class="flex items-center gap-2.5 py-[5px]"
          :style="{ paddingLeft: `${row.depth * 26}px` }"
        >
          <!-- 折叠箭头: 复用 perm-tree 折叠集 (k 与功能点树同名), 本只读页唯一的行内交互 -->
          <button
            v-if="row.children > 0"
            class="shrink-0 cursor-pointer text-ink-3 hover:text-ink"
            :aria-label="row.collapsed ? '展开' : '收起'"
            @click="toggleNode(row.k)"
          >
            <component
              :is="row.collapsed ? ChevronRight : ChevronDown"
              class="h-[13px] w-[13px]"
            />
          </button>
          <span
            v-else
            class="w-[13px] shrink-0"
          />
          <template v-if="row.grp">
            <Folder class="h-[15px] w-[15px] shrink-0 text-ink-3" />
            <span class="text-[13px] font-bold text-ink">{{ row.t }}</span>
            <span class="text-[11.5px] text-ink-3">{{ row.children }} 个入口</span>
          </template>
          <template v-else>
            <span class="grid h-7 w-7 shrink-0 place-items-center rounded-[9px] bg-accent-soft text-accent">
              <component
                :is="row.icon"
                class="h-[14px] w-[14px]"
              />
            </span>
            <b class="shrink-0 text-[13px]">{{ row.t }}</b>
            <span
              v-if="row.url"
              class="min-w-0 flex-1 truncate font-mono text-[11.5px] text-ink-3"
            >{{ row.url }}</span>
            <span
              v-else
              class="min-w-0 flex-1 truncate text-[12px] text-warn"
            >菜单键 {{ row.unboundKey }} 没有对应页面，侧边栏上不显示</span>
            <span class="shrink-0 text-[11.5px] text-ink-3">{{ row.points }} 个权限点</span>
            <span
              v-if="row.roles"
              class="w-[220px] shrink-0 truncate text-[12px]"
              :title="row.roles"
            >{{ row.roles }}</span>
            <span
              v-else
              class="w-[220px] shrink-0 truncate text-[12px] text-ink-3"
            >未被任何角色引用</span>
          </template>
        </div>
      </div>
    </section>
  </div>
</template>
