// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.web;

import cn.com.keelbase.runtime.app.ApplicationProfileProperties;
import cn.com.keelbase.runtime.governance.GovernancePolicyStore;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * First-run readiness ({@code GET /app/readiness}, NC-3 DX-1): five dimensions, each with a
 * human-readable detail and an executable next step.
 *
 * <p>This is the onboarding surface, not an operations probe: it answers "can this deployment run,
 * and what is missing" for a person. It reports only what this deployment declares about itself and
 * stays public for the same reason as the other F5 endpoints — a frontend has to render the checklist
 * before anyone holds a token. The {@code demo} dimension is optional by contract and is reported
 * honestly: this runtime keeps no seed marker, so it says so instead of claiming the data exists.
 * {@code ready} is the AND of the four core dimensions only.
 *
 * <p>{@code GET /app/readiness}（NC-3 DX-1）：首次运行就绪清单，五维各带说明与可执行下一步。
 *
 * <p>这是上手引导面，不是运维探活：它回答「这套部署能不能跑、还差什么」，给人看。它只说本部署自己的事实，
 * 并与其他 F5 端点一样保持公开——前端要在任何人拿到令牌之前就能渲染清单。{@code demo} 维按契约可选，
 * 本运行时没有种子标记，就如实说没有，而不声称数据已种。{@code ready} 只取核心四维的与。
 */
@RestController
@RequestMapping("/app")
public class ReadinessController {

    /** Bound on how often the anonymous endpoint touches the database. / 匿名端点触库的频率上限。 */
    private static final long CACHE_MILLIS = 5_000;

    private final ApplicationProfileProperties profile;
    private final GovernancePolicyStore policies;
    private final DataSource dataSource;

    private volatile Map<String, Object> cached;
    private volatile long cachedAt;

    public ReadinessController(ApplicationProfileProperties profile,
                               GovernancePolicyStore policies,
                               DataSource dataSource) {
        this.profile = profile;
        this.policies = policies;
        this.dataSource = dataSource;
    }

    @GetMapping("/readiness")
    public Map<String, Object> readiness() {
        long now = System.currentTimeMillis();
        Map<String, Object> report = cached;
        if (report == null || now - cachedAt >= CACHE_MILLIS) {
            report = build();
            cached = report;
            cachedAt = now;
        }
        return report;
    }

    private Map<String, Object> build() {
        Map<String, Object> runtime = dimension(true, runtimeDetail(), null);
        Map<String, Object> db = db();
        Map<String, Object> ai = ai();
        Map<String, Object> governance = governance();
        Map<String, Object> demo = dimension(false,
                "演示数据由脚本管理，本运行时无种子标记",
                "bash scripts/demo-golden-path.sh");

        Map<String, Object> dimensions = new LinkedHashMap<>();
        dimensions.put("runtime", runtime);
        dimensions.put("db", db);
        dimensions.put("ai", ai);
        dimensions.put("governance", governance);
        dimensions.put("demo", demo);

        boolean ready = isReady(runtime) && isReady(db) && isReady(ai) && isReady(governance);

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("ready", ready);
        report.put("checkedAt", Instant.now().toString());
        report.put("dimensions", dimensions);
        return report;
    }

    private static String runtimeDetail() {
        String version = ReadinessController.class.getPackage().getImplementationVersion();
        if (version == null || version.isBlank()) {
            version = "dev";
        }
        return "KeelBase4J " + version + " (Java " + System.getProperty("java.version") + ")";
    }

    private Map<String, Object> db() {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            // An anonymous probe must not park a request thread on a stalled database: the statement
            // is bounded here, and pool acquisition stays bounded by the pool's own connection timeout.
            // 匿名探测不得把请求线程挂在卡死的库上：这里给语句设上限，连接获取仍受连接池自身的超时约束。
            statement.setQueryTimeout(2);
            statement.execute("SELECT 1");
            return dimension(true, "数据库连接正常", null);
        } catch (Exception unavailable) {
            // The public surface must not leak driver text (host/port/credential clues).
            // 公开端点不得泄露驱动文本（主机/端口/凭据线索）。
            return dimension(false, "数据库不可用",
                    "检查 spring.datasource.* 与数据库可达性，然后重启服务");
        }
    }

    private Map<String, Object> ai() {
        ApplicationProfileProperties.Ai ai = profile.getAi();
        if (ai.isProviderConfigured()) {
            return dimension(true, "已配置模型供应商：" + ai.getProvider(), null);
        }
        return dimension(false,
                "未配置真实模型——确定性规划器仍可运行",
                "配置模型供应商（provider 与密钥），然后重启服务");
    }

    private Map<String, Object> governance() {
        try {
            Map<String, Object> policy = policies.current();
            boolean custom = policy.get("updatedAt") != null;
            Object revision = policy.get("revision");
            String rev = revision == null ? "" : String.valueOf(revision);
            if (rev.length() > 12) {
                rev = rev.substring(0, 12);
            }
            // The revision prefix is deliberate public framing, not a leak: it lets an operator line
            // a report up with the policy snapshot without exposing the full identifier.
            // revision 前缀是有意的公开口径，不是泄露：让运维能把报告对应到策略快照，又不暴露完整标识。
            String suffix = rev.isEmpty() ? "" : "（revision " + rev + "）";
            return dimension(true, (custom ? "已自定义" : "默认") + "治理策略" + suffix, null);
        } catch (Exception unreadable) {
            return dimension(false, "治理策略读取失败", "检查治理策略表可读性");
        }
    }

    private static Map<String, Object> dimension(boolean ready, String detail, String nextStep) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("ready", ready);
        entry.put("detail", detail);
        entry.put("nextStep", nextStep);
        return entry;
    }

    private static boolean isReady(Map<String, Object> dimension) {
        return Boolean.TRUE.equals(dimension.get("ready"));
    }
}
