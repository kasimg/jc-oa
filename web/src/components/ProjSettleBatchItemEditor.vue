<script setup lang="ts">
// 项目结算批量发起的单条明细编辑器 (V236 结算批次化, 逻辑自 ProjSettleInitModal 逐字迁移):
// 每家供应商自带 周期/付款月/打款公司/付款方式 —— 同项目不同供应商打款主体可不同 (2026-11-11 拍板)。
// item 由父层传入 reactive 引用, 组件内直写生效 (OaTable cell 槽先例); 重提/编辑形态 = 单条目复用
// 同一路径 (供应商锁定、组合扣自己、mismatch 提示照原), 行为与旧版单供应商表单一致。
import { computed, ref, shallowRef, toRef, watch } from 'vue'
import { AlertTriangle, Trash2 } from 'lucide-vue-next'
import OaSelect from '@/components/OaSelect.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { PROJECTS, type Project } from '@/data/projects'
import {
  coefBad, comboKeyOf, defaultPayMonth, expandRows, lineBonus, lineCoef, lineEff, lineScaled,
  lineTotal, linesTotal, resubmitMismatch, retimeRows, sameCombo, splitBatchNote, touchRow,
} from '@/biz/settle'
import type { FormLine, SettleBatchItem, SettleCombo } from '@/biz/settle'
import {
  payerFull,
  payerShorts,
  settleCombos,
  supName,
} from '@/data/settles';
import { WAYS } from '@/biz/state-texts.gen';
import type { SettleApply, SettleLine } from '@/data/settles'
import { comboAvailable } from '@/biz/pricing'
import { supUsableOf } from '@/data/suppliers'
import { money } from '@/utils/format'
import { decSum } from '@/biz/decimal'
import { decFieldError } from '@/biz/validators'

const props = defineProps<{
  proj: string
  index: number
  item: SettleBatchItem
  /** 可删 (新增形态且不止一条); 编辑/重提恒 false */
  removable: boolean
  /** 重提/编辑批次形态: 供应商锁定 */
  editing: boolean
  /** 重提母本 (mismatch 判据 + 组合扣量排除自己) */
  exist?: SettleApply | null
  /** 编辑草稿批次 (V236 刀③) 的预填明细: 草稿行已填的数按组合 key 回填 (重提 exist 之外的第二条预填入口) */
  prefillLines?: SettleLine[] | null
  /** 同批其他条目已选的供应商 (供应商下拉里滤掉, 防同批重复) */
  takenSups?: string[]
  today: string
}>()
const emit = defineEmits<{ remove: [] }>()

/** 条目对象由父层 reactive 数组提供, 子件就地编辑 (引用语义, OaTable row.line 直写同款):
 *  toRef 拿引用, 写入走局部名 —— vue/no-mutating-props 只认 props. 前缀链, 语义不变 */
const item = toRef(props, 'item')

const COMPANIES = computed(() => payerShorts())
/** 下拉里的选项文字带工商全称（SRC `{{ pi.short }} · {{ pi.full }}` 同形）：打款主体是审批对象之一，
 *  只给短名会让人在「镇江嘉创 / 毕节嘉创」之间看错；落库仍存短名（字典 payer 短名那一份，不动结算单聚合键） */
const companyLabel = (short: string): string => `${short} · ${payerFull(short)}`

const thisProj = computed<Project | null>(() => PROJECTS.find((p) => p.id === props.proj) ?? null)
/** 结算周期/付款月份候选共用 37 个月表 */
const monthOpts = computed(() => {
  const now = new Date()
  const list: string[] = []
  for (let i = -24; i <= 12; i++) {
    const d = new Date(now.getFullYear(), now.getMonth() + i, 1)
    list.push(`${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`)
  }
  return list
})
const monthSelectOptions = computed(() => monthOpts.value.map((m) => ({ v: m, t: m })))
const companySelectOptions = computed(() => [
  { v: '', t: '请选择打款公司' },
  ...COMPANIES.value.map((c) => ({ v: c, t: companyLabel(c) })),
])
const methodSelectOptions = WAYS.map((m) => ({ v: m, t: m }))

