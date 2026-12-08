-- Run once in MySQL Workbench for an existing crownline_watch database.
USE crownline_watch;

ALTER TABLE orders
  ADD COLUMN demo_payment_complete BOOLEAN NOT NULL DEFAULT FALSE;
