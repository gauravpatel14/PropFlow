package com.realestate.crm;

import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

@Repository
class CrmDao {
    record Resource(String table, String select, String from, String active, String search, String order) {}
    record Query(String sql, List<Object> args) {
        Query and(String condition, Object... values) {
            var combined = new ArrayList<>(args);
            java.util.Collections.addAll(combined,values);
            return new Query(sql+" AND ("+condition+")",combined);
        }
    }

    static final String LEAD_FROM = "leads r JOIN customers c ON c.id=r.customer_id JOIN lead_statuses s ON s.id=r.status_id LEFT JOIN users a ON a.id=r.agent_id";
    static final String TASK_FROM = " r JOIN leads l ON l.id=r.lead_id JOIN customers c ON c.id=l.customer_id";
    static final String LEAD_ACTIVE = "r.deleted_at IS NULL AND c.deleted_at IS NULL";
    static final String TASK_ACTIVE = "l.deleted_at IS NULL AND c.deleted_at IS NULL";
    private static final Map<String,Resource> RESOURCES = Map.of(
        "leads",new Resource("leads","r.*,c.full_name customer_name,c.email,c.phone,s.name status,a.full_name agent_name",LEAD_FROM,LEAD_ACTIVE,"CONCAT_WS(' ',c.full_name,c.email,c.phone,r.preferred_location,r.property_interest,r.source)","r.created_at DESC,r.id DESC"),
        "customers",new Resource("customers","r.*","customers r","r.deleted_at IS NULL","CONCAT_WS(' ',r.full_name,r.email,r.phone,r.preferred_location)","r.id DESC"),
        "properties",new Resource("properties","r.*","properties r","r.deleted_at IS NULL","CONCAT_WS(' ',r.name,r.location,r.type,r.availability)","r.id DESC"),
        "follow-ups",new Resource("follow_ups","r.id,r.lead_id,r.agent_id,r.scheduled_at,r.type,r.description,r.priority,r.completion_notes,r.created_at,r.updated_at,c.full_name customer_name,CASE WHEN r.status='Pending' AND r.scheduled_at<CURRENT_TIMESTAMP(6) THEN 'Overdue' ELSE r.status END status","follow_ups"+TASK_FROM,TASK_ACTIVE,"CONCAT_WS(' ',c.full_name,r.type,r.description,r.status,CASE WHEN r.status='Pending' AND r.scheduled_at<CURRENT_TIMESTAMP(6) THEN 'Overdue' END)","r.scheduled_at,r.id"),
        "site-visits",new Resource("site_visits","r.*,c.full_name customer_name,p.name property_name","site_visits"+TASK_FROM+" JOIN properties p ON p.id=r.property_id",TASK_ACTIVE,"CONCAT_WS(' ',c.full_name,p.name,r.status)","r.scheduled_at,r.id"),
        "users",new Resource("users","r.id,r.role,r.manager_id,r.full_name,r.email,r.phone,r.active,r.created_at,r.updated_at,m.full_name manager_name","users r LEFT JOIN users m ON m.id=r.manager_id","r.deleted_at IS NULL","CONCAT_WS(' ',r.full_name,r.email,r.role,m.full_name)","r.id DESC"),
        "lead-statuses",new Resource("lead_statuses","r.*","lead_statuses r","1=1","r.name","r.sort_order,r.id"),
        "notifications",new Resource("notifications","r.id,r.title,r.description,r.read_at,r.created_at","notifications r","1=1",null,"r.created_at DESC,r.id DESC"),
        "audit-logs",new Resource("audit_logs","r.*,u.full_name actor_name","audit_logs r JOIN users u ON u.id=r.actor_id","1=1","CONCAT_WS(' ',u.full_name,r.action,r.entity_type,r.details)","r.created_at DESC,r.id DESC")
    );
    private final JdbcTemplate db;
    CrmDao(JdbcTemplate db) { this.db = db; }

    int execute(String sql,Object... args) { return db.update(sql,args); }
    <T> T scalar(String sql,Class<T> type,Object... args) { return db.queryForObject(sql,type,args); }

    Resource resource(String key) {
        Resource resource = RESOURCES.get(key);
        if (resource == null) throw ApiError.missing();
        return resource;
    }

