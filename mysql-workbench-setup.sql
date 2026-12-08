-- Crownline Watch Wholesale Portal schema for MySQL Workbench 8.x
-- Safe to re-run: creates missing tables and keeps existing rows.
CREATE DATABASE IF NOT EXISTS crownline_watch
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_0900_ai_ci;
USE crownline_watch;
CREATE TABLE IF NOT EXISTS users (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  full_name VARCHAR(120) NOT NULL,
  email VARCHAR(190) NOT NULL UNIQUE,
  password_hash VARCHAR(255) NULL,
  role VARCHAR(24) NOT NULL,
  status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE',
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  CONSTRAINT chk_users_role CHECK (role IN ('DEALER','ADMIN','MANAGER','STAFF')),
  CONSTRAINT chk_users_status CHECK (status IN ('ACTIVE','DISABLED'))
);
CREATE TABLE IF NOT EXISTS dealers (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL UNIQUE,
  business_name VARCHAR(180) NOT NULL,
  gstin CHAR(15) NOT NULL UNIQUE,
  credit_limit DECIMAL(14,2) NOT NULL DEFAULT 0,
  status VARCHAR(24) NOT NULL DEFAULT 'PENDING',
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  CONSTRAINT fk_dealers_user FOREIGN KEY (user_id) REFERENCES users(id),
  CONSTRAINT chk_dealers_status CHECK (status IN ('PENDING','VERIFIED','REJECTED','SUSPENDED')),
  CONSTRAINT chk_dealers_credit CHECK (credit_limit >= 0),
  INDEX idx_dealers_status (status), INDEX idx_dealers_business (business_name)
);
CREATE TABLE IF NOT EXISTS products (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  brand VARCHAR(80) NOT NULL,
  model VARCHAR(100) NOT NULL UNIQUE,
  name VARCHAR(180) NOT NULL,
  collection_name VARCHAR(120) NOT NULL,
  mrp DECIMAL(12,2) NOT NULL,
  trade_price DECIMAL(12,2) NOT NULL,
  unit VARCHAR(24) NOT NULL DEFAULT 'piece',
  pack_size INT NOT NULL,
  min_order_qty INT NOT NULL,
  stock_qty INT NOT NULL DEFAULT 0,
  movement VARCHAR(120) NOT NULL,
  dial VARCHAR(120) NOT NULL,
  image_url VARCHAR(700) NOT NULL,
  mrp_source VARCHAR(700) NOT NULL,
  status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE',
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  CONSTRAINT chk_products_prices CHECK (mrp > 0 AND trade_price > 0 AND trade_price <= mrp),
  CONSTRAINT chk_products_qty CHECK (pack_size > 0 AND min_order_qty >= pack_size AND stock_qty >= 0),
  CONSTRAINT chk_products_status CHECK (status IN ('ACTIVE','INACTIVE')),
  INDEX idx_products_brand (brand), INDEX idx_products_status (status)
);
CREATE TABLE IF NOT EXISTS dealer_price_lists (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  dealer_id BIGINT NOT NULL,
  product_id BIGINT NOT NULL,
  price DECIMAL(12,2) NOT NULL,
  valid_from DATE NOT NULL,
  valid_to DATE NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  CONSTRAINT fk_price_dealer FOREIGN KEY (dealer_id) REFERENCES dealers(id),
  CONSTRAINT fk_price_product FOREIGN KEY (product_id) REFERENCES products(id),
  CONSTRAINT chk_price_positive CHECK (price > 0),
  UNIQUE KEY uq_dealer_price_period (dealer_id, product_id, valid_from),
  INDEX idx_price_lookup (dealer_id, product_id, valid_from, valid_to)
);
CREATE TABLE IF NOT EXISTS orders (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  dealer_id BIGINT NOT NULL,
  order_no VARCHAR(40) NOT NULL UNIQUE,
  status VARCHAR(24) NOT NULL DEFAULT 'PENDING',
  subtotal DECIMAL(14,2) NOT NULL,
  tax DECIMAL(14,2) NOT NULL,
  total DECIMAL(14,2) NOT NULL,
  tax_mode VARCHAR(20) NOT NULL DEFAULT 'local',
  manager_override BOOLEAN NOT NULL DEFAULT FALSE,
  demo_payment_complete BOOLEAN NOT NULL DEFAULT FALSE,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  CONSTRAINT fk_orders_dealer FOREIGN KEY (dealer_id) REFERENCES dealers(id),
  CONSTRAINT chk_orders_status CHECK (status IN ('PENDING','IN_REVIEW','APPROVED','DISPATCHED','RECEIVED_BY_PARTNER','DELIVERED','CANCELLED','ON_HOLD')),
  CONSTRAINT chk_orders_tax_mode CHECK (tax_mode IN ('local','interstate')),
  CONSTRAINT chk_orders_totals CHECK (subtotal >= 0 AND tax >= 0 AND total = subtotal + tax),
  INDEX idx_orders_dealer_date (dealer_id, created_at), INDEX idx_orders_status_date (status, created_at)
);
CREATE TABLE IF NOT EXISTS order_items (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  order_id BIGINT NOT NULL,
  product_id BIGINT NOT NULL,
  quantity INT NOT NULL,
  unit_price DECIMAL(12,2) NOT NULL,
  line_subtotal DECIMAL(14,2) NOT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  CONSTRAINT fk_items_order FOREIGN KEY (order_id) REFERENCES orders(id),
  CONSTRAINT fk_items_product FOREIGN KEY (product_id) REFERENCES products(id),
  CONSTRAINT chk_items_qty CHECK (quantity > 0),
  CONSTRAINT chk_items_price CHECK (unit_price > 0 AND line_subtotal = unit_price * quantity),
  INDEX idx_items_order (order_id), INDEX idx_items_product (product_id)
);
CREATE TABLE IF NOT EXISTS stock_movements (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  product_id BIGINT NOT NULL,
  movement_type VARCHAR(24) NOT NULL,
  quantity INT NOT NULL,
  reference VARCHAR(100) NOT NULL,
  actor VARCHAR(120) NOT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  CONSTRAINT fk_stock_product FOREIGN KEY (product_id) REFERENCES products(id),
  CONSTRAINT chk_stock_movement_type CHECK (movement_type IN ('RECEIPT','RESERVATION','RELEASE','ADJUSTMENT')),
  CONSTRAINT chk_stock_movement_qty CHECK (quantity > 0),
  INDEX idx_stock_product_date (product_id, created_at), INDEX idx_stock_reference (reference)
);
CREATE TABLE IF NOT EXISTS dealer_ledger (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  dealer_id BIGINT NOT NULL,
  entry_type VARCHAR(24) NOT NULL,
  amount DECIMAL(14,2) NOT NULL,
  reference VARCHAR(100) NOT NULL,
  balance_after DECIMAL(14,2) NOT NULL,
  actor VARCHAR(120) NOT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  CONSTRAINT fk_ledger_dealer FOREIGN KEY (dealer_id) REFERENCES dealers(id),
  CONSTRAINT chk_ledger_type CHECK (entry_type IN ('OPENING','DEBIT','CREDIT')),
  CONSTRAINT chk_ledger_amount CHECK (amount >= 0 AND balance_after >= 0),
  INDEX idx_ledger_dealer_date (dealer_id, created_at, id), INDEX idx_ledger_reference (reference)
);
CREATE TABLE IF NOT EXISTS dispatches (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  order_id BIGINT NOT NULL UNIQUE,
  transporter VARCHAR(120) NOT NULL,
  docket_no VARCHAR(100) NOT NULL UNIQUE,
  dispatched_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  actor VARCHAR(120) NOT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  CONSTRAINT fk_dispatch_order FOREIGN KEY (order_id) REFERENCES orders(id),
  INDEX idx_dispatch_docket (docket_no)
);
CREATE TABLE IF NOT EXISTS payments (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  dealer_id BIGINT NOT NULL,
  order_id BIGINT NULL,
  amount DECIMAL(14,2) NOT NULL,
  mode VARCHAR(24) NOT NULL,
  reference VARCHAR(100) NOT NULL UNIQUE,
  received_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  actor VARCHAR(120) NOT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  CONSTRAINT fk_payment_dealer FOREIGN KEY (dealer_id) REFERENCES dealers(id),
  CONSTRAINT fk_payment_order FOREIGN KEY (order_id) REFERENCES orders(id),
  CONSTRAINT chk_payment_amount CHECK (amount > 0),
  CONSTRAINT chk_payment_mode CHECK (mode IN ('UPI','NEFT','RTGS','IMPS','Cheque','Cash','Other')),
  INDEX idx_payment_dealer_date (dealer_id, received_at)
);
CREATE TABLE IF NOT EXISTS order_status_history (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  order_id BIGINT NOT NULL,
  old_status VARCHAR(24) NULL,
  new_status VARCHAR(24) NOT NULL,
  actor VARCHAR(120) NOT NULL,
  note VARCHAR(255) NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  CONSTRAINT fk_history_order FOREIGN KEY (order_id) REFERENCES orders(id),
  INDEX idx_history_order_time (order_id, created_at)
);
-- Check recent orders and recorded payments.
SELECT o.id, o.order_no, o.status AS order_status, o.total,
       COALESCE(SUM(p.amount), 0) AS payment_received,
       CASE WHEN COALESCE(SUM(p.amount), 0) >= o.total THEN 'PAID'
            WHEN COALESCE(SUM(p.amount), 0) > 0 THEN 'PARTIALLY PAID'
            ELSE 'UNPAID' END AS payment_status
FROM orders AS o
LEFT JOIN payments AS p ON p.order_id = o.id
GROUP BY o.id, o.order_no, o.status, o.total, o.created_at
ORDER BY o.created_at DESC;

-- Check tables in this database.
SHOW TABLES;

