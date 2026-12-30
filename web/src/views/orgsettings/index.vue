<script setup lang="ts">
// 组织设置页 /org/settings — 租户组织开关 (7 键只读) + 数据范围勾选树。
// 开关原站 GET-only; 数据范围按类整类覆盖保存 (selectAll=true 清空明细)。
// 合同主体与业务线沙箱无实体源, 恒空占位。契约照 server OrgSettingController。
import { computed, reactive, ref } from 'vue'
import DeptTree, { type DeptTreeNode } from '@/components/DeptTree.vue'
import PageHeader from '@/components/PageHeader.vue'
import CenterTabs from '@/components/CenterTabs.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import {
  ORG_SCOPE, ORG_SWITCHES, loadOrgSwitchAndScope, saveOrgScope,
  type OrgScopeNode, type OrgScopeCategory, type OrgSwitches,
} from '@/data/org'
import { submitWithToast } from '@/stores/toast'

const loading = ref(false)
const loadError = ref('')

interface ScopeDraft { selectAll: boolean }
type ScopeKey = 'dept' | 'work_area'

const scopes = reactive<Record<ScopeKey, ScopeDraft>>({
  dept: { selectAll: false },
  work_area: { selectAll: false },
})

async function load(): Promise<void> {
  loading.value = true
  loadError.value = ''
  try {
    await loadOrgSwitchAndScope()
    applyAllScopes()
  } catch (e) {
    loadError.value = e instanceof Error ? e.message : '读取组织设置失败'
  }
  loading.value = false
}
// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11, 含首挂): 开关+数据范围每次露面现拉
// (原 onMounted 挪 activated, KeepAlive 下首挂双触发不双请求)
useKeepAliveRefresh(() => void load())

// ──── 开关卡 (只读) ────

const SWITCH_ITEMS: Array<{ key: keyof OrgSwitches; label: string }> = [
  { key: 'usedContractCompany', label: '合同主体' },
  { key: 'usedEmpNo', label: '员工工号' },
  { key: 'usedJobGroup', label: '职级分组' },
  { key: 'usedJobLevel', label: '职级' },
  { key: 'usedWorkCity', label: '工作城市' },
  { key: 'usedWorkPlace', label: '工作地点' },
  { key: 'usedWorkType', label: '用工类型' },
]

// ──── 数据范围勾选树 ────

/** 渲染树 (DeptTree 最小接口) + 勾选集 + 子树索引 (勾选含下级的原语义) */
const scopeTrees = reactive<Record<ScopeKey, DeptTreeNode[]>>({ dept: [], work_area: [] })
const scopeChecked = reactive<Record<ScopeKey, string[]>>({ dept: [], work_area: [] })
const scopeSubtree: Record<ScopeKey, Map<string, string[]>> = { dept: new Map(), work_area: new Map() }
const scopeAllIds = reactive<Record<ScopeKey, string[]>>({ dept: [], work_area: [] })

function buildNodes(nodes: OrgScopeNode[]): DeptTreeNode[] {
  return nodes.map((n) => ({ id: n.id, name: n.name, children: buildNodes(n.list) }))
}

/** 建「节点 → 自身及整棵子树 id」索引 (勾父连带勾子的原语义), 返回整棵树全部 id */
function indexSubtree(nodes: DeptTreeNode[], into: Map<string, string[]>): string[] {
  const all: string[] = []
  for (const node of nodes) {
    const below = indexSubtree(node.children ?? [], into)
    into.set(node.id, [node.id, ...below])
    all.push(node.id, ...below)
  }
  return all
}

function collectCheckedIds(nodes: OrgScopeNode[]): string[] {
  const out: string[] = []
  for (const node of nodes) {
    if (node.isSelect) out.push(node.id)
    out.push(...collectCheckedIds(node.list))
  }
  return out
}

function applyScope(key: ScopeKey, cat: OrgScopeCategory): void {
  scopes[key].selectAll = cat.selectAll === true
  scopeTrees[key] = buildNodes(cat.objs)
  scopeSubtree[key] = new Map()
  scopeAllIds[key] = indexSubtree(scopeTrees[key], scopeSubtree[key])
  // 全选态后端给每个节点 isSelect=true, 回填自然全勾 (保存时明细清空, 勾选只作回显)
  scopeChecked[key] = collectCheckedIds(cat.objs)
}

function applyAllScopes(): void {
  applyScope('dept', ORG_SCOPE.dept)
  applyScope('work_area', ORG_SCOPE.workArea)
}