    Query scoped(String key, Staff user) {
        var resource = resource(key);
        var query = new Query(resource.active(),List.of());
        return switch (key) {
            case "users","audit-logs" -> { user.requireAdmin(); yield query; }
            case "leads","follow-ups","site-visits" -> agent(query,"r.agent_id",user);
            case "customers" -> user.admin() ? query : query.and("EXISTS (SELECT 1 FROM leads l WHERE l.customer_id=r.id AND l.deleted_at IS NULL AND "+agentPredicate("l.agent_id",user)+")",user.id());
            case "notifications" -> query.and("r.user_id=?",user.id());
            default -> query;
        };
    }

    Query agent(Query query,String column, Staff user) {
        return user.admin() ? query : query.and(agentPredicate(column,user),user.id());
    }

    String agentPredicate(String column, Staff user) {
        return user.agent() ? column+"=?" :
            column+" IN (SELECT team.id FROM users team WHERE team.manager_id=? AND team.role='AGENT' AND team.deleted_at IS NULL)";
    }

    List<Map<String,Object>> select(String key, Query query, String suffix, Object... extra) {
        var resource = resource(key);
        var args = new ArrayList<>(query.args());
        java.util.Collections.addAll(args,extra);
        return rows("SELECT "+resource.select()+" FROM "+resource.from()+" WHERE "+query.sql()+suffix,args.toArray());
    }

    Map<String,Object> one(String key, long id, Staff user) {
        return select(key,scoped(key,user).and("r.id=?",id),"").stream().findFirst().orElseThrow(ApiError::missing);
    }

    long count(String key, Query query) { return count("SELECT COUNT(*) FROM "+resource(key).from()+" WHERE "+query.sql(),query.args().toArray()); }
    long count(String sql,Object... args) { return db.queryForObject(sql,Long.class,args); }

    List<Map<String,Object>> rows(String sql,Object... args) {
        return db.query(sql,(rs,index) -> {
            var result = new LinkedHashMap<String,Object>();
            var meta = rs.getMetaData();
            for (int i=1;i<=meta.getColumnCount();i++) {
                String column = meta.getColumnLabel(i);
                if (Set.of("deleted_at","reminder_version","event_key").contains(column)) continue;
                Object value = rs.getObject(i);
                if (value instanceof Timestamp timestamp) value = timestamp.toInstant().toString();
                result.put(camel(column),value);
            }
            return result;
        },args);
    }

    static String camel(String column) {
        var parts = column.toLowerCase(Locale.ROOT).split("_");
        var key = new StringBuilder(parts[0]);
        for (int i=1;i<parts.length;i++) key.append(Character.toUpperCase(parts[i].charAt(0))).append(parts[i].substring(1));
        return key.toString();
    }

    long insert(String table, Map<String,Object> values) {
        var holder = new GeneratedKeyHolder();
        String sql = "INSERT INTO "+table+"("+String.join(",",values.keySet())+") VALUES ("+
            String.join(",",java.util.Collections.nCopies(values.size(),"?"))+")";
        db.update(connection -> {
            var statement = connection.prepareStatement(sql,Statement.RETURN_GENERATED_KEYS);
            int i=1;
            for (Object value: values.values()) statement.setObject(i++,value);
            return statement;
        },holder);
        return holder.getKey().longValue();
    }

    void update(String table, long id, Map<String,Object> values) {
        var columns = new LinkedHashSet<>(values.keySet());
        var args = new ArrayList<>(values.values());
        args.add(id);
        db.update("UPDATE "+table+" SET "+String.join("=?,",columns)+"=? WHERE id=?",args.toArray());
    }

    void lock(String table, long id) {
        if (rows("SELECT id FROM "+table+" WHERE id=? FOR UPDATE",id).isEmpty()) throw ApiError.missing();
    }

    void audit(Staff user,String action,String entity,long id,String details) {
        db.update("INSERT INTO audit_logs(actor_id,action,entity_type,entity_id,details) VALUES (?,?,?,?,?)",user.id(),action,entity,id,details);
    }

    void activity(Staff user,long lead,String description) {
        db.update("INSERT INTO activity_logs(lead_id,actor_id,description) VALUES (?,?,?)",lead,user.id(),description);
    }

    void notify(long user,String title,String description) {
        db.update("INSERT INTO notifications(user_id,title,description) VALUES (?,?,?)",user,title,description);
    }
}
