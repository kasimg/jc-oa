<script setup lang="ts">
// 结算申请详情·统一 9 列主明细表 (2026-12-30 详情重构): 单家/多家/门户完全同构, 全列间竖线;
// 左侧供应商色块分组列 + 8 明细列 + 严格纵向对齐的 tfoot 执行侧合计行 + 表底共用附件胶囊条。
import { computed } from 'vue'
import { Download, Eye, Paperclip } from 'lucide-vue-next'
import SettleModalCard from '@/components/SettleModalCard.vue'
import {
  applyBonus,
  applyNetAmount,
  applyScaled,
  applyTone,
  applyTotal,
  byUnit,
  lineBonus,
  lineCalcTip,
  lineCoef,
  lineEff,
  lineListPrice,
  lineTotal,
  payNodeText,
  splitBatch,
  unitText,
} from '@/biz/settle'
import { APPLY_STATES } from '@/biz/state-texts.gen'
import { PORTAL_APPLY_STATES, applyPortalBillLine, applyPortalStatus, applyPortalTone } from '@/biz/settlePortal'
import { decSum, decText } from '@/biz/decimal'
import { downloadLink, previewLink } from '@/biz/preview'
import type { AttachFile } from '@/biz/attach'
import { SETTLE_BILLS, payerFull } from '@/data/settles'
import type { SettleApply } from '@/data/settles'
import { money, sizeText, todayText } from '@/utils/format'

const props = withDefaults(defineProps<{
  rows: SettleApply[]
  total: number
  uniform: boolean
  multiMonth: boolean
  attachments: AttachFile[]
  portal?: boolean
}>(), { portal: false })

const isMulti = computed(() => props.rows.length > 1)
const PORTAL_DONE = PORTAL_APPLY_STATES[3]

/** 循环 4 组低饱和色块（全走 @theme 语义令牌，OA 青蓝为主） */
const GRP_STYLES = [
  { bar: 'bg-accent', cell: 'bg-accent/[0.04]', name: 'text-accent-2' },
  { bar: 'bg-up', cell: 'bg-up/[0.04]', name: 'text-up' },
  { bar: 'bg-info', cell: 'bg-info/[0.05]', name: 'text-info' },
  { bar: 'bg-chart-line', cell: 'bg-chart-line/[0.045]', name: 'text-chart-line' },
] as const

function grpStyle(gi: number) {
  return GRP_STYLES[gi % GRP_STYLES.length]!
}

function listPrice(l: SettleApply['lines'][number]): string {
  const v = lineListPrice(l)
  return v === null ? '' : decText(v)
}

function listPriceTip(l: SettleApply['lines'][number]): string {
  const base = listPrice(l)
  return base ? `发起人手动改过定价，原执行价 ${base}` : '发起人手动改过定价'
}

function splitTip(r: SettleApply): string {
  const b = splitBatch(applyTotal(r), r.way, r.payMonth, todayText())
  const full = r.payer ? `${r.payer} · ${payerFull(r.payer)}` : ''
  return [b.note, full].filter(Boolean).join('；')
}

function billLineOf(r: SettleApply): string {
  if (props.portal) {
    return applyPortalStatus(r) === PORTAL_DONE ? applyPortalBillLine({ id: r.id }, SETTLE_BILLS) : ''
  }
  return r.state === APPLY_STATES.done ? payNodeText(SETTLE_BILLS, r) : ''
}

function unitSummaryText(): string {
  const pairs: [string, number][] = []
  for (const r of props.rows) {
    for (const l of r.lines) pairs.push([l.unit, l.qty])
  }
  return unitText(byUnit(pairs))
}

const sumEff = computed(() => decSum(props.rows.map(applyNetAmount)))
const sumScaled = computed(() => decSum(props.rows.map(applyScaled)))
const sumBonus = computed(() => decSum(props.rows.map(applyBonus)))
const hasCoefDiff = computed(() => sumScaled.value !== sumEff.value)
const unitSummary = computed(unitSummaryText)

function portalStateOf(r: SettleApply): string {
  return applyPortalStatus(r)
}
</script>

