// SPDX-License-Identifier: Apache-2.0
package cn.com.keelbase.runtime.audit;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** The outbox rows a recovery worker will drain; level 2 writes them and does not drain them yet. */
public interface AuditTerminalOutboxRepository extends JpaRepository<AuditTerminalOutbox, Long> {

    Optional<AuditTerminalOutbox> findByExecutionId(String executionId);
}
