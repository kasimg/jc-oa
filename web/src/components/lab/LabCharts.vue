<script setup lang="ts">
// 组件工作台 · 图表节 — 图表族 9 件各一卡 (ChartCard 壳), PaneRow half 两卡一行编排。
// 数据一律组件内 mock (6-8 点), 行形状吃 biz/chart 单源 (BarRow/BucketRow/FinProfitRow)。
import BarList from '@/components/BarList.vue'
import BidirBarList from '@/components/BidirBarList.vue'
import ChartCard from '@/components/ChartCard.vue'
import ColChart from '@/components/ColChart.vue'
import DonutChart from '@/components/DonutChart.vue'
import DualAxisColChart from '@/components/DualAxisColChart.vue'
import DualBarList from '@/components/DualBarList.vue'
import FinComboChart from '@/components/FinComboChart.vue'
import HBarList from '@/components/HBarList.vue'
import LineChart from '@/components/LineChart.vue'
import PaneRow from '@/components/PaneRow.vue'
import type { DualRow } from '@/components/DualBarList.vue'
import type { BarRow, BucketRow, FinProfitRow } from '@/biz/chart'
import { moneyMax as money } from '@/utils/format'
import { toast } from '@/stores/toast'

/** 折线: 近 8 月新增项目量 (每点标注 + 悬浮「月份｜值」) */
const lineRows: BucketRow[] = [
  { label: '3月', value: 3 }, { label: '4月', value: 5 }, { label: '5月', value: 4 },
  { label: '6月', value: 7 }, { label: '7月', value: 6 }, { label: '8月', value: 9 },
  { label: '9月', value: 8 }, { label: '10月', value: 11 },
]

/** 环形: 项目状态分布 (中心总量 + 图例, 悬浮含占比) */
const donutRows: BarRow[] = [
  { label: '执行中', value: 12 }, { label: '试标中', value: 5 }, { label: '已完结', value: 18 },
  { label: '已搁置', value: 2 }, { label: '已作废', value: 1 },
]

/** 柱状: 近 8 月回款 (万元) */
const colRows: BucketRow[] = [
  { label: '3月', value: 182 }, { label: '4月', value: 240 }, { label: '5月', value: 208 },
  { label: '6月', value: 315 }, { label: '7月', value: 286 }, { label: '8月', value: 342 },
  { label: '9月', value: 301 }, { label: '10月', value: 388 },
]

/** 横向条形: 客户签约额 (clickable = 行可点下钻, lab 里只 toast) */
const barRows: BarRow[] = [
  { label: '中建三局', value: 1206 }, { label: '武汉城建集团', value: 984 },
  { label: '湖北工建', value: 762 }, { label: '光谷建设', value: 588 },
  { label: '汉阳市政', value: 431 }, { label: '联投城发', value: 305 },
]

/** 财务横条: 成本构成 (fmt 注入格式化, 数值单源走 utils/format) */
const hbarRows: { label: string, value: number }[] = [
  { label: '人工费', value: 486 }, { label: '材料费', value: 352 },
  { label: '机械费', value: 168 }, { label: '分包费', value: 274 },
  { label: '管理费', value: 96 }, { label: '其他', value: 41 },
]

/** 双轴条形: PM 完成量 + 合格率 (rate 留 '' 的一行演示「不补 0」断点口径) */
const dualRows: DualRow[] = [
  { label: '陈工', value: 24, rate: 96 }, { label: '刘工', value: 21, rate: 92 },
  { label: '王工', value: 18, rate: '' }, { label: '李工', value: 15, rate: 88 },
  { label: '赵工', value: 12, rate: 95 }, { label: '孙工', value: 9, rate: 91 },
]

/** 双向条形: 利润汇总 (正右负左 + 利润率副行, 收入 0 的行 rate '' 显示「—」) */
const bidirRows: FinProfitRow[] = [
  { id: 'P-101', name: '光谷产业园', income: 1200, expense: 980, profit: 220, rate: 18 },
  { id: 'P-102', name: '滨江改造', income: 860, expense: 890, profit: -30, rate: -3 },
  { id: 'P-103', name: '市政管网', income: 640, expense: 505, profit: 135, rate: 21 },
  { id: 'P-104', name: '旧厂修缮', income: 420, expense: 468, profit: -48, rate: -11 },
  { id: 'P-105', name: '园区绿化', income: 310, expense: 252, profit: 58, rate: 19 },
  { id: 'P-106', name: '试点项目', income: 0, expense: 0, profit: 0, rate: '' },
]

