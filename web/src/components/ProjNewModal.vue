<script setup lang="ts">
// 新建项目弹窗 — 基础信息 + 旧版平铺计价配置 (2026-12-16 回旧版, 与 ProjEditDrawer 同形第二份可容忍):
// 顶部客户环节多选 → 每选一个生成一块计价配置 (块内初始一条空行) → 块内多条计价行 + 按执行环节拆 AP/完成量。
// 提交带 customerStages / pricingRows, 不再发 legacy pricing[] 与三层 lines。
// 写路径统一走 data/projects 的 createProject: mock 轨本地 push+留痕, 接后端轨 await /api/project/create
import { computed, nextTick, reactive, shallowRef, watch } from 'vue'
import { getActivePinia } from 'pinia'
import { Check, Plus, Trash2, X } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import MultiSelect from '@/components/MultiSelect.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaNumberField from '@/components/OaNumberField.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import OaVoucherCell from '@/components/OaVoucherCell.vue'
import OaVoucherGrid from '@/components/OaVoucherGrid.vue'
import OaVoucherSection from '@/components/OaVoucherSection.vue'
import SysPricingStageDrawer from '@/components/SysPricingStageDrawer.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { CUSTOMERS } from '@/data/customers'
import { ensureDirectory } from '@/data/directory'
import { ensurePersonBoot } from '@/data/personSource'
import { PRICING_CONFIG, loadPricingConfig } from '@/data/pricingConfig'
import { SYS_TAG_GROUPS, appendDictValue, findDictRow } from '@/data/system'
import { custOptionText } from '@/biz/customers'
import { assistantOptions, bizOptions, pmOptions } from '@/biz/people'
import { dictLabels } from '@/biz/dict'
import { flatPricingMissing, stageOverlap, unionStages } from '@/biz/pricing'
import type { BlockDraft, DetailDraft, RowDraft, StageDraft } from '@/biz/projPricingDraft'
import { sessionName } from '@/utils/format'
import {
  createProject,
  projBaseMissing,
  projNameWarn,
  type ProjPricingRow,
} from '@/data/projects'
import { useAuthStore } from '@/stores/auth'
import { submitWithToast, toast } from '@/stores/toast'
import { PT } from '@/permPoints'

const props = defineProps<{ open: boolean }>()
const emit = defineEmits<{ close: []; saved: [] }>()

// 项目标签候选只要名称 (SYS_TAG_GROUPS.values 是 {标识符,名称}[], 弹窗多选吃名称; 每次渲染现读)
const projTagNames = (): string[] => (SYS_TAG_GROUPS[0]?.values ?? []).map((x) => x.t)

// 客户环节字典快照 (D4② 打开弹窗即重拉): 换水后 computed 自然重算
const customerStageOpts = computed(() => PRICING_CONFIG.customerStages.map((c) => ({ v: c.id, t: c.name })))
const nameOf = (id: string): string => PRICING_CONFIG.customerStages.find((c) => c.id === id)?.name ?? id
const stagesOf = (id: string): string[] => PRICING_CONFIG.customerStages.find((c) => c.id === id)?.stages ?? []
// 数据类型/计价单位选项现读字典轨
const dataTypeOpts = computed(() => dictLabels(findDictRow('dataType')))
const unitOpts = computed(() => dictLabels(findDictRow('unit')))
const typeLineOpts = computed(() => [{ v: '', t: '' }, ...dataTypeOpts.value.map((t) => ({ v: t, t }))])
const unitLineOpts = computed(() => [{ v: '', t: '' }, ...unitOpts.value.map((u) => ({ v: u, t: u }))])

