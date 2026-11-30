CREATE TABLE IF NOT EXISTS roles (
  code VARCHAR(16) PRIMARY KEY
);
CREATE TABLE IF NOT EXISTS users (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  role VARCHAR(16) NOT NULL,
  manager_id BIGINT,
  full_name VARCHAR(100) NOT NULL,
  email VARCHAR(254) NOT NULL UNIQUE,
  phone VARCHAR(32),
  password_hash VARCHAR(100) NOT NULL,
  active BOOLEAN NOT NULL DEFAULT TRUE,
  deleted_at TIMESTAMP(6),
  created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  FOREIGN KEY(role) REFERENCES roles(code),
  FOREIGN KEY(manager_id) REFERENCES users(id),
  INDEX(manager_id, role, active)
);
CREATE TABLE IF NOT EXISTS customers (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  full_name VARCHAR(100) NOT NULL,
  email VARCHAR(254), phone VARCHAR(32), address VARCHAR(1000), preferred_location VARCHAR(255),
  budget DECIMAL(16,2) CHECK(budget >= 0),
  property_preferences VARCHAR(1000), notes VARCHAR(1000),
  active BOOLEAN NOT NULL DEFAULT TRUE,
  deleted_at TIMESTAMP(6),
  created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  INDEX(full_name), INDEX(email), INDEX(phone)
);
CREATE TABLE IF NOT EXISTS lead_statuses (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  code VARCHAR(64) NOT NULL UNIQUE,
  name VARCHAR(100) NOT NULL UNIQUE,
  sort_order INT NOT NULL,
  active BOOLEAN NOT NULL DEFAULT TRUE
);
CREATE TABLE IF NOT EXISTS leads (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  customer_id BIGINT NOT NULL, status_id BIGINT NOT NULL, agent_id BIGINT,
  source VARCHAR(60) NOT NULL, property_interest VARCHAR(255), preferred_location VARCHAR(255),
  min_budget DECIMAL(16,2) CHECK(min_budget >= 0), max_budget DECIMAL(16,2) CHECK(max_budget >= 0),
  notes VARCHAR(1000), deleted_at TIMESTAMP(6),
  created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  CHECK(min_budget <= max_budget),
  FOREIGN KEY(customer_id) REFERENCES customers(id),
  FOREIGN KEY(status_id) REFERENCES lead_statuses(id),
  FOREIGN KEY(agent_id) REFERENCES users(id),
  INDEX(agent_id, deleted_at, created_at), INDEX(status_id, deleted_at, created_at), INDEX(source, created_at)
);
CREATE TABLE IF NOT EXISTS lead_assignments (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  lead_id BIGINT NOT NULL, previous_agent_id BIGINT, agent_id BIGINT NOT NULL, assigned_by BIGINT NOT NULL,
  created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  FOREIGN KEY(lead_id) REFERENCES leads(id), FOREIGN KEY(previous_agent_id) REFERENCES users(id),
  FOREIGN KEY(agent_id) REFERENCES users(id), FOREIGN KEY(assigned_by) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS properties (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(100) NOT NULL, type VARCHAR(50) NOT NULL, location VARCHAR(255) NOT NULL,
  address VARCHAR(1000), price DECIMAL(16,2) NOT NULL CHECK(price > 0), area DECIMAL(12,2) NOT NULL CHECK(area > 0),
  bhk INT CHECK(bhk >= 0), description VARCHAR(1000), availability VARCHAR(24) NOT NULL,
  active BOOLEAN NOT NULL DEFAULT TRUE, deleted_at TIMESTAMP(6),
  created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  INDEX(location, availability), INDEX(name)
);
CREATE TABLE IF NOT EXISTS lead_properties (
  lead_id BIGINT NOT NULL, property_id BIGINT NOT NULL,
  PRIMARY KEY(lead_id, property_id),
  FOREIGN KEY(lead_id) REFERENCES leads(id), FOREIGN KEY(property_id) REFERENCES properties(id)
);
CREATE TABLE IF NOT EXISTS follow_ups (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  lead_id BIGINT NOT NULL, agent_id BIGINT NOT NULL,
  scheduled_at TIMESTAMP(6) NOT NULL, type VARCHAR(30) NOT NULL, description VARCHAR(1000),
  priority VARCHAR(16) NOT NULL, status VARCHAR(20) NOT NULL DEFAULT 'Pending', completion_notes VARCHAR(1000),
  reminder_version INT NOT NULL DEFAULT 0,
  created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  FOREIGN KEY(lead_id) REFERENCES leads(id), FOREIGN KEY(agent_id) REFERENCES users(id),
  INDEX(agent_id, status, scheduled_at), INDEX(status, scheduled_at)
);
CREATE TABLE IF NOT EXISTS site_visits (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  lead_id BIGINT NOT NULL, property_id BIGINT NOT NULL, agent_id BIGINT NOT NULL,
  scheduled_at TIMESTAMP(6) NOT NULL, status VARCHAR(20) NOT NULL DEFAULT 'Scheduled',
  feedback VARCHAR(1000), notes VARCHAR(1000), reminder_version INT NOT NULL DEFAULT 0,
  created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  FOREIGN KEY(lead_id) REFERENCES leads(id), FOREIGN KEY(property_id) REFERENCES properties(id),
  FOREIGN KEY(agent_id) REFERENCES users(id),
  INDEX(agent_id, status, scheduled_at), INDEX(status, scheduled_at)
);
CREATE TABLE IF NOT EXISTS communication_logs (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  lead_id BIGINT, customer_id BIGINT NOT NULL, recorded_by BIGINT NOT NULL,
  type VARCHAR(32) NOT NULL, occurred_at TIMESTAMP(6) NOT NULL, description VARCHAR(1000) NOT NULL, outcome VARCHAR(1000),
  created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  FOREIGN KEY(lead_id) REFERENCES leads(id), FOREIGN KEY(customer_id) REFERENCES customers(id),
  FOREIGN KEY(recorded_by) REFERENCES users(id),
  INDEX(customer_id, occurred_at), INDEX(lead_id, occurred_at)
);
CREATE TABLE IF NOT EXISTS notifications (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL, event_key VARCHAR(150) UNIQUE,
  title VARCHAR(120) NOT NULL, description VARCHAR(500) NOT NULL, read_at TIMESTAMP(6),
  created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  FOREIGN KEY(user_id) REFERENCES users(id), INDEX(user_id, read_at, created_at)
);
CREATE TABLE IF NOT EXISTS activity_logs (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  lead_id BIGINT NOT NULL, actor_id BIGINT NOT NULL, description VARCHAR(500) NOT NULL,
  created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  FOREIGN KEY(lead_id) REFERENCES leads(id), FOREIGN KEY(actor_id) REFERENCES users(id),
  INDEX(lead_id, created_at)
);
CREATE TABLE IF NOT EXISTS audit_logs (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  actor_id BIGINT NOT NULL, action VARCHAR(60) NOT NULL, entity_type VARCHAR(40) NOT NULL,
  entity_id BIGINT NOT NULL, details VARCHAR(1000),
  created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  FOREIGN KEY(actor_id) REFERENCES users(id), INDEX(entity_type, entity_id), INDEX(created_at)
);
CREATE TABLE IF NOT EXISTS sessions (
  id CHAR(36) PRIMARY KEY,
  user_id BIGINT NOT NULL, expires_at TIMESTAMP(6) NOT NULL,
  FOREIGN KEY(user_id) REFERENCES users(id), INDEX(expires_at)
);
