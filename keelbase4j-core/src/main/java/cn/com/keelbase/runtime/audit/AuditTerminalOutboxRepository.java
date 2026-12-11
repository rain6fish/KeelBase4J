// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.audit;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * The outbox rows a recovery worker will drain; level 2 writes them and does not drain them yet.
 *
 * 后续恢复端要排空的 outbox 行；第 2 档只写、不排。
 */
public interface AuditTerminalOutboxRepository extends JpaRepository<AuditTerminalOutbox, Long> {

    Optional<AuditTerminalOutbox> findByExecutionId(String executionId);
}
