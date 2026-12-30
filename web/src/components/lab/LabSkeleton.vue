<script setup lang="ts">
// 组件工作台 · 页骨架节 — 新口径样张 (2026-11-17 页面模板统一线):
//   动作宿主只有两处进页头: 页面级 = 标题行右侧钉最右 (默认槽, 常驻);
//   签级 = 同一排排在页面级左侧、竖线分隔、随签显隐 (右锚不跳位, 按钮级 v-if)。
//   形态一 无签页: 标题右 = ghost 导出 + primary 新增; 横幅 = PageHeader 正下第一元素; 无工具行。
//   形态二 有签页/详情页: ← 返回图标钮与标题同行最左 + 徽标/meta 同行 + 副信息一行;
//         标题右两组 (签级「新建合同」随签, 页面级「编辑」「停用」常驻); 下面 PageTabs。
//   ToolRow 已退役 (2026-11-17), 签条/签条下方/筛选条/卡头一律无业务按钮。
import { shallowRef } from 'vue'
import { Ban, Download, Pencil, Plus } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import PageTabs from '@/components/PageTabs.vue'
import Tabs from '@/components/Tabs.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import Banner from '@/components/Banner.vue'
import { toast } from '@/stores/toast'

interface DemoRow { id: number, name: string, dept: string, state: string }
const DEMO_ROWS: DemoRow[] = [
  { id: 1, name: '陈嘉禾', dept: '研发部', state: '在职' },
  { id: 2, name: '林知远', dept: '数据部', state: '在职' },
  { id: 3, name: '苏晚晴', dept: '人事部', state: '试用期' },
]
const DEMO_COLS: OaCol<DemoRow>[] = [
  { key: 'name', title: '姓名', strong: true },
  { key: 'dept', title: '部门' },
  { key: 'state', title: '状态' },
]
const paneSearch = shallowRef('')
const page = shallowRef(1)
const pageSize = shallowRef(10)

function ping(label: string): void {
  toast(`已${label}（演示数据）`, 'info')
}

// 形态二: 有签页 (两签, 签级动作随签显隐) —— 签级钮只在本签激活时给, 页级钮常驻
type PaneTab = 'ledger' | 'report'
const paneTabs = [
  { key: 'ledger', label: '月台账' },
  { key: 'report', label: '月报' },
] as const
const paneTab = shallowRef<PaneTab>('ledger')

// 形态三: 行内分段签 Tabs (T3) — 页面级签区用上面的 PageTabs, 行内切视角用 Tabs; 角标挂签右上
const segTabs = ['按项目', '按部门', '按人员']
const segTab = shallowRef(0)
</script>

<template>
  <section>
    <h3 class="text-[15px] font-bold text-ink">
      页骨架
    </h3>
    <p class="mt-1 text-[12.5px] text-ink-3">
      动作宿主两处进页头：页面级＝标题行右侧钉最右（常驻），签级＝同一排排页面级左侧、竖线分隔、随签显隐（右锚不跳位）。签条 / 签条下方 / 筛选条 / 卡头一律无业务按钮；标题右合计超 4 个收 ⋯ 由页面自己摆。ToolRow 已退役。
    </p>
    <div class="mt-3 flex flex-col gap-8">
      <!-- 形态一 · 无签页: 标题右 = ghost 导出 + primary 新增; 横幅贴页头正下 -->
      <div>
        <div class="text-[11.5px] font-semibold text-ink-3">
          形态一 · 无签页（标题右＝页面级动作；横幅＝页头正下第一元素）
        </div>
        <div class="mt-2">
          <PageHeader title="台账（演示）">
            <button
              class="btn ghost"
              @click="ping('导出')"
            >
              <Download class="h-4 w-4" /> 导出
            </button>
            <button
              class="btn primary"
              @click="ping('新增台账行')"
            >
              <Plus class="h-4 w-4" /> 新增台账行
            </button>
          </PageHeader>
          <Banner
            tone="info"
            class="my-4"
          >
            示例横幅：数据每 10 分钟自动同步
            <template #actions>
              <button
                class="btn xs"
                @click="ping('立即刷新')"
              >
                立即刷新
              </button>
            </template>
          </Banner>
          <ListPane
            v-model:search="paneSearch"
            v-model:page="page"
            v-model:page-size="pageSize"
            search-enabled
            search-placeholder="搜索…"
            :cols="DEMO_COLS"
            :rows="DEMO_ROWS"
            :row-key="(r: DemoRow) => r.id"
            empty-text="没有符合条件的行"
            @reset="ping('清空筛选')"
          />
        </div>
      </div>

      <!-- 形态二 · 有签页/详情页: 返回与标题同行; 签级动作随签显隐, 页面级动作常驻 (右锚不跳位) -->
      <div>
        <div class="text-[11.5px] font-semibold text-ink-3">
          形态二 · 有签页 / 详情页（← 返回与标题同行；标题右两组：签级随签显隐、页面级常驻）
        </div>
        <div class="mt-2">
          <PageHeader
            title="月度台账（演示）"
            back="/contracts"
            detail
            subtitle="C-1024 · 负责人：周敏 · 创建于 2024-03"
          >
            <template #title-side>
              <span class="badge plain teal">C-1024</span>
              <span class="badge up">合作中</span>
            </template>
            <!-- 签级动作: 只在本签激活时出现 (槽无内容时连竖线一起不渲染) -->
            <template
              v-if="paneTab === 'ledger'"
              #tab-actions
            >
              <button
                class="btn primary"
                @click="ping('新建合同')"
              >
                <Plus class="h-4 w-4" /> 新建合同
              </button>
            </template>
            <button
              class="btn"
              @click="ping('编辑')"
            >
              <Pencil class="h-4 w-4" /> 编辑
            </button>
            <button
              class="btn danger"
              @click="ping('停用')"
            >
              <Ban class="h-4 w-4" /> 停用
            </button>
          </PageHeader>
          <PageTabs
            class="mt-4"
            :tabs="paneTabs"
            :active="paneTab"
            @select="paneTab = $event"
          >
            <Banner tone="warn">
              示例警示：3 条演示数据带「试用期」状态
            </Banner>
            <ListPane
              v-model:search="paneSearch"
              v-model:page="page"
              v-model:page-size="pageSize"
              search-enabled
              search-placeholder="搜索…"
              :cols="DEMO_COLS"
              :rows="DEMO_ROWS"
              :row-key="(r: DemoRow) => r.id"
              empty-text="没有符合条件的行"
            />
          </PageTabs>
        </div>
      </div>

      <!-- 形态三 · 行内分段签 Tabs (T3): 与页面级签区 PageTabs 区分, 角标挂签右上 -->
      <div>
        <div class="text-[11.5px] font-semibold text-ink-3">
          形态三 · 行内分段签（Tabs；页面级签区用 PageTabs，待办角标挂签右上）
        </div>
        <div class="mt-2 flex items-center gap-3">
          <Tabs
            v-model="segTab"
            :tabs="segTabs"
            :badges="[3, undefined, 12]"
          />
          <span class="text-[12px] text-ink-3">当前段：{{ segTabs[segTab] }}</span>
        </div>
      </div>
    </div>
  </section>
</template>
