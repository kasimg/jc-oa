package com.jc.oa.common.file;

/**
 * 文件通道按域读闸 SPI (任务计划 2026-12-15 公司资料分配): 接口在 common、实现在域内
 * (钦定协作形态, 照 common/permission/RoleViewSource ← system 域实现先例;
 * DomainFacadeTest 注释明说 SPI 实现/继承不在射程)。
 *
 * <p>FileController download/preview 归属闸按路径首段委托给登记实现 (两端口同闸);
 * 首段无登记实现 = 维持旧语义 (登录即可读 / 该域写点判定), 行为零变化。</p>
 */
public interface FileBizReadGate {

    /** 本闸接管的路径首段 (FileStore 生成形状 {@code <biz>/...}) */
    String biz();

    /** 当前会话能否读该 path (download/preview 同闸; 判定口径归实现域) */
    boolean allows(String path);
}