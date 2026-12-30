// 系统基线注入助手 (2026-10-21): 权限树 / 数据范围 / 角色 / 账号 / 审批人候选 五张表出厂恒空
// (演示行已从 web/src/data 清出, 搬进本目录 —— src 引用它们就等于烘进生产打包产物)。
// 需要这四张表有内容的测试: 用例前 injectSystemBaseline(), 用例后调返回的还原函数复位为空。
import { APPROVAL_USERS } from '@/data/approval'
import { PERM_TREE } from '@/data/perm-tree'
import { SYS_ACCOUNTS, SYS_BASES, SYS_ROLES } from '@/data/sysadmin'
import { PERM_TREE_SEED } from './perm-tree.seed'
import { SYS_ACCOUNTS_SEED, SYS_BASES_SEED, SYS_ROLES_SEED } from './sysadmin.seed'

function into<T>(target: T[], rows: T[]): void {
  // 深拷贝注入: 用例对行的 mutate (停用/留痕/勾点) 不得回写夹具，否则同文件下一个用例拿到脏行
  target.splice(0, target.length, ...structuredClone(rows))
}

/** 审批人候选种子 (2026-11-08 SYS_ACCOUNTS 退役刀): 照原 SYS_ACCOUNTS_SEED 的判据行翻译,
 *  行形状 = ApprovalUserOption (V162 端点行扩后)。S001/S002 编号沿 mock 档案种子旧形 (真轨 S-%04d)。 */
const APPROVAL_USERS_SEED = [
  { id: '4', name: '周敏', username: 'zhoumin', role: 'finance', roleName: '财务', type: 'internal', supplierId: null },
  { id: '99', name: '', username: 'noname_fin', role: 'finance', roleName: '财务', type: 'internal', supplierId: null },
  { id: '8', name: '王建国', username: 'wangjianguo', role: 'gm', roleName: '总经办', type: 'internal', supplierId: null },
  { id: '11', name: '张云', username: 'yunbiao', role: 'supplier', roleName: '供应商', type: 'supplier', supplierId: 'S001' },
  { id: '12', name: '孙毅', username: 'sunyi', role: 'supplier', roleName: '供应商', type: 'supplier', supplierId: 'S002' },
]

/** 把五张表灌成夹具基线, 返回还原函数 (灌回空 = 出厂态) */
export function injectSystemBaseline(): () => void {
  into(PERM_TREE, PERM_TREE_SEED)
  into(SYS_BASES, SYS_BASES_SEED)
  into(SYS_ROLES, SYS_ROLES_SEED)
  into(SYS_ACCOUNTS, SYS_ACCOUNTS_SEED)
  into(APPROVAL_USERS, APPROVAL_USERS_SEED)
  return () => {
    into(PERM_TREE, [])
    into(SYS_BASES, [])
    into(SYS_ROLES, [])
    into(SYS_ACCOUNTS, [])
    into(APPROVAL_USERS, [])
  }
}
