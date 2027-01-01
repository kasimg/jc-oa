<script setup lang="ts">
// 支出分类 /exptree —— 原站同步 F96（diff-R15 §4），页面结构逐块照 SRC web/src/pages/ExpTree.vue
// 这一页管的是成本看板的口径本身：树一改，所有历史流水的第一层归属跟着改，
// 所以删除卡得很死 —— 被流水或报销引用过的节点只能「停用」（=不出现进挂点候选），不可物理删。
// 上线线 L05 起接真后端 (契约 docs/api-contracts/fin.md §2)：三读键 expTree/expMap/costHook 随
// fin 域 bootstrap 换水 (与 /bank 同一发请求)，六条写链走 exptree.ts 的 POST /api/exp/*，
// 成功后整键原地覆写、失败抛服务端原句落进本页既有行内文案。缺省域开关关 ('mock' 轨) 时仍是本地 mutate。
// 写闸在后端 (act:exp.tree / act:exp.map，越权回 HTTP 403)；前端按钮显隐 = 后端 resolved 权限集纯映射
// (2026-10-18 Q2 定案替代旧「不置灰」句)，判定只走 stores/auth hasPoint。
import { computed, reactive, ref, shallowRef } from 'vue'
import { Check, Info, Plus, Save, X } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import Drawer from '@/components/Drawer.vue'
import ListPane from '@/components/ListPane.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import {
  COST_HOOKS, COST_HOOK_LOGS, COST_HOOK_STATE, EXP_MAP, EXP_TREE,
  checkHooks, expAdd, expChildren, expDeleteBlock, expIsLeaf, expMapRemove, expMapSave,
  expPathText, expRemove, expRename, expRoots, expSaveHooks, expUsedBy, matchExpNote,
} from '@/data/exptree'
import type { ExpMapRow, ExpNode } from '@/data/exptree'
import { BANK_FLOWS, flowL1 } from '@/data/banks'
import { ensureFinBoot, refreshFin } from '@/data/costledger'
import { REIMBURSEMENTS } from '@/data/reimbursements'
import { sessionName } from '@/utils/format'
import { toast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

// P2 按钮闸 (刀5-F6): 树写钮 (新增一级/调整挂点/加子项/改名/删除)=exp.tree 对 /api/exp/tree-add|
// hook-save|tree-rename|tree-remove; 备注映射 (新增/编辑/删除)=exp.map 对 map-save|map-remove。
// 弹窗内提交钮不重复闸; 展开钮/自检 input 纯读不闸。seed 树点 act:exp.tree/act:exp.map 同名对齐。
const auth = useAuthStore()

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11, 含首挂): refreshFin 真发 GET —— 支出分类树/
// 备注映射/分类挂点露面见最新; 原视图挂载兜底挪进 activated (首启不双请求), 失败静默走 BOOT_ERRORS
useKeepAliveRefresh(() => void refreshFin())

/** 写链失败回落文案: 两轨抛的都是本行的人话句子 (与后端 EXP-0001~0016 逐字同句), 原样显示不再改写 */
function failText(e: unknown): string {
  return e instanceof Error && e.message ? e.message : '保存失败'
}

/* ═══ 引用面（删除判定与「被引用 N 次」）：流水挂 detailNode 或一级前缀，报销挂定档用途 ═══ */
const flowRefs = computed(() => BANK_FLOWS.map((f) => ({ detailNode: f.detailNode, l1: flowL1(f) })))
const reimRefs = computed(() => REIMBURSEMENTS.map((r) => ({ node: r.node })))
function deleteBlock(id: string): string {
  return expDeleteBlock(EXP_TREE, id, { expMap: EXP_MAP, bankFlows: flowRefs.value, reimbursements: reimRefs.value })
}
const usedBy = (id: string): number => expUsedBy(id, { bankFlows: flowRefs.value, reimbursements: reimRefs.value })
const pathOf = (id: string): string => expPathText(EXP_TREE, id)
const nodeExists = (id: string): boolean => EXP_TREE.some((x) => x.id === id)
/** 只能挂到启用的节点上，停用的不进下拉 —— 进了就等着被选中 */
const hookOptions = computed(() => EXP_TREE.filter((x) => x.enabled !== false))
// 表单下拉换装 OaSelect (2026-11-05 全仓统一刀): 候选取自分类树台账, 留打字搜索;
// 挂点两键恒有值 (开窗即落 COST_HOOK_STATE), 不设空槽
const hookSelectOpts = computed(() => hookOptions.value.map((x) => ({ v: x.id, t: pathOf(x.id) })))

