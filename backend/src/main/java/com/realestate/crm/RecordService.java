package com.realestate.crm;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(isolation=Isolation.READ_COMMITTED)
class RecordService {
    static final Set<String> SOURCES = Set.of("Website enquiry","Phone call","Walk-in","Referral","Social media","Property portal","Other");
    static final Set<String> AVAILABILITY = Set.of("Available","Reserved","Sold","Unavailable");
    static final Set<String> FOLLOW_STATES = Set.of("Pending","Completed","Cancelled");
    static final Set<String> VISIT_STATES = Set.of("Scheduled","Completed","Cancelled","Rescheduled");
    private final CrmDao dao;
    private final AuthService auth;

    RecordService(CrmDao dao, AuthService auth) { this.dao=dao; this.auth=auth; }

    Map<String,Object> create(String key, Staff user, Input input) {
        switch (key) {
            case "users","lead-statuses","customers","leads","properties" -> user.requireAdmin();
            case "follow-ups","site-visits" -> user.requireWriter();
            default -> throw ApiError.missing();
        }
        var values = values(key,user,input,null);
        long id = dao.insert(dao.resource(key).table(),values);
        dao.audit(user,"CREATE",key,id,null);
        if (key.equals("leads")) dao.activity(user,id,"Lead created");
        if (key.equals("follow-ups") || key.equals("site-visits")) dao.activity(user,((Number)values.get("lead_id")).longValue(),key.equals("site-visits") ? "Site visit scheduled" : "Follow-up scheduled");
        return dao.one(key,id,user);
    }

    Map<String,Object> update(String key,long id,Staff user,Input input) {
        switch (key) {
            case "users","lead-statuses","properties" -> user.requireAdmin();
            case "leads","customers","follow-ups","site-visits" -> user.requireWriter();
            default -> throw ApiError.missing();
        }
        var existing = lockedRecord(key,id,user);
        if (key.equals("users") && user.id()==id && !"ADMIN".equals(input.values().get("role"))) throw ApiError.conflict("You cannot change your own administrator role.");
        var values = values(key,user,input,existing);
        if (key.equals("users")) {
            String nextRole = (String)values.get("role");
            if (!nextRole.equals(existing.get("role"))) {
                if (dao.count("SELECT COUNT(*) FROM leads WHERE agent_id=? AND deleted_at IS NULL",id)>0 ||
                    dao.count("SELECT COUNT(*) FROM users WHERE manager_id=? AND deleted_at IS NULL",id)>0)
                    throw ApiError.conflict("Reassign active leads and team members before changing this role.");
                dao.audit(user,"ROLE_CHANGE",key,id,existing.get("role")+" → "+nextRole);
            }
            if (values.containsKey("password_hash") || !nextRole.equals(existing.get("role"))) dao.execute("DELETE FROM sessions WHERE user_id=?",id);
        }
        dao.update(dao.resource(key).table(),id,values);
        dao.audit(user,"UPDATE",key,id,null);
        if (key.equals("leads")) dao.activity(user,id,"Lead details updated");
        return dao.one(key,id,user);
    }

    void delete(String key,long id,Staff user) {
        user.requireAdmin();
        if (!Set.of("users","leads","customers","properties").contains(key)) throw ApiError.missing();
        lockedRecord(key,id,user);
        if (key.equals("users") && user.id()==id) throw ApiError.conflict("You cannot delete your own account.");
        if (key.equals("customers") && dao.count("SELECT COUNT(*) FROM leads WHERE customer_id=? AND deleted_at IS NULL",id)>0)
            throw ApiError.conflict("Remove active leads before deleting this customer.");
        var values = new LinkedHashMap<String,Object>();
        values.put("deleted_at",Timestamp.from(Instant.now()));
        if (!key.equals("leads")) values.put("active",false);
        dao.update(dao.resource(key).table(),id,values);
        if (key.equals("users")) dao.execute("DELETE FROM sessions WHERE user_id=?",id);
        if (key.equals("leads")) dao.activity(user,id,"Lead removed from active records");
        dao.audit(user,"SOFT_DELETE",key,id,null);
    }

