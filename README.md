# Gadget Deluxe — Enterprise Device Inventory, Sourcing & Tracking Ecosystem

A full-stack cross-border electronics procurement, device inventory lifecycle, hardware repair, 9-stage custom order tracking, and B2B wholesale operations platform. Built for high-turnover China-to-Bangladesh electronics trade across **Web (React + Django)** and **Mobile (Native Android)**.

---

## Live Links

| Resource | URL | Description |
|---|---|---|
| **Public Portal** | https://gadgetdeluxe.store | Landing page & public storefront entrypoint |
| **Live Admin Demo** | https://gadgetdeluxe.store/demo | Interactive Admin Panel with sample data (no login required) |
| **Custom Order Tracking** | https://gadgetdeluxe.store/track | Unauthenticated 9-stage customer order tracker |
| **Management Workspace** | https://gadgetdeluxe.store/login | Authenticated Admin & Staff portal |
| **Source Repository** | https://github.com/jubaerkhan49/gadget-deluxe | Monorepo source code |

---

## Table of Contents

1. [Interactive Admin Demo (`/demo`)](#interactive-admin-demo-demo)
2. [Architecture Overview](#architecture-overview)
3. [Key Modules & Capabilities](#key-modules--capabilities)
4. [Technology Stack](#technology-stack)
5. [Repository Structure](#repository-structure)
6. [Key API Endpoints](#key-api-endpoints)
7. [Getting Started](#getting-started)
8. [Deployment (Render)](#deployment-render)
9. [License](#license)

---

## Interactive Admin Demo (`/demo`)

To allow recruiters, clients, and reviewers to evaluate the Admin Panel without needing private credentials, the platform provides a dedicated public demo route at **`/demo`** (`https://gadgetdeluxe.store/demo`):

- **Zero-Credential Access:** Navigates directly into the full Administrator Dashboard and workspace.
- **Isolated Sample Data:** Powered by an in-memory mock API adapter (`frontend/src/utils/demoMockData.js`) that intercepts requests under `/demo` and `/demo/*`. No real business records or backend endpoints are accessed or modified.
- **Full Interactive Navigation:** Supports exploring Dashboard KPIs, Analytics, Inventory, B2B, Other Goods, Shipments, Sales, Repairs, and Archive views with simulated CRUD actions and Light/Dark theme switching.

---

## Architecture Overview

The repository is structured as a three-tier monorepo:

1. **Backend (`backend/`)** — Django 5 + Django REST Framework API with JWT authentication (`SimpleJWT`), OpenAPI/Swagger documentation (`drf-spectacular`), PostgreSQL/SQLite persistence, Cloudinary media storage, Firebase Cloud Messaging (FCM) push notifications, and an admin-only Google Gemini AI Copilot (`apps.copilot`). In production, Django serves the compiled React SPA via WhiteNoise.
2. **Frontend Web (`frontend/`)** — React 18 + Vite + Material UI (MUI v5) single-page application featuring a public landing & order tracking portal, an interactive `/demo` admin showcase, dark/light theme support, role-based routing (Admin vs. Staff), smart polling, and an Admin Copilot drawer.
3. **Android Native Client (`android/`)** — Kotlin + Jetpack Compose (Material 3) mobile app with CameraX + ML Kit barcode scanning & OCR text recognition, Room offline caching, Biometric authentication, and FCM real-time push notifications.

---

## Key Modules & Capabilities

### 1. Device Inventory & IMEI Lifecycle (`apps.inventory`)
- **Multi-Identifier Indexing:** Search and track devices by `imei`, `imei2`, `meid`, `serial_number`, or `model`.
- **Hardware Telemetry:** Tracks battery health percentage, battery cycle count, display type, Face ID / True Tone status, original parts status, storage, RAM, color, purchase country, carrier policy, SIM lock, iCloud status, and warranty status.
- **Variant & Status Lifecycle:** Supports variants (`WIFI`, `USA`, `Global`, `Modified`, `Chinese`) and lifecycle states (`WAITING_SHIPMENT`, `IN_STOCK`, `ASSIGNED`, `UNDER_REPAIR`, `PENDING_SALE`, `SOLD`, `RETURNED`, `LOST`).
- **Custody & Export:** Tracks `current_owner` physical possession and provides CSV inventory export (`/api/export/devices/csv/`).

### 2. B2B Client Orders & Wholesale Network
- **Capital Isolation:** Devices flagged `is_b2b=True` are tracked with `b2b_shop_name`, `b2b_delivery_date`, `b2b_selling_price`, and issue notes (`b2b_has_issues`, `b2b_issue_notes`), keeping client-funded stock separate from personal capital metrics.
- **Dedicated Workspace:** Admin `/b2b` view for managing wholesale lots, client deliveries, and repair round-trips.

### 3. "Other Goods" & 9-Stage Custom Order Pipeline (`apps.orders`)
Manage single-item custom import orders (Laptops, AirPods, Laptop Parts, Gadgets, Cosmetics, Accessories, Smartwatches, and Other Goods) with auto-generated `OG-...` order IDs and a 9-stage tracking pipeline:
1. `ORDER_CONFIRMED` — Order Confirmed
2. `PAYMENT_RECEIVED` — Payment Made / Advance Paid
3. `PRODUCT_PURCHASED` — Product Purchased
4. `SHIPPED_TO_CN_WAREHOUSE` — Shipped to China Warehouse
5. `RECEIVED_AT_CN_WAREHOUSE` — Received at CN Warehouse
6. `SHIPPED_TO_BD` — Shipped to BD (In Transit)
7. `ARRIVED_AT_BD` — Arrived at BD
8. `RECEIVED_IN_BD` — Received in BD (Shipping Cost Confirmed)
9. `DELIVERED` — Product Delivered Successfully

- **Public Order Tracking (`/track`):** Unauthenticated customer portal (`GET /api/public/track-order/`) displaying live stage progress and timeline events.
- **Multi-Channel Payments:** Supports `CASH`, `BKASH`, `NAGAD`, and `BANK` with `transaction_id` logging.

### 4. Inbound Shipments & Freight Distribution (`apps.shipments`)
- **Supplier & Batch Tracking:** Manage `Supplier` records and inbound `Shipment` batches with tracking numbers, shipping companies, and receive dates.
- **Automatic Cost Distribution:** Computes `net_shipping_cost` (`shipping_cost - discount`) and distributes `unit_shipping_cost` evenly across all devices in the batch.

### 5. Sales, Profit & Approval Workflow (`apps.sales`)
- **Automated Net Profit Calculation:** `Sale` records automatically compute net profit as `selling_price - discount - buying_price - commission_amount - total_repair_cost`.
- **Staff Sale Request Queue (`DeviceSaleRequest`):** Employees submit proposed sales (`PENDING`) for administrator review, price confirmation, and approval (`APPROVED` / `REJECTED`).

### 6. Hardware Repairs & Shenzhen Lab (`apps.repairs`)
- Tracks device repairs across statuses (`IN_PROGRESS`, `SENT_TO_CHINA`, `COMPLETED`, `UNREPAIRABLE`), recording repair center, country, cost, sent/returned dates, and a chronological JSON `timeline_log`.

### 7. Apple GSX / Sickw Telemetry Parser (`apps.sickw`)
- Parses raw Sickw / GSX check output (`/api/sickw/parse-raw/`) into structured `SickwReport` fields (IMEI, IMEI2, MEID, serial number, model code, iCloud lock, SIM lock, carrier, purchase country, and demo/loaner/replaced/refurbished flags).

### 8. Staff Management, Onboarding & Notifications (`apps.accounts`)
- **Role-Based Access Control:** Supports `ADMIN`, `MANAGER`, `EMPLOYEE`, `TECHNICIAN`, and `READ_ONLY` roles.
- **Employee Onboarding:** Public application form (`EmployeeApplication`) collecting applicant details, NID, address, and photo (<100KB) for admin approval/rejection, plus `EmployeeProfileUpdateRequest` workflows.
- **Firebase Push Notifications:** Registers Android/client tokens (`FCMDeviceToken`) for real-time alerts, with diagnostic endpoints (`/api/fcm/status/`, `/api/fcm/test-push/`).

### 9. AI Admin Copilot (`apps.copilot`)
- Admin-only conversational assistant (`POST /api/copilot/chat/`) powered by Google Gemini with dynamic model discovery, fallback routing, and autonomous tool execution for querying inventory and operational metrics.

---

## Technology Stack

| Layer | Technologies |
|---|---|
| **Backend** | Python 3.11+, Django 5.x, Django REST Framework, SimpleJWT, `drf-spectacular`, `django-filter`, `django-import-export`, Gunicorn, WhiteNoise |
| **Database & Storage** | PostgreSQL (`dj-database-url` / `psycopg2-binary` in production), SQLite (local dev), Cloudinary (media) |
| **AI & Messaging** | Google Gemini API (`apps.copilot`), Firebase Admin SDK (`firebase-admin` / FCM) |
| **Frontend Web** | React 18, Vite 5, Material UI (MUI v5 + `@mui/x-date-pickers`), React Router v6, Axios, Notistack, Emotion, `date-fns` |
| **Android Mobile** | Kotlin, Jetpack Compose (Material 3), Navigation Compose, Retrofit 2, OkHttp, Room, CameraX, ML Kit (Barcode Scanning & Text Recognition), Biometric, Security Crypto, Coil, Firebase Messaging |
| **Deployment** | Render (`render.yaml`, `backend/build.sh`) |

---

## Repository Structure

```text
imei_inventory_system/
├── backend/
│   ├── apps/
│   │   ├── accounts/       # Custom User model, Roles, EmployeeApplication, ProfileUpdateRequest, FCM tokens
│   │   ├── api/            # DRF ViewSets, Serializers, Pagination, API URL routing
│   │   ├── copilot/        # Admin-only Gemini AI Copilot service & tool execution
│   │   ├── core/           # TimeStampedModel & AuditLoggingMiddleware
│   │   ├── customers/      # Customer profiles & purchase history
│   │   ├── dashboard/      # Real-time KPIs & executive analytics
│   │   ├── inventory/      # Device models, IMEI/SN tracking, B2B fields, status lifecycle
│   │   ├── orders/         # OtherGoodsOrder 9-stage custom sourcing pipeline
│   │   ├── repairs/        # Repair lab tracking & timeline logs
│   │   ├── sales/          # Sales registry, profit calculation, DeviceSaleRequest approvals
│   │   ├── shipments/      # Supplier & Shipment batches with unit freight cost calculation
│   │   └── sickw/          # Raw Sickw / GSX report parser & storage
│   ├── config/             # Django settings, WSGI, root URLs (API + React SPA fallback)
│   ├── templates/          # Django templates & compiled React index.html
│   ├── build.sh            # Render build script (builds frontend, collects static, migrates)
│   ├── requirements.txt
│   └── manage.py
├── frontend/
│   ├── src/
│   │   ├── api/            # Axios client with JWT & /demo mock interceptors
│   │   ├── components/     # MainLayout, common, devices, sales, shipments components
│   │   ├── context/        # AuthContext (supports authenticated & /demo sessions)
│   │   ├── dialogs/        # Device, Shipment, Sale, Employee, Copilot & Report dialogs/drawers
│   │   ├── pages/          # Landing, Login, PublicOrderTracking, Dashboard, Inventory, B2B,
│   │   │                   # OtherGoods, Shipments, Sales, Repairs, Archive, SickwParser,
│   │   │                   # Analytics, StaffSalesAnalytics, StaffNotifications
│   │   ├── theme/          # Light/Dark MUI theme configuration
│   │   └── utils/          # apiCache, demoMockData, formatters, staffAlerts, useSmartPolling
│   ├── package.json
│   └── vite.config.js
├── android/
│   └── app/src/main/java/com/imei/inventory/
│       ├── data/           # Retrofit ApiClient/ImeiApiService, Room AppDatabase/DAO, DTOs
│       ├── service/        # InventoryFirebaseMessagingService (FCM)
│       ├── ui/             # Compose screens, tabs, dialogs, components, theme
│       ├── util/           # BiometricHelper, LocalDataCache, NotificationHelper, PreferencesManager
│       └── viewmodel/      # AuthViewModel, DeviceViewModel, MainInventoryViewModel
├── render.yaml             # Render Blueprint (PostgreSQL + Python Web Service)
└── README.md
```

---

## Key API Endpoints

Interactive API documentation is available via Swagger (`/api/docs/`), ReDoc (`/api/redoc/`), and OpenAPI schema (`/api/schema/`).

### Authentication & Push Notifications
- `POST /api/token/` — Obtain JWT access and refresh tokens
- `POST /api/token/refresh/` — Refresh JWT access token
- `GET /api/users/me/` — Retrieve authenticated user profile
- `POST /api/auth/register-fcm-token/` — Register device FCM push token
- `GET /api/fcm/status/` & `POST /api/fcm/test-push/` — FCM diagnostics and test push

### Public Endpoints (Unauthenticated)
- `GET /api/public/track-order/` — Track `OtherGoodsOrder` 9-stage status by Order ID or phone
- `POST /api/employee-applications/` — Submit a prospective employee application

### Core Operations (Authenticated)
- `GET / POST /api/devices/` — List, filter, and create devices (plus `/api/export/devices/csv/`)
- `GET / POST /api/shipments/` — Manage inbound shipments and freight batches
- `GET / POST /api/sales/` — Record and list completed sales
- `GET / POST /api/device-sale-requests/` — Employee sale requests & admin approvals
- `GET / POST /api/repairs/` — Manage hardware repair logs
- `GET / POST /api/other-goods/` — Manage 9-stage custom sourcing orders
- `POST /api/sickw/parse-raw/` — Parse raw Sickw/GSX telemetry text
- `GET /api/dashboard/stats/` — Operational dashboard KPIs
- `GET /api/analytics/` — Executive monthly ROI & performance analytics
- `GET /api/sync/status/` — Client synchronization status
- `POST /api/copilot/chat/` — Admin-only Gemini AI Copilot chat

---

## Getting Started

### 1. Backend Setup

```bash
cd backend
python -m venv venv
# Linux/macOS: source venv/bin/activate
# Windows PowerShell: venv\Scripts\Activate.ps1
pip install -r requirements.txt
python manage.py migrate
python manage.py runserver
```

Optional environment variables for production/full features:
- `SECRET_KEY`, `DEBUG`, `ALLOWED_HOSTS`, `CSRF_TRUSTED_ORIGINS`
- `DATABASE_URL` (defaults to local `db.sqlite3` if unset)
- `GEMINI_API_KEY` (enables the Admin AI Copilot)
- `CLOUDINARY_URL` (media storage)
- Firebase Admin credentials (for FCM push notifications)
- `DJANGO_SUPERUSER_USERNAME`, `DJANGO_SUPERUSER_EMAIL`, `DJANGO_SUPERUSER_PASSWORD` (used by `build.sh`)

### 2. Frontend Web Setup

```bash
cd frontend
npm install
npm run dev
```

Vite runs on port `3000` and proxies `/api` requests to `http://127.0.0.1:8000` (`frontend/vite.config.js`).

### 3. Android App Setup

1. Open the `android/` directory in **Android Studio**.
2. Ensure `android/app/google-services.json` is configured for your Firebase project.
3. Review `BASE_URL` in `android/app/src/main/java/com/imei/inventory/data/api/ApiClient.kt` (currently points to `https://gadget-deluxe.onrender.com/`).
4. Sync Gradle and run on a physical Android device (`minSdk 26`, `targetSdk 34`, ABIs `arm64-v8a` / `armeabi-v7a`) to use CameraX, ML Kit barcode/OCR scanning, and biometric unlock.

---

## Deployment (Render)

`render.yaml` defines a PostgreSQL database (`imei-inventory-db`) and a Python web service (`imei-inventory-system`). On deploy, `backend/build.sh`:
1. Installs and builds the React SPA in `frontend/` and copies `dist/index.html` to `backend/templates/index.html`.
2. Installs `backend/requirements.txt`.
3. Runs `collectstatic` and `migrate`.
4. Runs `gunicorn config.wsgi:application --bind 0.0.0.0:$PORT --timeout 120 --workers 2`.

---

## License

Copyright (c) Gadget Deluxe. All rights reserved.
