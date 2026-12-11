-- As administrator, create database campus_meals CHARACTER SET utf8mb4 and grant
-- its own application account access to that database. Select it before running this file.
CREATE TABLE IF NOT EXISTS users (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  student_no VARCHAR(32) NOT NULL UNIQUE,
  password_hash VARCHAR(100) NOT NULL,
  profile_json JSON NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS login_sessions (
  id CHAR(36) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  expires_at DATETIME(3) NOT NULL,
  CONSTRAINT session_user FOREIGN KEY (user_id) REFERENCES users(id),
  INDEX session_expiry (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS stores (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  owner_id BIGINT NOT NULL,
  name VARCHAR(80) NOT NULL,
  mode VARCHAR(12) NOT NULL,
  source VARCHAR(12) NOT NULL,
  address VARCHAR(200) NOT NULL,
  walk_minutes INT NULL,
  delivery_minutes INT NULL,
  delivery_cents INT NULL,
  minimum_cents INT NULL,
  budget_min_cents INT NULL,
  budget_max_cents INT NULL,
  tags VARCHAR(300) NOT NULL DEFAULT '',
  exclusions VARCHAR(300) NOT NULL DEFAULT '',
  is_open BOOLEAN NOT NULL DEFAULT TRUE,
  platform VARCHAR(40) NULL,
  rating DECIMAL(2,1) NULL,
  monthly_sales INT NULL,
  updated_at DATETIME(3) NOT NULL,
  deleted_at DATETIME(3) NULL,
  CONSTRAINT store_owner FOREIGN KEY (owner_id) REFERENCES users(id),
  INDEX store_owner_mode (owner_id, mode, deleted_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS dishes (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  store_id BIGINT NOT NULL,
  name VARCHAR(80) NOT NULL,
  kind VARCHAR(16) NOT NULL,
  price_cents INT NOT NULL,
  standard_grams INT NULL,
  kcal DECIMAL(8,2) NULL,
  protein DECIMAL(8,2) NULL,
  carbs DECIMAL(8,2) NULL,
  fat DECIMAL(8,2) NULL,
  fiber DECIMAL(8,2) NULL,
  ingredients VARCHAR(300) NOT NULL DEFAULT '',
  tags VARCHAR(300) NOT NULL DEFAULT '',
  available BOOLEAN NOT NULL DEFAULT TRUE,
  CONSTRAINT dish_store FOREIGN KEY (store_id) REFERENCES stores(id),
  INDEX dish_store_id (store_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS meals (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  request_id CHAR(36) NOT NULL,
  eaten_at DATETIME(3) NOT NULL,
  meal_type VARCHAR(12) NOT NULL,
  mode VARCHAR(12) NOT NULL,
  store_id BIGINT NOT NULL,
  store_name VARCHAR(80) NOT NULL,
  store_source VARCHAR(12) NOT NULL,
  dish_id BIGINT NOT NULL,
  dish_name VARCHAR(80) NOT NULL,
  food_cents INT NOT NULL,
  delivery_cents INT NOT NULL,
  grams INT NOT NULL,
  kcal DECIMAL(8,2) NOT NULL,
  protein DECIMAL(8,2) NULL,
  carbs DECIMAL(8,2) NULL,
  fat DECIMAL(8,2) NULL,
  fiber DECIMAL(8,2) NULL,
  estimate_method VARCHAR(20) NOT NULL,
  photo MEDIUMBLOB NOT NULL,
  photo_type VARCHAR(30) NOT NULL,
  CONSTRAINT meal_user FOREIGN KEY (user_id) REFERENCES users(id),
  CONSTRAINT meal_store FOREIGN KEY (store_id) REFERENCES stores(id),
  CONSTRAINT meal_dish FOREIGN KEY (dish_id) REFERENCES dishes(id),
  UNIQUE KEY meal_client_request (user_id, request_id),
  INDEX meal_history (user_id, eaten_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Separate from menu meals so old Android clients can continue to read them.
CREATE TABLE IF NOT EXISTS food_diary (
  user_id BIGINT NOT NULL,
  entry_id CHAR(36) CHARACTER SET ascii NOT NULL,
  revision BIGINT NOT NULL,
  eaten_at_ms BIGINT NOT NULL,
  payload JSON NOT NULL,
  PRIMARY KEY (user_id, entry_id),
  INDEX diary_period (user_id, eaten_at_ms, entry_id),
  CONSTRAINT diary_owner FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS registration_invites (
  code_hash CHAR(64) CHARACTER SET ascii PRIMARY KEY,
  expires_at DATETIME(3) NOT NULL,
  used_at DATETIME(3) NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS menu_imports (
  store_id BIGINT NOT NULL,
  request_id CHAR(36) CHARACTER SET ascii NOT NULL,
  digest CHAR(64) CHARACTER SET ascii NOT NULL,
  confirmed_menu JSON NOT NULL,
  PRIMARY KEY (store_id,request_id),
  FOREIGN KEY (store_id) REFERENCES stores(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS dish_menu_sources (
  dish_id BIGINT NOT NULL PRIMARY KEY,
  spec VARCHAR(60) NOT NULL,
  origin VARCHAR(20) NOT NULL,
  observed_on DATE NOT NULL,
  FOREIGN KEY (dish_id) REFERENCES dishes(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS companion_memories (
  user_id BIGINT NOT NULL,
  memory_id CHAR(36) CHARACTER SET ascii NOT NULL,
  revision BIGINT NOT NULL,
  kind VARCHAR(12) NULL,
  detail VARCHAR(80) NULL,
  through_day DATE NULL,
  PRIMARY KEY (user_id, memory_id),
  FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS meal_rooms (
  id CHAR(36) CHARACTER SET ascii PRIMARY KEY,
  join_code VARCHAR(16) CHARACTER SET ascii NOT NULL UNIQUE,
  owner_id BIGINT NOT NULL,
  title VARCHAR(60) NOT NULL,
  phase VARCHAR(12) NOT NULL DEFAULT 'COLLECTING',
  expires_ms BIGINT NOT NULL,
  winner_id BIGINT NULL,
  sealed_draw JSON NULL,
  chosen_card INT NULL,
  FOREIGN KEY (owner_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS room_candidates (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  room_id CHAR(36) CHARACTER SET ascii NOT NULL,
  shop VARCHAR(80) NOT NULL,
  dish VARCHAR(80) NOT NULL,
  spec VARCHAR(60) NOT NULL,
  candidate_key CHAR(64) CHARACTER SET ascii NOT NULL,
  UNIQUE KEY room_candidate (room_id, candidate_key),
  FOREIGN KEY (room_id) REFERENCES meal_rooms(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS room_members (
  room_id CHAR(36) CHARACTER SET ascii NOT NULL,
  user_id BIGINT NOT NULL,
  choice_id BIGINT NULL,
  PRIMARY KEY (room_id, user_id),
  KEY member_rooms (user_id, room_id),
  FOREIGN KEY (room_id) REFERENCES meal_rooms(id),
  FOREIGN KEY (user_id) REFERENCES users(id),
  FOREIGN KEY (choice_id) REFERENCES room_candidates(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
