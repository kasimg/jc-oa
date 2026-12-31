<script setup lang="ts">
// 签字段权限区 (FA5, 设计稿 field-acl-registry §3.4) — 占「角色权限配置」页内「字段权限」页签, 与功能点树共用右侧角色选择
// 数据源 = FA4 读写端点 /api/sysadmin/role-field-acl: 覆盖行原文 + 全登记字段生效态/来源层, 判定全在服务端
// (resolveTraced 单源), 本区只做配置界面 —— 不建 schema 显隐层, 字段显隐完全由响应形状承载 (定案原文)
// 三态选择改的是「该角色对该字段的覆盖值」, 选「跟随默认」即不入覆盖行; 全部跟随 + 保存 = 空表删覆盖行回落
// R1 翻案 (走查反馈): money 短路已废, 所有角色所有登记字段都可配, 来源层只有覆盖/基线/登记三层
// 金额类 (HIDE 登记) 行可展开全角色查看: 逐角色现查读端点, 按 code 缓存在组件内; 表体走 usePager 分页
import { computed, ref, shallowRef, watch } from 'vue'
import { AlertTriangle, Check, ChevronDown, ChevronRight } from 'lucide-vue-next'
import { toast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import OaSearch from '@/components/OaSearch.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import {
  FIELD_CATEGORY_LABELS,
  FIELD_SOURCE_LABELS,
  FIELD_STATE_LABELS,
  SYS_ROLES,
  fetchRoleFieldAcl,
  saveRoleFieldAcl,
  type RoleFieldAcl,
  type SysRole,
} from '@/data/sysadmin'
import { FIELD_LABELS, READ_KEY_LABELS } from '@/biz/fieldAcl'
import { PT } from '@/permPoints'

const props = defineProps<{ role: SysRole | null }>()

// P2 按钮闸 (刀5-F2): 保存走 /sysadmin/role-field-acl, 角色族点 (权限配置抽屉保存钮同一判据)
const auth = useAuthStore()
const view = ref<RoleFieldAcl | null>(null)
const loading = ref(false)
const saving = ref(false)
const err = ref('')
// 三态选择待存值: 键 = '<readKey>.<field>', '' = 跟随默认 (不入覆盖行)
const pending = ref<Record<string, string>>({})
// 展开全角色查看的金额字段键 (一次一只); 全角色视图按角色 code 缓存
const expanded = ref('')
const peers = ref(new Map<string, RoleFieldAcl>())
const peersLoading = ref(false)

interface AclRowVm {
  key: string
  readKey: string
  field: string
  state: string
  source: string
  /** 二级分类原值 (B1b 起后端透出, '' = 未分类) */
  category: string
  /** 金额类 = HIDE 登记 (登记默认态 HIDE 且未被更高层翻起), 可展开全角色查看 */
  moneyClass: boolean
}

const rows = computed<AclRowVm[]>(() =>
  (view.value?.fields ?? []).map((f) => ({
    key: `${f.readKey}.${f.field}`,
    readKey: f.readKey,
    field: f.field,
    state: f.state,
    source: f.source,
    category: f.category ?? '',
    moneyClass: f.state === 'HIDE' && f.source === 'registered',
  })))

// B0-② 搜索: 匹配「模块+字段」中文标签与键名, 空格分隔多词取交集; 本地过滤, 零后端 (定案原文)
const search = ref('')
const filtered = computed<AclRowVm[]>(() => {
  const q = search.value.trim().toLowerCase()
  if (!q) return rows.value
  const terms = q.split(/\s+/)
  return rows.value.filter((r) => {
    const hay = `${READ_KEY_LABELS[r.readKey] ?? r.readKey} ${r.readKey} ${FIELD_LABELS[r.field] ?? r.field} ${r.field}`.toLowerCase()
    return terms.every((t) => hay.includes(t))
  })
})

// B1b 分组激活: 组名吃 server FieldAclCategoryConstants 六类中文标签镜像, 未挂分类归「未分类」; 组序 = 首现序
const UNCATEGORIZED = '未分类'
const catLabel = (category: string): string =>
  category === '' ? UNCATEGORIZED : FIELD_CATEGORY_LABELS[category] ?? category

