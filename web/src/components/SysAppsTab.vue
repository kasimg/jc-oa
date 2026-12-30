<script setup lang="ts">
// 应用目录 (系统管理第 8 签, 2026-11-05 自 views/apps 独立页并入; /apps 重定向兜底旧书签)
// 纯前端「已交付应用目录」—— 清单是本产品已交付应用本身, 不是业务数据 (与「零假数据只认真接口」
// 纪律不冲突): 只有名称/一句话说明/跳转地址三种静态元信息。跳转一律站内 RouterLink
// (员工自助门户已并入主站员工中心, 2026-11-05 并刀退役外链卡)。
import { LayoutGrid } from 'lucide-vue-next'

interface AppEntry {
  name: string
  desc: string
  /** 站内路由 path (与 href 二选一) */
  to?: string
  /** 外链整址 (新标签打开) */
  href?: string
}

const APPS: AppEntry[] = [
  { name: '员工中心', desc: '员工自助一站式：审批（待我审批 / 我发起的）、考勤、工资条、我的资产、接入密钥', to: '/mine' },
  { name: '工作汇报', desc: '我的汇报、我收到的汇报；被授权可看部门汇报，人力资源总监/管理员可看全员汇报', to: '/reports' },
  { name: '组织架构', desc: '部门树建档与组织字段维护，全系统部门数据的唯一入口', to: '/org' },
  { name: '员工管理', desc: '花名册与入转调离：建档、确认入职、转正、离职申请与异动留痕', to: '/personnel' },
  { name: '审批中心', desc: '待我审批 / 我发起 / 已处理三页签，单据流转与同意驳回都在这里', to: '/approval' },
  { name: '考勤管理', desc: '考勤组圈人、打卡记录与日结月报，异常口径供算薪引用', to: '/attendance' },
  { name: '招聘管理', desc: '渠道维护 + 候选人漏斗流转 + 入职过渡，招聘全程留痕', to: '/recruitment' },
  { name: '薪酬管理', desc: '工资项目、计薪模板、薪资组与月度计薪单整批算薪状态机', to: '/payroll' },
  { name: '人事仪表盘', desc: '部门分布、在职状态占比与近六月入离趋势的只读聚合报表', to: '/report' },
  { name: '电子合同', desc: '劳动/保密/实习协议登记簿：临期自动标注，解除为终态', to: '/econtract' },
  { name: '社保公积金', desc: '员工×年月×险种缴纳登记簿：正常/欠缴可改，停缴为终态', to: '/social' },
  { name: '行政资产', desc: '办公设备/用品/印章证照登记簿：领用、归还、报废三动作流转', to: '/adminasset' },
]
</script>

<template>
  <section class="mt-4 grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-3">
    <template
      v-for="app in APPS"
      :key="app.name"
    >
      <RouterLink
        v-if="app.to"
        :to="app.to"
        class="card block cursor-pointer p-4 transition-colors hover:border-accent"
      >
        <div class="mb-1.5 flex items-center gap-2">
          <LayoutGrid class="h-4 w-4 shrink-0 text-accent" />
          <span class="text-[13.5px] font-bold text-ink">{{ app.name }}</span>
        </div>
        <p class="text-[12.5px] leading-[1.7] text-ink-3">
          {{ app.desc }}
        </p>
      </RouterLink>
      <a
        v-else
        :href="app.href"
        target="_blank"
        rel="noopener"
        class="card block cursor-pointer p-4 transition-colors hover:border-accent"
      >
        <div class="mb-1.5 flex items-center gap-2">
          <LayoutGrid class="h-4 w-4 shrink-0 text-accent" />
          <span class="text-[13.5px] font-bold text-ink">{{ app.name }}</span>
        </div>
        <p class="text-[12.5px] leading-[1.7] text-ink-3">
          {{ app.desc }}
        </p>
        <span class="badge info mt-2.5">新标签打开</span>
      </a>
    </template>
  </section>
</template>
