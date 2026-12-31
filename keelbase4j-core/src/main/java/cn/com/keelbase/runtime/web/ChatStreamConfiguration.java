// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.web;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Where a stream's turn runs.
 *
 * <p>It has to be off the request thread: Spring MVC initializes the emitter only after the handler
 * returns, and a frame sent before that waits in the emitter's early-send buffer and is replayed in
 * one burst at the end. It is a separate pool from the scheduling one on purpose — a turn can occupy
 * a thread for a whole model answer while that scheduler still has confirmation waits to fire.
 *
 * <p>Declared here rather than in the core's auto-configuration because the reference application
 * excludes that auto-configuration and component-scans this package instead; a bean in this class is
 * registered exactly once either way, and a host that imports the auto-configuration reaches it
 * through the same component scan.
 *
 * <p>No {@code @ConditionalOnMissingBean}: a deployment that needs its own pool supplies a bean of
 * this name itself, and a collision at startup names it rather than being resolved silently. The
 * generated applications declare the same bean in their own {@code ChatStreamConfiguration}.
 *
 * <p><b>Bounded on purpose.</b> Eight threads and a queue of 64: a stream's turn can block for a
 * whole model answer, so an unbounded pool would turn a slow provider into an unbounded number of
 * threads. Past the bound the submission is refused, and the controller ends that stream with an
 * error rather than running the turn on the request thread — which would put the replay back.
 *
 * 流的一个回合跑在哪里。
 *
 * <p>必须在**请求线程之外**：Spring MVC 要等 handler 返回才初始化 emitter，在那之前发出的帧停在 emitter
 * 的「早发缓冲」里、在结尾一次性重放。它与调度用的那个池**分开**：回合可能占着一整条线程跑完模型作答，而
 * 那个调度器还有确认等待要触发。
 *
 * <p>放在这里、不放在 core 的自动配置里，是因为参照应用**排除了**那条自动配置、改为扫描本包；无论走哪条路，
 * 这个类里的 bean 都只注册一次，而导入自动配置的宿主则经由同一次组件扫描够到它。
 *
 * <p>不带 {@code @ConditionalOnMissingBean}：需要自己那个池的部署方按这个名字提供 bean，启动时的名字冲突会
 * **明说**出来，而不是被悄悄化解。生成的各应用在自己的 {@code ChatStreamConfiguration} 里声明同一个 bean。
 *
 * <p><b>刻意有界。</b>8 条线程、队列 64：一个回合可能为整段模型作答阻塞，无界池会把「供应商慢」放大成**无界线程数**。
 * 超过上界时提交被拒，控制器就此结束那条流并报错，而不是把回合挪回请求线程 —— 那会把「结尾重放」又请回来。
 */
@Configuration
public class ChatStreamConfiguration {

    /**
     * Daemon threads, reused across turns; shut down with the context. The rejection policy is the
     * default (abort) on purpose: the controller is the one that knows the emitter to end.
     *
     * 守护线程、跨回合复用、随上下文关闭。拒绝策略**刻意用默认的 abort**：只有控制器知道该结束哪一个 emitter。
     */
    @Bean(name = "keelBaseStreamTurns", destroyMethod = "shutdown")
    public ExecutorService keelBaseStreamTurns() {
        return new ThreadPoolExecutor(8, 8, 60L, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(64),
                runnable -> {
                    Thread thread = new Thread(runnable, "keelbase-stream-turn");
                    thread.setDaemon(true);
                    return thread;
                });
    }
}
