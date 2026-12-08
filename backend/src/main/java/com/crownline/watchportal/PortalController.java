package com.crownline.watchportal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class PortalController {
    private static final BigDecimal GST_RATE = new BigDecimal("0.18");
    private final JdbcTemplate db;

    public PortalController(JdbcTemplate db) { this.db = db; }

    public record DealerRegistration(String business, String name, String email, String gstin) {}
    public record VerifyDealerRequest(String status, BigDecimal creditLimit) {}
    public record OrderLineRequest(Long productId, Integer qty) {}
    public record PlaceOrderRequest(Long dealerId, String taxMode, List<OrderLineRequest> items) {}
    public record ApproveOrderRequest(Boolean managerOverride) {}
    public record DispatchRequest(String transporter, String docketNo) {}
    public record DeliveryStatusRequest(String status) {}
    public record PaymentRequest(BigDecimal amount, String mode, String reference, Long orderId, String receivedAt) {}

    @GetMapping("/health")
    public Map<String, Object> health() { return Map.of("status", "UP", "service", "crownline-watch-portal"); }

    @GetMapping("/dealer/catalogue")
    public List<Map<String, Object>> catalogue(
            @RequestHeader(value = "X-Portal-Role", defaultValue = "DEALER") String role,
            @RequestHeader(value = "X-Dealer-Id", defaultValue = "1") Long dealerId) {
        requireDealer(role, dealerId);
        return db.queryForList("""
            SELECT p.id,p.brand,p.model,p.name,p.collection_name AS collection,p.mrp,
                   COALESCE((SELECT dpl.price FROM dealer_price_lists dpl
                     WHERE dpl.dealer_id=? AND dpl.product_id=p.id AND dpl.valid_from<=CURRENT_DATE
                       AND (dpl.valid_to IS NULL OR dpl.valid_to>=CURRENT_DATE)
                     ORDER BY dpl.valid_from DESC LIMIT 1),p.trade_price) AS tradePrice,
                   p.stock_qty AS stock,p.pack_size AS pack,p.min_order_qty AS min,
                   p.movement,p.dial,p.image_url AS image,p.mrp_source AS source
            FROM products p WHERE p.status='ACTIVE' ORDER BY p.brand,p.model
            """, dealerId);
    }

    @GetMapping("/admin/catalogue")
    public List<Map<String, Object>> adminCatalogue(@RequestHeader(value = "X-Portal-Role", defaultValue = "") String role) {
        requireAdmin(role);
        return db.queryForList("""
            SELECT p.id,p.brand,p.model,p.name,p.collection_name AS collection,p.mrp,p.trade_price AS tradePrice,
                   p.stock_qty AS stock,p.pack_size AS pack,p.min_order_qty AS min,p.movement,p.dial,
                   p.image_url AS image,p.mrp_source AS source,p.status
            FROM products p ORDER BY p.brand,p.model
            """);
    }

    @PostMapping("/dealers/register")
    @Transactional
    public Map<String, Object> register(@RequestBody DealerRegistration request) {
        if (request == null || blank(request.business()) || blank(request.name()) || blank(request.email()) || blank(request.gstin())) {
            throw bad("Business name, contact name, email, and GSTIN are required.");
        }
        String gstin = request.gstin().trim().toUpperCase();
        if (!gstin.matches("[0-9A-Z]{15}")) throw bad("GSTIN must contain 15 letters or numbers.");
        try {
            db.update("INSERT INTO users(full_name,email,role,status) VALUES(?,?,'DEALER','ACTIVE')", request.name().trim(), request.email().trim().toLowerCase());
            Long userId = db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
            db.update("INSERT INTO dealers(user_id,business_name,gstin,credit_limit,status) VALUES(?,?,?,0,'PENDING')",
                    userId, request.business().trim(), gstin);
            Long dealerId = db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
            return Map.of("dealerId", dealerId, "status", "PENDING", "message", "Application submitted for verification.");
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That email or GSTIN is already registered.");
        }
    }

    @PatchMapping("/admin/dealers/{id}/verify")
    @Transactional
    public Map<String, Object> verifyDealer(@PathVariable Long id, @RequestBody VerifyDealerRequest request,
            @RequestHeader(value = "X-Portal-Role", defaultValue = "") String role) {
        requireAdmin(role);
        String status = request == null || blank(request.status()) ? "VERIFIED" : request.status().trim().toUpperCase();
        if (!List.of("VERIFIED", "REJECTED", "SUSPENDED").contains(status)) throw bad("Use VERIFIED, REJECTED, or SUSPENDED.");
        BigDecimal limit = request == null || request.creditLimit() == null ? BigDecimal.ZERO : request.creditLimit();
        if (limit.signum() < 0) throw bad("Credit limit cannot be negative.");
        int changed = db.update("UPDATE dealers SET status=?,credit_limit=? WHERE id=?", status, limit, id);
        if (changed == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Dealer not found.");
        return Map.of("dealerId", id, "status", status, "creditLimit", limit);
    }

    @PostMapping("/dealer/orders")
    @Transactional
    public Map<String, Object> placeOrder(@RequestBody PlaceOrderRequest request,
            @RequestHeader(value = "X-Portal-Role", defaultValue = "DEALER") String role,
            @RequestHeader(value = "X-Dealer-Id", defaultValue = "1") Long headerDealerId,
            @RequestHeader(value = "X-Actor-Name", defaultValue = "Dealer portal") String actor) {
        Long dealerId = request == null || request.dealerId() == null ? headerDealerId : request.dealerId();
        requireDealer(role, dealerId);
        if (!dealerId.equals(headerDealerId)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "A dealer can only order for their own account.");
        if (request.items() == null || request.items().isEmpty()) throw bad("Add at least one watch to the order.");
        String taxMode = "interstate".equalsIgnoreCase(request.taxMode()) ? "interstate" : "local";
        BigDecimal subtotal = BigDecimal.ZERO;
        List<Map<String, Object>> pricedLines = new ArrayList<>();
        for (OrderLineRequest line : request.items()) {
            if (line.productId() == null || line.qty() == null || line.qty() < 1) throw bad("Every order line needs a product and positive quantity.");
            Map<String, Object> p = productForOrder(dealerId, line.productId());
            int qty = line.qty();
            int min = ((Number) p.get("min_order_qty")).intValue();
            int pack = ((Number) p.get("pack_size")).intValue();
            int stock = ((Number) p.get("stock_qty")).intValue();
            if (qty < min || qty % pack != 0) throw bad("Quantity for " + p.get("model") + " must meet MOQ " + min + " and be in packs of " + pack + ".");
            if (qty > stock) throw new ResponseStatusException(HttpStatus.CONFLICT, "Not enough stock for " + p.get("model") + ".");
            BigDecimal price = (BigDecimal) p.get("unit_price");
            BigDecimal lineSubtotal = price.multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP);
            subtotal = subtotal.add(lineSubtotal);
            p.put("qty", qty); p.put("unit_price", price); p.put("line_subtotal", lineSubtotal);
            pricedLines.add(p);
        }
        subtotal = subtotal.setScale(2, RoundingMode.HALF_UP);
        BigDecimal tax = subtotal.multiply(GST_RATE).setScale(2, RoundingMode.HALF_UP);
        BigDecimal total = subtotal.add(tax).setScale(2, RoundingMode.HALF_UP);
        String orderNo = "CW-" + LocalDate.now().format(DateTimeFormatter.ofPattern("yyMMdd")) + "-" + Long.toString(System.nanoTime(), 36).toUpperCase().substring(0, 6);
        db.update("INSERT INTO orders(dealer_id,order_no,status,subtotal,tax,total,tax_mode) VALUES(?,?,'PENDING',?,?,?,?)",
                dealerId, orderNo, subtotal, tax, total, taxMode);
        Long orderId = db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        for (Map<String, Object> line : pricedLines) {
            db.update("INSERT INTO order_items(order_id,product_id,quantity,unit_price,line_subtotal) VALUES(?,?,?,?,?)",
                    orderId, line.get("id"), line.get("qty"), line.get("unit_price"), line.get("line_subtotal"));
        }
        history(orderId, null, "PENDING", actor, "Dealer submitted order for review");
        return Map.of("id", orderId, "orderId", orderId, "orderNo", orderNo, "status", "PENDING", "subtotal", subtotal, "tax", tax, "total", total);
    }

    @GetMapping("/dealer/orders")
    public List<Map<String, Object>> dealerOrders(
            @RequestHeader(value = "X-Portal-Role", defaultValue = "DEALER") String role,
            @RequestHeader(value = "X-Dealer-Id", defaultValue = "1") Long dealerId) {
        requireDealer(role, dealerId);
        return ordersFor(dealerId, false);
    }

    @GetMapping("/admin/orders")
    public List<Map<String, Object>> allOrders(@RequestHeader(value = "X-Portal-Role", defaultValue = "") String role) {
        requireAdmin(role);
        return ordersFor(null, true);
    }

    @PostMapping("/admin/orders/{id}/approve")
    @Transactional
    public Map<String, Object> approveOrder(@PathVariable Long id, @RequestBody(required = false) ApproveOrderRequest request,
            @RequestHeader(value = "X-Portal-Role", defaultValue = "") String role,
            @RequestHeader(value = "X-Actor-Name", defaultValue = "Operations manager") String actor) {
        requireAdmin(role);
        Map<String, Object> order = db.queryForMap("SELECT * FROM orders WHERE id=? FOR UPDATE", id);
        if (!"PENDING".equals(order.get("status")) && !"IN_REVIEW".equals(order.get("status"))) throw conflict("Only an order awaiting review can be approved.");
        Long dealerId = ((Number) order.get("dealer_id")).longValue();
        BigDecimal balance = currentBalance(dealerId);
        BigDecimal total = (BigDecimal) order.get("total");
        BigDecimal creditLimit = db.queryForObject("SELECT credit_limit FROM dealers WHERE id=?", BigDecimal.class, dealerId);
        boolean exceeds = balance.add(total).compareTo(creditLimit) > 0;
        boolean override = request != null && Boolean.TRUE.equals(request.managerOverride());
        if (exceeds && !override) throw new ResponseStatusException(HttpStatus.CONFLICT, "Credit limit exceeded. A manager override is required.");
        List<Map<String, Object>> lines = db.queryForList("SELECT oi.product_id,oi.quantity,p.model,p.stock_qty FROM order_items oi JOIN products p ON p.id=oi.product_id WHERE oi.order_id=? FOR UPDATE", id);
        for (Map<String, Object> line : lines) {
            int qty = ((Number) line.get("quantity")).intValue();
            int stock = ((Number) line.get("stock_qty")).intValue();
            if (stock < qty) throw new ResponseStatusException(HttpStatus.CONFLICT, "Insufficient stock to allocate " + line.get("model") + ".");
        }
        for (Map<String, Object> line : lines) {
            Long productId = ((Number) line.get("product_id")).longValue();
            int qty = ((Number) line.get("quantity")).intValue();
            int updated = db.update("UPDATE products SET stock_qty=stock_qty-? WHERE id=? AND stock_qty>=?", qty, productId, qty);
            if (updated != 1) throw new ResponseStatusException(HttpStatus.CONFLICT, "Stock changed while the order was being allocated.");
            db.update("INSERT INTO stock_movements(product_id,movement_type,quantity,reference,actor) VALUES(?,'RESERVATION',?,?,?)", productId, qty, order.get("order_no"), actor);
        }
        db.update("UPDATE orders SET status='APPROVED',manager_override=? WHERE id=?", override, id);
        BigDecimal next = balance.add(total);
        db.update("INSERT INTO dealer_ledger(dealer_id,entry_type,amount,reference,balance_after,actor) VALUES(?,'DEBIT',?,?,?,?)",
                dealerId, total, order.get("order_no"), next, actor);
        history(id, String.valueOf(order.get("status")), "APPROVED", actor, override ? "Manager credit override; stock allocated" : "Credit passed; stock allocated");
        return Map.of("orderId", id, "status", "APPROVED", "allocated", true, "managerOverride", override, "outstanding", next);
    }

    @PostMapping("/admin/orders/{id}/dispatch")
    @Transactional
    public Map<String, Object> dispatch(@PathVariable Long id, @RequestBody DispatchRequest request,
            @RequestHeader(value = "X-Portal-Role", defaultValue = "") String role,
            @RequestHeader(value = "X-Actor-Name", defaultValue = "Dispatch desk") String actor) {
        requireAdmin(role);
        Map<String, Object> order = db.queryForMap("SELECT order_no,status FROM orders WHERE id=? FOR UPDATE", id);
        if (!"APPROVED".equals(order.get("status"))) throw conflict("Only an approved order can be dispatched.");
        if (request == null || blank(request.transporter()) || blank(request.docketNo())) throw bad("Transporter and docket number are required.");
        db.update("INSERT INTO dispatches(order_id,transporter,docket_no,actor) VALUES(?,?,?,?)", id, request.transporter().trim(), request.docketNo().trim(), actor);
        db.update("UPDATE orders SET status='DISPATCHED' WHERE id=?", id);
        history(id, "APPROVED", "DISPATCHED", actor, "Dispatch docket " + request.docketNo().trim());
        return Map.of("orderId", id, "status", "DISPATCHED", "transporter", request.transporter(), "docketNo", request.docketNo());
    }

    @PostMapping("/dealer/orders/{id}/demo-payment")
    @Transactional
    public Map<String, Object> demoPayment(@PathVariable Long id,
            @RequestHeader(value = "X-Portal-Role", defaultValue = "DEALER") String role,
            @RequestHeader(value = "X-Dealer-Id", defaultValue = "1") Long dealerId) {
        requireDealer(role, dealerId);
        Map<String, Object> order = db.queryForMap("SELECT status,demo_payment_complete FROM orders WHERE id=? AND dealer_id=? FOR UPDATE", id, dealerId);
        if (!"APPROVED".equals(order.get("status"))) throw conflict("Demo payment is available after the order is approved.");
        String savedPayment = String.valueOf(order.get("demo_payment_complete"));
        if ("true".equalsIgnoreCase(savedPayment) || "1".equals(savedPayment)) return Map.of("orderId", id, "demoPaymentComplete", true);
        db.update("UPDATE orders SET demo_payment_complete=TRUE WHERE id=?", id);
        history(id, "APPROVED", "APPROVED", "Demo payment", "Demo payment simulated; no real payment processed");
        return Map.of("orderId", id, "demoPaymentComplete", true);
    }

    @PatchMapping("/admin/orders/{id}/delivery-status")
    @Transactional
    public Map<String, Object> updateDeliveryStatus(@PathVariable Long id, @RequestBody DeliveryStatusRequest request,
            @RequestHeader(value = "X-Portal-Role", defaultValue = "") String role,
            @RequestHeader(value = "X-Actor-Name", defaultValue = "Dispatch desk") String actor) {
        requireAdmin(role);
        if (request == null || blank(request.status())) throw bad("Choose the next delivery status.");
        String nextStatus = request.status().trim().toUpperCase();
        String expectedStatus = switch (nextStatus) {
            case "RECEIVED_BY_PARTNER" -> "DISPATCHED";
            case "DELIVERED" -> "RECEIVED_BY_PARTNER";
            default -> throw bad("Use RECEIVED_BY_PARTNER or DELIVERED.");
        };
        Map<String, Object> order = db.queryForMap("SELECT status FROM orders WHERE id=? FOR UPDATE", id);
        String currentStatus = String.valueOf(order.get("status"));
        if (!expectedStatus.equals(currentStatus)) throw conflict("Delivery status must advance from " + expectedStatus + ".");
        db.update("UPDATE orders SET status=? WHERE id=?", nextStatus, id);
        String note = "RECEIVED_BY_PARTNER".equals(nextStatus) ? "Received by delivery partner" : "Received by customer";
        history(id, currentStatus, nextStatus, actor, note);
        return Map.of("orderId", id, "status", nextStatus);
    }

    @PostMapping("/admin/dealers/{id}/payments")
    @Transactional
    public Map<String, Object> payment(@PathVariable Long id, @RequestBody PaymentRequest request,
            @RequestHeader(value = "X-Portal-Role", defaultValue = "") String role,
            @RequestHeader(value = "X-Actor-Name", defaultValue = "Accounts desk") String actor) {
        requireAdmin(role);
        if (request == null || request.amount() == null || request.amount().signum() <= 0 || blank(request.reference())) throw bad("A positive payment amount and transaction reference are required.");
        String mode = request.mode() == null ? "Other" : request.mode();
        if (!List.of("UPI","NEFT","RTGS","IMPS","Cheque","Cash","Other").contains(mode)) throw bad("Unsupported payment mode.");
        BigDecimal balance = currentBalance(id);
        if (request.amount().compareTo(balance) > 0) throw conflict("Payment cannot exceed the dealer's current outstanding balance.");
        Timestamp receivedAt = Timestamp.from(request.receivedAt() == null || request.receivedAt().isBlank()
                ? Instant.now() : Instant.parse(request.receivedAt()));
        db.update("INSERT INTO payments(dealer_id,order_id,amount,mode,reference,received_at,actor) VALUES(?,?,?,?,?,?,?)",
                id, request.orderId(), request.amount(), mode, request.reference().trim(), receivedAt, actor);
        BigDecimal next = balance.subtract(request.amount()).setScale(2, RoundingMode.HALF_UP);
        db.update("INSERT INTO dealer_ledger(dealer_id,entry_type,amount,reference,balance_after,actor) VALUES(?,'CREDIT',?,?,?,?)",
                id, request.amount(), request.reference().trim(), next, actor);
        return Map.of("dealerId", id, "reference", request.reference().trim(), "amount", request.amount(), "balanceAfter", next);
    }

    @GetMapping("/dealer/ledger")
    public List<Map<String, Object>> ledger(@RequestHeader(value = "X-Portal-Role", defaultValue = "DEALER") String role,
            @RequestHeader(value = "X-Dealer-Id", defaultValue = "1") Long dealerId) {
        requireDealer(role, dealerId);
        return ledgerRows(dealerId);
    }

    @GetMapping("/admin/dealers/{id}/ledger")
    public List<Map<String, Object>> adminLedger(@PathVariable Long id,
            @RequestHeader(value = "X-Portal-Role", defaultValue = "") String role) {
        requireAdmin(role);
        return ledgerRows(id);
    }

    @GetMapping("/admin/reports/sales")
    public Map<String, Object> sales(@RequestHeader(value = "X-Portal-Role", defaultValue = "") String role) {
        requireAdmin(role);
        List<Map<String, Object>> byDealer = db.queryForList("""
            SELECT d.id AS dealerId,d.business_name AS dealer,COUNT(DISTINCT o.id) AS orders,
                   COALESCE(SUM(o.subtotal),0) AS wholesaleSales,COALESCE(SUM(o.tax),0) AS tax
            FROM dealers d LEFT JOIN orders o ON o.dealer_id=d.id AND o.status IN ('APPROVED','DISPATCHED','DELIVERED')
            GROUP BY d.id,d.business_name ORDER BY wholesaleSales DESC
            """);
        List<Map<String, Object>> byProduct = db.queryForList("""
            SELECT p.id AS productId,p.brand,p.model,COALESCE(SUM(CASE WHEN o.id IS NOT NULL THEN oi.quantity ELSE 0 END),0) AS units,
                   COALESCE(SUM(CASE WHEN o.id IS NOT NULL THEN oi.line_subtotal ELSE 0 END),0) AS wholesaleSales
            FROM products p LEFT JOIN order_items oi ON oi.product_id=p.id
            LEFT JOIN orders o ON o.id=oi.order_id AND o.status IN ('APPROVED','DISPATCHED','DELIVERED')
            GROUP BY p.id,p.brand,p.model ORDER BY wholesaleSales DESC
            """);
        return Map.of("byDealer", byDealer, "byProduct", byProduct);
    }

    private Map<String, Object> productForOrder(Long dealerId, Long productId) {
        try {
            return db.queryForMap("""
                SELECT p.id,p.model,p.pack_size,p.min_order_qty,p.stock_qty,
                       COALESCE((SELECT dpl.price FROM dealer_price_lists dpl
                         WHERE dpl.dealer_id=? AND dpl.product_id=p.id AND dpl.valid_from<=CURRENT_DATE
                           AND (dpl.valid_to IS NULL OR dpl.valid_to>=CURRENT_DATE)
                         ORDER BY dpl.valid_from DESC LIMIT 1),p.trade_price) AS unit_price
                FROM products p WHERE p.id=? AND p.status='ACTIVE' FOR UPDATE
                """, dealerId, productId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Watch reference not found.");
        }
    }

    private List<Map<String, Object>> ordersFor(Long dealerId, boolean all) {
        List<Map<String, Object>> rows = all
            ? db.queryForList("SELECT o.*,d.business_name AS dealer,d.id AS dealer_id_display,ds.docket_no AS docket,ds.transporter FROM orders o JOIN dealers d ON d.id=o.dealer_id LEFT JOIN dispatches ds ON ds.order_id=o.id ORDER BY o.created_at DESC,o.id DESC")
            : db.queryForList("SELECT o.*,d.business_name AS dealer,ds.docket_no AS docket,ds.transporter FROM orders o JOIN dealers d ON d.id=o.dealer_id LEFT JOIN dispatches ds ON ds.order_id=o.id WHERE o.dealer_id=? ORDER BY o.created_at DESC,o.id DESC", dealerId);
        for (Map<String, Object> row : rows) {
            Long id = ((Number) row.get("id")).longValue();
            row.put("no", row.get("order_no")); row.put("date", displayDate(row.get("created_at")));
            List<Map<String, Object>> lines = db.queryForList("SELECT oi.product_id AS productId,oi.quantity AS qty,oi.unit_price AS unitPrice,oi.line_subtotal AS lineSubtotal,p.model,p.brand FROM order_items oi JOIN products p ON p.id=oi.product_id WHERE oi.order_id=? ORDER BY oi.id", id);
            int units = 0; for (Map<String, Object> line : lines) units += ((Number) line.get("qty")).intValue();
            row.put("lines", lines); row.put("units", units);
            List<Map<String, Object>> log = db.queryForList("SELECT new_status,note,actor,created_at FROM order_status_history WHERE order_id=? ORDER BY id", id);
            for (Map<String, Object> entry : log) {
                entry.put("text", entry.get("note") == null ? "Status updated: " + entry.get("new_status") : entry.get("note"));
                entry.put("at", displayDate(entry.get("created_at")));
            }
            row.put("log", log);
        }
        return rows;
    }

    private List<Map<String, Object>> ledgerRows(Long dealerId) {
        List<Map<String, Object>> rows = db.queryForList("SELECT entry_type,amount,reference,balance_after,created_at FROM dealer_ledger WHERE dealer_id=? ORDER BY created_at DESC,id DESC", dealerId);
        for (Map<String, Object> row : rows) {
            String type = String.valueOf(row.get("entry_type"));
            row.put("date", displayDate(row.get("created_at"))); row.put("ref", row.get("reference"));
            row.put("debit", "DEBIT".equals(type) ? row.get("amount") : BigDecimal.ZERO);
            row.put("credit", "CREDIT".equals(type) ? row.get("amount") : BigDecimal.ZERO);
            row.put("balance", row.get("balance_after"));
            row.put("type", "OPENING".equals(type) ? "Opening balance" : "DEBIT".equals(type) ? "Invoice · order approved" : "Payment received");
        }
        return rows;
    }

    private BigDecimal currentBalance(Long dealerId) {
        List<BigDecimal> values = db.query("SELECT balance_after FROM dealer_ledger WHERE dealer_id=? ORDER BY id DESC LIMIT 1", (rs, n) -> rs.getBigDecimal(1), dealerId);
        if (values.isEmpty()) return BigDecimal.ZERO;
        return values.get(0);
    }

    private void history(Long orderId, String oldStatus, String newStatus, String actor, String note) {
        db.update("INSERT INTO order_status_history(order_id,old_status,new_status,actor,note) VALUES(?,?,?,?,?)", orderId, oldStatus, newStatus, actor, note);
    }

    private void requireDealer(String role, Long dealerId) {
        if (!"DEALER".equalsIgnoreCase(role)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Dealer access is required.");
        Integer verified = db.query("SELECT COUNT(*) FROM dealers WHERE id=? AND status='VERIFIED'", rs -> rs.next() ? rs.getInt(1) : 0, dealerId);
        if (verified == null || verified == 0) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only verified dealers can access dealer pricing and ordering.");
    }

    private void requireAdmin(String role) {
        if (!List.of("ADMIN","MANAGER","STAFF").contains(role.toUpperCase())) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Operations access is required.");
    }

    private boolean blank(String value) { return value == null || value.trim().isEmpty(); }
    private ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
    private ResponseStatusException conflict(String message) { return new ResponseStatusException(HttpStatus.CONFLICT, message); }
    private String displayDate(Object value) {
        if (value instanceof Timestamp timestamp) return timestamp.toLocalDateTime().format(DateTimeFormatter.ofPattern("dd MMM yyyy · HH:mm"));
        return String.valueOf(value == null ? "" : value);
    }
}