<template>
  <SettleModalCard tone="table">
    <div class="overflow-x-auto print:overflow-visible">
      <table class="sd-tbl sd-grid w-full min-w-[960px] border-collapse text-left print:min-w-0">
        <thead>
          <tr class="bg-page text-[11.5px] font-semibold text-ink-3">
            <th class="w-[205px] min-w-[185px] whitespace-nowrap border-b border-r border-line-2 px-2.5 py-2">
              供应商（分组{{ isMulti ? ' · 小计' : '' }}）
            </th>
            <th class="w-[140px] whitespace-nowrap border-b border-r border-line px-2 py-2">
              环节 / 队列
            </th>
            <th class="min-w-[170px] whitespace-nowrap border-b border-r border-line px-2 py-2">
              数据类型 / 计价备注
            </th>
            <th class="num w-[96px] whitespace-nowrap border-b border-r border-line px-2 py-2">
              结算数量
            </th>
            <th class="num w-[112px] whitespace-nowrap border-b border-r border-line px-2 py-2">
              定价（含税）
            </th>
            <th class="num w-[128px] whitespace-nowrap border-b border-r border-line px-2 py-2">
              结算金额
            </th>
            <th class="num w-[104px] whitespace-nowrap border-b border-r border-line px-2 py-2">
              系数 / 奖惩
            </th>
            <th class="sub-col num w-[118px] whitespace-nowrap border-r border-r-line px-2.5 py-2">
              结算小计
            </th>
            <th class="min-w-[160px] whitespace-nowrap border-b border-line px-2 py-2">
              备注
            </th>
          </tr>
        </thead>
        <tbody>
          <template
            v-for="(r, gi) in rows"
            :key="r.id"
          >
            <tr
              v-if="!r.lines.length"
              class="text-[12.5px] text-ink"
            >
              <td
                class="relative w-[225px] min-w-[205px] border-b border-r border-line-2 py-2.5 pl-3.5 pr-3 align-top"
                :class="[grpStyle(gi).cell, gi === rows.length - 1 ? 'border-b-0' : 'border-b-[1.5px] border-b-line-2']"
              >
                <span
                  class="absolute bottom-0 left-0 top-0 w-1"
                  :class="grpStyle(gi).bar"
                  aria-hidden="true"
                />
                <span
                  class="text-[13px] font-bold leading-snug"
                  :class="grpStyle(gi).name"
                >{{ r.supplierName || r.sup }}</span>
                <div class="mt-1 font-mono text-[11px] text-ink-3">
                  {{ r.id }}
                </div>
              </td>
              <td
                colspan="8"
                class="border-b border-line px-3 py-3 text-center text-[12px] text-ink-3"
              >
                暂无明细行
              </td>
            </tr>
            <tr
              v-for="(l, li) in r.lines"
              :key="`${r.id}-${li}`"
              class="text-[12.5px] text-ink transition-colors hover:bg-accent/[0.024]"
              :class="li === r.lines.length - 1 ? 'group-end' : ''"
            >
              <!-- 左侧供应商色块分组单元格（单家/多家/门户完全一致） -->
              <td
                v-if="li === 0"
                :rowspan="Math.max(r.lines.length, 1)"
                class="relative w-[205px] min-w-[185px] border-b border-r border-line-2 py-2 pl-3 pr-2.5 align-top"
                :class="[grpStyle(gi).cell, gi === rows.length - 1 ? 'border-b-0' : 'border-b-[1.5px] border-b-line-2']"
              >
                <span
                  class="absolute bottom-0 left-0 top-0 w-1"
                  :class="grpStyle(gi).bar"
                  aria-hidden="true"
                />
                <div class="flex flex-wrap items-start justify-between gap-1.5">
                  <span
                    class="text-[13px] font-bold leading-snug"
                    :class="grpStyle(gi).name"
                  >{{ r.supplierName || r.sup }}</span>
                  <!-- 仅在需要区分各家状态时展示徽标，避免与头部状态重复 -->
                  <span
                    v-if="!uniform"
                    class="badge shrink-0"
                    :class="portal ? applyPortalTone(portalStateOf(r)) : applyTone(r.state)"
                  >{{ portal ? portalStateOf(r) : r.state }}</span>
                  <template v-else-if="!portal && r.state === APPLY_STATES.sup">
                    <span
                      v-if="r.supplierConfirmed"
                      class="badge up shrink-0"
                    >已确认</span>
                    <span
                      v-else
                      class="badge warn shrink-0"
                    >待确认</span>
                  </template>
                </div>

                <!-- 仅 ≥2 家时显示本家小计（单家不与底部总额重复） -->
                <div
                  v-if="isMulti"
                  class="mt-1 font-mono text-[15px] font-extrabold tabular-nums text-ink"
                >
                  {{ money(applyTotal(r)) }}
                </div>

                <div class="mt-1.5 space-y-0.5 text-[11px] leading-[1.5] text-ink-3">
                  <div>
                    <code class="rounded bg-ink/[0.055] px-1 font-mono text-[10.5px] text-ink-2">{{ r.id }}</code>
                    <span v-if="r.ver > 1"> · v{{ r.ver }}</span>
                    <span> · {{ r.lines.length }}项</span>
                    <span v-if="multiMonth && r.month"> · {{ r.month }}</span>
                  </div>
                  <div
                    v-oa-tip="splitTip(r)"
                    class="truncate"
                  >
                    {{ r.way || '—' }} · 付{{ r.payMonth || '—' }}<template v-if="r.payer">
                      · {{ r.payer }}
                    </template>
                  </div>
                  <div
                    v-if="billLineOf(r)"
                    class="text-[11px] font-medium text-info"
                  >
                    结算单：{{ billLineOf(r) }}
                  </div>
                </div>
              </td>

              <td
                class="whitespace-nowrap border-r border-line px-2 py-1.5 align-middle"
                :class="li === r.lines.length - 1 && gi < rows.length - 1 ? 'border-b-[1.5px] border-b-line-2' : 'border-b border-b-line'"
              >
                <div class="inline-flex items-center gap-1.5">
                  <span class="font-medium text-ink-2">{{ l.stage || '—' }}</span>
                  <span
                    v-if="l.queue"
                    class="rounded bg-panel-2 px-1.5 py-0.5 text-[10.5px] leading-none text-ink-2"
                  >{{ l.queue }}</span>
                </div>
              </td>

              <td
                class="max-w-[260px] border-r border-line px-2 py-1.5 align-middle"
                :class="li === r.lines.length - 1 && gi < rows.length - 1 ? 'border-b-[1.5px] border-b-line-2' : 'border-b border-b-line'"
              >
                <div
                  v-oa-tip="l.pricingRemark || ''"
                  class="truncate"
                >
                  <span class="font-semibold text-ink">{{ l.type }}</span>
                  <span
                    v-if="l.pricingRemark"
                    class="ml-1.5 text-[11px] text-ink-3"
                  >{{ l.pricingRemark }}</span>
                </div>
              </td>

              <td
                class="num whitespace-nowrap border-r border-line px-2 py-1.5 align-middle font-mono tabular-nums"
                :class="li === r.lines.length - 1 && gi < rows.length - 1 ? 'border-b-[1.5px] border-b-line-2' : 'border-b border-b-line'"
              >
                {{ decText(l.qty) }}<span class="ml-0.5 font-sans text-[11px] text-ink-3">{{ l.unit }}</span>
              </td>

              <td
                class="num whitespace-nowrap border-r border-line px-2 py-1.5 align-middle font-mono tabular-nums"
                :class="li === r.lines.length - 1 && gi < rows.length - 1 ? 'border-b-[1.5px] border-b-line-2' : 'border-b border-b-line'"
              >
                <div class="inline-flex items-center justify-end gap-1">
                  <span>{{ l.price === '' ? '—' : decText(l.price) }}</span>
                  <span
                    v-if="l.priceEdited"
                    v-oa-tip="listPriceTip(l)"
                    class="rounded bg-warn-soft px-1 py-0.5 font-sans text-[10.5px] font-semibold leading-none text-warn"
                  >改价</span>
                </div>
              </td>

              <td
                class="num whitespace-nowrap border-r border-line px-2 py-1.5 align-middle font-mono tabular-nums"
                :class="li === r.lines.length - 1 && gi < rows.length - 1 ? 'border-b-[1.5px] border-b-line-2' : 'border-b border-b-line'"
              >
                <div class="inline-flex items-center justify-end gap-1">
                  <span>{{ money(lineEff(l)) }}</span>
                  <span
                    v-if="l.amountEdited"
                    v-oa-tip="'手动覆盖结算金额'"
                    class="rounded bg-warn-soft px-1 py-0.5 font-sans text-[10.5px] font-semibold leading-none text-warn"
                  >覆盖</span>
                </div>
              </td>

              <td
                class="num whitespace-nowrap border-r border-line px-2 py-1.5 align-middle font-mono tabular-nums"
                :class="li === r.lines.length - 1 && gi < rows.length - 1 ? 'border-b-[1.5px] border-b-line-2' : 'border-b border-b-line'"
              >
                <div class="inline-flex flex-wrap items-center justify-end gap-1">
                  <span
                    v-if="lineCoef(l) !== 100"
                    class="rounded bg-accent-soft px-1 py-0.5 text-[10.5px] font-semibold leading-none text-accent"
                  >×{{ lineCoef(l) }}%</span>
                  <span
                    v-if="lineBonus(l)"
                    class="font-semibold"
                    :class="lineBonus(l) < 0 ? 'text-down' : 'text-up'"
                  >{{ lineBonus(l) > 0 ? '+' : '' }}{{ money(lineBonus(l)) }}</span>
                  <span
                    v-if="lineCoef(l) === 100 && !lineBonus(l)"
                    class="text-ink-3"
                  >—</span>
                </div>
              </td>

              <td
                class="sub-cell num whitespace-nowrap border-r border-line px-2.5 py-1.5 align-middle font-mono font-bold tabular-nums text-ink"
                :class="li === r.lines.length - 1 && gi < rows.length - 1 ? 'border-b-[1.5px] border-b-line-2' : 'border-b border-b-line'"
              >
                <span
                  v-if="l.calc"
                  v-oa-tip="lineCalcTip(l)"
                  class="underline decoration-dotted decoration-ink/25 underline-offset-2"
                >{{ money(lineTotal(l)) }}</span>
                <span v-else>{{ money(lineTotal(l)) }}</span>
              </td>

              <td
                v-oa-tip="l.note || ''"
                class="max-w-[260px] truncate px-2 py-1.5 align-middle text-[12px] text-ink-3"
                :class="li === r.lines.length - 1 && gi < rows.length - 1 ? 'border-b-[1.5px] border-b-line-2' : 'border-b border-b-line'"
              >
                {{ l.note || '—' }}
              </td>
            </tr>
          </template>
        </tbody>

        <!-- 执行侧合计行：紧贴列表最底部、按列严格纵向对齐、带列间竖线 -->
        <tfoot>
          <tr class="bg-panel-2/60 text-[12.5px]">
            <td
              colspan="5"
              class="border-r border-t-2 border-r-line border-t-line-2 px-3 py-2.5"
            >
              <div class="flex flex-wrap items-center gap-x-3 gap-y-1">
                <span class="font-bold text-ink">{{ isMulti ? '本批合计' : '申请合计' }}</span>
                <span class="text-[12px] text-ink-3">
                  数量汇总：<b class="font-mono font-semibold text-ink-2">{{ unitSummary || '—' }}</b>
                </span>
              </div>
            </td>
            <td class="num whitespace-nowrap border-r border-t-2 border-r-line border-t-line-2 px-2.5 py-2.5 font-mono font-bold tabular-nums text-ink">
              {{ money(sumEff) }}
            </td>
            <td class="num whitespace-nowrap border-r border-t-2 border-r-line border-t-line-2 px-2.5 py-2.5 font-mono font-bold tabular-nums">
              <div
                v-if="hasCoefDiff"
                class="text-[11px] font-normal text-ink-3"
              >
                × 后 {{ money(sumScaled) }}
              </div>
              <span
                :class="sumBonus < 0 ? 'text-down' : (sumBonus > 0 ? 'text-up' : 'text-ink-3')"
              >{{ sumBonus ? `${sumBonus > 0 ? '+' : ''}${money(sumBonus)}` : '—' }}</span>
            </td>
            <td class="sub-foot num whitespace-nowrap border-r border-t-2 border-r-line border-t-line-2 px-2.5 py-2.5">
              {{ money(total) }}
            </td>
            <td class="border-t-2 border-t-line-2 px-2.5 py-2.5" />
          </tr>
        </tfoot>
      </table>
    </div>

    <!-- 共用附件胶囊条（主站且有附件时渲染；每项复用 previewLink / downloadLink 单源双钮） -->
    <div
      v-if="!portal && attachments.length"
      class="flex flex-wrap items-center gap-2 border-t border-line bg-page/70 px-3.5 py-2 text-[12px] print:hidden"
    >
      <span class="inline-flex items-center gap-1 font-semibold text-ink-3">
        <Paperclip class="h-3.5 w-3.5" />
        附件（{{ attachments.length }}）
      </span>
      <div
        v-for="f in attachments"
        :key="f.id"
        class="inline-flex max-w-full items-center gap-1.5 rounded-[10px] border border-line-2 bg-bg px-2.5 py-1 text-[11.5px] text-ink-2 transition-colors hover:border-accent/50"
      >
        <span class="h-1.5 w-1.5 shrink-0 rounded-full bg-accent" />
        <span class="max-w-[200px] truncate font-medium text-ink">{{ f.name }}</span>
        <span class="shrink-0 text-[11px] text-ink-3">{{ sizeText(f.size) }}</span>
        <a
          v-if="previewLink(f)"
          :href="previewLink(f)"
          target="_blank"
          rel="noopener"
          class="inline-flex items-center gap-0.5 rounded px-1.5 py-0.5 font-semibold text-accent hover:bg-accent-soft"
        >
          <Eye class="h-3 w-3" />预览
        </a>
        <a
          v-if="downloadLink(f)"
          :href="downloadLink(f)"
          target="_blank"
          rel="noopener"
          class="inline-flex items-center gap-0.5 rounded px-1.5 py-0.5 font-semibold text-ink-2 hover:bg-panel-2"
        >
          <Download class="h-3 w-3" />下载
        </a>
      </div>
    </div>
  </SettleModalCard>
</template>
