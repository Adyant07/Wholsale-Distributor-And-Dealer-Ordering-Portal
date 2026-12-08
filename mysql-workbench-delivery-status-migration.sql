-- Run once in MySQL Workbench for an existing crownline_watch database.
USE crownline_watch;

ALTER TABLE orders
  DROP CHECK chk_orders_status,
  ADD CONSTRAINT chk_orders_status
    CHECK (status IN ('PENDING','IN_REVIEW','APPROVED','DISPATCHED','RECEIVED_BY_PARTNER','DELIVERED','CANCELLED','ON_HOLD'));