/** 勾/取消节点连带整棵子树 (原 setSubtree 语义; DeptTree 多选只报本节点) */
function onCheckedChanged(key: ScopeKey, ids: string[]): void {
  const before = new Set(scopeChecked[key])
  const after = new Set(ids)
  const out = new Set(before)
  const subtreeOf = (id: string): string[] => scopeSubtree[key].get(id) ?? [id]
  for (const id of after) if (!before.has(id)) for (const x of subtreeOf(id)) out.add(x)
  for (const id of before) if (!after.has(id)) for (const x of subtreeOf(id)) out.delete(x)
  scopeChecked[key] = [...out]
}

/** 全选 = 树全勾 (保存时明细清空, 勾选只作回显); 取消全选 = 清空勾选 */
function onSelectAllChanged(key: ScopeKey): void {
  scopeChecked[key] = scopes[key].selectAll ? [...scopeAllIds[key]] : []
}

const scopeCards = computed(() => [
  { key: 'dept' as ScopeKey, title: '部门范围' },
  { key: 'work_area' as ScopeKey, title: '工作区域范围' },
])

const busyKey = ref<ScopeKey | ''>('')

async function saveScope(key: ScopeKey): Promise<void> {
  if (busyKey.value) return
  busyKey.value = key
  const draft = scopes[key]
  const objectIds = draft.selectAll ? [] : [...scopeChecked[key]]
  if (await submitWithToast(
    () => saveOrgScope(key, draft.selectAll, objectIds),
    '数据范围已保存',
  )) {
    applyAllScopes()
  }
  busyKey.value = ''
}
</script>

<template>
  <div class="space-y-4">
    <!-- 中心子页自绘骨架 (刀3: TabCenter 对 org 退役): 标题 + 中心签 (本页无动作钮) -->
    <PageHeader title="组织架构" />

    <CenterTabs center="org" />

    <div
      v-if="loadError"
      class="rounded-[10px] border border-down/30 bg-down-soft px-3.5 py-2.5 text-[12.5px] text-down"
      role="alert"
    >
      加载失败：{{ loadError }}
      <button
        class="btn xs ml-2"
        @click="load"
      >
        重试
      </button>
    </div>

    <p
      v-if="loading"
      class="rounded-[10px] border border-dashed border-line px-4 py-8 text-center text-[12.5px] text-ink-3"
    >
      加载中…
    </p>

    <template v-else>
      <!-- 开关 (只读) -->
      <section class="card p-4">
        <div class="mb-2 flex items-center justify-between">
          <h2 class="text-[13.5px] font-bold text-ink">
            组织开关
          </h2>
          <span class="badge mute">只读</span>
        </div>
        <div class="grid gap-2.5 sm:grid-cols-2 xl:grid-cols-3">
          <div
            v-for="item in SWITCH_ITEMS"
            :key="item.key"
            class="flex items-start justify-between gap-2 rounded-[10px] border border-line/70 px-3 py-2.5"
          >
            <div class="min-w-0">
              <p class="text-[12.5px] font-semibold text-ink">
                {{ item.label }}
              </p>
            </div>
            <span
              class="badge shrink-0"
              :class="ORG_SWITCHES[item.key] ? 'up' : 'mute'"
            >{{ ORG_SWITCHES[item.key] ? '已启用' : '已关闭' }}</span>
          </div>
        </div>
      </section>

      <!-- 数据范围 -->
      <section
        v-for="card in scopeCards"
        :key="card.key"
        class="card p-4"
      >
        <div class="mb-2 flex items-center justify-between">
          <div>
            <h2 class="text-[13.5px] font-bold text-ink">
              {{ card.title }}
            </h2>
          </div>
          <button
            class="btn primary sm"
            :disabled="busyKey !== ''"
            @click="saveScope(card.key)"
          >
            {{ busyKey === card.key ? '保存中…' : '保存' }}
          </button>
        </div>
        <label class="mb-2 flex cursor-pointer items-center gap-2 text-[12.5px] font-semibold text-ink-2">
          <input
            v-model="scopes[card.key].selectAll"
            type="checkbox"
            class="h-4 w-4 accent-accent"
            @change="onSelectAllChanged(card.key)"
          >
          全选（保存时清空明细）
        </label>
        <p
          v-if="!scopeTrees[card.key].length"
          class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
        >
          暂无可选对象；先建部门或工作区域
        </p>
        <DeptTree
          v-else
          :checked="scopeChecked[card.key]"
          :nodes="scopeTrees[card.key]"
          :disabled="scopes[card.key].selectAll"
          multiple
          @update:checked="onCheckedChanged(card.key, $event)"
        />
      </section>
    </template>
  </div>
</template>
