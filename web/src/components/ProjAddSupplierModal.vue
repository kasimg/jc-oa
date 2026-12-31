<script setup lang="ts">
// 新增供应商弹窗 — 对照 docs/shots/ref-project-add-supplier.png
// 候选=启用且材料未过期(supUsableOf)且未挂本项目的供应商, 按「能力标签 ∩ 项目标签」匹配数排序(推荐是排序不是过滤);
// 多选挂入 (2026-11-12): 勾中的每家各摊开一张「项目执行价格条目勾选表」, 勾哪条 = 挂哪条, 行内填本次执行价;
// 提交逐家调 party-add (后端一次一家; 空明细 = 挂不进去, 故每家至少勾一条)。
// 行源 = biz/pricing 的 pricingItemsOf (客户环节块序 → 执行环节序 → 组合行原序, 按客户环节分组), 只收带 comboId 的组合行。
import { computed, reactive, shallowRef, watch } from 'vue'
import { Plus, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSearch from '@/components/OaSearch.vue'
import { useDialogForm } from '@/composables/useDialogForm'
import { useFormDirty } from '@/composables/useFormDirty'
import { useListFilters } from '@/composables/useListFilters'
import { comboApText, pricingItemsOf, type PricingItem } from '@/biz/pricing'
import { PRICING_CONFIG, loadPricingConfig } from '@/data/pricingConfig'
import { SUPPLIERS, supUsableOf } from '@/data/suppliers'
import { addParty, type Project, type SupItemInput } from '@/data/projects'
import { toast } from '@/stores/toast'

const props = defineProps<{ open: boolean; project: Project | null }>()
const emit = defineEmits<{ close: []; saved: [] }>()

interface DetailDraft {
  checked: boolean
  ap: string
}
const state = reactive({ sel: [] as string[], drafts: {} as Record<string, Record<string, DetailDraft>> })
const { isDirty } = useFormDirty(state, () => props.open && !!props.project)

/** 模板因子序 (配置面快照; 未拉到 = 空 → comboValsText 按 vals 原序拼) */
const templateCodes = (templateId?: string): string[] =>
  PRICING_CONFIG.templates.find((t) => t.id === templateId)?.factorCodes ?? []
/** 项目执行价格条目 (只收组合行: 无 lines 的老项目回退行没有 comboId, 不出行) */
const rows = computed<PricingItem[]>(() => {
  const p = props.project
  return p ? pricingItemsOf(p, templateCodes).filter((r) => !!r.comboId) : []
})
/** 按客户环节分组 (pricingItemsOf 已排好块序) */
const groups = computed(() => {
  const out: { key: string; name: string; rows: PricingItem[] }[] = []
  for (const r of rows.value) {
    const g = out.find((x) => x.key === r.customerStageId)
    if (g) g.rows.push(r)
    else out.push({ key: r.customerStageId, name: r.customerStageName || r.customerStageId || '—', rows: [r] })
  }
  return out
})
/** 每家供应商一块: 行 + 自己的勾选/AP 草稿 */
const blocks = computed(() => state.sel.map((supId) => {
  const drafts = state.drafts[supId] ?? {}
  return {
    supId,
    name: nameOf(supId),
    picked: Object.values(drafts).filter((d) => d.checked).length,
    groups: groups.value.map((g) => ({
      key: g.key,
      name: g.name,
      rows: g.rows.map((r) => ({ row: r, draft: drafts[r.key] ?? { checked: false, ap: '' } })),
    })),
  }
}))
/** 候选: 启用 ∧ 材料未过期 (supUsableOf 单源) + 未挂本项目, 按匹配标签数降序(原序稳定) */
const candidates = shallowRef<{ id: string; name: string; match: number }[]>([])

const nameOf = (id: string): string => candidates.value.find((c) => c.id === id)?.name ?? id

/** 名称模糊搜索词 (空白 = 全量; 只过滤清单, 已勾选的计价明细区不受影响) */
const { keyword, filtered: shownCandidates } = useListFilters(() => candidates.value, {
  keywordKeys: ['name'],
  ignoreCase: true,
})

watch(() => props.open, (o) => {
  const p = props.project
  if (!o || !p) return
  // 组合行文案吃模板因子序 (配置面消费点即拉, D4②): 失败静默 (vals 原序兜底)
  void loadPricingConfig().catch(() => {})
  candidates.value = SUPPLIERS
    .filter((s) => supUsableOf(s.id) && !p.parties.some((q) => q.sup === s.id))
    .map((s) => ({ id: s.id, name: s.name, match: s.tags.filter((t) => p.tags.includes(t)).length }))
    .sort((a, b) => b.match - a.match)
  state.sel = []
  state.drafts = {}
  keyword.value = ''
  resetErr()
})

/** 勾选/取消供应商: 勾上铺一张空草稿表, 取消整块 (含已勾组合与已填价) 一起丢 */
function toggle(supId: string): void {
  const i = state.sel.indexOf(supId)
  if (i >= 0) {
    state.sel.splice(i, 1)
    delete state.drafts[supId]
    return
  }
  state.sel.push(supId)
  state.drafts[supId] = Object.fromEntries(rows.value.map((r) => [r.key, { checked: false, ap: '' }]))
}

function toggleRow(supId: string, key: string): void {
  const d = state.drafts[supId]?.[key]
  if (d) d.checked = !d.checked
}

/** 勾选行 → 提交条目 (hit 组合行: comboId + legacy 投影三键, type/unit 取 data_type/unit 因子值) */
function rowOf(r: PricingItem, apText: string): SupItemInput {
  const ap = apText.trim() === '' ? null : Number(apText)
  return { comboId: r.comboId, type: r.type, unit: r.unit, stage: r.stage, ap }
}

function rowsOf(supId: string): SupItemInput[] {
  const drafts = state.drafts[supId] ?? {}
  return rows.value
    .filter((r) => drafts[r.key]?.checked)
    .map((r) => rowOf(r, drafts[r.key]?.ap ?? ''))
}

/** 串行逐家挂入 (后端 /party-add 一次一家): 中途失败即停, 报已成功几家, 已成功的不回滚 */
let partialDone = 0
const { err, saving, reset: resetErr, fail: errRefFail, run: submitAdd } = useDialogForm({
  validate: () => {
    if (!state.sel.length) return '请选择供应商'
    for (const supId of state.sel) {
      if (!rowsOf(supId).length) return `${nameOf(supId)} 至少填一条计价明细（没有组合挂不进项目）`
    }
    return ''
  },
  onInvalid: () => toast(err.value, 'err'),
  act: async () => {
    const p = props.project!
    partialDone = 0
    for (const supId of state.sel) {
      await addParty(p.id, supId, nameOf(supId), rowsOf(supId))
      partialDone += 1
    }
    return partialDone
  },
  after: (done) => {
    toast(`已添加 ${done} 家供应商`)
    emit('saved')
  },
  onError: (msg) => {
    // 行内红字保留 (toast 是补充不是替代), 校验/后端错误经全局 toast 再说一遍
    if (partialDone) {
      errRefFail(`已添加 ${partialDone} 家，其余失败：${msg}`)
      emit('saved')
    }
    toast(err.value, 'err')
  },
})
async function add(): Promise<void> {
  if (!props.project) return
  await submitAdd()
}
</script>

<template>
  <Drawer
    :open="open && !!project"
    size="lg"
    title="新增供应商"
    :dirty="isDirty"
    :busy="saving"
    @close="emit('close')"
  >
    <div class="space-y-4">
      <OaModalCard title="选择供应商">
        <!-- 候选名称模糊搜索: 只过滤清单, 已勾选的计价明细区照旧留在下方 -->
        <OaSearch
          v-model="keyword"
          :size="36"
          clearable
          placeholder="按供应商名称搜索"
        />

        <!-- 候选清单超长时局部内滚 (抽屉内滚刀): 不限高会把下方计价明细推出一屏 -->
        <div class="mt-2 max-h-[260px] divide-y divide-line overflow-y-auto border-b border-line">
          <label
            v-for="c in shownCandidates"
            :key="c.id"
            class="flex cursor-pointer items-center justify-between py-[13px] text-[13.5px] font-semibold text-ink"
          >
            <span class="flex items-center gap-3">
              <input
                type="checkbox"
                class="h-4 w-4 accent-accent"
                :checked="state.sel.includes(c.id)"
                @change="toggle(c.id)"
              >
              {{ c.name }}
            </span>
            <span class="text-[12px] font-normal text-ink-3">{{ c.match ? `匹配 ${c.match} 标签` : '无匹配标签' }}</span>
          </label>
          <div
            v-if="!candidates.length"
            class="py-5 text-center text-[12.5px] text-ink-3"
          >
            没有可邀请的供应商（启用、材料未过期且未挂本项目）
          </div>
          <div
            v-else-if="!shownCandidates.length"
            class="py-5 text-center text-[12.5px] text-ink-3"
          >
            没有名称包含「{{ keyword.trim() }}」的供应商
          </div>
        </div>
      </OaModalCard>

      <!-- 每家一张项目执行价格条目勾选表 (勾选后才出; 提交按供应商顺序逐家挂入) -->
      <OaModalCard
        v-for="b in blocks"
        :key="b.supId"
        class="supplier-block"
        tone="table"
        :title="`${b.name} · 计价明细`"
      >
        <template #header-extra>
          <span class="text-[12px] font-normal text-ink-3">已选 {{ b.picked }} 条</span>
        </template>
        <div
          v-if="!b.groups.length"
          class="rounded-[9px] border border-line px-4 py-5 text-center text-[12.5px] text-ink-3"
        >
          这个项目还没有计价配置，没有可勾选的执行价格条目
        </div>
        <template v-else>
          <div class="grid grid-cols-[28px_80px_80px_40px_160px_1fr_92px_112px] gap-2 border-b border-line pb-2 text-[12.5px] text-ink-3">
            <span>勾选</span>
            <span>执行环节</span>
            <span>数据类型</span>
            <span>单位</span>
            <span>队列</span>
            <span>备注</span>
            <span class="text-right">执行价（项目）</span>
            <span>本次执行价（AP）</span>
          </div>
          <div
            v-for="g in b.groups"
            :key="g.key"
          >
            <div class="mt-3 text-[12.5px] font-semibold text-ink-2">
              {{ g.name }}
            </div>
            <div
              v-for="x in g.rows"
              :key="x.row.key"
              class="pricing-row mt-3 grid grid-cols-[28px_80px_80px_40px_160px_1fr_92px_112px] items-center gap-2"
            >
              <input
                type="checkbox"
                class="h-4 w-4 accent-accent"
                :checked="x.draft.checked"
                @change="toggleRow(b.supId, x.row.key)"
              >
              <span
                class="min-w-0 break-words text-[13px] text-ink"
                :title="x.row.stage || undefined"
              >{{ x.row.stage || '—' }}</span>
              <span
                class="min-w-0 break-words text-[13px] text-ink"
                :title="x.row.type || undefined"
              >{{ x.row.type || '—' }}</span>
              <span class="text-[13px] text-ink">{{ x.row.unit || '—' }}</span>
              <span
                class="min-w-0 break-words text-[13px] text-ink"
                :title="x.row.queue || undefined"
              >{{ x.row.queue || '—' }}</span>
              <span
                class="min-w-0 truncate text-[13px] text-ink"
                :title="x.row.remark || undefined"
              >{{ x.row.remark || '—' }}</span>
              <span class="text-right text-[13px] font-semibold text-ink">{{ comboApText(x.row.ap) }}</span>
              <input
                v-model="x.draft.ap"
                class="inp h-9 w-full text-[13px]"
                placeholder="留空=价未定"
              >
            </div>
          </div>
        </template>
      </OaModalCard>
    </div>

    <template #footer-hint>
      <span
        v-if="err"
        class="text-[12.5px] font-semibold text-down"
      >{{ err }}</span>
    </template>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="emit('close')"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="saving"
          @click="add"
        >
          <Plus class="h-3.5 w-3.5" /> {{ saving ? '添加中…' : '添加' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
