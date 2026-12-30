// 报销单 mock 轨演示种子 (Q24 外置二批, 2026-10-14): 演示数据只住这里, reimbursements.ts 只留类型/双轨逻辑。
// 纯字面量裸常量出稿 (只 import type, 无运行时模块环)。
import type { Reimbursement } from './reimbursements'

/** 报销单演示档(原内联种子原样搬迁 + B8b 补 projName 自洽: 挂项目行从 PROJECTS 种子同名项目带显示名, 悬空/非项目出空串) */
export const REIMBURSEMENTS_SEED: Reimbursement[] = [  { id: 'BXMU3YPI9Q', ver: 1, person: '演示助理乙', account: 'demo_pa2', dept: '项目部', proj: '', projName: '', feeType: '非项目费用', amount: 100, state: '待财务审批', reason: '111', month: '2026-09', payNote: '', payAt: '', node: '', rdCat: '', rdProj: '',
    logs: [{ at: '2026-09-16 18:22:25', who: '演示助理乙', what: '发起报销申请' }],
    invFiles: [{ id: 'mu3youkf-m8iqy9vr', name: '9d217a6c08f0476d3dd7758c68da56f7.png', size: 2464, type: 'image/png' }] },
  { id: 'BXMU41IW1T', ver: 1, person: '陈珊', account: 'chenshan', dept: '', proj: '', projName: '', feeType: '研发项目', amount: 350, state: '待财务审批', reason: '云计算资源采购-云服务器续费', month: '2026-09', payNote: '', payAt: '', node: '', rdCat: '', rdProj: '',
    logs: [{ at: '2026-09-16 19:51:41', who: '陈珊', what: '发起报销申请' }],
    invFiles: [{ id: 'mu41iv5d-ufgnelc5', name: 'invoice.png', size: 4098, type: 'image/png' }] },
  { id: 'BXMU41XQJZ', ver: 1, person: '陈珊', account: 'chenshan', dept: '项目部', proj: '', projName: '', feeType: '非项目费用', amount: 350, state: '待财务审批', reason: '云服务器续费 3 个月, 标注平台运维', month: '2026-09', payNote: '', payAt: '', node: '', rdCat: '', rdProj: '',
    logs: [{ at: '2026-09-16 20:03:13', who: '陈珊', what: '发起报销申请' }],
    invFiles: [{ id: 'mu41xpra-yc45tqqi', name: 'invoice.png', size: 4098, type: 'image/png' }] },
  { id: 'BXMU9NHRQN', ver: 1, person: '管理员', account: 'admin', dept: '镇江嘉创', proj: 'PMU446KKY', projName: '声谷·智能标注一期', feeType: '项目费用', amount: 99.99, state: '待付款', reason: '测试', month: '2026-09', payNote: '费用报销', payAt: '', node: 'E1', rdCat: '', rdProj: '',
    logs: [
      { at: '2026-09-20 17:59:34', who: '管理员', what: '发起报销申请' },
      { at: '2026-09-20 17:59:34', who: '管理员', what: '财务审批通过 · 打款备注=费用报销' },
      { at: '2026-09-20 18:06:11', who: '管理员', what: '总经办审批通过，生成付款待办' },
    ],
    invFiles: [{ id: 'mu9nhpbu-491sdcfq', name: '模板.xlsx', size: 5391, type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' }] },
  // —— [演示] 补齐三态, 让状态筛选/统计卡/全链演示可跑 ——
  { id: 'BXMUA7T3MK', ver: 1, person: '陈珊', account: 'chenshan', dept: '商务部', proj: 'PMU446KKY', projName: '声谷·智能标注一期', feeType: '项目费用', amount: 1280, state: '待总经办审批', reason: '客户现场验收差旅(高铁+住宿 2 晚)', month: '2026-09', payNote: '差旅费报销', payAt: '', node: 'E3-5', rdCat: '', rdProj: '',
    logs: [
      { at: '2026-09-18 09:12:03', who: '陈珊', what: '发起报销申请' },
      { at: '2026-09-19 10:20:41', who: '周敏', what: '财务审批通过 · 打款备注=差旅费报销' },
    ],
    invFiles: [{ id: 'mua7t3k1-x2p9qrwv', name: '差旅发票.pdf', size: 121088, type: 'application/pdf' }] },
  { id: 'BXMU2K8FDR', ver: 1, person: '管理员', account: 'admin', dept: '总经办', proj: 'PMU446KKY', projName: '声谷·智能标注一期', feeType: '项目费用', amount: 460, state: '已付款', reason: '标注平台测试服务器续费', month: '2026-09', payNote: '技术服务费', payAt: '2026-09-15 16:32:08', node: 'E2-2', rdCat: '', rdProj: '',
    logs: [
      { at: '2026-09-10 11:02:17', who: '管理员', what: '发起报销申请' },
      { at: '2026-09-10 14:05:52', who: '周敏', what: '财务审批通过 · 打款备注=技术服务费' },
      { at: '2026-09-11 09:16:20', who: '管理员', what: '总经办审批通过，生成付款待办' },
      { at: '2026-09-15 16:32:08', who: '周敏', what: '支付成功，打款完成 · 计入项目支出' },
    ],
    invFiles: [{ id: 'mu2k8fd2-j8n4xk2m', name: 'invoice.jpg', size: 204800, type: 'image/jpeg' }] },
  { id: 'BXMUC5R1QZ', ver: 2, person: '陈珊', account: 'chenshan', dept: '项目部', proj: '', projName: '', feeType: '非项目费用', amount: 890, state: '已驳回', reason: '项目组季度聚餐', month: '2026-09', payNote: '', payAt: '', node: '', rdCat: '', rdProj: '',
    logs: [
      { at: '2026-09-14 15:30:00', who: '陈珊', what: '发起报销申请' },
      { at: '2026-09-15 09:42:10', who: '周敏', what: '驳回 · 发票金额与申请金额不符' },
      { at: '2026-09-15 14:08:33', who: '陈珊', what: '修改并重新提交（第 2 版）' },
      { at: '2026-09-16 10:15:02', who: '周敏', what: '驳回 · 非项目费用需事前报备，本笔不予报销' },
    ],
    invFiles: [{ id: 'muc5r1q9-3t7wz8vb', name: '聚餐发票.png', size: 153600, type: 'image/png' }] },
]
