package com.rootlens.backend.notification.service;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
@ConditionalOnProperty(name = {"app.email.enabled", "app.email.automatic"}, havingValue = "true")
public class IncidentEmailWorker {
    private static final Logger log = LoggerFactory.getLogger(IncidentEmailWorker.class);
    private final JdbcTemplate db;
    private final BrevoEmailService mail;
    private final JsonMapper json;
    private final String recipient;
    private final AtomicBoolean busy = new AtomicBoolean();
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(
            task -> new Thread(task, "incident-email"));

    public IncidentEmailWorker(JdbcTemplate db, BrevoEmailService mail, JsonMapper json,
                               @Value("${app.email.allowed-recipient}") String recipient) {
        this.db = db;
        this.mail = mail;
        this.json = json;
        this.recipient = recipient.strip();
        if (this.recipient.isBlank()) throw new IllegalStateException("Configure EMAIL_ALLOWED_RECIPIENT");
    }

    private record Job(long id, UUID incident, String event, int attempts, UUID claim) {}
    private record Details(String title, String service, String severity, String report) {}

    @Scheduled(fixedDelay = 5000, initialDelay = 5000)
    public void poll() {
        if (!busy.compareAndSet(false, true)) return;
        worker.execute(() -> {
            try {
                for (int i = 0; i < 10 && !worker.isShutdown(); i++) {
                    Job job = claim();
                    if (job == null) break;
                    process(job);
                }
            } catch (RuntimeException ex) {
                log.error("Email queue error: {}", ex.getClass().getSimpleName());
            } finally {
                busy.set(false);
            }
        });
    }

    @PreDestroy
    public void stop() {
        worker.shutdownNow();
    }

    // A single autocommitted statement leases one row. No DB lock during HTTP.
    private Job claim() {
        db.update("""
            UPDATE incident_email_outbox SET state='FAILED', claim_id=NULL
            WHERE state='SENDING' AND due_at <= now() AND attempts >= 3
            """);
        UUID token = UUID.randomUUID();
        List<Job> rows = db.query("""
            WITH candidate AS (
                SELECT id FROM incident_email_outbox
                WHERE state IN ('QUEUED','SENDING') AND due_at <= now() AND attempts < 3
                ORDER BY due_at,id LIMIT 1 FOR UPDATE SKIP LOCKED
            )
            UPDATE incident_email_outbox e
            SET state='SENDING', attempts=e.attempts+1, claim_id=?,
                due_at=now()+interval '2 minutes'
            FROM candidate c WHERE e.id=c.id
            RETURNING e.id,e.incident_id,e.event_type,e.attempts
            """, (rs,n) -> new Job(rs.getLong(1), rs.getObject(2,UUID.class),
                rs.getString(3),rs.getInt(4),token), token);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private void process(Job job) {
        List<Details> data = db.query("""
            SELECT i.title,i.service_name,i.severity,i.investigation_report
            FROM incident_email_outbox e JOIN incidents i ON i.id=e.incident_id
            JOIN projects p ON p.id=i.project_id AND p.owner_id=e.owner_id
            JOIN users u ON u.id=p.owner_id
            WHERE e.id=? AND e.claim_id=? AND u.enabled AND p.status='ACTIVE'
              AND lower(u.email)=lower(?) AND e.created_at >= now()-interval '24 hours'
              AND (e.event_type='DETECTED'
                OR (e.event_type='COMPLETED' AND i.investigation_status='COMPLETED')
                OR (e.event_type='FAILED' AND i.investigation_status='FAILED' AND i.next_retry_at IS NULL))
            """, (rs,n) -> new Details(rs.getString(1),rs.getString(2),rs.getString(3),rs.getString(4)),
                job.id(),job.claim(),recipient);
        if (data.isEmpty()) {
            db.update("UPDATE incident_email_outbox SET state='SKIPPED',claim_id=NULL WHERE id=? AND claim_id=?",
                    job.id(), job.claim());
            return;
        }
        String heading = switch (job.event()) {
            case "DETECTED" -> "New incident detected";
            case "COMPLETED" -> "Investigation completed";
            case "FAILED" -> "Investigation failed";
            default -> throw new IllegalStateException("Unexpected event");
        };
        String messageId;
        try {
            messageId = mail.sendEmail(recipient, "RootLens AI | " + heading,
                    render(job, data.get(0), heading)).messageId();
        } catch (RuntimeException ex) {
            db.update("""
                UPDATE incident_email_outbox SET claim_id=NULL,
                    state=CASE WHEN attempts>=3 THEN 'FAILED' ELSE 'QUEUED' END,
                    due_at=now()+interval '1 minute' * attempts
                WHERE id=? AND claim_id=?
                """, job.id(),job.claim());
            log.warn("Email row {} attempt {} failed: {}", job.id(),job.attempts(),ex.getClass().getSimpleName());
            return;
        }
        db.update("""
            UPDATE incident_email_outbox SET state='ACCEPTED',message_id=?,accepted_at=now(),claim_id=NULL
            WHERE id=? AND claim_id=?
            """,messageId,job.id(),job.claim());
    }

    private String render(Job job, Details d, String heading) {
        StringBuilder body = new StringBuilder("<h2>RootLens AI | ").append(heading)
                .append("</h2><p>").append(safe(d.severity())).append(" | ").append(safe(d.title()))
                .append("</p><p>Service: ").append(safe(d.service()))
                .append("<br>Incident: ").append(job.incident()).append("</p>");
        if ("COMPLETED".equals(job.event())) {
            var report = json.readTree(d.report());
            body.append("<h3>Summary</h3><p>").append(safe(report.path("summary").asString("")))
                    .append("</p><p>Confidence: ").append(safe(report.path("confidence").asString("")))
                    .append("</p>");
            var actions = report.path("immediateActions");
            if (actions.isArray() && actions.size()>0) {
                body.append("<h3>Suggested actions for human review</h3><ul>");
                for (int i=0; i<Math.min(3,actions.size()); i++) {
                    var action = actions.get(i);
                    body.append("<li>").append(safe(action.path("title").asString("")))
                            .append(" — ").append(safe(action.path("description").asString(""))).append("</li>");
                }
                body.append("</ul>");
            }
            body.append("<p>Review the evidence in RootLens before taking action.</p>");
        } else if ("FAILED".equals(job.event())) {
            body.append("<p>No automatic retry is scheduled. Review the incident in RootLens.</p>");
        }
        return body.toString();
    }

    private static String safe(String text) {
        if (text == null || text.isBlank()) return "Unavailable";
        if (text.codePointCount(0,text.length())>600) text=text.substring(0,text.offsetByCodePoints(0,600))+"…";
        return HtmlUtils.htmlEscape(text,"UTF-8");
    }
}