// B1b 分类筛选: 选项 = 数据里真出现的分类标签 (自适应, 不造假数据); SYSTEM 类灰显锁定不可配 (§七-5)
const catFilter = ref('') // '' = 全部分类
const catOptions = computed<string[]>(() => {
  const seen: string[] = []
  for (const r of rows.value) {
    const label = catLabel(r.category)
    if (!seen.includes(label)) seen.push(label)
  }
  return seen
})
const catFiltered = computed<AclRowVm[]>(() =>
  catFilter.value === '' ? filtered.value : filtered.value.filter((r) => catLabel(r.category) === catFilter.value))
const locked = (r: AclRowVm): boolean => r.category === 'system'

// 下拉换装 OaSelect (2026-11-05 全仓统一刀): 分类筛选「全部分类」搬 placeholder (2026-11-07);
// 覆盖三态固定档词面照原 option, 头格 v:''「跟随默认」= 不入覆盖行 (pending 判 '' 同源)
const catSelectOpts = computed(() => [...catOptions.value.map((c) => ({ v: c, t: c }))])
const stateSelectOpts = [
  { v: '', t: '跟随默认' },
  { v: 'HIDE', t: '隐藏' },
  { v: 'MASK', t: '掩码' },
  { v: 'VISIBLE', t: '明文' },
]

type AclVm = AclRowVm & { isGroupHead?: boolean }

const aclCols: OaCol<AclVm>[] = [
  {
    key: 'field',
    title: '字段',
    filterType: 'text',
    filterValue: (r) => `${READ_KEY_LABELS[r.readKey] ?? r.readKey} · ${FIELD_LABELS[r.field] ?? r.field} (${r.readKey}.${r.field})`,
    sortValue: (r) => `${r.readKey}.${r.field}`,
  },
  {
    key: 'state',
    title: '生效态',
    width: 'w-[90px]',
    filterType: 'enum',
    filterValue: (r) => FIELD_STATE_LABELS[r.state] ?? r.state,
  },
  {
    key: 'source',
    title: '来源层',
    width: 'w-[190px]',
    filterType: 'enum',
    filterValue: (r) => FIELD_SOURCE_LABELS[r.source] ?? r.source,
    tdClass: 'text-[12.5px] text-ink-2',
    text: (r) => (r.isGroupHead ? '' : FIELD_SOURCE_LABELS[r.source] ?? r.source),
  },
  { key: 'cover', title: '覆盖选择', width: 'w-[150px]', filterable: false, sortable: false },
]

const {
  colFilters,
  sort,
  filteredRows: headerFiltered,
  conflictCols,
  facetLoader,
  filterEpoch,
} = useTableHeaderFilter(() => catFiltered.value, () => aclCols, {
  topFilterKey: () => [search.value, catFilter.value, props.role?.code],
})

const aclPage = shallowRef(1)
const aclPageSize = shallowRef(10)
const aclRows = computed<AclVm[]>(() => {
  const out: AclVm[] = []
  const seen = new Set<string>()
  for (const r of headerFiltered.value) {
    const label = catLabel(r.category)
    if (!seen.has(label)) {
      seen.add(label)
      out.push({ ...r, isGroupHead: true, key: `head-${r.key}` })
    }
    out.push(r)
  }
  return out
})
watch([search, catFilter], () => {
  aclPage.value = 1
})

const groupLabel = (r: AclRowVm): string => catLabel(r.category)

function aclRowClass(r: AclVm): string {
  return r.isGroupHead ? 'bg-panel-2' : ''
}

function aclRowKey(r: AclVm): string {
  return r.key
}

/** 展开键集 (单开): expanded 单值翻键集, 只对非组头行生效 */
const expandedKeys = computed<string[]>(() => (expanded.value === '' ? [] : [expanded.value]))

function toggleExpand(key: string): void {
  const next = expanded.value === key ? '' : key
  expanded.value = next
  if (next !== '') void loadPeers()
}

const overrideCount = computed(() => Object.values(pending.value).filter((v) => v !== '').length)

