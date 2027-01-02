package com.rootlens.backend.approval.service;

import com.rootlens.backend.approval.dto.ActionReview;
import com.rootlens.backend.approval.dto.ReviewDecision;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;

@Service
public class ApprovalService {
    private final JdbcTemplate db;
    public ApprovalService(JdbcTemplate db) { this.db = db; }

    private static final String SCOPE = """
        FROM incidents i JOIN projects p ON p.id=i.project_id JOIN users u ON u.id=p.owner_id
        WHERE i.id=? AND p.id=? AND u.id=? AND u.enabled=true AND p.status='ACTIVE'
        """;

    private static final String FIELDS = """
        id,incident_id,report_completed_at,category,position_no,
        recommendation->>'title' AS title,recommendation->>'description' AS description,
        recommendation->>'priority' AS priority,recommendation->>'expectedOutcome' AS outcome,
        recommendation->>'risk' AS risk,state,created_at,decided_at,decided_by,reason
        """;

    private static ActionReview read(ResultSet rs,int index) throws SQLException {
        Timestamp decision = rs.getTimestamp("decided_at");
        return new ActionReview(rs.getObject("id",UUID.class),rs.getObject("incident_id",UUID.class),
                rs.getTimestamp("report_completed_at").toInstant(),rs.getString("category"),
                rs.getInt("position_no"),rs.getString("title"),rs.getString("description"),
                rs.getString("priority"),rs.getString("outcome"),rs.getString("risk"),
                rs.getString("state"),rs.getTimestamp("created_at").toInstant(),
                decision == null ? null : decision.toInstant(),rs.getObject("decided_by",UUID.class),
                rs.getString("reason"));
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Incident or approval not found");
    }

    @Transactional(readOnly=true)
    public List<ActionReview> list(UUID project, UUID incident, UUID user) {
        if (!Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 " + SCOPE + ")",
                Boolean.class,incident,project,user))) throw missing();
        return db.query("SELECT " + FIELDS + " FROM incident_action_reviews WHERE incident_id=? "
                + "AND EXISTS(SELECT 1 " + SCOPE + ") ORDER BY report_completed_at DESC,category,position_no",
                ApprovalService::read,incident,incident,project,user);
    }

    // This transaction records a human decision only. It has no execution capability.
    @Transactional
    public ActionReview decide(UUID project, UUID incident, UUID id, UUID user,
                               boolean approved, ReviewDecision input) {
        String reason = input == null || input.reason() == null ? "" : input.reason().strip();
        if (reason.isBlank() || reason.length()>500 || reason.indexOf(0)>=0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Provide a reason of 1 to 500 characters");

        // Lock the incident before the review, matching the incident trigger's lock order.
        var locked = db.query("SELECT i.id " + SCOPE + " FOR UPDATE OF i FOR SHARE OF p,u",
                (rs,n) -> rs.getObject(1, UUID.class),incident,project,user);
        if (locked.isEmpty()) throw missing();
        if (!Boolean.TRUE.equals(db.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM incident_action_reviews WHERE id=? AND incident_id=?)",
                Boolean.class,id,incident))) throw missing();

        var changed = db.query("""
            UPDATE incident_action_reviews r
            SET state=?,decided_at=clock_timestamp(),decided_by=?,reason=?
            WHERE r.id=? AND r.incident_id=? AND r.state='PENDING'
              AND EXISTS (
                SELECT 1 FROM incidents i WHERE i.id=r.incident_id
                AND i.status IN ('OPEN','ACKNOWLEDGED') AND i.recovered_at IS NULL
                AND i.investigation_status='COMPLETED'
                AND i.investigation_completed_at=r.report_completed_at
                AND (i.investigation_report::jsonb ->
                    (CASE r.category WHEN 'IMMEDIATE' THEN 'immediateActions' ELSE 'preventiveActions' END)
                    -> (r.position_no-1))=r.recommendation
              )
            RETURNING
            """ + FIELDS, ApprovalService::read,approved ? "APPROVED" : "REJECTED",user,reason,id,incident);
        if (changed.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "This recommendation is already decided or no longer current");
        return changed.get(0);
    }
}
