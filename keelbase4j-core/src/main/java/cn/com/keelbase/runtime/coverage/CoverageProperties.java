// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.coverage;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The deployment facts a coverage statement needs and the runtime cannot derive from its own tables.
 *
 * <p>A statement is only honest if it knows what it is embedded in. {@code host} says which platform
 * owns the business write, and the two booleans say whether that host owns the write and runs an AI
 * path of its own — the facts behind `host-write-not-in-same-transaction` and
 * `host-ai-path-not-governed`. A standalone runtime answers `none` / `false` / `false`, and the two
 * host gaps then correctly do not apply. Embedding the runtime in a host is the deployment's fact to
 * declare, not something this runtime can see from the inside.
 *
 * <p>覆盖声明所需、而运行时无法从自己的表里推出的部署事实。
 *
 * <p>一份声明只有知道**自己嵌在什么里面**才是诚实的。{@code host} 说明哪个平台拥有那次业务写，
 * 两个布尔说该宿主是否拥有这次写、是否有自己的一条 AI 路径 —— 它们正是
 * `host-write-not-in-same-transaction` 与 `host-ai-path-not-governed` 背后的事实。独立运行时答
 * `none` / `false` / `false`，那两条宿主缺口于是**正确地不适用**。把运行时嵌进宿主，是**部署方**要声明
 * 的事实，不是运行时从内部看得见的。
 */
@ConfigurationProperties(prefix = "keelbase.coverage")
public class CoverageProperties {

    /** `none`, `yudao` or `ruoyi` — the platform the runtime is embedded in. / 运行时嵌入的平台。 */
    private String host = "none";

    /** The host, not the runtime, writes the business row. / 业务那一行由**宿主**写、不由运行时写。 */
    private boolean hostOwnsBusinessWrite;

    /** The host runs an AI path of its own that does not pass through this engine. / 宿主有自己的一条 AI 路径。 */
    private boolean hostOwnAiPath;

    /** Action surfaces exist that are not discrete named tools. / 存在不是离散具名工具的动作面。 */
    private boolean nonDiscreteActionSurfacesExposed;

    /** One cache serves more than one deployment. / 一个缓存服务于不止一个部署。 */
    private boolean sharedCacheAcrossDeployments;

    /**
     * An external write target offers no read-only status query, so a timed-out write cannot be
     * resolved after the fact. This is the deployment's fact, not one the runtime can read from its
     * own tables; the default is false — the runtime does not claim the gap for a target it cannot see.
     *
     * 外部写目标不提供只读状态查询，故超时的写无法事后对账。这是**部署方**的事实，不是运行时能从自己的表里
     * 读出来的；默认 false —— 运行时不为一个自己看不见的目标认领这条缺口。
     */
    private boolean externalWriteTargetWithoutStatusQuery;

    /**
     * The deployment has signed an audit-chain anchor with its own key and published it outside this
     * runtime's trust domain (object storage, a customer portal, or an RFC3161 TSA). This is the
     * deployment's declaration, not something the runtime can verify: publication and receiver
     * independence are the deployer's obligation, and no process on the operator's side can observe
     * them. The default is false — without the declaration the chain-tail gap stays applicable and
     * the runtime claims nothing.
     *
     * 部署方已用自己的密钥签过审计链尾锚、并把它发布到本运行时的信任域之外（对象存储、客户门户，或
     * RFC3161 TSA）。这是**部署方的声明**，不是运行时能核实的事实：发布与接收方的独立性属部署方义务，
     * 运维侧的任何进程都观察不到它们。默认 false —— 没有这份声明，链尾缺口继续适用，运行时不做任何声称。
     */
    private boolean packageHasExternalAnchor;

    public String getHost() {
        return host;
    }

    public void setHost(String host) {
        this.host = host;
    }

    public boolean isHostOwnsBusinessWrite() {
        return hostOwnsBusinessWrite;
    }

    public void setHostOwnsBusinessWrite(boolean hostOwnsBusinessWrite) {
        this.hostOwnsBusinessWrite = hostOwnsBusinessWrite;
    }

    public boolean isHostOwnAiPath() {
        return hostOwnAiPath;
    }

    public void setHostOwnAiPath(boolean hostOwnAiPath) {
        this.hostOwnAiPath = hostOwnAiPath;
    }

    public boolean isNonDiscreteActionSurfacesExposed() {
        return nonDiscreteActionSurfacesExposed;
    }

    public void setNonDiscreteActionSurfacesExposed(boolean nonDiscreteActionSurfacesExposed) {
        this.nonDiscreteActionSurfacesExposed = nonDiscreteActionSurfacesExposed;
    }

    public boolean isSharedCacheAcrossDeployments() {
        return sharedCacheAcrossDeployments;
    }

    public void setSharedCacheAcrossDeployments(boolean sharedCacheAcrossDeployments) {
        this.sharedCacheAcrossDeployments = sharedCacheAcrossDeployments;
    }

    public boolean isExternalWriteTargetWithoutStatusQuery() {
        return externalWriteTargetWithoutStatusQuery;
    }

    public void setExternalWriteTargetWithoutStatusQuery(boolean externalWriteTargetWithoutStatusQuery) {
        this.externalWriteTargetWithoutStatusQuery = externalWriteTargetWithoutStatusQuery;
    }

    public boolean isPackageHasExternalAnchor() {
        return packageHasExternalAnchor;
    }

    public void setPackageHasExternalAnchor(boolean packageHasExternalAnchor) {
        this.packageHasExternalAnchor = packageHasExternalAnchor;
    }
}