/** 该供应商可结算的计价组合 —— 明细行只从这一份展开 (BR-STL-9)；重提时扣已占量不扣自己 */
const availableCombos = computed(() => settleCombos(props.proj, item.value.sup, item.value.period, props.exist?.id ?? ''))
const prefillSrc = computed<SettleLine[]>(() => (props.editing ? props.exist?.lines : props.prefillLines) ?? [])
const removedUnavailable = ref(new Set<string>())
/** 草稿/回退单原明细对应计价明细仍挂在本项目但已停用 (父行或明细): 保留输入供核对, 改用有效项前不可提交 */
const unavailableCombos = computed<SettleCombo[]>(() => {
  const p = thisProj.value
  const party = p?.parties.find((q) => q.sup === item.value.sup)
  if (!p || !party) return []
  const seen = new Set<string>()
  const out: SettleCombo[] = []
  for (const l of prefillSrc.value) {
    const key = comboKeyOf(l)
    if (removedUnavailable.value.has(key) || seen.has(key)) continue
    if (availableCombos.value.some((c) => sameCombo(l, c))) continue
    const raw = party.items.find((i) => (l.comboId && i.comboId === l.comboId)
      || (!l.comboId && i.type === l.type && i.unit === l.unit && i.stage === l.stage))
    if (!raw || comboAvailable(p, raw.comboId)) continue
    seen.add(key)
    out.push({
      key, comboId: raw.comboId ?? '', type: l.type, unit: l.unit, stage: l.stage,
      queue: l.queue ?? '', pricingRemark: l.pricingRemark ?? '', ap: null, done: 0,
      monthDaily: 0, monthSettled: 0, monthDone: 0, noPrice: false, split: false, rangeText: '',
      unavailable: true,
    })
  }
  return out
})
const combos = computed<SettleCombo[]>(() => [...availableCombos.value, ...unavailableCombos.value])
/** 已被项目经理确认移除的停用行不再算「组合丢失」; 真正被删除的组合仍显式挡住重提 */
const mismatch = computed(() => {
  const kept = combos.value.map((c) => ({ comboId: c.comboId, type: c.type, unit: c.unit }))
  for (const l of prefillSrc.value) {
    if (removedUnavailable.value.has(comboKeyOf(l))) {
      kept.push({ comboId: l.comboId ?? '', type: l.type, unit: l.unit })
    }
  }
  return resubmitMismatch(
    props.exist,
    thisProj.value?.parties ?? [],
    kept,
    props.exist ? props.exist.supplierName || props.exist.sup : '',
  )
})
const unavailableMsg = computed(() => {
  const rows = item.value.lines
    .filter((_, n) => combos.value[n]?.unavailable)
    .map((l) => `${l.type} · ${l.unit}`)
  return rows.length ? `以下计价明细已停用，不可原样提交：${rows.join('、')}` : ''
})
function removeUnavailable(n: number): void {
  const l = item.value.lines[n]
  if (!l) return
  removedUnavailable.value = new Set([...removedUnavailable.value, l.key])
  item.value.lines = item.value.lines.filter((_, i) => i !== n)
}
/** 快照变更核对提示 (ADR 0011): 草稿/已回退单进入编辑表单时, 若对应执行计价明细的数据类型或计价单位已变更,
 *  提醒用户按最新类型与单位核对数量和单价后再提交 */