async function load(code: string): Promise<void> {
  loading.value = true
  err.value = ''
  expanded.value = ''
  aclPage.value = 1
  try {
    const v = await fetchRoleFieldAcl(code)
    view.value = v
    const override: Record<string, string> = {}
    for (const e of v.override) override[e.key] = e.state
    const next: Record<string, string> = {}
    for (const f of v.fields) next[`${f.readKey}.${f.field}`] = override[`${f.readKey}.${f.field}`] ?? ''
    pending.value = next
  } catch (e) {
    view.value = null
    pending.value = {}
    err.value = e instanceof Error ? e.message : String(e)
  } finally {
    loading.value = false
  }
}

watch(() => props.role?.code, (code) => {
  if (code) void load(code)
}, { immediate: true })

async function loadPeers(): Promise<void> {
  const missing = SYS_ROLES.filter((r) => r.code !== view.value?.role && !peers.value.has(r.code)).map((r) => r.code)
  if (missing.length === 0) return
  peersLoading.value = true
  const results = await Promise.allSettled(missing.map((c) => fetchRoleFieldAcl(c)))
  missing.forEach((code, i) => {
    const r = results[i]
    if (r?.status === 'fulfilled') peers.value.set(code, r.value)
  })
  peersLoading.value = false
}

/** 展开区的全角色行: 当前角色吃手上这份视图, 其余走缓存 (缺 = 读取中/失败) */
const peerRows = computed<{ name: string, text: string }[]>(() => {
  if (expanded.value === '') return []
  const out: { name: string, text: string }[] = []
  for (const r of SYS_ROLES) {
    const v = r.code === view.value?.role ? view.value : peers.value.get(r.code)
    if (!v) {
      out.push({ name: r.name, text: peersLoading.value ? '读取中…' : '读取失败' })
      continue
    }
    const hit = v.fields.find((f) => `${f.readKey}.${f.field}` === expanded.value)
    out.push(hit
      ? { name: r.name, text: `${FIELD_STATE_LABELS[hit.state] ?? hit.state}（${FIELD_SOURCE_LABELS[hit.source] ?? hit.source}）` }
      : { name: r.name, text: '未登记' })
  }
  return out
})