/* ═══ 挂点卡 ═══ */
const hookDlg = ref<{ settle: string, salary: string } | null>(null)
const { isDirty: hookDirty } = useFormDirty(
  () => ({ settle: hookDlg.value?.settle ?? '', salary: hookDlg.value?.salary ?? '' }),
  () => !!hookDlg.value,
)
const hookErr = ref('')
function openHooks(): void {
  hookErr.value = ''
  hookDlg.value = { ...COST_HOOK_STATE }
}
async function saveHooks(): Promise<void> {
  if (!hookDlg.value) return
  hookErr.value = checkHooks(hookDlg.value, EXP_TREE)
  if (hookErr.value) return
  let changed: string[]
  try {
    changed = await expSaveHooks(hookDlg.value, sessionName())
  } catch (e) {
    hookErr.value = failText(e)
    return
  }
  toast(changed.length ? '挂点已调整，存量台账不变' : '挂点没有变化')
  hookDlg.value = null
}

/* ═══ 树 CRUD ═══ */
const open = reactive<Record<string, boolean>>({})
const isOpen = (id: string): boolean => open[id] !== false
const toggle = (id: string): void => { open[id] = !isOpen(id) }
const roots = computed(() => expRoots(EXP_TREE))
const kids = (id: string): ExpNode[] => expChildren(EXP_TREE, id)

const editing = ref<{ pid: string, name: string, id?: string, isNew: boolean } | null>(null)
const { isDirty: editingDirty } = useFormDirty(
  () => ({ name: editing.value?.name ?? '' }),
  () => !!editing.value,
)
const err = ref('')
const nameInp = ref<HTMLInputElement | null>(null)
function add(pid: string): void {
  err.value = ''
  editing.value = { pid, name: '', isNew: true }
}
function edit(n: ExpNode): void {
  err.value = ''
  editing.value = { pid: n.pid, name: n.name, id: n.id, isNew: false }
}
async function save(): Promise<void> {
  const cur = editing.value
  if (!cur) return
  const name = cur.name.trim()
  if (!name) {
    err.value = '名称不能为空'
    nameInp.value?.focus()
    return
  }
  try {
    if (cur.isNew) await expAdd(cur.pid, name)
    else if (cur.id) await expRename(cur.id, name)
  }
  catch (e) {
    toast(failText(e), 'err')
    return
  }
  toast('已保存')
  editing.value = null
}

const killing = ref<ExpNode | null>(null)
/** 删除前先问业务层，拿到的是拦截原因而不是布尔 —— 好把原因原样告诉人 */
function tryKill(n: ExpNode): void {
  const block = deleteBlock(n.id)
  if (block) { toast(block, 'err'); return }
  killing.value = n
}
/** 本地判据只是第一道：流水/报销的引用数只有后端数得准，被服务端拦下时把原句弹出来、确认框留着 */
async function doKill(): Promise<void> {
  if (!killing.value) return
  try {
    await expRemove(killing.value.id)
  }
  catch (e) {
    toast(failText(e), 'err')
    return
  }
  toast('已删除')
  killing.value = null
}

