<script setup lang="ts">
// 组件工作台 · 表格节 — OaTable 全能力样张: 勾选列 / 列排序 / 行展开(浅底明细) / 合计行 tfoot /
// 行钮(紧凑纯文字 .oa-row-act, 默认超 2 个进「更多 ▾」ActionMenu) / EllipsisText 长文列 / badge 状态列 /
// OaEditableCell 可编辑格 / TablePager 常驻分页; 页面模板统一刀补内嵌小表(showHeader+pager 关) /
// 选中条 + #batch-actions(跨页计数) / 行悬浮双档(stripeKey 斑马 + rowClick)。
// 数据一律组件内 mock; 排序走 useSort (计算归页面, 表头箭头受控), 编辑保存在行内回灌。
import { computed, shallowRef, ref } from 'vue'
import EllipsisText from '@/components/EllipsisText.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import { useSort } from '@/composables/useSort'
import { money } from '@/utils/format'
import { toast } from '@/stores/toast'

interface ReimRow {
  id: string
  applicant: string
  dept: string
  reason: string
  amount: number
  bills: number
  statusText: string
  tone: string
  submittedAt: string
}

const MOCK_ROWS: ReimRow[] = [
  { id: 'BX-2418', applicant: '陈志远', dept: '研发中心', reason: '参加深圳客户现场技术支持，往返高铁与住宿费用', amount: 3268, bills: 6, statusText: '待审批', tone: 'warn', submittedAt: '11-14 09:32' },
  { id: 'BX-2417', applicant: '刘敏', dept: '财务部', reason: '10 月银行手续费与回单打印费', amount: 412, bills: 3, statusText: '已通过', tone: 'up', submittedAt: '11-13 16:05' },
  { id: 'BX-2416', applicant: '王浩', dept: '研发中心', reason: '项目组团建活动餐费', amount: 1580, bills: 2, statusText: '已驳回', tone: 'down', submittedAt: '11-13 11:47' },
  { id: 'BX-2415', applicant: '李想', dept: '行政部', reason: '办公区绿植租摆季度费用', amount: 2400, bills: 1, statusText: '已通过', tone: 'up', submittedAt: '11-12 15:20' },
  { id: 'BX-2414', applicant: '赵倩', dept: '研发中心', reason: '前端组显示器支架采购（8 套）', amount: 1960, bills: 8, statusText: '待审批', tone: 'warn', submittedAt: '11-12 10:08' },
  { id: 'BX-2413', applicant: '孙立', dept: '财务部', reason: '增值税专用发票邮寄费', amount: 35, bills: 1, statusText: '草稿', tone: '', submittedAt: '11-11 17:55' },
  { id: 'BX-2412', applicant: '周悦', dept: '行政部', reason: '11 月保洁耗材补充采购', amount: 686, bills: 5, statusText: '已通过', tone: 'up', submittedAt: '11-11 14:30' },
  { id: 'BX-2411', applicant: '吴桐', dept: '研发中心', reason: '测试机碎屏维修', amount: 890, bills: 2, statusText: '已通过', tone: 'up', submittedAt: '11-10 09:12' },
  { id: 'BX-2410', applicant: '郑楠', dept: '财务部', reason: '第三季度审计资料打印装订', amount: 254, bills: 4, statusText: '已通过', tone: 'up', submittedAt: '11-08 16:44' },
  { id: 'BX-2409', applicant: '何佳', dept: '行政部', reason: '公司车辆保养与年检费用', amount: 1720, bills: 3, statusText: '待审批', tone: 'warn', submittedAt: '11-08 11:26' },
]

const rows = ref<ReimRow[]>([...MOCK_ROWS])

// ── 排序 (useSort: 计算归页面; OaTable 只吃受控 sortKey/sortDir 画箭头) ──
type SortKey = 'applicant' | 'amount'
const sort = useSort<SortKey>('')
const sortedRows = computed(() => sort.sorted(rows.value, (row, key) => (key === 'amount' ? row.amount : row.applicant)))

// ── 勾选 / 展开受控态 (原始值一律 shallowRef, H1) ──
const page = shallowRef(1)
const pageSize = shallowRef(5)
const selected = shallowRef<(string | number)[]>([])
const expandedKeys = shallowRef<(string | number)[]>([])

function toggleExpand(id: string): void {
  const cur = expandedKeys.value
  expandedKeys.value = cur.includes(id) ? cur.filter((k) => k !== id) : [...cur, id]
}

/** 行钮 6 个 > 2: 前 2 个直显, 余下进「更多 ▾」ActionMenu */
const ROW_ACTS: OaRowAct[] = [
  { k: 'view', t: '查看', icon: 'eye' },
  { k: 'edit', t: '编辑', icon: 'pencil', primary: true },
  { k: 'print', t: '打印', icon: 'printer' },
  { k: 'copy', t: '复制', icon: 'copy' },
  { k: 'download', t: '导出', icon: 'download' },
  { k: 'remove', t: '删除', icon: 'trash', danger: true },
]