/** 双轴柱: 完成量柱 + 合格率折线 (两列同月对齐, rate note 非空 = 断点月) */
const dualDone: BucketRow[] = [
  { label: '3月', value: 42 }, { label: '4月', value: 55 }, { label: '5月', value: 38 },
  { label: '6月', value: 61 }, { label: '7月', value: 47 }, { label: '8月', value: 66 },
]
const dualRate: BucketRow[] = [
  { label: '3月', value: 92 }, { label: '4月', value: 95 }, { label: '5月', value: 88 },
  { label: '6月', value: 93 }, { label: '7月', value: 91 }, { label: '8月', value: 96 },
]

/** 收支利润组合: 收入/支出柱 + 利润折线 (basis = 标注口径词) */
const finIncome: BucketRow[] = [
  { label: '3月', value: 420 }, { label: '4月', value: 515 }, { label: '5月', value: 468 },
  { label: '6月', value: 602 }, { label: '7月', value: 540 }, { label: '8月', value: 655 },
]
const finExpense: BucketRow[] = [
  { label: '3月', value: 356 }, { label: '4月', value: 402 }, { label: '5月', value: 431 },
  { label: '6月', value: 478 }, { label: '7月', value: 452 }, { label: '8月', value: 501 },
]
const finProfit: BucketRow[] = [
  { label: '3月', value: 64 }, { label: '4月', value: 113 }, { label: '5月', value: 37 },
  { label: '6月', value: 124 }, { label: '7月', value: 88 }, { label: '8月', value: 154 },
]

function onBarClick(label: string): void {
  toast(`已打开 ${label} 的项目列表（演示）`)
}
</script>

<template>
  <section id="charts">
    <h3 class="text-[15px] font-bold text-ink">
      图表
    </h3>
    <p class="mt-1 text-[12.5px] text-ink-3">
      图表族 9 件住 ChartCard 壳（标题 + 小注 + 图区），悬浮说明一律 v-oa-tip；两卡一行走 PaneRow half。
    </p>

    <div class="mt-4 grid gap-4">
      <PaneRow template="half">
        <ChartCard
          title="新增项目量"
          note="近 8 月"
        >
          <LineChart :rows="lineRows" />
        </ChartCard>
        <ChartCard
          title="项目状态分布"
          note="在册项目"
        >
          <DonutChart :rows="donutRows" />
        </ChartCard>
      </PaneRow>

      <PaneRow template="half">
        <ChartCard
          title="月度回款"
          note="近 8 月 / 万元"
        >
          <ColChart :rows="colRows" />
        </ChartCard>
        <ChartCard
          title="客户签约额 TOP6"
          note="行可点下钻"
        >
          <BarList
            :rows="barRows"
            clickable
            @row-click="onBarClick"
          />
        </ChartCard>
      </PaneRow>

      <PaneRow template="half">
        <ChartCard
          title="成本构成"
          note="万元"
        >
          <HBarList
            :rows="hbarRows"
            :fmt="money"
          />
        </ChartCard>
        <ChartCard
          title="项目经理完成量"
          note="条 = 完成量 · 竖线 = 合格率"
        >
          <DualBarList
            :rows="dualRows"
            rate-label="合格率"
          />
        </ChartCard>
      </PaneRow>

      <PaneRow template="half">
        <ChartCard
          title="利润汇总"
          note="正右负左 · 副行利润率"
        >
          <BidirBarList :rows="bidirRows" />
        </ChartCard>
        <ChartCard
          title="完成量与合格率"
          note="柱 = 完成量 · 折线 = 合格率"
        >
          <DualAxisColChart
            :done="dualDone"
            :rate="dualRate"
          />
        </ChartCard>
      </PaneRow>

      <PaneRow>
        <ChartCard
          title="收支与利润"
          note="柱 = 收入 / 支出 · 折线 = 当期利润"
        >
          <FinComboChart
            :income="finIncome"
            :expense="finExpense"
            :profit="finProfit"
            basis="月"
          />
        </ChartCard>
      </PaneRow>
    </div>
  </section>
</template>
