# Crownline Watch Wholesale Portal

A standalone watch wholesale portal using the same project layout and technology family as the laundry website: **React + Vite** for the frontend and **Java 17 + Spring Boot + MySQL** for the backend. Dealer and owner operations are separate pages with separate navigation, opened at `/dealer` and `/owner`; `/` is a portal selector. It runs on its own ports so it can stay open alongside the laundry site.

## Folders

```text
watch-wholesale-portal/
├── frontend/                  React/Vite app with distinct dealer and owner pages
│   ├── public/
│   └── src/
├── backend/                   Spring Boot REST API and MySQL schema/seed data
│   ├── src/main/java/
│   └── src/main/resources/
├── postman/                   API collection and demo scenarios
└── README.md
```

## Demo features

- Dealer workspace with a Casio and Seiko watch catalogue, manufacturer MRP links, demo wholesale price lists, model photos, pack/MOQ, and 15,000–20,000 seeded pieces per model.
- Basket enforces pack sizes in the interface; the API independently checks MOQ, pack multiples, stock, dealer verification, and server-calculated totals.
- GST calculator shows wholesale subtotal, CGST + SGST or IGST, and invoice total before order submission. It uses 18% for watch HSN 9102 as a demo setting; confirm classification and the applicable rate before issuing a real tax invoice.
- Owner portal has a dedicated **Order approvals** page showing each waiting order's lines, GST-inclusive total, credit-limit position, and available stock, with a direct approve-and-allocate action. It also reviews dealer applications and manages dispatch, payments, ledger entries, and sales reports.
- Fictional seeded dealer, orders, inventory, and ledger are provided for a local demonstration. The dealer prices and stock are illustrative and are not brand-authorized trade offers.
- If MySQL/API is unavailable, the UI continues in a browser-local demo mode using local storage.

## Run locally in VS Code (Windows)

### Requirements
- Install Node.js LTS (includes npm), then restart VS Code.
- Java 17+, Maven and MySQL 8+ are needed only for the database-backed backend.

### Easiest way to start the website
1. Extract the project ZIP.
2. In VS Code, choose **File > Open Folder** and open the outer `watch-wholesale-portal` folder (the folder containing this README and the root `package.json`).
3. Open Terminal > New Terminal. The terminal path should end in `watch-wholesale-portal`.
4. Run:

   ```powershell
   npm run dev
   ```

   The `predev` step installs the frontend dependencies, then starts Vite. Keep the terminal open. Use the exact `Local:` address printed by Vite; normally it is `http://localhost:5174/`.

You can also double-click `START-WEBSITE.cmd` in Windows File Explorer. It installs frontend dependencies and starts the website.

### Alternative: run from the frontend folder
If your terminal is already inside `frontend`, run:

```powershell
npm install
npm run dev
```

Do not run `npm run dev` from the `frontend` folder and expect root-level scripts; use the commands above for the folder you are in.

### Backend (optional for local browser demo mode)
The frontend can open in browser-local demo mode without the Java backend. For database-backed API features, start MySQL and run a second terminal from the project root:

```powershell
npm run dev:api
```

Configure database credentials in `backend/.env` using `backend/.env.example` as a template. Java 17 and Maven must be installed and available on PATH.

To start frontend and backend together after setting up Java/Maven/MySQL, run:

```powershell
npm run dev:full
```

### Troubleshooting npm
- If PowerShell says `npm is not recognized`, install the current Node.js LTS version (npm is included), close all VS Code windows, reopen VS Code, and verify `node -v` and `npm -v`.
- If npm reports `ENOENT` or cannot find `package.json`, open the outer `watch-wholesale-portal` folder in VS Code, not its parent folder or `frontend/src`.
- If dependency installation fails with a network/registry error, check internet access and run `npm install --prefix frontend` again.
- If Vite reports that a port is occupied, use the `Local:` URL Vite prints; it may select the next free port.
- Keep the terminal running while using the site. Press `Ctrl+C` to stop it.

## API routes

| Method | Route | Purpose |
| --- | --- | --- |
| `GET` | `/api/health` | API health |
| `POST` | `/api/dealers/register` | Submit dealer application |
| `PATCH` | `/api/admin/dealers/{id}/verify` | Verify, reject, suspend, and set credit limit |
| `GET` | `/api/dealer/catalogue` | Verified dealer catalogue and price list |
| `GET` | `/api/admin/catalogue` | Owner inventory catalogue |
| `POST` | `/api/dealer/orders` | Create an order with server-side price and GST calculations |
| `GET` | `/api/dealer/orders` | List current dealer's orders |
| `GET` | `/api/admin/orders` | Operations order queue |
| `POST` | `/api/admin/orders/{id}/approve` | Check credit and allocate stock in a transaction |
| `POST` | `/api/admin/orders/{id}/dispatch` | Record dispatch docket and status change |
| `POST` | `/api/admin/dealers/{id}/payments` | Record payment and append ledger credit |
| `GET` | `/api/dealer/ledger` | Current dealer's append-only ledger |
| `GET` | `/api/admin/dealers/{id}/ledger` | Owner view of a dealer's ledger |
| `GET` | `/api/admin/reports/sales` | Sales by dealer and product |

### Local demo access

The seeded dealer is ID `1`, Meridian Time House (`kiran@meridiantime.in`). Open the separate **Owner portal** at `/owner`; there is no role switch inside the dealer workspace. This starter uses `X-Portal-Role` and `X-Dealer-Id` headers to exercise role checks; those headers are not identity authentication and can be spoofed. Before exposing this application beyond localhost, replace these demo headers with real Spring Security authentication (sessions/OIDC or signed tokens), enforce dealer ownership from the authenticated principal, add CSRF protections where applicable, and keep credentials in a secret store.

## Product photos and price notes

Product image URLs link to Casio/Seiko-hosted image assets and require an internet connection. Manufacturer MRP links are shown on product details. All wholesale prices, stock quantities, dealer terms, and demo orders are fictional sample data.

## API scenarios

Import `postman/Crownline-Watch-Wholesale.postman_collection.json` into Postman. Run the requests in order to exercise health, verified dealer catalogue, invalid MOQ rejection, order creation, approval and allocation, dispatch, payment/ledger, and sales reporting. The collection targets `http://localhost:8081`.

## MySQL Workbench setup

The backend uses a local MySQL 8 database named `crownline_watch` on `localhost:3306`. In MySQL Workbench, create a Standard TCP/IP connection with hostname `127.0.0.1`, port `3306`, and the MySQL username/password you configured when installing MySQL Server. Then open `mysql-workbench-setup.sql` and run it to create the database tables.

To intentionally erase and rebuild the database, run `mysql-workbench-reset.sql`. **This permanently deletes every row in `crownline_watch`** before recreating its tables. Do not run the reset script if you need data in that database.

Put your own MySQL password in `backend/.env` (copy `backend/.env.example` first); do not commit that file. This website does not currently call third-party APIs, so it does not need external API keys. Start MySQL Server before starting the backend. The checked-in SQL files create the table structure; they do not insert demo rows into MySQL.