    void patch(String key,long id,String action,Staff user,Input input) {
        if (key.equals("notifications") && action.equals("read")) {
            dao.one(key,id,user);
            dao.execute("UPDATE notifications SET read_at=COALESCE(read_at,CURRENT_TIMESTAMP(6)) WHERE id=? AND user_id=?",id,user.id());
            return;
        }
        if (key.equals("leads") && action.equals("assign")) {
            user.requireAdmin();
            assign(id,user,input.id("agentId",true));
            return;
        }
        if (Set.of("users","lead-statuses","properties").contains(key)) user.requireAdmin();
        else user.requireWriter();
        var row = lockedRecord(key,id,user);
        Map<String,Object> values;
        String detail;
        if (key.equals("leads") && action.equals("status")) {
            long status = input.id("statusId",true);
            var name = statusName(status);
            if (status==((Number)row.get("statusId")).longValue()) return;
            values=Map.of("status_id",status);
            detail=row.get("status")+" → "+name;
            dao.activity(user,id,"Lead status changed to "+name);
            if (row.get("agentId") instanceof Number agent && user.id()!=agent.longValue())
                dao.notify(agent.longValue(),"Lead status changed","Lead #"+id+" moved to "+name+".");
        } else if (key.equals("users") && action.equals("status") || key.equals("lead-statuses") && action.equals("active")) {
            boolean active = input.flag("active");
            if (!active && (key.equals("users") && user.id()==id || key.equals("lead-statuses") && "NEW".equals(row.get("code"))))
                throw ApiError.conflict("The current administrator and the New lead status must remain active.");
            values=Map.of("active",active);
            detail=active ? "Activated" : "Deactivated";
            if (!active && key.equals("users")) dao.execute("DELETE FROM sessions WHERE user_id=?",id);
        } else if (key.equals("properties") && action.equals("status")) {
            detail=input.choice("availability",AVAILABILITY);
            values=Map.of("availability",detail);
        } else if (Set.of("follow-ups","site-visits").contains(key) && action.equals("status")) {
            boolean followUp = key.equals("follow-ups");
            detail=input.choice("status",followUp ? FOLLOW_STATES : VISIT_STATES);
            var update = new LinkedHashMap<String,Object>();
            update.put("status",detail);
            update.put(followUp ? "completion_notes" : "feedback",input.text(followUp ? "completionNotes" : "feedback",1000,false));
            if (Set.of("Pending","Scheduled","Rescheduled").contains(detail) && !Set.of("Pending","Overdue","Scheduled","Rescheduled").contains(row.get("status"))) {
                throw ApiError.conflict("Edit the schedule to reopen a completed or cancelled activity.");
            }
            values=update;
            dao.activity(user,((Number)row.get("leadId")).longValue(),(followUp ? "Follow-up" : "Site visit")+" marked "+detail);
        } else throw ApiError.missing();
        dao.update(dao.resource(key).table(),id,values);
        dao.audit(user,action.toUpperCase(java.util.Locale.ROOT),key,id,detail);
    }

    private void assign(long id,Staff user,long agent) {
        var lead = lockedRecord("leads",id,user);
        requireAccount(agent,"AGENT");
        Object previous = lead.get("agentId");
        if (previous instanceof Number number && number.longValue()==agent) return;
        dao.execute("UPDATE leads SET agent_id=? WHERE id=?",agent,id);
        dao.execute("INSERT INTO lead_assignments(lead_id,previous_agent_id,agent_id,assigned_by) VALUES (?,?,?,?)",id,previous,agent,user.id());
        dao.execute("UPDATE follow_ups SET agent_id=?,reminder_version=reminder_version+1 WHERE lead_id=? AND status='Pending'",agent,id);
        dao.execute("UPDATE site_visits SET agent_id=?,reminder_version=reminder_version+1 WHERE lead_id=? AND status IN ('Scheduled','Rescheduled')",agent,id);
        dao.execute("DELETE FROM notifications WHERE user_id=? AND read_at IS NULL AND description=? AND title IN ('Follow-up due soon','Follow-up overdue','Site visit due soon')",previous,"Lead #"+id);
        String action = previous==null ? "Lead assigned" : "Lead reassigned";
        dao.notify(agent,action,"Lead #"+id+" is assigned to you.");
        if (previous instanceof Number number) dao.notify(number.longValue(),action,"Lead #"+id+" was assigned to another agent.");
        dao.activity(user,id,action);
        dao.audit(user,"ASSIGN","leads",id,"Agent "+previous+" → "+agent);
    }