const snapshotStaleMsg = computed(() => {
  const srcLines = props.editing ? (props.exist?.lines ?? []) : (props.prefillLines ?? [])
  if (!srcLines.length) return ''
  const diffs: string[] = []
  for (const l of srcLines) {
    if (!l.comboId) continue
    const c = combos.value.find((x) => x.comboId === l.comboId)
    if (!c) continue
    const oldKey = `${l.type} · ${l.unit}`
    const newKey = `${c.type} · ${c.unit}`
    if (oldKey !== newKey) diffs.push(`${oldKey} → ${newKey}`)
  }
  return diffs.length
    ? `项目计价明细的数据类型或计价单位已变更（${Array.from(new Set(diffs)).join('、')}），请按最新单位重新核对数量与单价后再提交。`
    : ''
})
/** 门户账号判据（服务端下发优先）: 既有行吃行上 supAccount, 新建行吃项目 parties[].supAccount (ADR 0011) */
const supNoAcct = computed(() => {
  if (props.exist?.sup === item.value.sup) return props.exist.supAccount === false
  const party = thisProj.value?.parties.find((q) => q.sup === item.value.sup)
  return party?.supAccount === false
})
/** BR-STL-16：付款月份 + 付款方式 → 付款日，当场算给 PM 看，不用等结算单出来 */
const payDates = computed(() => splitBatchNote(item.value.method, item.value.payMonth, props.today))
/** 定价格子的 placeholder：该期没生效价 = 「待定」（价未定），有价 = 「定价」 */
function pricePh(c: { ap: number | null } | undefined): string {
  return c && c.ap != null ? '定价' : '待定'
}
/** 换供应商要按新组合重铺明细；只盯 sup（周期变化走 retime 那条 watch, 重铺会清人填的量）。
 *  重提/编辑批次时供应商锁死, 这条只对新增生效。immediate = 开窗首铺 (父层构造的 lines 是空壳)；
 *  预填源两条: 重提吃母本 exist.lines, 编辑草稿批次吃 prefillLines (V236 刀③), 都没有 = 按日报现铺 */
function layRows(): void {
  item.value.lines = expandRows(combos.value, props.editing ? props.exist?.lines : (props.prefillLines ?? null))
}
watch(() => [props.proj, item.value.sup], layRows, { immediate: true })
/** 供应商下拉只列可发起档（状态闸 STL-0021 + 材料闸 STL-0022 的前端口径，supUsableOf 单源）。
 *  编辑在途单的现值可能已不可发起，追加在尾部保显示（编辑态下拉禁用，只为不显空白）。
 *  同批其他条目已选的供应商直接不出现（2026-11-12: 选的时候就选不了重复，不必等提交报错）
 *  —— 自己已选的那家始终保留。 */
const supOpts = computed<Array<{ sup: string }>>(() => {
  const taken = props.takenSups ?? []
  const list = (thisProj.value?.parties ?? [])
    .filter((q) => supUsableOf(q.sup) && (q.sup === item.value.sup || !taken.includes(q.sup)))
    .map((q) => ({ sup: q.sup }))
  if (item.value.sup && !list.some((q) => q.sup === item.value.sup)) list.push({ sup: item.value.sup })
  return list
})
const supSelectOptions = computed(() => {
  const head = !thisProj.value?.parties.length
    ? [{ v: '', t: '该项目还没有供应商' }]
    : (supOpts.value.length ? [] : [{ v: '', t: '该项目的供应商均不可发起结算（非启用或材料已过期）' }])
  return [...head, ...supOpts.value.map((q) => ({ v: q.sup, t: supName(q.sup) }))]
})
/** 换结算周期 → **就地换价**，不重铺行：手改过的格子由 biz/retimeRows 保住。
 *  付款月份没被人碰过就跟着走，省得每次手动对齐 */
watch(() => item.value.period, () => {
  item.value.lines = retimeRows(item.value.lines, combos.value, { editing: props.editing })
  if (!item.value.pmTouched) item.value.payMonth = defaultPayMonth(item.value.period, props.today)
})

/** 付款月份换选 (OaSelect 无 @change): 落值并打「人动过」标 —— 只在人选时触发, 程序铺值不标 */
function onPayMonth(v: string): void {
  item.value.payMonth = v
  item.value.pmTouched = true
}
/** 格子改动: 打上「人改过」标再顺手重算金额 (SRC onLine 同位) */
function onCell(n: number, k: 'qty' | 'price' | 'amount', v: string): void {
  const l = item.value.lines[n]
  if (l) item.value.lines[n] = touchRow(l, k, v)
}
/** 结算数量格显示值: 默认 0 (未手改) 显示为空白 + placeholder 0 —— 点击即可直接键入, 不用先删 0 */
function qtyShown(l: FormLine): string {
  return !l.qtyTouched && l.qty.trim() !== '' && Number(l.qty) === 0 ? '' : l.qty
}

