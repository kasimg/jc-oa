// D 簇 · 语义单源与禁令 (判据 = docs/归档/任务计划-样式全量审计-2026-11-16.md §3.1 D 簇, 1:1;
// data.banner-pos 归 §3.2 人判清单 1, 不建机械规则)。
// 射程: 主站三目录 (portal/lab 射程外, 见 skeleton.mjs 头注)。
// 与既有守卫的关系: data.status-map 检测正则照 arch-guard A3 (豁免 2 条内建同款);
// data.select-no-searchable 照 oa-select-unify E7/E8 (零基线同源)。

const mainFiles = (u) => [...u.viewFiles, ...u.componentFiles, ...u.layoutFiles]

/** A3 既有豁免 (arch-guard.test.ts A3 段, 只减不增): 组件 props 选项标签回退 / 页头新建钮文案视图常量
 *  (「新建项目/新建模板/新建薪资组」原住 PayrollConfigPanel, 页面模板统一刀4 随钮迁 views/payroll/index.vue) */
const STATUS_MAP_EXEMPT = /(MultiSelect\.vue$|views\/payroll\/index\.vue$)/

export const rules = [
  {
    id: 'data.status-map',
    tier: 'hard',
    // 状态映射只住 data/biz (A3/A3b): vue 组件内定义 *_LABELS/*_TEXTS/labelOf 即违约;
    // 正则照 arch-guard A3, 豁免 2 条内建同款 (零基线同源)
    pick: (u) => mainFiles(u).filter((f) => !STATUS_MAP_EXEMPT.test(f)),
    detect: (text) =>
      (text.match(/(?:const|function)\s+[A-Za-z_0-9]*(?:_LABELS?|_TEXTS?)\b|(?:const|function)\s+labelOf\b/g) || [])
        .length,
    bite: {
      // 反例: 状态标签映射住 vue 组件
      planted: '<script setup lang="ts">\nconst STATUS_LABELS: Record<string, string> = { paid: \'已付\' }\n</script>\n',
      // 正例: 映射住 data/biz 层, 视图只消费
      compliant: '<script setup lang="ts">\nimport { STATUS_LABELS } from \'@/data/settles\'\n</script>\n',
    },
  },
  {
    id: 'data.badge-semantic',
    tier: 'base',
    // 停用→mute、负向→down、正向→up (词面语义归人判); 机械可判半边 = 禁私配色
    // background:rgba() (badge 色一律语义 token)
    pick: mainFiles,
    detect: (text) => (text.match(/background:\s*rgba?\(/g) || []).length,
    bite: {
      // 反例: 私配色半透明底
      planted: '<span style="background: rgba(0,0,0,.4)">自定义徽标</span>\n',
      // 正例: badge 语义档
      compliant: '<span class="badge down">驳回</span>\n',
    },
  },
  {
    id: 'data.notifybadge',
    tier: 'base',
    // 数字气泡/红点只用 NotifyBadge; 禁自拼 absolute 小圆 (初筛四特征: 定位 + 全圆 + 红点/品牌
    // 点底色 + 小尺寸; 图表散点与装饰光斑不咬)。NotifyBadge 本体豁免
    pick: (u) => mainFiles(u).filter((f) => !f.endsWith('NotifyBadge.vue')),
    detect: (text) =>
      [...text.matchAll(/class="([^"]*)"/g)]
        .filter((m) => {
          const cls = m[1]
          return (
            /(?<![\w-])absolute(?![\w-])/.test(cls) &&
            /(?<![\w-])rounded-full(?![\w-])/.test(cls) &&
            /(?<![\w-])bg-(?:down|accent)(?![\w-])/.test(cls) &&
            /(?<![\w-])(?:h|w)-(?:4|5)(?![\w-d])|(?<![\w-])(?:h|w)-\[1\dpx\]/.test(cls)
          )
        }).length,
    bite: {
      // 反例: 自拼 absolute 数字小圆
      planted: '<span class="absolute -right-1 -top-1 grid h-4 w-4 place-items-center rounded-full bg-down text-[10.5px] text-white">3</span>\n',
      // 正例: NotifyBadge 唯一写法
      compliant: '<NotifyBadge :count="3" />\n',
    },
  },
  {
    id: 'data.select-no-searchable',
    tier: 'hard',
    // OaSelect 禁 :searchable (E7, 打字搜索常驻开关已退役) + 禁「全部」空值哨兵 (E8);
    // 正则照 oa-select-unify.test.ts, OaSelect 本体豁免 (注释含 searchable 词面)
    pick: (u) => mainFiles(u).filter((f) => !f.endsWith('OaSelect.vue')),
    detect: (text) =>
      (text.match(/<OaSelect\b[^>]*?\b(?::searchable|searchable)=/g) || []).length +
      (text.match(/v:\s*(['"`])\s*\1\s*,\s*t:\s*(['"`])[^'"`]*全部[^'"`]*\2/g) || []).length +
      (text.match(/v:\s*(['"])(?:All|全部)\1\s*,\s*t:\s*(['"`])[^'"`]*全部[^'"`]*\2/g) || []).length,
    bite: {
      // 反例: searchable 开关回潮
      planted: '<OaSelect v-model="q" :options="opts" :searchable="true" />\n',
      // 正例: 打字搜索常驻, 无开关
      compliant: '<OaSelect v-model="q" :options="opts" />\n',
    },
  },
  {
    id: 'data.no-hex',
    tier: 'base',
    // 禁 #hex 颜色字面量 (C8/E2: 走设计令牌; check-web⑧ 只拦 diff 新增, 本条全量)。
    // 3/6 位 hex 词界锚定 (路由 #/x、id 引用不咬)
    pick: mainFiles,
    detect: (text) => (text.match(/#[0-9a-fA-F]{6}\b|#[0-9a-fA-F]{3}\b(?![-\w])/g) || []).length,
    bite: {
      // 反例: 颜色字面量
      planted: '<span style="color: #ff6600">警告</span>\n',
      // 正例: 语义 token 类
      compliant: '<span class="text-warn">警告</span>\n',
    },
  },
]