const cols: OaCol<ReimRow>[] = [
  { key: 'id', title: '单号', strong: true, tdClass: 'font-mono' },
  { key: 'applicant', title: '申请人', sortable: true },
  { key: 'dept', title: '部门', tdClass: 'text-ink-2' },
  { key: 'reason', title: '事由', tdClass: 'max-w-[280px]' },
  {
    key: 'amount',
    title: '金额',
    num: true,
    sortable: true,
    type: 'editable',
    text: (r) => money(r.amount),
    onSave: saveAmount,
  },
  { key: 'bills', title: '票据', num: true, tdClass: 'text-ink-2' },
  { key: 'status', title: '状态', type: 'badge', text: (r) => r.statusText, tone: (r) => r.tone },
  { key: 'acts', title: '操作', type: 'actions', acts: () => ROW_ACTS },
]

function onAct(row: ReimRow, key: string): void {
  const act = ROW_ACTS.find((a) => a.k === key)
  toast(`${act?.t ?? key}了 ${row.id}（演示）`)
}

/** 可编辑格保存: mock 行内回灌 + 回执 (真实页面走 data 层写函数 + submitWithToast) */
async function saveAmount(row: ReimRow, _col: OaCol<ReimRow>, v: string | number): Promise<void> {
  row.amount = Number(v)
  toast(`${row.id} 金额已更新`)
}

const amountTotal = computed(() => rows.value.reduce((s, r) => s + r.amount, 0))
const billsTotal = computed(() => rows.value.reduce((s, r) => s + r.bills, 0))

// ── 内嵌小表 / 选中条 / 行悬浮双档 (页面模板统一刀 2026-11-17) ──
// 三块样张各持一份分页模型 (OaTable 的 page/page-size 是必填 v-model, 共用会让小表跟着大表翻页落空表)。
interface MiniRow { id: string, item: string, amount: number }
const MINI_ROWS: MiniRow[] = [
  { id: 'BXD-01', item: '高铁票（武汉 → 深圳北）', amount: 538 },
  { id: 'BXD-02', item: '客户现场酒店住宿 2 晚', amount: 896 },
  { id: 'BXD-03', item: '客户现场往返打车', amount: 74 },
  { id: 'BXD-04', item: '资料打印装订', amount: 46 },
]
const miniCols: OaCol<MiniRow>[] = [
  { key: 'id', title: '单号', strong: true, tdClass: 'font-mono' },
  { key: 'item', title: '票据', tdClass: 'text-ink-2' },
  { key: 'amount', title: '金额', num: true, text: (r) => money(r.amount) },
]

/** 内嵌小表: 无表头无分页条 (标题由卡头承载), 分页模型仍须给 */
const miniPage = shallowRef(1)
const miniPageSize = shallowRef(10)

/** 选中条: 10 行 / 每页 5 行 = 真两页, 计数 = selected 长度 (跨页累计, 非当页非全量) */
const selPage = shallowRef(1)
const selPageSize = shallowRef(5)
const selSelected = shallowRef<(string | number)[]>([])
const selCols: OaCol<ReimRow>[] = [
  { key: 'id', title: '单号', strong: true, tdClass: 'font-mono' },
  { key: 'applicant', title: '申请人' },
  { key: 'amount', title: '金额', num: true, text: (r) => money(r.amount) },
]

/** batch-actions 回执: 演示档只弹提示 (真实页面走 data 层写函数 + submitWithToast) */
function batchAct(label: string): void {
  toast(`已${label} ${selSelected.value.length} 项（演示）`)
}

/** 行悬浮双档: stripeKey 逐行换键 = A/B 交替, 偶数行落 B 档; 行点击 = 整行进详情 (真页走 router) */
const hoverPage = shallowRef(1)
const hoverPageSize = shallowRef(10)

function openMini(row: MiniRow): void {
  toast(`已打开 ${row.id}（演示）`)
}
</script>