// ──── 4 色语义循环分组卡 + 9 列定宽对齐编辑表 (.sd-grid + OaTable) ────
const SUP_CARD_THEMES = [
  {
    border: 'border-accent/35',
    bar: 'bg-accent',
    headBg: 'border-b border-accent/20 bg-accent/[0.08]',
    badge: 'bg-accent text-on-accent',
    footBg: 'bg-accent/[0.06]',
  },
  {
    border: 'border-up/35',
    bar: 'bg-up',
    headBg: 'border-b border-up/20 bg-up/[0.08]',
    badge: 'bg-up text-on-accent',
    footBg: 'bg-up/[0.06]',
  },
  {
    border: 'border-chart-line/35',
    bar: 'bg-chart-line',
    headBg: 'border-b border-chart-line/20 bg-chart-line/[0.09]',
    badge: 'bg-chart-line text-on-accent',
    footBg: 'bg-chart-line/[0.06]',
  },
  {
    border: 'border-info/35',
    bar: 'bg-info',
    headBg: 'border-b border-info/20 bg-info/[0.09]',
    badge: 'bg-info text-on-accent',
    footBg: 'bg-info/[0.06]',
  },
] as const
const theme = computed(() => SUP_CARD_THEMES[props.index % SUP_CARD_THEMES.length]!)
const hasSplitPrice = computed(() => combos.value.some((c) => c.split))

// 弹窗抽屉内表不挂视口帽也不分页 (:cap="false" :pager="false"); combos 与 lines
// 平行数组按下标对位 → 展平 LineVM 带下标 (cell 槽只有 row 无下标); 合计行迁 foot 与列对齐
type LineVM = { line: FormLine, combo: SettleCombo | undefined, n: number }
const linePage = shallowRef(1)
const linePageSize = shallowRef(500)
watch(() => item.value.lines, () => { linePage.value = 1 })
const lineVMs = computed<LineVM[]>(() => item.value.lines.map((l, n) => ({ line: l, combo: combos.value[n], n })))
const lineCols: OaCol<LineVM>[] = [
  { key: 'stageQueue', title: '执行环节 / 队列', width: 'w-[140px]' },
  { key: 'type', title: '数据类型 / 单位 · 日报参考', width: 'w-[190px]' },
  { key: 'qty', title: '结算数量', num: true, width: 'w-[124px]' },
  { key: 'price', title: '定价（含税）', num: true, width: 'w-[118px]' },
  { key: 'amount', title: '结算金额', num: true, width: 'w-[136px]' },
  { key: 'coef', title: '系数（%）', num: true, width: 'w-[74px]' },
  { key: 'reward', title: '奖惩金额', num: true, width: 'w-[114px]' },
  {
    key: 'subtotal',
    title: '结算小计',
    num: true,
    width: 'w-[150px]',
    thClass: 'sub-col',
    tdClass: 'sub-cell font-mono font-bold tabular-nums text-ink',
  },
  { key: 'note', title: '备注', width: 'w-[104px]' },
]

