# Gadget Deluxe — Device Inventory, Sourcing & Order Tracking Platform

A full-stack electronics procurement, IMEI inventory lifecycle, repair, and custom order tracking system built for cross-border operations across **Web (React + Django)** and **Mobile (Native Android)**.

> **Live Demo Notice:** The production management portal is actively used for live business operations and is restricted to authorized staff. To explore and evaluate the Admin Panel without credentials, please visit the interactive demo:  
> **https://gadgetdeluxe.store/demo** (powered by isolated sample data).

---

## Live Links

| Resource | URL | Access |
|---|---|---|
| **Admin Panel Demo** | https://gadgetdeluxe.store/demo | Public (Sample Data) |
| **Public Storefront** | https://gadgetdeluxe.store | Public |
| **Order Tracking** | https://gadgetdeluxe.store/track | Public |
| **Production Workspace** | https://gadgetdeluxe.store/login | Authorized Staff Only |

---

## Architecture & Tech Stack

- **Backend (`backend/`):** Django 5, Django REST Framework, SimpleJWT, OpenAPI (`drf-spectacular`), PostgreSQL / SQLite, Cloudinary, Firebase Cloud Messaging (FCM), and Google Gemini AI Copilot.
- **Frontend (`frontend/`):** React 18, Vite 5, Material UI (MUI v5), React Router v6, and Axios. Includes an in-memory mock adapter (`frontend/src/utils/demoMockData.js`) for `/demo`.
- **Android (`android/`):** Kotlin, Jetpack Compose (Material 3), Retrofit, Room, CameraX + ML Kit (barcode/OCR), Biometric auth, and FCM.
- **Deployment:** Render (`render.yaml`, `backend/build.sh`) with WhiteNoise serving the compiled React SPA.

---

## Core Modules

- **Device Inventory (`apps.inventory`):** IMEI/serial tracking, hardware & battery health telemetry, variant/status lifecycle, custody tracking, and CSV export.
- **B2B Wholesale:** Isolated tracking for client-funded wholesale lots and deliveries.
- **Custom Orders (`apps.orders`):** 9-stage sourcing pipeline (`ORDER_CONFIRMED` → `DELIVERED`) with public tracking at `/track`.
- **Shipments & Sales (`apps.shipments`, `apps.sales`):** Batch freight cost distribution, automated net profit calculation, and staff sale approval queues.
- **Repairs & GSX Parser (`apps.repairs`, `apps.sickw`):** Repair lab timelines and raw Sickw/GSX telemetry parsing.
- **AI Admin Copilot (`apps.copilot`):** Admin-only Gemini assistant for querying inventory and operational metrics.

---

## Local Setup

### Backend
```bash
cd backend
python -m venv venv
# Windows: venv\Scripts\Activate.ps1 | Linux/macOS: source venv/bin/activate
pip install -r requirements.txt
python manage.py migrate
python manage.py runserver
```

### Frontend
```bash
cd frontend
npm install
npm run dev
```

### Android
Open `android/` in **Android Studio**, add `android/app/google-services.json`, and run on a physical device (`minSdk 26`, `targetSdk 34`).

---

## License

Copyright (c) Gadget Deluxe. All rights reserved.