<template>
  <section id="table">
    <h3 class="text-[15px] font-bold text-ink">
      表格
    </h3>
    <p class="mt-1 text-[12.5px] text-ink-3">
      OaTable 全能力：勾选 / 排序 / 行展开（点行，明细落 panel-2 浅底）/ 合计行 / 行钮（默认超 2 个进「更多 ▾」）/ 长文省略 / 状态徽标 / 金额格可编辑；分页条常驻。内嵌小表（关表头与分页条）/ 选中条 + #batch-actions / 行悬浮双档见下三块。
    </p>

    <div class="card card-pad mt-4">
      <OaTable
        v-model:page="page"
        v-model:page-size="pageSize"
        v-model:selected="selected"
        v-model:expanded-keys="expandedKeys"
        :cols="cols"
        :rows="sortedRows"
        :row-key="(r: ReimRow) => r.id"
        selectable
        :sort-key="sort.key.value"
        :sort-dir="sort.dir.value"
        :row-click="(r: ReimRow) => toggleExpand(r.id)"
        @sort="(k: string) => sort.toggle(k as SortKey)"
        @act="onAct"
      >
        <template #cell-reason="{ row }">
          <EllipsisText :text="row.reason" />
        </template>
        <template #expand="{ row }">
          <div class="grid gap-x-8 gap-y-1.5 text-[12.5px] text-ink-2 md:grid-cols-2">
            <span><span class="text-ink-3">提交时间：</span>{{ row.submittedAt }}</span>
            <span><span class="text-ink-3">票据张数：</span>{{ row.bills }} 张</span>
            <span><span class="text-ink-3">当前状态：</span>{{ row.statusText }}</span>
            <span><span class="text-ink-3">所属部门：</span>{{ row.dept }}</span>
            <span class="md:col-span-2"><span class="text-ink-3">事由全文：</span>{{ row.reason }}</span>
          </div>
        </template>
        <template #foot>
          <tr>
            <td
              colspan="2"
              class="text-[12.5px] font-semibold text-ink-2"
            >
              合计（已选 {{ selected.length }} 条）
            </td>
            <td
              colspan="3"
              class="text-[12.5px] text-ink-3"
            >
              —
            </td>
            <td class="num text-[12.5px] font-bold">
              {{ money(amountTotal) }}
            </td>
            <td class="num text-[12.5px] font-bold">
              {{ billsTotal }}
            </td>
            <td colspan="2" />
          </tr>
        </template>
      </OaTable>
    </div>

    <!-- 内嵌小表: 标题由卡头承载, 表头与分页条关掉 (嵌入卡片/抽屉内的明细形态) -->
    <div class="mt-5">
      <div class="text-[11.5px] font-semibold text-ink-3">
        内嵌小表（showHeader / pager 关闭，标题写卡头）
      </div>
      <div class="card mt-2">
        <div class="flex items-center justify-between border-b border-line px-list-pad py-2.5">
          <span class="text-[12px] font-semibold text-ink-2">报销明细（演示）</span>
          <span class="text-[11.5px] text-ink-3">4 条</span>
        </div>
        <div class="px-[14px] pb-[14px] pt-3">
          <OaTable
            v-model:page="miniPage"
            v-model:page-size="miniPageSize"
            :cols="miniCols"
            :rows="MINI_ROWS"
            :row-key="(r: MiniRow) => r.id"
            :show-header="false"
            :pager="false"
          />
        </div>
      </div>
    </div>

    <!-- 选中条: 勾选 >0 时表上方自动出现 (计数 = selected 长度 = 跨页累计, 非当页非全量); 槽内放 34px 标准档批量钮 -->
    <div class="mt-5">
      <div class="text-[11.5px] font-semibold text-ink-3">
        选中条 + #batch-actions（勾选后出现；计数跨页累计，翻页不清勾选）
      </div>
      <div class="card mt-2">
        <div class="px-[14px] pb-[14px] pt-[14px]">
          <OaTable
            v-model:page="selPage"
            v-model:page-size="selPageSize"
            v-model:selected="selSelected"
            :cols="selCols"
            :rows="rows"
            :row-key="(r: ReimRow) => r.id"
            selectable
          >
            <template #batch-actions>
              <button
                type="button"
                class="btn"
                @click="batchAct('导出')"
              >
                导出所选
              </button>
              <button
                type="button"
                class="btn blue"
                @click="batchAct('归档')"
              >
                批量归档
              </button>
            </template>
          </OaTable>
        </div>
      </div>
    </div>

    <!-- 行悬浮双档: stripeKey 逐行换键使 A/B 交替 (偶数行 B 档), 白行 hover → accent-soft、B 行 → 深一档; 只对挂 rowClick 的行生效 -->
    <div class="mt-5">
      <div class="text-[11.5px] font-semibold text-ink-3">
        行悬浮双档（白行 / B 档斑马行 hover 色不同，仅 rowClick 行生效）
      </div>
      <div class="card mt-2">
        <div class="flex items-center justify-between border-b border-line px-list-pad py-2.5">
          <span class="text-[12px] font-semibold text-ink-2">可点行（演示）</span>
          <span class="text-[11.5px] text-ink-3">点行查看</span>
        </div>
        <div class="px-[14px] pb-[14px] pt-3">
          <OaTable
            v-model:page="hoverPage"
            v-model:page-size="hoverPageSize"
            :cols="miniCols"
            :rows="MINI_ROWS"
            :row-key="(r: MiniRow) => r.id"
            :pager="false"
            :stripe-key="(r: MiniRow) => r.id"
            :row-click="openMini"
          />
        </div>
      </div>
    </div>
  </section>
</template>