/** 系数输入框是 type=number，v-model 会把值自动转成 number（清空则回 ''），故两边都要收 */
function draftCoef(v: string | number | undefined): number | '' {
  const s = String(v ?? '').trim()
  return s === '' ? '' : Number(s)
}
const draftLines = computed<SettleLine[]>(() => combos.value.map((c, n) => {
  const d = item.value.lines[n] ?? { qty: '', price: '', amount: '', coef: '', reward: '', note: '', manual: false }
  const qty = Number(d.qty) || 0
  const price = d.price === '' ? null : Number(d.price)
  const amount = d.amount.trim() === '' ? null : Number(d.amount)
  // 「已改价」的对照物 = 计价配置在该结算周期的带出价；取不到价（区间未命中）就谈不上改过
  return {
    // 组合行 id 随行上行：服务端按它校组合归属与扣已占量（缺键的历史投影行 ''，服务端回退旧三键）
    comboId: c.comboId,
    type: c.type, unit: c.unit, stage: c.stage,
    queue: c.queue ?? '', pricingRemark: c.pricingRemark ?? '',
    qty,
    price: price ?? '',
    amount: amount ?? '',
    // 系数留空 = 未填 = 100（lineCoef 的口径），不要在这里替它写 0，那会把整行金额抹掉
    coef: draftCoef(d.coef),
    bonus: Number(d.reward) || 0,
    note: d.note,
    // 两枚「改过」标记都按**差额**判（SRC packLines 同式）：金额格子是自动铺好的，
    // 拿「非空」当判据会把每一行都标成手动覆盖
    listPrice: c.ap ?? '',
    priceEdited: c.ap != null && price != null && Math.abs(price - Number(c.ap)) > 1e-9,
    amountEdited: amount != null && (d.manual === true || Math.abs(qty * (price ?? 0) - amount) > 0.01),
  }
}))
const sumAmount = computed(() => decSum(draftLines.value.map((l) => lineEff(l))))
const sumScaled = computed(() => decSum(draftLines.value.map((l) => lineScaled(l))))
const sumReward = computed(() => decSum(draftLines.value.map((l) => lineBonus(l))))
const sumTotal = computed(() => linesTotal(draftLines.value))
function lineSubtotal(n: number): number {
  const l = draftLines.value[n]
  return l ? lineTotal(l) : 0
}

/** 条目级校验 (父层逐条目调, 文案与旧弹窗逐字): 一次只报一条 */
function check(submit: boolean): string {
  if (mismatch.value) return mismatch.value
  const blocked = item.value.lines.findIndex((_, n) => combos.value[n]?.unavailable)
  if (blocked >= 0) {
    const l = item.value.lines[blocked]!
    return `「${l.type} · ${l.unit}」的计价明细已停用或不可用，请核对该行并改用有效计价明细后再提交`
  }
  if (!item.value.sup) return '该项目还没有供应商，请先在项目详情维护'
  if (!item.value.company) return '打款公司必填，请手动选择'
  if (!combos.value.length) return '该供应商还没有计价明细，无法结算'
  for (let i = 0; i < item.value.lines.length; i++) {
    const d = item.value.lines[i]!
    const label = combos.value[i]?.type || `第 ${i + 1} 行`
    // 文本格十进制前置校验：空放行，非法/负数就地报（不靠 Number 转 null 静默清空）；奖惩允许负数（罚填负数）
    const bad = decFieldError(d.qty, `「${label}」的结算数量不是数字`, `「${label}」的结算数量不能小于 0`)
      || decFieldError(d.price, `「${label}」的执行结算单价不是数字`, `「${label}」的执行结算单价不能小于 0`)
      || decFieldError(d.amount, `「${label}」的结算金额不是数字`, `「${label}」的结算金额不能小于 0`)
      || decFieldError(d.reward, `「${label}」的奖惩金额不是数字`, `「${label}」的奖惩金额不能小于 0`, false)
    if (bad) return bad
  }
  const lines = draftLines.value
  if (submit && !lines.some((l) => l.qty > 0)) return '至少有一行结算数量要大于 0'
  if (submit) {
    const upriced = lines.filter((l) => l.qty > 0 && l.price === '')
    if (upriced.length) return `「${upriced[0]?.type}」有结算数量但未填写执行结算单价，请填写单价后再提交`
    const badCoef = lines.filter((l) => coefBad(l.coef))
    if (badCoef.length) return `${badCoef.map((l) => `「${l.type}」`).join('、')}的系数要在 0~100 之间`
  }
  if (!/^\d{4}-\d{2}$/.test(item.value.period)) return '请选择结算周期'
  if (!/^\d{4}-\d{2}$/.test(item.value.payMonth)) return '请选择付款月份'
  // BR-STL-16.2：付款月份不得早于结算周期月 —— 早于它意味着「钱在活干完之前就付了」
  if (item.value.payMonth < item.value.period) {
    return `付款月份（${item.value.payMonth}）不能早于结算周期月（${item.value.period}）`
  }
  if (submit && supNoAcct.value) {
    return '这家供应商还没有系统账号（门户账号） —— 结算确认、上传盖章件与发票都要他本人操作'
  }
  if (submit && linesTotal(lines) <= 0) {
    return '金额合计必须大于 0 —— 扣罚大于结算金额时请线下冲抵或并入下期'
  }
  return ''
}

