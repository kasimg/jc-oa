import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * 权限排查脚本 (P3, 只读) —— 问题汇总 :20/:27 定案②「漂移靠排查脚本兜」的落地件。
 *
 * <p>输出 ① 单点诊断: 给定权限点 X, 列出细粒度层 (sys_field_data.points, biz_object='sysadmin.role')
 * 配了它的角色与各角色实际绑定用户 (sys_user_role × sys_user) —— 「配置在没绑的角色上」一目了然
 * (运营总监 12 现零绑定, 配它必是无效配置)。</p>
 *
 * <p>输出 ② 漂移检测: 三总监 商务总监(7)/总经办(8)/运营总监(12) 两层点集是否仍相等 ——
 * 细粒度层 points jsonb (P1 快照基线 218×3) + 粗授权层 sys_role_menu (249×3); 不等则列差异点。
 * 两层同源口径见 P1 提交 2f181daa。</p>
 *
 * <p>只读: 全程 SELECT, 不写库。</p>
 *
 * <p>用法 (server/ 目录, JDK21 单文件源码启动, 需 PG JDBC 驱动; 口令走环境变量不入 shell 历史):</p>
 * <pre>
 *   OA_DB_PASSWORD=&lt;口令&gt; java -cp ~/.m2/repository/org/postgresql/postgresql/42.7.7/postgresql-42.7.7.jar \
 *       tools/PermissionAudit.java jdbc:postgresql://127.0.0.1:15432/oa-dev oa_dev [权限点...]
 * </pre>
 * 无权限点参数 = 只跑漂移检测; 有 = 漂移检测 + 逐点诊断。
 */
public class PermissionAudit {

