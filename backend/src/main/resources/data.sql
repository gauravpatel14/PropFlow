INSERT IGNORE INTO roles(code) VALUES ('ADMIN'), ('MANAGER'), ('AGENT');
INSERT IGNORE INTO lead_statuses(code,name,sort_order) VALUES
 ('NEW','New',10), ('CONTACTED','Contacted',20), ('QUALIFIED','Qualified',30),
 ('FOLLOW_UP','Follow-up',40), ('SITE_VISIT','Site Visit Scheduled',50),
 ('NEGOTIATION','Negotiation',60), ('CONVERTED','Converted',70), ('LOST','Lost',80);