/* ═══ 备注映射 ═══ */
/** 候选只给末级分类：指到中间节点等于把它下面一整支的支出都归到它头上 */
const leafOpts = computed(() => EXP_TREE
  .filter((n) => expIsLeaf(EXP_TREE, n.id))
  .map((n) => ({ id: n.id, text: expPathText(EXP_TREE, n.id) }))
  .sort((a, b) => a.text.localeCompare(b.text, 'zh')))
// 映射下拉换装 OaSelect 同上: 无空槽 (缺省落首个末级, 树空的拦截在 openMap)
const leafSelectOpts = computed(() => leafOpts.value.map((o) => ({ v: o.id, t: o.text })))
const me = ref<{ exist: ExpMapRow | null } | null>(null)
const mf = reactive({ note: '', node: '' })
const { isDirty: mapDirty } = useFormDirty(mf, () => !!me.value)
/** 存之前就把「谁会赢」说在前面 —— 存完再发现，人会以为另一条失灵了 */
const shadowWarn = computed(() => {
  const n = mf.note.trim()
  if (!n || !me.value) return ''
  const others = EXP_MAP.filter((m) => !me.value?.exist || m.id !== me.value.exist.id)
  const longer = others.filter((m) => String(m.note || '').startsWith(n) && m.note.trim() !== n)
  if (longer.length) return `以「${n}」开头的摘要里，另有 ${longer.length} 条更长的规则会优先命中（${longer.map((m) => m.note).join('、')}）—— 左匹配取最长的那条`
  const shorter = others.filter((m) => n.startsWith(String(m.note || '')) && m.note.trim() !== n)
  if (shorter.length) return `这条比 ${shorter.map((m) => `「${m.note}」`).join('、')} 更长，同时命中时以这条为准`
  return ''
})
function openMap(exist: ExpMapRow | null): void {
  if (!leafOpts.value.length) { toast('分类树里还没有末级分类', 'err'); return }
  me.value = { exist }
  mf.note = exist ? exist.note : ''
  mf.node = exist ? exist.node : leafOpts.value[0]?.id ?? ''
}
async function saveMap(): Promise<void> {
  try {
    await expMapSave({ note: mf.note, node: mf.node }, me.value?.exist ?? null)
  }
  catch (e) {
    toast(failText(e), 'err')
    return
  }
  toast(me.value?.exist ? '映射已保存' : '映射已新增')
  me.value = null
}
const killMap = ref<ExpMapRow | null>(null)
async function doKillMap(): Promise<void> {
  if (!killMap.value) return
  try {
    await expMapRemove(killMap.value.id)
  }
  catch (e) {
    toast(failText(e), 'err')
    return
  }
  toast('映射已删除')
  killMap.value = null
}
const mapRows = computed(() => EXP_MAP.map((m) => ({ ...m, _path: nodeExists(m.node) ? expPathText(EXP_TREE, m.node) : '（节点已不存在）' })))

// 备注映射表 (刀3批5 迁 OaTable): 备注 strong 列 (原 scoped .strong 随壳退役); 行「编辑/删除」收编
// actions 随 exp.map 点出列; 原无分页迁后带统一分页 (批1 口径)
type MapRow = (typeof EXP_MAP)[number] & { _path: string }
const mapPage = shallowRef(1)
const mapPageSize = shallowRef(20)
const mapActs = (): OaRowAct[] =>
  auth.hasPoint(PT['exp.map']) ? [{ k: 'edit', t: '编辑', icon: 'pencil' }, { k: 'del', t: '删除', icon: 'trash', danger: true }] as OaRowAct[] : []
const mapCols: OaCol<MapRow>[] = [
  { key: 'note', title: '流水备注（左匹配）', width: 'w-[220px]', strong: true, filterType: 'text' },
  { key: 'path', title: '映射到', filterType: 'enum', text: (m) => m._path, filterValue: (m) => m._path },
  { key: 'acts', title: '操作', type: 'actions', width: 'w-[120px]', acts: mapActs },
]
function onMapAct(m: MapRow, key: string): void {
  if (key === 'edit') openMap(m)
  else if (key === 'del') killMap.value = m
}