const form = reactive({
  name: '',
  customer: '',
  customerContacts: [] as string[],
  pms: [] as string[],
  bizOwners: [] as string[],
  assistants: [] as string[],
  started: '',
  deadline: '',
  accuracy: '',
  tags: [] as string[],
  customerStages: [] as string[],
  blocks: [] as BlockDraft[],
})
const { isDirty, refill } = useFormDirty(form, () => props.open)
const err = shallowRef('')
const fieldErrors = reactive<Record<'name' | 'customer' | 'pms' | 'bizOwners' | 'started', string>>({
  name: '',
  customer: '',
  pms: '',
  bizOwners: '',
  started: '',
})
function clearFieldErrors(): void {
  fieldErrors.name = ''
  fieldErrors.customer = ''
  fieldErrors.pms = ''
  fieldErrors.bizOwners = ''
  fieldErrors.started = ''
}
const accuracyModel = computed<number | null>({
  get: () => num(form.accuracy),
  set: (v) => { form.accuracy = v === null ? '' : String(v) },
})
// 校验失败聚焦首错用 (T1 toast 样板)
const nameInp = shallowRef<HTMLInputElement | null>(null)
const custSel = shallowRef<InstanceType<typeof OaSelect> | null>(null)
/** 客户选项 (通用单选下拉 OaSelect): 空值槽 = 请选择, 标签照原 select 词面 简称（客户编码） */
const customerOptions = computed(() => [
  { v: '', t: '请选择' },
  ...CUSTOMERS.map((c) => ({ v: c.id, t: custOptionText(c) })),
])
const pmPick = shallowRef<InstanceType<typeof MultiSelect> | null>(null)
const bizPick = shallowRef<InstanceType<typeof MultiSelect> | null>(null)
const startInp = shallowRef<InstanceType<typeof OaDateField> | null>(null)
const stagePick = shallowRef<InstanceType<typeof MultiSelect> | null>(null)