    void communicate(String key,long id,Staff user,Input input) {
        user.requireWriter();
        if (!Set.of("leads","customers").contains(key)) throw ApiError.missing();
        var row = lockedRecord(key,id,user);
        boolean lead=key.equals("leads");
        var occurred = input.date("occurredAt");
        if (occurred.toInstant().isAfter(Instant.now())) throw ApiError.bad("Communication time cannot be in the future.");
        dao.execute("INSERT INTO communication_logs(lead_id,customer_id,recorded_by,type,occurred_at,description,outcome) VALUES (?,?,?,?,?,?,?)",
            lead ? id : null,lead ? row.get("customerId") : id,user.id(),
            input.choice("type",Set.of("Phone call","Email","WhatsApp message","Meeting","General note")),
            occurred,input.text("description",1000,true),input.text("outcome",1000,false));
        if (lead) dao.activity(user,id,"Communication recorded");
    }

    void linkProperty(long lead,long property,Staff user) {
        user.requireWriter();
        lockedRecord("leads",lead,user);
        requireProperty(property);
        int added = dao.execute("INSERT IGNORE INTO lead_properties(lead_id,property_id) VALUES (?,?)",lead,property);
        if (added>0) dao.activity(user,lead,"Property #"+property+" linked");
    }

    private Map<String,Object> lockedRecord(String key,long id,Staff user) {
        var row = dao.one(key,id,user);
        if (key.equals("follow-ups") || key.equals("site-visits")) dao.lock("leads",((Number)row.get("leadId")).longValue());
        dao.lock(dao.resource(key).table(),id);
        return dao.one(key,id,user);
    }

