package com.rootlens.backend.approval.service;

import com.rootlens.backend.approval.dto.ApprovalEvent;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;

@Service
public class ApprovalAuditService {
    private final JdbcTemplate db;

    public ApprovalAuditService(JdbcTemplate db) {
        this.db = db;
    }

    @Transactional(readOnly = true)
    public List<ApprovalEvent> history(UUID project, UUID incident, UUID user, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use page >= 0 and size 1 to 100");
        }
        String scope = """
            SELECT 1 FROM incidents i
            JOIN projects p ON p.id=i.project_id
            JOIN users u ON u.id=p.owner_id
            WHERE p.id=? AND i.id=? AND u.id=? AND p.status='ACTIVE' AND u.enabled
            """;
        if (!Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS (" + scope + ")",
                Boolean.class, project, incident, user))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Incident not found");
        }
        String sql = """
            SELECT e.event_id,e.approval_id,e.action_title,e.event_type,e.actor_id,
                   e.reason,e.occurred_at,e.recorded_at,e.origin
            FROM approval_audit_events e
            WHERE e.project_id=? AND e.incident_id=? AND EXISTS (
            """ + scope + """
            )
            ORDER BY e.occurred_at DESC NULLS LAST,e.event_id DESC LIMIT ? OFFSET ?
            """;
        return db.query(sql, (rs,n) -> {
            Timestamp time = rs.getTimestamp("occurred_at");
            return new ApprovalEvent(rs.getLong("event_id"),rs.getObject("approval_id",UUID.class),
                    rs.getString("action_title"),rs.getString("event_type"),
                    rs.getObject("actor_id",UUID.class),rs.getString("reason"),
                    time == null ? null : time.toInstant(),rs.getTimestamp("recorded_at").toInstant(),
                    rs.getString("origin"));
        }, project,incident,project,incident,user,size,(long)page*size);
    }
}
