import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

// 一次性脚手架: 在 219 共享 PG 实例上建库 (幂等)。
// 用法: OA_DB_PASSWORD=<dev yml 缺省值> java -cp "$(cat target/cp.txt) [pg4jdbc jar]" tools/CreateDb.java <库名>
// 并行波次各 agent 用它建自己的 oa_copy_w<n> 库 (backend-plan 互不干扰规则)。
public class CreateDb {
    public static void main(String[] args) throws Exception {
        String db = args.length > 0 ? args[0] : "oa_copy";
        if (!db.matches("^[a-z][a-z0-9_]*$")) {
            throw new IllegalArgumentException("非法库名: " + db);
        }
        String host = System.getenv().getOrDefault("OA_PG_HOST", "127.0.0.1");
        String port = System.getenv().getOrDefault("OA_PG_PORT", "15432");
        String url = "jdbc:postgresql://" + host + ":" + port + "/postgres";
        try (Connection c = DriverManager.getConnection(url, "oa", System.getenv("OA_DB_PASSWORD"));
             Statement s = c.createStatement()) {
            try (ResultSet rs = s.executeQuery("SELECT 1 FROM pg_database WHERE datname='" + db + "'")) {
                if (rs.next()) {
                    System.out.println("exists: " + db + " 已存在, 跳过");
                    return;
                }
            }
            s.executeUpdate("CREATE DATABASE " + db + " OWNER oa");
            System.out.println("created: " + db + " (owner=oa)");
        }
    }
}