/** 提交前落库构造 (合计与提交共用这一份; 系数归一化后落库) */
function packLines(): SettleLine[] {
  return draftLines.value.map((l) => ({ ...l, coef: lineCoef(l) }))
}

defineExpose({ check, packLines, sumTotal })
</script>

<template>
  <div
    class="relative rounded-[12px] border bg-bg pl-[5px]"
    :class="theme.border"
  >
    <!-- 左侧 5px 语义色粗竖条 -->
    <span
      class="absolute bottom-0 left-0 top-0 w-[5px] rounded-l-[11px]"
      :class="theme.bar"
      aria-hidden="true"
    />

    <!-- 卡片头部：实底白字序号徽标 + 5 字段单行横排 + 竖线分隔实时本家小计 -->
    <div
      class="flex flex-wrap items-center gap-3 rounded-tr-[11px] px-3.5 py-2.5"
      :class="theme.headBg"
    >
      <span
        class="inline-flex shrink-0 items-center rounded-full px-2.5 py-0.5 text-[11.5px] font-bold"
        :class="theme.badge"
      >
        供应商 {{ index + 1 }}
      </span>

      <div class="grid min-w-0 flex-1 grid-cols-2 gap-2.5 lg:grid-cols-[minmax(160px,1.25fr)_minmax(110px,0.85fr)_minmax(185px,1.4fr)_minmax(125px,1fr)_minmax(110px,0.85fr)]">
        <div>
          <div class="text-[11.5px] font-semibold text-ink-2">
            供应商 <span class="text-down">*</span>
          </div>
          <OaSelect
            v-model="item.sup"
            class="mt-1 w-full"
            size="md"
            :disabled="editing"
            :options="supSelectOptions"
          />
        </div>
        <div>
          <div class="text-[11.5px] font-semibold text-ink-2">
            结算周期 <span class="text-down">*</span>
          </div>
          <OaSelect
            v-model="item.period"
            class="mt-1 w-full"
            size="md"
            :options="monthSelectOptions"
            placeholder="请选择结算周期"
          />
        </div>
        <div>
          <div class="text-[11.5px] font-semibold text-ink-2">
            打款公司 <span class="text-down">*</span>
          </div>
          <OaSelect
            v-model="item.company"
            class="mt-1 w-full"
            size="md"
            :options="companySelectOptions"
          />
        </div>
        <div>
          <div class="text-[11.5px] font-semibold text-ink-2">
            付款方式 <span class="text-down">*</span>
          </div>
          <OaSelect
            v-model="item.method"
            class="mt-1 w-full"
            size="md"
            :options="methodSelectOptions"
          />
        </div>
        <div>
          <div class="text-[11.5px] font-semibold text-ink-2">
            付款月份 <span class="text-down">*</span>
          </div>
          <OaSelect
            :model-value="item.payMonth"
            class="mt-1 w-full"
            size="md"
            :options="monthSelectOptions"
            placeholder="请选择付款月份"
            @update:model-value="onPayMonth"
          />
        </div>
      </div>

      <div class="shrink-0 border-l border-line-2 pl-3.5 text-right">
        <div class="text-[11px] font-medium text-ink-3">
          本家小计
        </div>
        <div class="mt-0.5 font-mono text-[15px] font-extrabold tabular-nums text-ink">
          {{ money(sumTotal) }}
        </div>
      </div>
    </div>

    <!-- 次行细条：付款日预显 + 可结算计价明细数 + 未开户/跨档价/停用/变更提示 -->
    <div
      v-if="payDates || item.sup || mismatch || unavailableMsg || snapshotStaleMsg"
      class="flex flex-wrap items-center gap-x-3 gap-y-1.5 border-b border-line bg-page/60 px-3.5 py-1.5 text-[12px] text-ink-2"
    >
      <span v-if="payDates">
        付款日：{{ payDates }}
      </span>

      <span
        v-if="mismatch"
        class="inline-flex items-center gap-1.5 font-medium text-warn"
      >
        <AlertTriangle class="h-3.5 w-3.5 shrink-0" />
        <span>{{ mismatch }}</span>
      </span>
      <span
        v-else-if="unavailableMsg"
        class="inline-flex items-center gap-1.5 font-medium text-warn"
      >
        <AlertTriangle class="h-3.5 w-3.5 shrink-0" />
        <span>{{ unavailableMsg }}</span>
      </span>
      <span
        v-else-if="snapshotStaleMsg"
        class="inline-flex items-center gap-1.5 font-medium text-warn"
      >
        <AlertTriangle class="h-3.5 w-3.5 shrink-0" />
        <span>{{ snapshotStaleMsg }}</span>
      </span>
      <template v-else-if="item.sup">
        <span>
          该供应商可结算的计价明细：<b>{{ combos.length }}</b> 条<template v-if="combos.length">（{{
            combos.map((c) => `${c.type}/${c.unit}`).join('、') }}）</template><template v-else>，尚未维护</template>
        </span>
        <span
          v-if="hasSplitPrice"
          class="rounded-full border border-warn/40 bg-warn-soft px-2 py-0.5 text-[11px] font-semibold text-warn"
        >
          含跨档价格区间
        </span>
        <span
          v-if="supNoAcct"
          class="rounded-full border border-warn/40 bg-warn-soft px-2 py-0.5 text-[11.5px] font-semibold text-warn"
        >
          该供应商还没开通门户账号（可先存草稿，正式提交审批前须先开通）
        </span>
      </template>
    </div>

    <!-- 9 列定宽对齐编辑表 (.sd-grid + OaTable) -->
    <div class="sd-grid overflow-hidden rounded-br-[11px]">
      <OaTable
        v-model:page="linePage"
        v-model:page-size="linePageSize"
        :cols="lineCols"
        :rows="lineVMs"
        :row-key="(r: LineVM) => `${r.line.key}#${r.n}`"
        :cap="false"
        :pager="false"
        min-width="tbl-wide min-w-[1150px]"
        empty-text="该供应商还没有计价明细"
      >
        <template #cell-stageQueue="{ row }">
          <div class="flex flex-wrap items-center gap-1">
            <span class="font-medium text-ink-2">{{ row.line.stage || '—' }}</span>
            <span
              v-if="row.combo?.queue"
              class="rounded bg-panel-2 px-1.5 py-0.5 text-[10.5px] leading-none text-ink-2"
            >{{ row.combo.queue }}</span>
          </div>
        </template>

        <template #cell-type="{ row }">
          <div
            v-oa-tip="row.combo?.pricingRemark ? `${row.line.type} · ${row.combo.pricingRemark}` : row.line.type"
            class="truncate font-semibold text-ink"
          >
            {{ row.line.type }}
          </div>
          <div class="text-[11.5px] text-ink-3">
            {{ row.line.unit }} · 本月日报 {{ row.combo?.monthDaily || 0 }}<template v-if="row.combo?.monthSettled">
              · 已结 / 在途 {{ row.combo?.monthSettled }}
            </template> · 累计 {{ row.combo?.done || 0 }}
          </div>
          <div
            v-if="row.combo?.pricingRemark"
            v-oa-tip="row.combo.pricingRemark"
            class="truncate text-[11px] text-ink-3"
          >
            {{ row.combo.pricingRemark }}
          </div>
          <div
            v-if="row.combo?.unavailable"
            class="mt-1 flex items-center gap-2 text-[11.5px] text-down"
          >
            <span>已停用 · 不可原样提交</span>
            <button
              class="btn xs danger"
              type="button"
              @click="removeUnavailable(row.n)"
            >
              移除
            </button>
          </div>
          <div
            v-else-if="row.combo?.noPrice"
            class="mt-0.5 text-[11.5px] leading-[1.4] text-ink-3"
          >
            当期无参考价，请手动填写执行结算单价
          </div>
          <div
            v-else-if="row.combo?.split"
            class="mt-0.5 text-[11.5px] leading-[1.4] text-warn"
          >
            本月跨两档价，已按覆盖天数最多的那档带出（{{ row.combo?.rangeText }}）
          </div>
        </template>

        <template #cell-qty="{ row }">
          <input
            :value="qtyShown(row.line)"
            class="inp h-9 w-full text-right font-mono text-[13px] tabular-nums"
            placeholder="0"
            @input="onCell(row.n, 'qty', ($event.target as HTMLInputElement).value)"
          >
        </template>

        <template #cell-price="{ row }">
          <input
            :value="row.line.price"
            class="inp h-9 w-full text-right font-mono text-[13px] tabular-nums"
            :placeholder="pricePh(row.combo)"
            @input="onCell(row.n, 'price', ($event.target as HTMLInputElement).value)"
          >
        </template>

        <template #cell-amount="{ row }">
          <input
            :value="row.line.amount"
            class="inp h-9 w-full text-right font-mono text-[13px] tabular-nums"
            placeholder="自动计算"
            @input="onCell(row.n, 'amount', ($event.target as HTMLInputElement).value)"
          >
        </template>

        <template #cell-coef="{ row }">
          <input
            v-model="row.line.coef"
            type="number"
            min="0"
            max="100"
            step="any"
            class="inp h-9 w-full text-right font-mono text-[13px] tabular-nums"
            placeholder="100"
          >
        </template>

        <template #cell-reward="{ row }">
          <input
            v-model="row.line.reward"
            class="inp h-9 w-full text-right font-mono text-[13px] tabular-nums"
            placeholder="0（罚填负数）"
          >
        </template>

        <template #cell-subtotal="{ row }">
          {{ money(lineSubtotal(row.n)) }}
        </template>

        <template #cell-note="{ row }">
          <input
            v-model="row.line.note"
            v-oa-tip="row.line.note || ''"
            class="inp h-9 w-full truncate text-[12.5px]"
            placeholder="备注"
          >
        </template>

        <template #foot>
          <tr class="text-[12.5px]">
            <td
              colspan="4"
              class="px-[9px] py-2"
              :class="theme.footBg"
            >
              <div class="flex flex-wrap items-center gap-x-2.5 gap-y-0.5">
                <span class="font-bold text-ink">本家合计</span>
                <span class="text-[11.5px] text-ink-3">结算金额 × 系数 + 奖惩</span>
              </div>
            </td>
            <td
              class="num whitespace-nowrap px-[9px] py-2 font-mono font-bold tabular-nums text-ink"
              :class="theme.footBg"
            >
              {{ money(sumAmount) }}
            </td>
            <td
              class="num whitespace-nowrap px-[9px] py-2 font-mono text-[11.5px] tabular-nums text-ink-2"
              :class="theme.footBg"
            >
              <span v-if="sumScaled !== sumAmount">×后 {{ money(sumScaled) }}</span>
              <span
                v-else
                class="text-ink-3"
              >—</span>
            </td>
            <td
              class="num whitespace-nowrap px-[9px] py-2 font-mono font-bold tabular-nums"
              :class="[theme.footBg, sumReward < 0 ? 'text-down' : (sumReward > 0 ? 'text-up' : 'text-ink-3')]"
            >
              {{ sumReward ? `${sumReward > 0 ? '+' : ''}${money(sumReward)}` : '—' }}
            </td>
            <td class="sub-foot num whitespace-nowrap px-[9px] py-2">
              {{ money(sumTotal) }}
            </td>
            <td
              class="px-[9px] py-2 text-right"
              :class="theme.footBg"
            >
              <button
                v-if="removable"
                type="button"
                class="btn xs danger whitespace-nowrap"
                @click="emit('remove')"
              >
                <Trash2 class="h-3 w-3" /> 删除此家
              </button>
            </td>
          </tr>
        </template>
      </OaTable>
    </div>
  </div>
</template>