/* ═══ 映射自检：多条 note 命中同一段摘要时，谁赢由最长前缀决定 ═══ */
const probe = ref('')
const probeHit = computed(() => (probe.value ? matchExpNote([...EXP_MAP], probe.value) : null))
const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => {
  const items: TopbarActionItem[] = []
  const canTree = auth.hasPoint(PT['exp.tree'])
  if (canTree) {
    items.push({ id: 'exp-add-l1', label: '新增一级分类', icon: Plus, primary: true, onClick: () => add('') })
    items.push({ id: 'exp-hooks', label: '调整挂点', onClick: openHooks })
  }
  if (auth.hasPoint(PT['exp.map'])) {
    items.push({ id: 'exp-add-map', label: '新增映射', icon: Plus, primary: !canTree, onClick: () => openMap(null) })
  }
  return items
}))
</script>

<template>
  <div class="page-bounded">
    <PageHeader title="支出分类" />

    <DataLoadBanner
      tag="fin"
      :retry="() => void ensureFinBoot()"
    />

    <!-- 三段边界声明。它们防的是同一件事：有人把这棵树当会计科目用 -->
    <section class="card mt-4 min-h-0">
      <div class="text-[15px] font-bold text-ink">
        单据分类挂点
      </div>
      <!-- 卡头调整挂点钮 (刀6: ToolRow 退役换等形 div 壳, 钮与闸原样) -->
      <div
        v-if="!hasTopbarActions"
        class="flex items-center justify-end"
      >
        <button
          v-if="auth.hasPoint(PT['exp.tree'])"
          class="btn sm primary"
          @click="openHooks"
        >
          调整挂点
        </button>
      </div>
      <div class="mt-4 grid grid-cols-2 gap-4">
        <div
          v-for="h in COST_HOOKS"
          :key="h.k"
          class="rounded-[9px] border border-line px-4 py-3"
        >
          <div class="text-[12px] text-ink-3">
            {{ h.t }}
          </div>
          <div class="mt-1 text-[15px] font-bold text-ink">
            {{ pathOf(COST_HOOK_STATE[h.k]) }}
            <span
              v-if="!nodeExists(COST_HOOK_STATE[h.k])"
              class="ml-1 rounded-full bg-down-soft px-2 py-0.5 text-[11px] font-semibold text-down"
            >节点不存在</span>
          </div>
        </div>
      </div>
      <template v-if="COST_HOOK_LOGS.length">
        <div class="my-4 h-px bg-line" />
        <div class="mb-2 text-[12.5px] font-semibold text-ink">
          挂点调整留痕
        </div>
        <div
          v-for="(l, i) in COST_HOOK_LOGS.slice(0, 6)"
          :key="i"
          class="mb-1.5"
        >
          <div class="text-[12.5px] font-semibold text-ink-2">
            {{ l.what }}
          </div>
          <div class="text-[11.5px] text-ink-3">
            {{ l.at }} · {{ l.who }}
          </div>
        </div>
      </template>
    </section>

    <section class="card mt-4 min-h-0">
      <div
        v-for="r in roots"
        :key="r.id"
        class="border-b border-line/60 py-2.5 last:border-b-0"
      >
        <div class="flex items-center gap-2">
          <button
            class="btn xs ghost w-7"
            @click="toggle(r.id)"
          >
            {{ isOpen(r.id) ? '−' : '+' }}
          </button>
          <b class="text-[13.5px] text-ink">{{ r.name }}</b>
          <span class="text-[11.5px] text-ink-3">{{ kids(r.id).length }} 个子项 · 被引用 {{ usedBy(r.id) }} 次</span>
          <span class="flex-1" />
          <template v-if="auth.hasPoint(PT['exp.tree'])">
            <button
              class="btn xs blue"
              @click="add(r.id)"
            >
              加子项
            </button>
            <button
              class="btn xs blue"
              @click="edit(r)"
            >
              改名
            </button>
            <button
              class="btn xs danger"
              @click="tryKill(r)"
            >
              删除
            </button>
          </template>
        </div>
        <div
          v-if="isOpen(r.id)"
          class="ml-9 mt-1"
        >
          <div
            v-for="c in kids(r.id)"
            :key="c.id"
            class="flex items-center gap-2 py-1.5 pl-2"
          >
            <span class="text-[13px] text-ink-2">{{ c.name }}</span>
            <span class="text-[11.5px] text-ink-3">被引用 {{ usedBy(c.id) }} 次</span>
            <span class="flex-1" />
            <template v-if="auth.hasPoint(PT['exp.tree'])">
              <button
                class="btn xs blue"
                @click="add(c.id)"
              >
                加子项
              </button>
              <button
                class="btn xs blue"
                @click="edit(c)"
              >
                改名
              </button>
              <button
                class="btn xs danger"
                @click="tryKill(c)"
              >
                删除
              </button>
            </template>
          </div>
          <div
            v-if="!kids(r.id).length"
            class="py-1.5 pl-2 text-[11.5px] text-ink-3"
          >
            这一档下还没有细目
          </div>
        </div>
      </div>
    </section>

    <!-- 备注映射自检 (工具卡: 贴流水摘要预测分类, 不过滤下方表格) -->
    <section class="card card-pad mt-4 min-h-0">
      <div class="text-[12.5px] font-semibold text-ink">
        备注映射自检
      </div>
      <div class="mt-1 text-[12px] leading-[1.7] text-ink-3">
        按备注摘要匹配分类规则。
      </div>
      <input
        v-model="probe"
        class="inp mt-2.5 h-9 w-full max-w-[520px] text-[13px]"
        placeholder="粘贴银行流水摘要"
      >
      <div
        v-if="probe"
        class="mt-2 text-[12.5px] text-ink-2"
      >
        <template v-if="probeHit">
          命中规则「{{ probeHit.note }}」→ {{ pathOf(probeHit.node) }}
        </template>
        <template v-else>
          没有规则命中
        </template>
      </div>
    </section>

    <h2 class="mt-4 text-[15px] font-bold text-ink">
      备注映射（{{ mapRows.length }}）
    </h2>
    <!-- 备注映射表: 列表签 (ListPane 无筛选一卡); 原「新增映射」钮上提页头 -->
    <div class="mt-2">
      <ListPane
        v-model:page="mapPage"
        v-model:page-size="mapPageSize"
        header-filter
        :cols="mapCols"
        :rows="mapRows"
        :row-key="(m: MapRow) => m.id"
        empty-text="还没有映射"
        @act="onMapAct"
      />
    </div>

    <!-- 新增/重命名分类 (K5: 自绘居中壳收编 Drawer, 单字段小表单走 sm) -->
    <Drawer
      v-if="editing"
      :open="true"
      module="finance"
      :title="editing.isNew ? '新增分类' : '重命名分类'"
      size="sm"
      :dirty="editingDirty"
      @close="editing = null"
    >
      <OaModalCard>
        <div class="space-y-3.5">
          <OaFormField label="上级">
            <input
              class="inp h-9 w-full text-[13px]"
              disabled
              :value="editing.pid ? pathOf(editing.pid) : '（一级分类）'"
            >
          </OaFormField>
          <OaFormField
            label="名称"
            required
            :error="err"
          >
            <input
              ref="nameInp"
              v-model="editing.name"
              class="inp h-9 w-full text-[13px]"
            >
          </OaFormField>
        </div>
      </OaModalCard>
      <template
        v-if="err"
        #footer-hint
      >
        <span class="text-down">{{ err }}</span>
      </template>
      <template #footer>
        <div class="flex items-center justify-end gap-2">
          <button
            class="btn"
            @click="editing = null"
          >
            <X class="mr-1 h-[14px] w-[14px]" />取消
          </button>
          <button
            class="btn primary"
            @click="save"
          >
            <Check class="mr-1 h-[14px] w-[14px]" />确定
          </button>
        </div>
      </template>
    </Drawer>

    <!-- 删除分类确认 (K2: 自绘居中壳收编 ConfirmBox) -->
    <ConfirmBox
      v-if="killing"
      title="删除支出分类"
      :consequence="`删除「${killing.name}」。`"
      ok-text="删除"
      cancel-text="取消"
      @close="killing = null"
      @ok="doKill"
    />

    <!-- 调整挂点 (K5: 自绘居中壳收编 Drawer, 双 select 带说明框走缺省 md) -->
    <Drawer
      v-if="hookDlg"
      :open="true"
      module="finance"
      title="调整单据分类挂点"
      :dirty="hookDirty"
      @close="hookDlg = null"
    >
      <OaModalCard>
        <div class="space-y-3.5">
          <OaFormField
            v-for="h in COST_HOOKS"
            :key="h.k"
            :label="h.t"
          >
            <OaSelect
              v-model="hookDlg[h.k]"
              class="w-full"
              size="md"
              :options="hookSelectOpts"
            />
          </OaFormField>
        </div>
      </OaModalCard>
      <template
        v-if="hookErr"
        #footer-hint
      >
        <span class="text-down">{{ hookErr }}</span>
      </template>
      <template #footer>
        <div class="flex items-center justify-end gap-2">
          <button
            class="btn"
            @click="hookDlg = null"
          >
            <X class="mr-1 h-[14px] w-[14px]" />取消
          </button>
          <button
            class="btn primary"
            @click="saveHooks"
          >
            <Save class="mr-1 h-[14px] w-[14px]" />保存挂点
          </button>
        </div>
      </template>
    </Drawer>

    <!-- 新增/编辑备注映射 (K5: 自绘居中壳收编 Drawer, 双字段带遮蔽警示走缺省 md) -->
    <Drawer
      v-if="me"
      :open="true"
      module="finance"
      :title="me.exist ? '编辑备注映射' : '新增备注映射'"
      :dirty="mapDirty"
      @close="me = null"
    >
      <OaModalCard>
        <div class="space-y-3.5">
          <OaFormField
            label="银行流水备注"
            required
          >
            <input
              v-model="mf.note"
              class="inp h-9 w-full text-[13px]"
              maxlength="40"
            >
          </OaFormField>
          <OaFormField
            label="映射到"
            required
          >
            <OaSelect
              v-model="mf.node"
              class="w-full"
              size="md"
              :options="leafSelectOpts"
            />
          </OaFormField>
          <div
            v-if="shadowWarn"
            class="flex items-start gap-2.5 rounded-sm bg-info-soft px-4 py-3 text-[12.5px] leading-[1.8] text-ink-2"
          >
            <Info class="mt-[3px] h-4 w-4 shrink-0 text-accent" />
            <span>{{ shadowWarn }}</span>
          </div>
        </div>
      </OaModalCard>
      <template #footer>
        <div class="flex items-center justify-end gap-2">
          <button
            class="btn"
            @click="me = null"
          >
            <X class="mr-1 h-[14px] w-[14px]" />取消
          </button>
          <button
            class="btn primary"
            @click="saveMap"
          >
            <Check class="mr-1 h-[14px] w-[14px]" />确定
          </button>
        </div>
      </template>
    </Drawer>

    <!-- 删除映射确认 (K2: 自绘居中壳收编 ConfirmBox) -->
    <ConfirmBox
      v-if="killMap"
      title="删除备注映射"
      :consequence="`删掉之后，以「${killMap.note}」开头的流水在补认时不再有建议分类，全靠人工选。`"
      ok-text="删除"
      cancel-text="取消"
      @close="killMap = null"
      @ok="doKillMap"
    />
  </div>
</template>
