-- Sample rows for a newly created crownline_watch database.
-- This does not delete or overwrite existing rows.
USE crownline_watch;

INSERT IGNORE INTO users
  (id, full_name, email, role, status)
VALUES
  (1, 'Kiran Mehta', 'kiran@meridiantime.in', 'DEALER', 'ACTIVE');

INSERT IGNORE INTO dealers
  (id, user_id, business_name, gstin, credit_limit, status)
VALUES
  (1, 1, 'Meridian Time House', '29ABCDE1234F1Z5', 1000000.00, 'VERIFIED');

INSERT IGNORE INTO products
  (id, brand, model, name, collection_name, mrp, trade_price, unit,
   pack_size, min_order_qty, stock_qty, movement, dial, image_url, mrp_source, status)
VALUES
  (1, 'Casio', 'GA-2100-1A1', 'CasiOak Blackout', 'G-SHOCK 2100', 9195.00, 5450.00, 'piece', 10, 20, 18240,
   'Analog-digital Quartz', 'Matte black', 'https://www.casio.com/content/dam/casio/product-info/locales/in/en/timepiece/product/watch/G/GA/GA2/GA-2100-1A1/assets/GA-2100-1A1_Seq01.png.transform/main-visual-sp/image.png', 'https://www.casio.com/in/watches/gshock/product.GA-2100-1A1/', 'ACTIVE'),
  (2, 'Casio', 'GA-B2100-1A1', 'Solar Bluetooth Black', 'G-SHOCK 2100', 11995.00, 7110.00, 'piece', 10, 20, 15980,
   'Tough Solar Bluetooth', 'Black', 'https://www.casio.com/content/dam/casio/product-info/locales/in/en/timepiece/product/watch/G/GA/gab/ga-b2100-1a1/assets/GA-B2100-1A1.png.transform/main-visual-sp/image.png', 'https://www.casio.com/in/watches/gshock/product.GA-B2100-1A1/', 'ACTIVE'),
  (3, 'Casio', 'MTP-1302D-1A1V', 'Classic Steel Black Dial', 'CASIO Classic', 3995.00, 2370.00, 'piece', 10, 20, 17420,
   'Analog Quartz', 'Black sunray', 'https://www.casio.com/content/dam/casio/product-info/locales/in/en/timepiece/product/watch/M/MT/MTP/mtp-1302d-1a1v/assets/MTP-1302D-1A1V.png.transform/main-visual-sp/image.png', 'https://www.casio.com/in/watches/casio/product.MTP-1302D-1A1V/', 'ACTIVE'),
  (4, 'Casio', 'A168WA-1', 'Illuminator Silver', 'CASIO Vintage', 2695.00, 1600.00, 'piece', 10, 20, 19620,
   'Digital Quartz', 'LCD Silver bracelet', 'https://www.casio.com/content/dam/casio/product-info/locales/in/en/timepiece/product/watch/A/A1/A16/A168WA-1/assets/A168WA-1_Seq1.png.transform/main-visual-sp/image.png', 'https://www.casio.com/in/watches/casio/product.A168WA-1/', 'ACTIVE'),
  (5, 'Seiko', 'SRPD55K1', 'Automatic Black Bezel', '5 Sports SKX', 40000.00, 23730.00, 'piece', 5, 10, 18860,
   'Automatic 4R36', 'Black', 'https://www.seikowatches.com/au-en/-/media/Images/Product--Image/All/Seiko/2022/02/20/02/14/SRPD55K1/SRPD55K1.png?mh=1200&mw=1200', 'https://seikowatches.co.in/products/5-sports-automatic-watch-srpd55k1', 'ACTIVE'),
  (6, 'Seiko', 'SRPD51K1', 'Automatic Blue Dial', '5 Sports SKX', 40000.00, 23730.00, 'piece', 5, 10, 16240,
   'Automatic 4R36', 'Blue sunray', 'https://www.seikowatches.com/latin-es/-/media/Images/Product--Image/All/Seiko/2022/02/20/02/14/SRPD51K1/SRPD51K1.png?mh=1200&mw=1200', 'https://seikowatches.co.in/collections/metal-watches/products/5-sports-automatic-watch-srpd51k1', 'ACTIVE'),
  (7, 'Seiko', 'SSK001K1', 'Automatic GMT Black Grape', '5 Sports GMT', 55000.00, 32630.00, 'piece', 5, 10, 15520,
   'Automatic GMT 4R34', 'Black red blue bezel', 'https://seikowatches.co.in/cdn/shop/files/SSK001K1_2be48e92-33ae-4a35-a45c-fa04f7827de0.png?v=1685706969', 'https://seikowatches.co.in/collections/analog-watches-for-men/products/5-skx-sports-style-gmt-series-ssk001k1', 'ACTIVE');

INSERT IGNORE INTO dealer_price_lists (dealer_id, product_id, price, valid_from)
VALUES
  (1, 1, 5450.00, '2026-01-01'), (1, 2, 7110.00, '2026-01-01'),
  (1, 3, 2370.00, '2026-01-01'), (1, 4, 1600.00, '2026-01-01'),
  (1, 5, 23730.00, '2026-01-01'), (1, 6, 23730.00, '2026-01-01'),
  (1, 7, 32630.00, '2026-01-01');

-- Demo order 1: 20 GA-2100 watches + 20 MTP-1302 watches.
-- Subtotal 156400, GST 28152, total 184552.
INSERT IGNORE INTO orders
  (id, dealer_id, order_no, status, subtotal, tax, total, tax_mode, created_at)
VALUES
  (1, 1, 'WH-261126-018', 'PENDING', 156400.00, 28152.00, 184552.00, 'local', '2026-11-26 11:42:00');

INSERT IGNORE INTO order_items (id, order_id, product_id, quantity, unit_price, line_subtotal)
VALUES
  (1, 1, 1, 20, 5450.00, 109000.00),
  (2, 1, 3, 20, 2370.00, 47400.00);

INSERT IGNORE INTO order_status_history (order_id, old_status, new_status, actor, note, created_at)
VALUES (1, NULL, 'PENDING', 'Kiran Mehta', 'Demo order submitted for review', '2026-11-26 11:42:00');

-- These queries should now return sample details.
SELECT * FROM products ORDER BY id;
SELECT * FROM orders ORDER BY created_at DESC;
SELECT oi.id, oi.order_id, oi.product_id, p.brand, p.model, p.name,
       oi.quantity, oi.unit_price, oi.line_subtotal
FROM order_items AS oi
JOIN products AS p ON p.id = oi.product_id
WHERE oi.order_id = 1;