async function save(): Promise<void> {
  if (!props.role || saving.value || !view.value) return
  saving.value = true
  err.value = ''
  try {
    const fields: Record<string, string> = {}
    for (const [k, v] of Object.entries(pending.value)) if (v !== '') fields[k] = v
    const v = await saveRoleFieldAcl(props.role.code, fields)
    view.value = v
    const override: Record<string, string> = {}
    for (const e of v.override) override[e.key] = e.state
    for (const f of v.fields) pending.value[`${f.readKey}.${f.field}`] = override[`${f.readKey}.${f.field}`] ?? ''
    toast('字段权限已保存 —— 该角色成员下次拉取数据即生效')
    expanded.value = ''
  } catch (e) {
    // 拒写 (SYS-0112 未登记 / SYS-0113 态值非法 / SYS-0114 并发撞行 / SYS-0115 系统键锁定) 走后端 envelope 文案原文
    toast(e instanceof Error ? e.message : String(e), 'err')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <div class="card">
    <!-- 头部含保存钮 (走查 Q8 收尾): 面板落在外层滚动区内, 头部 sticky 保持保存恒可见 -->
    <div class="sticky top-0 z-[var(--z-sticky)] flex items-start justify-between gap-3 border-b border-line bg-bg px-[18px] pb-3 pt-4">
      <div>
        <div class="text-[15px] font-bold">
          签字段权限 · {{ role?.name || '—' }}
        </div>
        <div class="mt-0.5 text-[12.5px] text-ink-3">
          已覆盖 <span class="num font-bold text-ink">{{ overrideCount }}</span> 项
        </div>
      </div>
      <button
        v-if="auth.hasPoint(PT['role'])"
        class="btn primary sm shrink-0"
        :disabled="saving || loading || !view"
        @click="save"
      >
        <Check class="h-[14px] w-[14px]" /> 保存
      </button>
    </div>

    <div
      v-if="err"
      class="mx-[18px] mb-1 flex items-center gap-2 rounded-[9px] bg-down-soft px-4 py-2.5 text-[12.5px] font-semibold text-down"
    >
      <AlertTriangle class="h-[15px] w-[15px] shrink-0" />
      <span>{{ err }}</span>
    </div>

    <div class="border-t border-line">
      <div
        v-if="!loading && rows.length"
        class="flex items-center gap-2 px-[18px] py-2.5"
      >
        <OaSearch
          v-model="search"
          :size="36"
          width="l"
          placeholder="搜索模块 / 字段（中文名或键名，空格分隔多词）"
          data-test="acl-search"
        />
        <OaSelect
          v-model="catFilter"
          class="iw-s"
          size="md"
          placeholder="全部分类"
          :options="catSelectOpts"
          data-test="acl-cat"
        />
      </div>
      <div
        v-if="loading"
        class="px-[18px] py-4 text-[12.5px] text-ink-3"
      >
        读取中…
      </div>
      <div
        v-else-if="rows.length === 0"
        class="px-[18px] py-4 text-[12.5px] text-ink-3"
      >
        {{ err ? '字段登记簿不可用' : '登记簿没有字段条目' }}
      </div>
      <div
        v-else-if="catFiltered.length === 0"
        class="px-[18px] py-4 text-[12.5px] text-ink-3"
      >
        没有匹配「{{ search || catFilter }}」的字段
      </div>
      <OaTable
        v-else
        v-model:page="aclPage"
        v-model:page-size="aclPageSize"
        v-model:col-filters="colFilters"
        v-model:sort="sort"
        header-filter
        :facet-loader="facetLoader"
        :conflict-cols="conflictCols"
        :filter-epoch="filterEpoch"
        :cols="aclCols"
        :rows="aclRows"
        :row-key="aclRowKey"
        :row-class="aclRowClass"
        :expanded-keys="expandedKeys"
      >
        <template #cell-field="{ row }">
          <div
            v-if="row.isGroupHead"
            class="text-[12px] font-semibold text-ink-2"
          >
            {{ groupLabel(row) }}
          </div>
          <template v-else>
            <div
              class="text-[13px]"
              :class="locked(row) ? 'text-ink-3' : 'text-ink'"
            >
              {{ READ_KEY_LABELS[row.readKey] ?? row.readKey }} · {{ FIELD_LABELS[row.field] ?? row.field }}
            </div>
            <div class="font-mono text-[11.5px] text-ink-3">
              {{ row.readKey }}.{{ row.field }}
            </div>
          </template>
        </template>
        <template #cell-state="{ row }">
          <span
            v-if="!row.isGroupHead"
            class="font-semibold"
            :class="row.state === 'VISIBLE' ? 'text-ink' : 'text-warn'"
          >{{ FIELD_STATE_LABELS[row.state] ?? row.state }}</span>
        </template>
        <template #cell-cover="{ row }">
          <div
            v-if="!row.isGroupHead"
            class="flex items-center gap-2"
          >
            <OaSelect
              v-model="pending[row.key]"
              class="iw-s"
              size="sm"
              :options="stateSelectOpts"
              :data-key="row.key"
              :disabled="locked(row)"
            />
            <span
              v-if="locked(row)"
              class="shrink-0 text-[11.5px] text-ink-3"
            >系统键锁定</span>
            <button
              v-if="row.moneyClass"
              class="btn blue sm shrink-0"
              @click="toggleExpand(row.key)"
            >
              <component
                :is="expanded === row.key ? ChevronDown : ChevronRight"
                class="h-[13px] w-[13px]"
              /> 全角色
            </button>
          </div>
        </template>
        <template #expand="{ row }">
          <div
            v-if="!row.isGroupHead"
            class="text-[12px] text-ink-3"
          >
            「{{ row.key }}」各角色生效态：
          </div>
          <div
            v-if="!row.isGroupHead"
            class="mt-1.5 flex flex-wrap gap-x-5 gap-y-1 text-[12.5px] text-ink-2"
          >
            <span
              v-for="p in peerRows"
              :key="p.name"
            ><b class="font-semibold text-ink">{{ p.name }}</b>：{{ p.text }}</span>
          </div>
        </template>
      </OaTable>
    </div>
  </div>
</template>