function today(): string {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

const blankDetail = (): DetailDraft => ({ type: '', unit: '', queue: '', remark: '', ap: '', doneManual: '', disabled: false })
const blankRow = (sts: string[]): RowDraft => ({
  type: '', unit: '', queue: '', ar: '', est: '', people: '', remark: '', disabled: false,
  stages: sts.map((stage) => ({ stage, details: [blankDetail()] })),
})
const newBlock = (id: string): BlockDraft => ({ stageId: id, rows: [blankRow(stagesOf(id))] })

watch(() => props.open, (o) => {
  if (o) {
    // 候选台账消费点即拉 (D4②): 目录/人员/客户环节字典快照
    void ensureDirectory().catch(() => {})
    void ensurePersonBoot().catch(() => {})
    void loadPricingConfig().catch(() => {})
    // 新建默认带出自己 —— 但只有自己确实在候选里才带
    const pool = pmOptions().map((x) => x.v)
    const me = sessionName()
    Object.assign(form, {
      name: '', customer: '', pms: pool.includes(me) ? [me] : [], customerContacts: [],
      bizOwners: [], assistants: [], started: today(), deadline: '',
      accuracy: '', tags: [], customerStages: [], blocks: [],
    })
    err.value = ''
    clearFieldErrors()
  }
})

const nameWarn = computed(() => projNameWarn(form.name, CUSTOMERS))
const pmOpts = computed(() => pmOptions(form.pms))
const curCust = computed(() => CUSTOMERS.find((c) => c.id === form.customer) ?? null)
const bizOpts = computed(() => bizOptions(curCust.value))
const contactOpts = computed(() => (curCust.value?.contacts ?? []).map((c) => ({ v: c.id, t: c.name })))
const asstOpts = computed(() => assistantOptions(form.assistants))

/** 换客户: 不在新客户商务负责人里的人摘掉; 顺手带上新客户的全部商务负责人; 对接人引用归旧客户, 一律清空重选 */
watch(() => form.customer, () => {
  const pool = bizOptions(curCust.value).map((o) => o.v)
  form.bizOwners = form.bizOwners.filter((n) => pool.includes(n))
  if (!form.bizOwners.length) form.bizOwners = pool.slice()
  form.customerContacts = []
})

/** 快捷新增标签回显预播 (组内 push 顶 tagVals 重拉前的空窗) */
function onTagAdded(t: string, code?: string): void {
  const g = SYS_TAG_GROUPS.find((x) => x.name === '项目标签')
  if (g && !g.values.some((x) => x.t === t)) g.values.push({ v: code ?? '', t })
  form.tags.push(t)
}

// 快捷新增 (权限闸照 DictQuickAdd): 无字典权限不注入 act = 面板不渲染新增入口
const auth = getActivePinia() ? useAuthStore() : null
const canAddDict = computed(() => auth?.hasAnyPoint([PT['dict.add'], PT['dict']]) === true)
const tagQuickAdd = computed(() => (canAddDict.value
  ? {
      act: async (q: string): Promise<void> => {
        await submitWithToast(async () => {
          const row = await appendDictValue('tag_project', q)
          onTagAdded(q, row.keys?.at(-1))
        }, `已添加「${q}」`)
      },
    }
  : undefined))

// ──── 客户环节多选分块: 块序 = 勾选顺序; 取消勾选先确认再删块; 共享执行环节的新选回退并提示 ────
const pendingUncheck = shallowRef<string[] | null>(null)
/** MultiSelect 代理: 选中/取消都经 requestStages (取消要挂确认, 重叠要回退) */
const stageSel = computed<string[]>({
  get: () => form.customerStages,
  set: (next) => requestStages(next),
})
const overlapText = (a: string, b: string, stage: string): string => `客户环节「${a}」与「${b}」共享执行环节「${stage}」，不能同时选择`
function requestStages(next: string[]): void {
  let cand = [...next]
  for (const id of next.filter((x) => !form.customerStages.includes(x))) {
    const o = stageOverlap(cand, PRICING_CONFIG.customerStages)
    if (o && (o.aId === id || o.bId === id)) {
      cand = cand.filter((x) => x !== id)
      err.value = overlapText(nameOf(id), o.aId === id ? o.bName : o.aName, o.stage)
      toast(err.value, 'err')
    }
  }
  if (form.customerStages.some((id) => !cand.includes(id))) {
    pendingUncheck.value = cand
    return
  }
  applyStages(cand)
}
function applyStages(next: string[]): void {
  const kept = form.blocks.filter((b) => next.includes(b.stageId))
  form.customerStages = next
  form.blocks = next.map((id) => kept.find((b) => b.stageId === id) ?? newBlock(id))
}
function confirmUncheck(): void {
  const next = pendingUncheck.value
  pendingUncheck.value = null
  if (!next) return
  applyStages(next)
}
// 客户环节字典后到 (API 轨) 时候格随执行环节集补齐 (已有格子按键保位)
watch(() => PRICING_CONFIG.customerStages.map((c) => `${c.id}:${c.stages.join(',')}`).join('|'), () => {
  refill(() => {
    for (const b of form.blocks) {
      const sts = stagesOf(b.stageId)
      for (const r of b.rows) {
        r.stages = sts.map((st) => r.stages.find((x) => x.stage === st) ?? { stage: st, details: [blankDetail()] })
      }
    }
  })
})

// ──── 计价配置就地新增客户环节 (入口仅 dict 权限可见; 点开复用系统管理环节计价抽屉) ────
const canAddPricing = computed(() => auth?.hasPoint(PT['dict']) === true)
const stageDrawerOpen = shallowRef(false)
let stageIdsBefore: string[] = []
function openStageAdd(): void {
  stageIdsBefore = PRICING_CONFIG.customerStages.map((c) => c.id)
  stageDrawerOpen.value = true
}
function onStageSaved(): void {
  const before = new Set(stageIdsBefore)
  const created = PRICING_CONFIG.customerStages.find((c) => !before.has(c.id))
  if (created) requestStages([...form.customerStages, created.id])
}

function addRow(b: BlockDraft): void {
  b.rows.push(blankRow(stagesOf(b.stageId)))
}
function addDetail(s: StageDraft): void {
  s.details.push(blankDetail())
}
function delDetail(s: StageDraft, i: number): void {
  if (s.details.length > 1) s.details.splice(i, 1)
}
function delRow(b: BlockDraft, i: number): void {
  if (b.rows.length > 1) b.rows.splice(i, 1)
}
function num(v: string): number | null {
  const n = Number(v)
  return v.trim() === '' || Number.isNaN(n) ? null : n
}
/** 块内行 → 平铺双侧计价入参 (每执行环节 details[]) */
function rowsOf(blocks: BlockDraft[]): ProjPricingRow[] {
  return blocks.flatMap((b) => b.rows.map((r) => ({
    customerStageId: b.stageId, customerStageName: nameOf(b.stageId),
    type: r.type, unit: r.unit, queue: r.queue.trim() || undefined, ar: num(r.ar), est: num(r.est) ?? '',
    people: num(r.people) ?? 0, remark: r.remark.trim() || undefined,
    stages: r.stages.map((s) => ({
      stage: s.stage,
      details: s.details.map((d) => ({
        type: d.type, unit: d.unit, queue: d.queue.trim() || null, remark: d.remark.trim() || null,
        ap: num(d.ap), doneManual: num(d.doneManual) ?? 0,
      })),
    })),
  })))
}

const saving = shallowRef(false)

/** 聚焦第一个缺失的必填字段 (序与 projBaseMissing 的判定序一致) */
function focusFirstEmpty(): void {
  if (!form.name.trim()) nameInp.value?.focus()
  else if (!form.customer) custSel.value?.focus()
  else if (!form.pms.length) pmPick.value?.focus()
  else if (!form.bizOwners.length) bizPick.value?.focus()
  else if (!form.started) startInp.value?.focus()
}

async function create(): Promise<void> {
  if (saving.value) return
  err.value = ''
  clearFieldErrors()
  // 必填聚合: 格内红框报错胶囊 + 底部红字保留 + 聚焦首错 + 一句 toast (T1, 判定单源在数据层 projBaseMissing)
  const missing = projBaseMissing({
    name: form.name, customer: form.customer, started: form.started,
    pms: form.pms, bizOwners: form.bizOwners,
  })
  if (missing.length) {
    if (!form.name.trim()) fieldErrors.name = '必填'
    if (!form.customer) fieldErrors.customer = '必选'
    if (!form.pms.length) fieldErrors.pms = '必选'
    if (!form.bizOwners.length) fieldErrors.bizOwners = '必选'
    if (!form.started) fieldErrors.started = '必填'
    err.value = `请填写：${missing.join('、')}`
    toast(err.value, 'err')
    nextTick(focusFirstEmpty)
    return
  }
  // 客户环节必选 (PRJ-0040 同文案)
  if (!form.customerStages.length) {
    err.value = '请先选择客户环节'
    toast(err.value, 'err')
    nextTick(() => stagePick.value?.focus())
    return
  }
  const ov = stageOverlap(form.customerStages, PRICING_CONFIG.customerStages)
  if (ov) {
    err.value = overlapText(ov.aName, ov.bName, ov.stage)
    toast(err.value, 'err')
    return
  }
  // 平铺行必填/同块重复/队列备注长度 (判定单源在 biz/pricing)
  const rows = rowsOf(form.blocks)
  const rowMissing = flatPricingMissing(rows, nameOf)
  if (rowMissing.length) {
    err.value = rowMissing.join('；')
    toast(err.value, 'err')
    return
  }
  // BR-PRO-9 升级阻断 (PRJ-0036 同闸): 项目名撞客户信息即拦, 行内红字 + 聚焦名称框
  if (nameWarn.value) {
    err.value = nameWarn.value
    toast(err.value, 'err')
    nextTick(() => nameInp.value?.focus())
    return
  }
  saving.value = true
  try {
    await createProject({
      name: form.name,
      customer: form.customer,
      customerName: curCust.value?.name ?? '',
      customerShort: curCust.value?.short ?? '',
      customerContacts: (curCust.value?.contacts ?? []).filter((c) => form.customerContacts.includes(c.id)),
      pms: [...form.pms],
      pm: form.pms[0] ?? '',
      bizOwners: [...form.bizOwners],
      assistants: [...form.assistants],
      started: form.started,
      deadline: form.deadline,
      accuracy: num(form.accuracy) ?? '',
      insiders: 0, // 内部成员数不在表单里维护了 (SRC doCreate 落 0)
      members: [], // 项目成员不在表单里维护了 (SRC doCreate 落 [])
      tags: [...form.tags],
      stages: unionStages(form.customerStages, PRICING_CONFIG.customerStages),
      customerStages: [...form.customerStages],
      pricingRows: rows,
    })
    toast('项目已创建')
    emit('saved')
  } catch (e) {
    err.value = e instanceof Error ? e.message : String(e)
    toast(err.value, 'err')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <Drawer
    :open="open"
    title="新建项目"
    :dirty="isDirty"
    :busy="saving"
    @close="emit('close')"
  >
    <OaVoucherGrid
      cols="2"
      label-width="96px"
    >
      <OaVoucherSection
        title="立项与客户"
        desc="编号自动生成，名称不可撞客户信息"
      />
      <OaVoucherCell
        label="项目编号"
        readonly
        mono
      >
        <span class="px-[9px] font-mono text-[12.5px] text-ink-3">创建时自动生成</span>
      </OaVoucherCell>
      <OaVoucherCell
        label="项目名称"
        required
        :error="nameWarn || fieldErrors.name"
      >
        <input
          ref="nameInp"
          v-model="form.name"
          class="inp w-full"
          placeholder="客户代号 + 业务 + 期次，如 K1-语音标注一期"
          @input="fieldErrors.name = ''"
        >
      </OaVoucherCell>
      <OaVoucherCell
        label="客户"
        required
        :error="fieldErrors.customer"
      >
        <OaSelect
          ref="custSel"
          v-model="form.customer"
          class="w-full"
          icon="search"
          :options="customerOptions"
          placeholder="请选择"
          @update:model-value="fieldErrors.customer = ''"
        />
      </OaVoucherCell>
      <OaVoucherCell label="客户对接人">
        <MultiSelect
          v-model="form.customerContacts"
          class="w-full"
          :options="contactOpts"
          :disabled="!form.customer"
          placeholder="打字搜索客户对接人，可多选"
          :empty-text="form.customer ? '该客户还没配对接人' : '尚未选择客户'"
        />
      </OaVoucherCell>

      <OaVoucherSection
        title="内部团队"
        desc="选客户后自动带出该客户商务负责人"
      />
      <OaVoucherCell
        label="项目负责人"
        required
        :error="fieldErrors.pms"
      >
        <MultiSelect
          ref="pmPick"
          v-model="form.pms"
          class="w-full"
          :options="pmOpts"
          placeholder="打字搜索负责人，至少选一位"
          empty-text="没有可选的启用账号 —— 候选是勾了「维护项目日报」的内部账号，且填了显示名"
          @update:model-value="fieldErrors.pms = ''"
        />
      </OaVoucherCell>
      <OaVoucherCell
        label="商务负责人"
        required
        :error="fieldErrors.bizOwners"
      >
        <MultiSelect
          ref="bizPick"
          v-model="form.bizOwners"
          class="w-full"
          :options="bizOpts"
          placeholder="打字搜索商务负责人，至少选一位"
          :empty-text="form.customer ? '该客户还没配商务负责人' : '尚未选择客户'"
          @update:model-value="fieldErrors.bizOwners = ''"
        />
      </OaVoucherCell>
      <OaVoucherCell
        label="项目助理"
        span="2"
      >
        <MultiSelect
          v-model="form.assistants"
          class="w-full"
          :options="asstOpts"
          placeholder="打字搜索项目助理"
          empty-text="没有「项目助理」角色的启用账号（且需填了显示名）"
        />
      </OaVoucherCell>

      <OaVoucherSection
        title="排期与质量"
        desc="起止日期、验收准确率与项目标签"
      />
      <OaVoucherCell
        label="开始时间"
        required
        :error="fieldErrors.started"
      >
        <OaDateField
          ref="startInp"
          v-model="form.started"
          class="w-full"
          @update:model-value="fieldErrors.started = ''"
        />
      </OaVoucherCell>
      <OaVoucherCell label="结束时间">
        <OaDateField
          v-model="form.deadline"
          class="w-full"
        />
      </OaVoucherCell>
      <OaVoucherCell label="要求准确率">
        <OaNumberField
          v-model="accuracyModel"
          suffix="%"
          :min="0"
          :max="100"
          :step="0.1"
          align="right"
          placeholder="如 98.5"
        />
      </OaVoucherCell>
      <OaVoucherCell label="项目标签">
        <MultiSelect
          v-model="form.tags"
          class="w-full"
          :options="projTagNames()"
          placeholder="打字搜索标签，可多选"
          :quick-add="tagQuickAdd"
        />
      </OaVoucherCell>
    </OaVoucherGrid>

    <section
      data-testid="proj-pricing-section"
      class="mt-3.5 rounded-[7px] border border-line-2 bg-bg"
    >
      <div class="flex h-[32px] items-center justify-between border-b border-line-2 bg-page px-3">
        <div class="inline-flex items-center gap-1.5 text-[12px] font-bold text-ink">
          <span
            class="oa-vsec-bar"
            aria-hidden="true"
          />
          <span>客户环节与计价明细</span>
        </div>
      </div>
      <div class="grid grid-cols-2 gap-3 p-3">
        <div class="col-span-2">
          <div class="flex items-center justify-between">
            <label class="text-[12px] font-semibold text-ink-2">客户环节 <span class="text-down">*</span></label>
            <button
              v-if="canAddPricing"
              type="button"
              class="text-[12px] text-accent hover:underline"
              @click="openStageAdd"
            >
              ＋ 新增
            </button>
          </div>
          <MultiSelect
            ref="stagePick"
            v-model="stageSel"
            class="mt-1 w-full"
            :options="customerStageOpts"
            placeholder="打字搜索客户环节，可多选"
            empty-text="还没有配置客户环节"
          />
        </div>

        <div
          v-for="(b, bi) in form.blocks"
          :key="b.stageId"
          class="col-span-2 rounded-[10px] bg-panel-2 p-4"
        >
          <div class="flex items-center justify-between gap-2">
            <div class="flex flex-wrap items-center gap-1.5">
              <span class="text-[12.5px] font-semibold text-ink-2">客户环节 {{ bi + 1 }} · {{ nameOf(b.stageId) }}</span>
              <span
                v-for="s in stagesOf(b.stageId)"
                :key="s"
                class="badge plain"
              >{{ s }}</span>
            </div>
            <span class="text-[12px] text-ink-3">{{ b.rows.length }} 条计价行</span>
          </div>

          <div
            v-for="(r, ri) in b.rows"
            :key="ri"
            class="mt-3 rounded-md border border-line bg-panel p-3"
          >
            <div class="flex items-center justify-between">
              <span class="text-[12.5px] font-semibold text-ink-2">计价行 {{ ri + 1 }}</span>
              <button
                v-if="b.rows.length > 1"
                v-oa-tip="'删除本条计价行'"
                class="rounded-md border border-line bg-panel p-1.5 text-down"
                @click="delRow(b, ri)"
              >
                <Trash2 class="h-[14px] w-[14px]" />
              </button>
            </div>
            <div class="mt-1 grid grid-cols-2 gap-x-5 gap-y-4">
              <div>
                <label class="text-[12.5px] font-semibold text-ink-2">数据类型 <span class="text-down">*</span></label>
                <OaSelect
                  v-model="r.type"
                  class="mt-1.5 w-full"
                  size="md"
                  :options="typeLineOpts"
                />
              </div>
              <div>
                <label class="text-[12.5px] font-semibold text-ink-2">计价单位 <span class="text-down">*</span></label>
                <OaSelect
                  v-model="r.unit"
                  class="mt-1.5 w-full"
                  size="md"
                  :options="unitLineOpts"
                />
              </div>
              <div>
                <label class="text-[12.5px] font-semibold text-ink-2">队列</label>
                <input
                  v-model="r.queue"
                  class="inp mt-1.5 h-9 w-full text-[13px]"
                  maxlength="100"
                  placeholder="选填，最多 100 字"
                >
              </div>
              <div>
                <label class="text-[12.5px] font-semibold text-ink-2">承接单价（AR）</label>
                <input
                  v-model="r.ar"
                  class="inp mt-1.5 h-9 w-full text-[13px]"
                  placeholder="客户 → 我司"
                >
              </div>
              <div>
                <label class="text-[12.5px] font-semibold text-ink-2">客户预估量</label>
                <input
                  v-model="r.est"
                  class="inp mt-1.5 h-9 w-full text-[13px]"
                >
              </div>
              <div>
                <label class="text-[12.5px] font-semibold text-ink-2">供应商人数</label>
                <input
                  v-model="r.people"
                  class="inp mt-1.5 h-9 w-full text-[13px]"
                >
              </div>
              <div
                v-for="s in r.stages"
                :key="s.stage"
                class="col-span-2 rounded-sm border border-line p-2.5"
              >
                <div class="flex items-center justify-between">
                  <span class="text-[12px] font-semibold text-ink-2">执行环节 · {{ s.stage }}</span>
                  <button
                    v-oa-tip="'增加执行计价明细'"
                    class="btn btn-xs"
                    @click="addDetail(s)"
                  >
                    <Plus class="h-[12px] w-[12px]" /> 明细
                  </button>
                </div>
                <div
                  v-for="(d, di) in s.details"
                  :key="di"
                  class="mt-2 grid grid-cols-2 gap-x-4 gap-y-3 rounded-md border border-line bg-panel-2 p-2.5"
                >
                  <div class="col-span-2 flex items-center justify-between text-[12px] font-semibold text-ink-2">
                    <span>执行计价明细 {{ di + 1 }}</span>
                    <button
                      v-if="s.details.length > 1"
                      v-oa-tip="'删除本条明细'"
                      class="rounded-md border border-line bg-panel p-1 text-down"
                      @click="delDetail(s, di)"
                    >
                      <Trash2 class="h-[13px] w-[13px]" />
                    </button>
                  </div>
                  <div>
                    <label class="text-[12px] font-semibold text-ink-2">数据类型 <span class="text-down">*</span></label>
                    <OaSelect
                      v-model="d.type"
                      class="mt-1 w-full"
                      size="md"
                      :options="typeLineOpts"
                    />
                  </div>
                  <div>
                    <label class="text-[12px] font-semibold text-ink-2">计价单位 <span class="text-down">*</span></label>
                    <OaSelect
                      v-model="d.unit"
                      class="mt-1 w-full"
                      size="md"
                      :options="unitLineOpts"
                    />
                  </div>
                  <div>
                    <label class="text-[12px] font-semibold text-ink-2">队列</label>
                    <input
                      v-model="d.queue"
                      class="inp mt-1 h-8 w-full text-[12.5px]"
                      maxlength="100"
                      placeholder="选填"
                    >
                  </div>
                  <div>
                    <label class="text-[12px] font-semibold text-ink-2">项目执行参考价</label>
                    <input
                      v-model="d.ap"
                      class="inp mt-1 h-8 w-full text-[12.5px]"
                      placeholder="项目 → 供应商"
                    >
                  </div>
                  <div>
                    <label class="text-[12px] font-semibold text-ink-2">手填完成量</label>
                    <input
                      v-model="d.doneManual"
                      class="inp mt-1 h-8 w-full text-[12.5px]"
                    >
                  </div>
                  <div>
                    <label class="text-[12px] font-semibold text-ink-2">计价备注</label>
                    <input
                      v-model="d.remark"
                      class="inp mt-1 h-8 w-full text-[12.5px]"
                      maxlength="500"
                      placeholder="选填"
                    >
                  </div>
                </div>
              </div>
              <div class="col-span-2">
                <label class="text-[12.5px] font-semibold text-ink-2">备注</label>
                <OaTextarea
                  v-model="r.remark"
                  class="mt-1.5"
                  maxlength="500"
                  placeholder="选填，最多 500 字"
                />
              </div>
            </div>
          </div>

          <div class="mt-3">
            <button
              class="btn sm"
              @click="addRow(b)"
            >
              <Plus class="h-[13px] w-[13px]" /> 增加计价行
            </button>
          </div>
        </div>

        <div
          v-if="!form.blocks.length"
          class="col-span-2 text-[12.5px] text-ink-3"
        >
          尚未选择客户环节，无可编辑的计价块
        </div>
      </div>
    </section>

    <div
      v-if="err"
      class="mt-3 text-[12.5px] font-semibold text-down"
    >
      {{ err }}
    </div>

    <template #footer>
      <div class="flex items-center justify-between">
        <div class="flex gap-2">
          <button
            class="btn"
            @click="emit('close')"
          >
            <X class="h-[15px] w-[15px]" /> 取消
          </button>
          <button
            class="btn primary"
            :disabled="saving"
            @click="create"
          >
            <Check class="h-[15px] w-[15px]" /> 创建项目
          </button>
        </div>
      </div>
    </template>
  </Drawer>

  <SysPricingStageDrawer
    v-model:open="stageDrawerOpen"
    :row="null"
    @saved="onStageSaved"
  />
  <ConfirmBox
    v-if="pendingUncheck !== null"
    title="取消勾选客户环节"
    consequence="取消勾选后该客户环节的计价块及块内已填的计价行会被删除，不可恢复。"
    ok-text="确认取消勾选"
    cancel-text="再想想"
    @close="pendingUncheck = null"
    @ok="confirmUncheck"
  />
</template>