    private Map<String,Object> values(String key,Staff user,Input input,Map<String,Object> existing) {
        var data = new LinkedHashMap<String,Object>();
        boolean create = existing==null;
        switch (key) {
            case "users" -> {
                data.put("role",input.choice("role",Set.of("ADMIN","MANAGER","AGENT")));
                Long manager = input.id("managerId",false);
                if (manager!=null) {
                    if (!"AGENT".equals(data.get("role"))) throw ApiError.bad("Only an agent can have a sales manager.");
                    requireAccount(manager,"MANAGER");
                }
                data.put("manager_id",manager);
                data.put("full_name",input.name("fullName"));
                data.put("email",input.email(true));
                data.put("phone",input.phone());
                String password = input.password(create);
                if (password!=null) data.put("password_hash",auth.hash(password));
            }
            case "lead-statuses" -> {
                if (create) data.put("code","CUSTOM_"+UUID.randomUUID());
                data.put("name",input.name("name"));
                data.put("sort_order",input.integer("sortOrder",true));
            }
            case "customers" -> {
                data.put("full_name",input.name("fullName"));
                data.put("email",input.email(false));
                data.put("phone",input.phone());
                data.put("address",input.text("address",1000,false));
                data.put("preferred_location",input.text("preferredLocation",255,false));
                data.put("budget",input.amount("budget",false,false,14));
                data.put("property_preferences",input.text("propertyPreferences",1000,false));
                data.put("notes",input.text("notes",1000,false));
            }
            case "leads" -> {
                if (create) {
                    long customer = input.id("customerId",true);
                    if (!Boolean.TRUE.equals(lockedRecord("customers",customer,user).get("active"))) throw ApiError.bad("Select an active customer.");
                    data.put("customer_id",customer);
                    data.put("status_id",dao.scalar("SELECT id FROM lead_statuses WHERE code='NEW'",Long.class));
                }
                data.put("source",input.choice("source",SOURCES));
                data.put("property_interest",input.text("propertyInterest",255,false));
                data.put("preferred_location",input.text("preferredLocation",255,false));
                var min = input.amount("minBudget",false,false,14);
                var max = input.amount("maxBudget",false,false,14);
                if (min!=null && max!=null && min.compareTo(max)>0) throw ApiError.bad("Minimum budget must not exceed maximum budget.");
                data.put("min_budget",min);
                data.put("max_budget",max);
                data.put("notes",input.text("notes",1000,false));
            }
            case "properties" -> {
                data.put("name",input.name("name"));
                data.put("type",input.choice("type",Set.of("Apartment","Villa","Independent house","Commercial property","Land or plot")));
                data.put("location",input.text("location",255,true));
                data.put("address",input.text("address",1000,false));
                data.put("price",input.amount("price",true,true,14));
                data.put("area",input.amount("area",true,true,10));
                data.put("bhk",input.integer("bhk",false));
                data.put("description",input.text("description",1000,false));
                data.put("availability",input.choice("availability",AVAILABILITY));
            }
            case "follow-ups","site-visits" -> {
                boolean followUp = key.equals("follow-ups");
                long lead = input.id("leadId",true);
                if (!create && ((Number)existing.get("leadId")).longValue()!=lead)
                    throw ApiError.bad("The lead on a scheduled activity cannot be changed.");
                var leadRecord = create ? lockedRecord("leads",lead,user) : null;
                if (create) {
                    if (!(leadRecord.get("agentId") instanceof Number agent)) throw ApiError.bad("Assign the lead before scheduling.");
                    requireAccount(agent.longValue(),"AGENT");
                    data.put("agent_id",agent.longValue());
                    data.put("lead_id",lead);
                }
                var date = input.date("scheduledAt");
                boolean reschedule = !create && !date.toInstant().equals(Instant.parse((String)existing.get("scheduledAt")));
                if ((create || reschedule) && !date.toInstant().isAfter(Instant.now())) throw ApiError.bad("Choose a future date and time.");
                if (reschedule) {
                    var current = dao.one("leads",lead,user);
                    if (!(current.get("agentId") instanceof Number agent)) throw ApiError.bad("Assign the lead before rescheduling.");
                    requireAccount(agent.longValue(),"AGENT");
                    data.put("agent_id",agent.longValue());
                }
                data.put("scheduled_at",date);
                if (followUp) {
                    data.put("type",input.choice("type",Set.of("Phone call","Meeting","WhatsApp","Email","Other")));
                    data.put("description",input.text("description",1000,false));
                    data.put("priority",input.choice("priority",Set.of("Low","Normal","High")));
                } else {
                    long property = input.id("propertyId",true);
                    if (create || reschedule || ((Number)existing.get("propertyId")).longValue()!=property) requireProperty(property);
                    data.put("property_id",property);
                    data.put("notes",input.text("notes",1000,false));
                }
                if (reschedule) {
                    data.put("status",followUp ? "Pending" : "Rescheduled");
                    int reminderVersion = dao.scalar("SELECT reminder_version FROM "+dao.resource(key).table()+" WHERE id=?",Integer.class,existing.get("id"));
                    data.put("reminder_version",reminderVersion+1);
                    dao.activity(user,lead,followUp ? "Follow-up rescheduled" : "Site visit rescheduled");
                }
            }
            default -> throw ApiError.missing();
        }
        return data;
    }

    private void requireAccount(long id,String role) {
        if (dao.rows("SELECT id FROM users WHERE id=? AND active AND deleted_at IS NULL AND role=? FOR UPDATE",id,role).isEmpty())
            throw ApiError.bad("Select an active "+(role.equals("AGENT") ? "sales agent." : "sales manager."));
    }

    private void requireProperty(long id) {
        if (dao.rows("SELECT id FROM properties WHERE id=? AND active AND deleted_at IS NULL FOR UPDATE",id).isEmpty())
            throw ApiError.bad("Select an active property.");
    }

    private Object statusName(long id) {
        return dao.rows("SELECT name FROM lead_statuses WHERE id=? AND active FOR UPDATE",id)
            .stream().findFirst().orElseThrow(() -> ApiError.bad("Select an active lead status.")).get("name");
    }
}