    /** 三总监角色 id (P1 并集快照基线, 见 auth.sql §5)。 */
    private static final long[] DIRECTOR_IDS = {7L, 8L, 12L};
    private static final String CARRIER_OBJ = "sysadmin.role";

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.err.println("用法: <jdbc-url> <user> [权限点...]  (口令走 OA_DB_PASSWORD)");
            System.exit(2);
        }
        String pass = System.getenv("OA_DB_PASSWORD");
        if (pass == null || pass.isBlank()) {
            System.err.println("缺 OA_DB_PASSWORD 环境变量");
            System.exit(2);
        }
        try (Connection c = DriverManager.getConnection(args[0], args[1], pass)) {
            Map<Long, Set<String>> points = loadPoints(c);
            drift(c, points);
            for (int i = 2; i < args.length; i++) {
                diagnose(points, usersByRole(c), args[i].strip());
            }
        }
    }

    /** 细粒度层: role_id -> 点集 (string_agg 去重排序, 顺带吸收万一的重复载体行)。 */
    private static Map<Long, Set<String>> loadPoints(Connection c) throws Exception {
        String sql = """
                SELECT d.biz_id, string_agg(DISTINCT p, ',' ORDER BY p)
                  FROM sys_field_data d,
                       jsonb_array_elements_text(d.data -> 'points') AS p
                 WHERE d.biz_object = ? AND NOT d.deleted
                 GROUP BY d.biz_id""";
        Map<Long, Set<String>> out = new LinkedHashMap<>();
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, CARRIER_OBJ);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String agg = rs.getString(2);
                    Set<String> set = new TreeSet<>();
                    if (agg != null && !agg.isBlank()) {
                        for (String p : agg.split(",")) set.add(p.strip());
                    }
                    out.put(rs.getLong(1), set);
                }
            }
        }
        return out;
    }

    private static Map<Long, List<String>> usersByRole(Connection c) throws Exception {
        String sql = """
                SELECT ur.role_id, u.username || '(' || u.nickname || ')' ||
                       CASE WHEN u.status <> 0 THEN '[停用]' ELSE '' END
                  FROM sys_user_role ur
                  JOIN sys_user u ON u.id = ur.user_id AND NOT u.deleted
                 ORDER BY ur.role_id, u.username""";
        Map<Long, List<String>> out = new LinkedHashMap<>();
        try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>()).add(rs.getString(2));
            }
        }
        return out;
    }

    private static Map<Long, String> roleNames(Connection c) throws Exception {
        Map<Long, String> out = new LinkedHashMap<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT id, role_key || '/' || name FROM sys_role WHERE NOT deleted");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) out.put(rs.getLong(1), rs.getString(2));
        }
        return out;
    }

    private static void drift(Connection c, Map<Long, Set<String>> points) throws Exception {
        Map<Long, String> names = roleNames(c);
        System.out.println("== 漂移检测: 三总监两层点集 (P1 基线 细粒度 218x3 / 粗授权 249x3) ==");
        for (long id : DIRECTOR_IDS) {
            Set<String> set = points.get(id);
            System.out.printf("  细粒度层 %-2d %-20s %d 点%n", id, names.getOrDefault(id, "?"),
                    set == null ? -1 : set.size());
        }
        boolean ok = diffRoles("细粒度层(points)", DIRECTOR_IDS, id -> points.get(id));
        // 粗授权层: sys_role_menu 菜单集, 差异点用菜单名呈现
        Map<Long, Set<String>> menus = loadMenus(c);
        for (long id : DIRECTOR_IDS) {
            System.out.printf("  粗授权层   %-2d %-20s %d 菜单%n", id, names.getOrDefault(id, "?"),
                    menus.getOrDefault(id, Set.of()).size());
        }
        ok &= diffRoles("粗授权层(sys_role_menu)", DIRECTOR_IDS, menus::get);
        System.out.println(ok ? "  结论: 两层均相等, 无漂移" : "  结论: 存在漂移, 见上差异明细");
    }

    /** 逐对比较并打印差异; 返回是否全部相等。 */
    private static boolean diffRoles(String label, long[] ids, RoleSet fetch) {
        boolean ok = true;
        for (int i = 0; i < ids.length; i++) {
            for (int j = i + 1; j < ids.length; j++) {
                Set<String> a = fetch.get(ids[i]), b = fetch.get(ids[j]);
                if (a == null || b == null) {
                    ok = false;
                    System.out.printf("  [%s] %d 或 %d 缺载体行 (细粒度层无 points 行 = 零权限)%n",
                            label, ids[i], ids[j]);
                    continue;
                }
                Set<String> onlyA = new TreeSet<>(a); onlyA.removeAll(b);
                Set<String> onlyB = new TreeSet<>(b); onlyB.removeAll(a);
                if (onlyA.isEmpty() && onlyB.isEmpty()) continue;
                ok = false;
                System.out.printf("  [%s] %d 与 %d 不等: 仅前有=%s 仅后有=%s%n",
                        label, ids[i], ids[j], onlyA, onlyB);
            }
        }
        return ok;
    }

    /** 粗授权层: role_id -> 菜单集 (元素为 id:perms/name, 可读且可比较)。 */
    private static Map<Long, Set<String>> loadMenus(Connection c) throws Exception {
        String sql = """
                SELECT rm.role_id, rm.menu_id || ':' || COALESCE(m.perms, m.name, '?')
                  FROM sys_role_menu rm
                  LEFT JOIN sys_menu m ON m.id = rm.menu_id
                 WHERE rm.role_id IN (7, 8, 12)""";
        Map<Long, Set<String>> out = new LinkedHashMap<>();
        try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.computeIfAbsent(rs.getLong(1), k -> new TreeSet<>()).add(rs.getString(2));
            }
        }
        return out;
    }

    private static void diagnose(Map<Long, Set<String>> points, Map<Long, List<String>> users,
                                 String point) {
        System.out.println("== 单点诊断: " + point + " ==");
        List<String> boundRoles = new ArrayList<>();
        List<String> unboundRoles = new ArrayList<>();
        for (Map.Entry<Long, Set<String>> e : points.entrySet()) {
            if (!e.getValue().contains(point)) continue;
            List<String> us = users.getOrDefault(e.getKey(), List.of());
            String line = "    角色 " + e.getKey() + " (" + us.size() + " 人绑定)";
            if (us.isEmpty()) unboundRoles.add(line);
            else boundRoles.add(line + " -> " + us);
        }
        if (boundRoles.isEmpty() && unboundRoles.isEmpty()) {
            System.out.println("  无任何角色配置该点 (细粒度层全库未命中)");
            return;
        }
        System.out.println("  配置点 vs 实际绑定:");
        boundRoles.forEach(System.out::println);
        unboundRoles.forEach(l -> System.out.println(l + " -> 无绑定用户 [配置在没绑的角色上, 无效配置]"));
    }

    @FunctionalInterface
    private interface RoleSet {
        Set<String> get(long roleId);
    }
}
