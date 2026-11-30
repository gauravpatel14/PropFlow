package com.realestate.crm;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
class ReadService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private final CrmDao dao;
    ReadService(CrmDao dao) { this.dao=dao; }

    Map<String,Object> list(String key,Staff user, Map<String,String> params) {
        var resource = dao.resource(key);
        var filter = dao.scoped(key,user);
        String search=params.getOrDefault("search","").strip();
        if (search.length()>255) throw ApiError.bad("Search is too long.");
        if (resource.search()!=null && !search.isEmpty()) filter=filter.and("LOCATE(?, "+resource.search()+")>0",search);
        if (key.equals("leads")) filter=leadFilters(filter,"r","r.created_at",params);
        if (key.equals("properties")) {
            if (params.containsKey("type")) filter=filter.and("r.type=?",params.get("type"));
            if (params.containsKey("availability")) filter=filter.and("r.availability=?",params.get("availability"));
        }
        int page;
        try { page=Integer.parseInt(params.getOrDefault("page","0")); }
        catch (NumberFormatException error) { throw ApiError.bad("Page is invalid."); }
        if (page<0 || page>1000000) throw ApiError.bad("Page is out of range.");
        return Map.of("total",dao.count(key,filter),"rows",dao.select(key,filter," ORDER BY "+resource.order()+" LIMIT 20 OFFSET ?",page*20));
    }

    Map<String,Object> one(String key,long id,Staff user) { return dao.one(key,id,user); }

    Map<String,Object> options(Staff user) {
        var response = new LinkedHashMap<String,Object>();
        response.put("leadStatuses",dao.rows("SELECT id,name FROM lead_statuses ORDER BY sort_order,id"));
        response.put("activeStatuses",dao.rows("SELECT id,name FROM lead_statuses WHERE active ORDER BY sort_order,id"));
        response.put("properties",dao.rows("SELECT id,name FROM properties WHERE active AND deleted_at IS NULL ORDER BY name,id"));
        var lead=dao.scoped("leads",user);
        response.put("leads",dao.rows("SELECT r.id,CONCAT(c.full_name,' · #',r.id) name FROM "+CrmDao.LEAD_FROM+" WHERE "+lead.sql()+" ORDER BY c.full_name,r.id",lead.args().toArray()));
        var agent=dao.agent(new CrmDao.Query("a.role='AGENT' AND a.deleted_at IS NULL",List.of()),"a.id",user);
        response.put("agents",dao.rows("SELECT a.id,a.full_name name FROM users a WHERE "+agent.sql()+" ORDER BY a.full_name,a.id",agent.args().toArray()));
        if (user.admin()) {
            response.put("assignmentAgents",dao.rows("SELECT id,full_name name FROM users WHERE role='AGENT' AND active AND deleted_at IS NULL ORDER BY full_name,id"));
            response.put("managers",dao.rows("SELECT id,full_name name FROM users WHERE role='MANAGER' AND active AND deleted_at IS NULL ORDER BY full_name,id"));
            response.put("customers",dao.rows("SELECT id,CONCAT(full_name,' · #',id) name FROM customers WHERE active AND deleted_at IS NULL ORDER BY full_name,id"));
        }
        response.put("unread",dao.count("SELECT COUNT(*) FROM notifications WHERE user_id=? AND read_at IS NULL",user.id()));
        return response;
    }

    List<Map<String,Object>> communications(String key,long id,Staff user) {
        dao.one(key,id,user);
        String target=key.equals("leads") ? "lead_id" : "customer_id";
        var scope=dao.agent(new CrmDao.Query("c."+target+"=?",List.of(id)),"c.recorded_by",user);
        return dao.rows("SELECT c.*,u.full_name recorded_by_name FROM communication_logs c JOIN users u ON u.id=c.recorded_by WHERE "+scope.sql()+" ORDER BY occurred_at,id",scope.args().toArray());
    }

    List<Map<String,Object>> activities(long id,Staff user) {
        dao.one("leads",id,user);
        return dao.rows("SELECT al.description,al.created_at FROM activity_logs al WHERE al.lead_id=? ORDER BY al.created_at DESC,al.id DESC",id);
    }

    List<Map<String,Object>> related(String key,long id,Staff user) {
        dao.one(key,id,user);
        var result=new ArrayList<Map<String,Object>>();
        boolean lead=key.equals("leads");
        if (!lead) result.add(section("Leads",dao.select("leads",dao.scoped("leads",user).and("r.customer_id=?",id)," ORDER BY r.id DESC")));
        result.add(section("Communications",communications(key,id,user)));
        for (String task : List.of("follow-ups","site-visits")) {
            var where=dao.scoped(task,user).and(lead ? "r.lead_id=?" : "l.customer_id=?",id);
            result.add(section(task.equals("follow-ups") ? "Follow-ups" : "Site visits",dao.select(task,where," ORDER BY r.scheduled_at DESC")));
        }
        var scoped=dao.scoped("leads",user).and(lead ? "r.id=?" : "r.customer_id=?",id);
        result.add(section("Properties",dao.rows("SELECT DISTINCT p.id,p.name FROM "+CrmDao.LEAD_FROM+
            " JOIN lead_properties lp ON lp.lead_id=r.id JOIN properties p ON p.id=lp.property_id WHERE "+scoped.sql()+" ORDER BY p.name,p.id",scoped.args().toArray())));
        if (lead) result.add(section("Activity history",activities(id,user)));
        return result;
    }

    private Map<String,Object> section(String title,List<Map<String,Object>> rows) { return Map.of("title",title,"rows",rows); }

    Map<String,Object> summary(Staff user) {
        var lead=dao.scoped("leads",user);
        var follow=dao.scoped("follow-ups",user);
        var visits=dao.scoped("site-visits",user);
        long all=dao.count("leads",lead), converted=dao.count("leads",lead.and("s.code='CONVERTED'"));
        var metrics=new ArrayList<Map<String,Object>>();
        metrics.add(metric(user.admin() ? "Total leads" : user.agent() ? "Assigned leads" : "Team leads",all));
        metrics.add(metric("Converted leads",converted));
        metrics.add(metric("Conversion rate",rate(converted,all)+"%"));
        metrics.add(metric("Pending follow-ups",dao.count("follow-ups",follow.and("r.status='Pending'"))));
        metrics.add(metric("Overdue follow-ups",dao.count("follow-ups",follow.and("r.status='Pending' AND r.scheduled_at<CURRENT_TIMESTAMP(6)"))));
        metrics.add(metric("Upcoming visits",dao.count("site-visits",visits.and("r.status IN ('Scheduled','Rescheduled') AND r.scheduled_at>=CURRENT_TIMESTAMP(6)"))));
        if (user.agent()) {
            var today=LocalDate.now(BUSINESS_ZONE);
            metrics.add(metric("Today's follow-ups",dao.count("follow-ups",follow.and("r.status='Pending' AND r.scheduled_at>=? AND r.scheduled_at<?",start(today),start(today.plusDays(1))))));
        }
        if (user.admin()) {
            long assigned=dao.count("leads",lead.and("r.agent_id IS NOT NULL"));
            metrics.add(metric("New leads",dao.count("leads",lead.and("s.code='NEW'"))));
            metrics.add(metric("Assigned leads",assigned));
            metrics.add(metric("Unassigned leads",all-assigned));
            metrics.add(metric("Active customers",dao.count("customers",dao.scoped("customers",user).and("r.active"))));
            metrics.add(metric("Active agents",dao.count("users",dao.scoped("users",user).and("r.role='AGENT' AND r.active"))));
            metrics.add(metric("Available properties",dao.count("properties",dao.scoped("properties",user).and("r.active AND r.availability='Available'"))));
        }
        var activity=dao.rows("SELECT c.full_name customer_name,al.description,al.created_at FROM "+CrmDao.LEAD_FROM+
            " JOIN activity_logs al ON al.lead_id=r.id WHERE "+lead.sql()+" ORDER BY al.created_at DESC,al.id DESC LIMIT 10",lead.args().toArray());
        return Map.of("metrics",metrics,"rows",activity,"columns","customerName,description,createdAt","chart",
            report("leads",user,Map.of()).get("rows"),"performance",user.agent() ? List.of() :
            report("agents",user,Map.of()).get("rows"));
    }

    private Map<String,Object> metric(String label,Object value) { return Map.of("label",label,"value",value); }

    Map<String,Object> report(String name,Staff user,Map<String,String> params) {
        var leads=leadFilters(dao.scoped("leads",user),"r","r.created_at",params);
        return switch (name) {
            case "leads" -> {
                var rows=dao.rows("SELECT 'Status' category,s.name label,COUNT(*) total FROM "+CrmDao.LEAD_FROM+
                    " WHERE "+leads.sql()+" GROUP BY s.id,s.name ORDER BY MIN(s.sort_order)",leads.args().toArray());
                rows.addAll(dao.rows("SELECT 'Source' category,r.source label,COUNT(*) total FROM "+CrmDao.LEAD_FROM+
                    " WHERE "+leads.sql()+" GROUP BY r.source ORDER BY r.source",leads.args().toArray()));
                yield reportRows("category,label,total",rows);
            }
            case "agents" -> reportRows("agentName,total,converted,conversionRate",dao.rows("""
                SELECT COALESCE(a.full_name,'Unassigned') agent_name,COUNT(*) total,
                SUM(s.code='CONVERTED') converted,ROUND(100*AVG(s.code='CONVERTED'),2) conversion_rate FROM
                """+CrmDao.LEAD_FROM+" WHERE "+leads.sql()+" GROUP BY a.id,a.full_name ORDER BY total DESC,a.id",leads.args().toArray()));
            case "conversions" -> {
                long total=dao.count("leads",leads), converted=dao.count("leads",leads.and("s.code='CONVERTED'"));
                yield reportRows("total,converted,conversionRate",List.of(Map.of("total",total,"converted",converted,"conversionRate",rate(converted,total))));
            }
            case "follow-ups","site-visits" -> {
                var where=leadFilters(dao.scoped(name,user),"l","r.scheduled_at",params,"r.agent_id");
                String status=name.equals("follow-ups") ? "CASE WHEN r.status='Pending' AND r.scheduled_at<CURRENT_TIMESTAMP(6) THEN 'Overdue' ELSE r.status END" : "r.status";
                yield reportRows("status,total",dao.rows("SELECT "+status+" status,COUNT(*) total FROM "+dao.resource(name).from()+
                    " WHERE "+where.sql()+" GROUP BY 1 ORDER BY 1",where.args().toArray()));
            }
            case "properties" -> {
                var where=dates(dao.scoped("properties",user),"r.created_at",params).and("r.active");
                if (List.of("source","statusId","agentId").stream().anyMatch(params::containsKey)) {
                    var association=leadFilters(dao.scoped("leads",user),"r","r.created_at",params).and("lp.property_id=p.id");
                    where=new CrmDao.Query(where.sql().replace("r.","p.")+" AND EXISTS (SELECT 1 FROM "+CrmDao.LEAD_FROM+
                        " JOIN lead_properties lp ON lp.lead_id=r.id WHERE "+association.sql()+")",
                        concat(where.args(),association.args()));
                } else where=new CrmDao.Query(where.sql().replace("r.","p."),where.args());
                yield reportRows("availability,total",dao.rows("SELECT p.availability,COUNT(*) total FROM properties p WHERE "+where.sql()+
                    " GROUP BY p.availability ORDER BY p.availability",where.args().toArray()));
            }
            default -> throw ApiError.missing();
        };
    }

    private List<Object> concat(List<Object> first,List<Object> second) {
        var out=new ArrayList<>(first);
        out.addAll(second);
        return out;
    }

    private long rate(long converted,long total) { return total==0 ? 0 : Math.round(100.0*converted/total); }

    private Map<String,Object> reportRows(String columns,List<Map<String,Object>> rows) {
        return Map.of("columns",columns,"rows",rows);
    }

    private CrmDao.Query leadFilters(CrmDao.Query where,String alias,String dateField,Map<String,String> params) {
        return leadFilters(where,alias,dateField,params,alias+".agent_id");
    }

    private CrmDao.Query leadFilters(CrmDao.Query where,String alias,String dateField,Map<String,String> params,String agentField) {
        if (params.containsKey("source")) where=where.and(alias+".source=?",params.get("source"));
        if (params.containsKey("statusId")) where=where.and(alias+".status_id=?",positiveId(params.get("statusId")));
        if (params.containsKey("agentId")) where=where.and(agentField+"=?",positiveId(params.get("agentId")));
        return dates(where,dateField,params);
    }

    private long positiveId(String text) {
        try {
            long id=Long.parseLong(text);
            if (id>0) return id;
        } catch (NumberFormatException ignored) {}
        throw ApiError.bad("Filter ID is invalid.");
    }

    private CrmDao.Query dates(CrmDao.Query where,String column,Map<String,String> params) {
        try {
            var from=params.containsKey("from") ? LocalDate.parse(params.get("from")) : null;
            var to=params.containsKey("to") ? LocalDate.parse(params.get("to")) : null;
            if (from!=null && to!=null && from.isAfter(to)) throw ApiError.bad("The start date must be on or before the end date.");
            if (from!=null) where=where.and(column+">=?",start(from));
            if (to!=null) where=where.and(column+"<?",start(to.plusDays(1)));
            return where;
        } catch (DateTimeParseException error) { throw ApiError.bad("Date filters must use YYYY-MM-DD."); }
    }

    private Timestamp start(LocalDate date) { return Timestamp.from(date.atStartOfDay(BUSINESS_ZONE).toInstant()); }
}
