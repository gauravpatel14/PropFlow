package com.realestate.crm;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
class Reminders {
    private final CrmDao dao;
    Reminders(CrmDao dao) { this.dao=dao; }

    @Scheduled(initialDelay=1000,fixedDelay=60000)
    void generate() {
        insert("follow_ups","follow-up-upcoming","Follow-up due soon","t.status='Pending' AND t.scheduled_at>=CURRENT_TIMESTAMP(6) AND t.scheduled_at<=CURRENT_TIMESTAMP(6)+INTERVAL 24 HOUR");
        insert("follow_ups","follow-up-overdue","Follow-up overdue","t.status='Pending' AND t.scheduled_at<CURRENT_TIMESTAMP(6)");
        insert("site_visits","visit-upcoming","Site visit due soon","t.status IN ('Scheduled','Rescheduled') AND t.scheduled_at>=CURRENT_TIMESTAMP(6) AND t.scheduled_at<=CURRENT_TIMESTAMP(6)+INTERVAL 24 HOUR");
    }

    private void insert(String table,String event,String title,String condition) {
        dao.execute("""
            INSERT INTO notifications(user_id,event_key,title,description)
            SELECT t.agent_id,CONCAT(?,':',t.id,':',t.agent_id,':',t.reminder_version),?,CONCAT('Lead #',t.lead_id)
            FROM %s t JOIN leads l ON l.id=t.lead_id JOIN customers c ON c.id=l.customer_id JOIN users u ON u.id=t.agent_id
            WHERE l.deleted_at IS NULL AND c.deleted_at IS NULL AND u.active AND u.deleted_at IS NULL AND %s
            ON DUPLICATE KEY UPDATE event_key=notifications.event_key
            """.formatted(table,condition),event,title);
    }

    void readAll(Staff user) {
        dao.execute("UPDATE notifications SET read_at=CURRENT_TIMESTAMP(6) WHERE user_id=? AND read_at IS NULL",user.id());
    }
}
