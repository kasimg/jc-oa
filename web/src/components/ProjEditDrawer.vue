<script setup lang="ts">
// 维护项目信息抽屉 — 基础信息 + 旧版平铺计价配置 (2026-12-16 回旧版): 顶部客户环节多选 → 每选一个生成一块
// 计价配置 (块序 = 勾选顺序, 块内初始自动带一条空行、至少留一条) → 块内多条计价行 (数据类型/单位/队列/AR/
// 预估量/人数/备注) + 按该客户环节的执行环节逐格拆执行价/手填完成量。自定义维度项目禁保存 (PRJ-0062)。
// 写路径统一走 data/projects 的 updateProject: mock 轨本地写回+留痕, 接后端轨 await /api/project/update
import { computed, nextTick, reactive, shallowRef, watch } from 'vue'
import { getActivePinia } from 'pinia'
import { Check, Plus, Trash2, X } from 'lucide-vue-next'
import Banner from '@/components/Banner.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import MultiSelect from '@/components/MultiSelect.vue'
import OaDateField from '@/components/OaDateField.vue'
import PriceChangeReasonField from '@/components/PriceChangeReasonField.vue'
import OaFieldGroup from '@/components/OaFieldGroup.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import ProjEditDetailCard from '@/components/ProjEditDetailCard.vue'
import ProjCustomerLockNote from '@/components/ProjCustomerLockNote.vue'
import SysPricingStageDrawer from '@/components/SysPricingStageDrawer.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { CUSTOMERS } from '@/data/customers'
import { ensureDirectory } from '@/data/directory'
import { ensurePersonBoot } from '@/data/personSource'
import { PRICING_CONFIG, loadPricingConfig } from '@/data/pricingConfig'
import { SYS_TAG_GROUPS, appendDictValue, findDictRow } from '@/data/system'
import { assistantOptions, bizOptions, pmOptions } from '@/biz/people'
import { custOptionText } from '@/biz/customers'
import { custShortText } from '@/utils/format'
import { dictLabels } from '@/biz/dict'
import { flatPricingMissing, flatRowsOf, isCustomDimProject, stageOverlap, unionStages } from '@/biz/pricing'
import { bizOwnersForCustomer, customerContactOptions, customerUnlinkConsequence, projectNeedsCustomerUnlinkConfirm } from '@/biz/proj'
import { projEditCommonPayload } from '@/biz/projEditPayload'
import {
  projAssistants,
  projBaseMissing,
  projBizOwners,
  projNameWarn,
  projNameIssue,
  projPms,
  updateProject,
  type Project,
} from '@/data/projects'
import {
  blockedUncheckReason, blocksToPricingRows, buildBlankRow, buildRowDraft, buildStageDrafts,
  collectUnitResetTargets, unitResetConsequence, unitResetTitle,
  type BlockDraft, type RowDraft, type StageDraft,
} from '@/biz/projPricingDraft'
import { useAuthStore } from '@/stores/auth'
import { submitWithToast, toast } from '@/stores/toast'
import { PT } from '@/permPoints'
const props = defineProps<{ open: boolean; project: Project | null }>()
const emit = defineEmits<{ close: []; saved: [] }>()
// 项目标签候选只要名称 (SYS_TAG_GROUPS.values 是 {标识符,名称}[], 弹窗多选吃名称; 每次渲染现读, 回灌/保存后同引用覆写即生效)
const projTagNames = (): string[] => (SYS_TAG_GROUPS[0]?.values ?? []).map((x) => x.t)
// 客户环节字典快照 (D4② 打开抽屉即重拉): 换水后 computed 自然重算
const customerStageOpts = computed(() => PRICING_CONFIG.customerStages.map((c) => ({ v: c.id, t: c.name })))
const nameOf = (id: string): string => PRICING_CONFIG.customerStages.find((c) => c.id === id)?.name ?? id
const stagesOf = (id: string): string[] => PRICING_CONFIG.customerStages.find((c) => c.id === id)?.stages ?? []
// 数据类型/计价单位选项现读字典轨 (报错文案/下拉值域单源)
const dataTypeOpts = computed(() => dictLabels(findDictRow('dataType')))
const unitOpts = computed(() => dictLabels(findDictRow('unit')))
const typeLineOpts = computed(() => [{ v: '', t: '' }, ...dataTypeOpts.value.map((t) => ({ v: t, t }))])
const unitLineOpts = computed(() => [{ v: '', t: '' }, ...unitOpts.value.map((u) => ({ v: u, t: u }))])
const form = reactive({
  name: '', customer: '', customerContacts: [] as string[], pms: [] as string[],
  bizOwners: [] as string[], assistants: [] as string[], started: '', deadline: '',
  accuracy: '', tags: [] as string[], customerStages: [] as string[],
  blocks: [] as BlockDraft[], reason: '',
})
// 遮罩/× 判脏: 表单模型深快照; 客户环节字典后到触发的格子补齐用 refill 重拍基线 (未动过不误报)
const { isDirty, refill } = useFormDirty(form, () => props.open)
const err = shallowRef('')
let unlinkConfirmed = false
// 校验失败聚焦首错用 (T1 toast 样板, 照 CustomerDrawer 的 ref+focus 形态)
const nameInp = shallowRef<HTMLInputElement | null>(null)
const pmPick = shallowRef<InstanceType<typeof MultiSelect> | null>(null)
const bizPick = shallowRef<InstanceType<typeof MultiSelect> | null>(null)
const startInp = shallowRef<InstanceType<typeof OaDateField> | null>(null)
const stagePick = shallowRef<InstanceType<typeof MultiSelect> | null>(null)
const stageDrafts = buildStageDrafts
const rowDraft = (r: Parameters<typeof buildRowDraft>[1], sts: string[]): RowDraft => buildRowDraft(props.project, r, sts)
const blankRow = buildBlankRow
const newBlock = (id: string): BlockDraft => ({ stageId: id, rows: [blankRow(stagesOf(id))] })
/** 选中客户环节数组: 老单选 (customerStageId) 回退单元素; 每块按该客户环节执行环节铺格子 */
function selectedOf(p: Project): string[] {
  if (p.customerStageIds?.length) return [...p.customerStageIds]
  return p.customerStageId ? [p.customerStageId] : []
}
function initBlocks(p: Project, ids: string[]): BlockDraft[] {
  const rows = flatRowsOf(p)
  return ids.map((id) => {
    const mine = rows.filter((r) => r.customerStageId === id).map((r) => rowDraft(r, stagesOf(id)))
    return { stageId: id, rows: mine.length ? mine : [blankRow(stagesOf(id))] }
  })
}
// 只在打开时灌表单: 外部静默换水 (实时事件刀) 不得覆盖用户编辑中的值
watch(() => props.open, (o) => {
  const p = props.project
  if (!o || !p) return
  // 候选台账消费点即拉 (D4②): 目录/人员/客户环节字典快照
  void ensureDirectory().catch(() => {})
  void ensurePersonBoot().catch(() => {})
  void loadPricingConfig().catch(() => {})
  // 对接人回显: 客户目录存在时只保留仍在该客户名单里的 id; 缺目录时保留原值供展示/不丢人
  const cur = CUSTOMERS.find((c) => c.id === p.customer)
  const ids = selectedOf(p)
  Object.assign(form, {
    name: p.name,
    customer: p.customer,
    customerContacts: cur
      ? (p.customerContacts ?? []).filter((c) => cur.contacts.some((x) => x.id === c.id)).map((c) => c.id)
      : (p.customerContacts ?? []).map((c) => c.id),
    pms: projPms(p),
    bizOwners: projBizOwners(p),
    assistants: projAssistants(p),
    started: p.started,
    deadline: p.deadline,
    accuracy: p.accuracy === '' ? '' : String(p.accuracy),
    tags: [...p.tags],
    customerStages: ids,
    blocks: initBlocks(p, ids),
    reason: '',
  })
  err.value = ''
  unlinkConfirmed = false
  unitResetConfirmed = false
  resetCarryUnlink = false
  pendingCustomerUnlink.value = false
  pendingResetTargets.value = null
})
/** 含自定义维度组合行 (固定两因子之外) → 警示横幅 + 禁保存 (PRJ-0062 同口径) */
const customDim = computed(() => props.project !== null && isCustomDimProject(props.project))
const nameWarn = computed(() => projNameWarn(form.name, CUSTOMERS))
/** BR-PRO-9 阻断 (PRJ-0036 同闸, 2026-10-29): 命中且改名才拦——名字一字未改放行, 存量脏项目可编辑别字段 */
const nameIssue = computed(() => projNameIssue(form.name, props.project?.name ?? '', CUSTOMERS))
/** 项目负责人候选: directory 全员 (UI1 口径放开), keep 住存量脏值与已选的人 */
const pmOpts = computed(() => pmOptions(form.pms))
const curCust = computed(() => CUSTOMERS.find((c) => c.id === form.customer) ?? null)
/** 客户候选 = 当前角色可见的客户目录 (服务端按权限与数据范围裁行); 缺目录时兜住项目原客户显示 */
const customerOptions = computed(() => {
  const opts = CUSTOMERS.map((c) => ({ v: c.id, t: custOptionText(c) }))
  const p = props.project
  if (p && !opts.some((o) => o.v === p.customer)) opts.unshift({ v: p.customer, t: p.customerName || custShortText(p.customerShort, p.customer) })
  return opts
})
const customerDisabled = computed(() => props.project?.customerLocked === true || props.project?.deletePending === true)
const pendingCustomerUnlink = shallowRef(false)
const needCustomerUnlinkConfirm = computed(() => projectNeedsCustomerUnlinkConfirm(props.project, form.customer))
const customerUnlinkText = computed(() => customerUnlinkConsequence(props.project?.customerChangeUnlinks ?? []))
/** 换客户: 清空原对接人; 商务负责人只保留仍在新客户名单里的人, 不足一人由保存前必填提醒补选 */
function onCustomerChange(next: string): void {
  if (customerDisabled.value || next === form.customer) return
  form.customer = next
  form.customerContacts = []
  unlinkConfirmed = false
  resetCarryUnlink = false
  const cur = CUSTOMERS.find((c) => c.id === next)
  form.bizOwners = bizOwnersForCustomer(form.bizOwners, cur ? cur.bizOwners ?? [] : null)
}
/** 商务负责人候选 = 所选客户的商务负责人 (keep 只在客户没换时兜住原值) */
const bizKeep = computed(() => (props.project && form.customer === props.project.customer ? projBizOwners(props.project) : []))
const bizOpts = computed(() => bizOptions(curCust.value, bizKeep.value))
const asstOpts = computed(() => assistantOptions(form.assistants))
const contactOpts = computed(() => customerContactOptions(curCust.value?.contacts ?? null, props.project?.customerContacts))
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
/** 待确认的取消勾选 (确认前不改已选与块; null = 无待确认) */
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
  const blocked = blockedUncheckReason(form.blocks, cand, nameOf)
  if (blocked) {
    err.value = blocked
    toast(err.value, 'err')
    return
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
        // 字典后到: 缺的格子从原行 src 回填 (保 id/baseDone, 否则保存会丢归属误清价)
        r.stages = stageDrafts(r.src ?? null, sts).map((d) => r.stages.find((x) => x.stage === d.stage) ?? d)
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
  s.details.push({ src: null, type: '', unit: '', queue: '', remark: '', ap: '', doneManual: '', disabled: false })
}
function delDetail(s: StageDraft, i: number): void {
  if (s.details.length > 1) s.details.splice(i, 1)
}
function delRow(b: BlockDraft, i: number): void {
  if (b.rows.length > 1) b.rows.splice(i, 1)
}
const rowKeyLocked = (r: RowDraft): boolean => r.keyLocked === true
const rowDeleteLocked = (r: RowDraft): boolean => r.deleteLocked === true
const pendingResetTargets = shallowRef<{ suppliers: string[]; bases: string[] } | null>(null)
let unitResetConfirmed = false
let resetCarryUnlink = false
function cancelUnitReset(): void {
  pendingResetTargets.value = null
  resetCarryUnlink = false
}
async function confirmUnitReset(): Promise<void> {
  pendingResetTargets.value = null
  unitResetConfirmed = true
  if (resetCarryUnlink) {
    unlinkConfirmed = true
    resetCarryUnlink = false
  }
  await save()
}
async function confirmCustomerUnlink(): Promise<void> {
  pendingCustomerUnlink.value = false
  unlinkConfirmed = true
  await save()
}
const rowsOf = (blocks: BlockDraft[]) => blocksToPricingRows(blocks, nameOf)

const saving = shallowRef(false)
const saveDisabled = computed(() => saving.value || customDim.value)

/** 聚焦第一个缺失的必填字段 (序与 projBaseMissing 的判定序一致) */
function focusFirstEmpty(): void {
  if (!form.name.trim()) nameInp.value?.focus()
  else if (!form.pms.length) pmPick.value?.focus()
  else if (!form.bizOwners.length) bizPick.value?.focus()
  else if (!form.started) startInp.value?.focus()
}

async function save(): Promise<void> {
  const p = props.project
  if (!p || saveDisabled.value) return
  const confirmUnitPriceReset = unitResetConfirmed
  const confirmUnlink = unlinkConfirmed
  unlinkConfirmed = false
  unitResetConfirmed = false
  resetCarryUnlink = false
  err.value = ''
  // 必填聚合: 行内红字保留 + 聚焦首错 + 一句 toast (T1, 判定单源在数据层 projBaseMissing)
  const missing = projBaseMissing({
    name: form.name, customer: form.customer, started: form.started,
    pms: form.pms, bizOwners: form.bizOwners,
  })
  if (missing.length) {
    err.value = `请填写：${missing.join('、')}`
    toast(err.value, 'err')
    nextTick(focusFirstEmpty)
    return
  }
  // 自定义维度项目禁保存 (PRJ-0062 同口径)
  if (customDim.value) {
    err.value = '该项目含自定义维度组合行，旧表单暂不支持保存'
    toast(err.value, 'err')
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
  // BR-PRO-9 升级阻断 (PRJ-0036 同闸): 改名撞客户信息即拦, 行内红字 + 聚焦名称框
  if (nameIssue.value) {
    err.value = nameIssue.value
    toast(err.value, 'err')
    nextTick(() => nameInp.value?.focus())
    return
  }
  if (!confirmUnlink && needCustomerUnlinkConfirm.value) {
    pendingCustomerUnlink.value = true
    return
  }
  if (!confirmUnitPriceReset) {
    const affected = collectUnitResetTargets(form.blocks)
    if (affected.suppliers.length || affected.bases.length) {
      pendingResetTargets.value = affected
      resetCarryUnlink = confirmUnlink
      return
    }
  }
  saving.value = true
  try {
    await updateProject(p.id, {
      ...projEditCommonPayload(p, form, curCust.value, unionStages(form.customerStages, PRICING_CONFIG.customerStages)),
      name: form.name,
      customer: form.customer,
      customerStages: [...form.customerStages],
      pricingRows: rows,
      ...(confirmUnitPriceReset ? { confirmUnitPriceReset: true } : {}),
    })
    toast('已保存')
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
  <!-- K7: 自绘主壳收编通用 Drawer (860px 按值档归 md; slot 内容 v-if=project 防 open 与行短暂不同步时空引用) -->
  <Drawer
    :open="open && project !== null"
    size="md"
    title="维护项目信息"
    :dirty="isDirty"
    :busy="saving"
    @close="emit('close')"
  >
    <template #subtitle>
      {{ project?.name }} · {{ project?.id }}
    </template>

    <template v-if="project">
      <Banner
        v-if="customDim"
        tone="warn"
        class="mb-3"
      >
        该项目含自定义维度组合行，旧表单暂不支持保存
      </Banner>
      <OaFieldGroup legend="基础信息">
        <div>
          <label class="text-[12.5px] font-semibold text-ink-2">项目编号</label>
          <input
            class="inp mt-1.5 h-9 w-full bg-panel-2 text-[13px] text-ink-3"
            :value="project.id"
            readonly
          >
        </div>
        <div>
          <label class="text-[12.5px] font-semibold text-ink-2">项目名称 <span class="text-down">*</span></label>
          <input
            ref="nameInp"
            v-model="form.name"
            class="inp mt-1.5 h-9 w-full text-[13px]"
          >
          <!-- BR-PRO-9: 撞名即时提示, 改名时提交阻断 (PRJ-0036 同闸), 名字一字未改只提示不拦 -->
          <div
            v-if="nameWarn"
            class="mt-1.5 text-[12px] font-semibold text-down"
          >
            {{ nameWarn }}
          </div>
        </div>
        <div>
          <label class="text-[12.5px] font-semibold text-ink-2">客户 <span class="text-down">*</span></label>
          <OaSelect
            :model-value="form.customer"
            class="mt-1.5 w-full"
            size="md"
            :options="customerOptions"
            :disabled="customerDisabled"
            placeholder="请选择"
            @update:model-value="(v: string | string[]) => onCustomerChange(String(v))"
          />
          <ProjCustomerLockNote :project="project" />
        </div>
        <div class="col-span-2">
          <label class="text-[12.5px] font-semibold text-ink-2">客户对接人</label>
          <MultiSelect
            v-model="form.customerContacts"
            class="mt-1.5 w-full"
            :options="contactOpts"
            :disabled="!form.customer"
            placeholder="打字搜索客户对接人，可多选"
            :empty-text="form.customer ? '该客户还没配对接人' : '尚未选择客户'"
          />
        </div>
        <div class="col-span-2">
          <label class="text-[12.5px] font-semibold text-ink-2">项目负责人 <span class="text-down">*</span></label>
          <MultiSelect
            ref="pmPick"
            v-model="form.pms"
            class="mt-1.5 w-full"
            :options="pmOpts"
            placeholder="打字搜索负责人，至少选一位"
            empty-text="没有可选的启用账号 —— 候选是勾了「维护项目日报」的内部账号，且填了显示名"
          />
        </div>
        <div class="col-span-2">
          <label class="text-[12.5px] font-semibold text-ink-2">商务负责人 <span class="text-down">*</span></label>
          <MultiSelect
            ref="bizPick"
            v-model="form.bizOwners"
            class="mt-1.5 w-full"
            :options="bizOpts"
            placeholder="打字搜索商务负责人，至少选一位"
            :empty-text="form.customer ? '该客户还没配商务负责人' : '尚未选择客户'"
          />
        </div>
        <div class="col-span-2">
          <label class="text-[12.5px] font-semibold text-ink-2">项目助理</label>
          <MultiSelect
            v-model="form.assistants"
            class="mt-1.5 w-full"
            :options="asstOpts"
            placeholder="打字搜索项目助理"
            empty-text="没有「项目助理」角色的启用账号（且需填了显示名）"
          />
        </div>
        <div>
          <label class="text-[12.5px] font-semibold text-ink-2">开始时间 <span class="text-down">*</span></label>
          <OaDateField
            ref="startInp"
            v-model="form.started"
            class="mt-1.5 h-9 w-full text-[13px]"
          />
        </div>
        <div>
          <label class="text-[12.5px] font-semibold text-ink-2">结束时间</label>
          <OaDateField
            v-model="form.deadline"
            class="mt-1.5 h-9 w-full text-[13px]"
          />
        </div>
        <div>
          <label class="text-[12.5px] font-semibold text-ink-2">要求的准确率（%）</label>
          <input
            v-model="form.accuracy"
            class="inp mt-1.5 h-9 w-full text-[13px]"
            placeholder="如 98.5"
          >
        </div>
        <div class="col-span-2">
          <label class="text-[12.5px] font-semibold text-ink-2">项目标签</label>
          <MultiSelect
            v-model="form.tags"
            class="mt-1.5 w-full"
            :options="projTagNames()"
            placeholder="打字搜索标签，可多选"
            :quick-add="tagQuickAdd"
          />
        </div>
      </OaFieldGroup>

      <OaFieldGroup
        class="mt-4"
        legend="计价配置（客户环节 → 计价行）"
      >
        <div class="col-span-2">
          <div class="flex items-center justify-between">
            <label class="text-[12.5px] font-semibold text-ink-2">客户环节 <span class="text-down">*</span></label>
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
            class="mt-1.5 w-full"
            :options="customerStageOpts"
            placeholder="打字搜索客户环节，可多选"
            empty-text="还没有配置客户环节"
          />
        </div>

        <PriceChangeReasonField
          v-model="form.reason"
          class="col-span-2"
          placeholder="修改已有承接单价或执行参考价时必填，其他计价变更选填"
        />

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
            <div class="flex items-center justify-between gap-2">
              <div class="flex flex-wrap items-center gap-2">
                <span class="text-[12.5px] font-semibold text-ink-2">计价行 {{ ri + 1 }}</span>
                <span
                  v-if="r.disabled"
                  class="badge plain"
                >已停用</span>
                <button
                  type="button"
                  class="text-[11.5px] font-semibold text-accent hover:underline"
                  @click="r.disabled = !r.disabled"
                >
                  {{ r.disabled ? '恢复' : '停用' }}
                </button>
                <span
                  v-if="rowKeyLocked(r)"
                  class="text-[11.5px] text-ink-3"
                >{{ (r.keyLockReasons ?? [])[0] || '已被客户结算引用' }}</span>
              </div>
              <div class="flex items-center gap-2">
                <button
                  v-if="b.rows.length > 1 && !rowDeleteLocked(r)"
                  v-oa-tip="'删除本条计价行'"
                  class="rounded-md border border-line bg-panel p-1.5 text-down"
                  @click="delRow(b, ri)"
                >
                  <Trash2 class="h-[14px] w-[14px]" />
                </button>
                <span
                  v-else-if="b.rows.length > 1 && rowDeleteLocked(r)"
                  class="text-[11.5px] text-ink-3"
                  :title="(r.deleteLockReasons ?? []).join('、')"
                >{{ (r.deleteLockReasons ?? [])[0] || '当前不可删除' }}</span>
              </div>
            </div>
            <div class="mt-1 grid grid-cols-2 gap-x-5 gap-y-4">
              <div>
                <label class="text-[12.5px] font-semibold text-ink-2">数据类型 <span class="text-down">*</span></label>
                <input
                  v-if="rowKeyLocked(r)"
                  class="inp mt-1.5 h-9 w-full bg-panel-2 text-[13px] text-ink-3"
                  :value="r.type"
                  :title="(r.keyLockReasons ?? []).join('、') || '已被客户结算引用'"
                  readonly
                >
                <OaSelect
                  v-else
                  v-model="r.type"
                  class="mt-1.5 w-full"
                  size="md"
                  :options="typeLineOpts"
                />
              </div>
              <div>
                <label class="text-[12.5px] font-semibold text-ink-2">计价单位 <span class="text-down">*</span></label>
                <input
                  v-if="rowKeyLocked(r)"
                  class="inp mt-1.5 h-9 w-full bg-panel-2 text-[13px] text-ink-3"
                  :value="r.unit"
                  :title="(r.keyLockReasons ?? []).join('、') || '已被客户结算引用'"
                  readonly
                >
                <OaSelect
                  v-else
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
                <ProjEditDetailCard
                  v-for="(d, di) in s.details"
                  :key="di"
                  :detail="d"
                  :index="di"
                  :can-delete-slot="s.details.length > 1"
                  :parent-disabled="r.disabled"
                  :type-opts="typeLineOpts"
                  :unit-opts="unitLineOpts"
                  @remove="delDetail(s, di)"
                />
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
      </OaFieldGroup>

      <div
        v-if="err"
        class="mt-3 text-[12.5px] font-semibold text-down"
      >
        {{ err }}
      </div>
    </template>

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
            :disabled="saveDisabled"
            @click="save"
          >
            <Check class="h-[15px] w-[15px]" /> 保存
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
  <ConfirmBox
    v-if="pendingCustomerUnlink"
    title="更换所属客户将解除原有单据关联"
    :consequence="customerUnlinkText"
    ok-text="确认更换并保存"
    cancel-text="取消"
    ok-variant="primary"
    @close="pendingCustomerUnlink = false"
    @ok="confirmCustomerUnlink"
  />
  <ConfirmBox
    v-if="pendingResetTargets !== null"
    :title="unitResetTitle(pendingResetTargets)"
    :consequence="unitResetConsequence(pendingResetTargets)"
    ok-text="确认清空并保存"
    cancel-text="再想想"
    @close="cancelUnitReset"
    @ok="confirmUnitReset"
  />
</template>
