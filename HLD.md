# High Level Design (HLD)
## Coffee Vendor — Beverage Ordering System

**Version:** v1.11.0
**Platform:** Android (Kotlin, Jetpack Compose)
**Document Type:** High Level Design

---

## 1. Introduction

### 1.1 Purpose
This document describes the high-level architecture of the Coffee Vendor beverage ordering system — an Android application that lets office employees (**Customers**) order beverages and lets kitchen staff (**Vendors**) manage and fulfill those orders, with real-time status updates.

### 1.2 Scope
Covers system architecture, module decomposition, data design, communication flow, security model, and deployment view. It does not cover low-level class diagrams or detailed API contracts (LLD).

### 1.3 Intended Audience
Developers, architects, QA, and technical reviewers working on or evaluating the Coffee Vendor application.

---

## 2. System Overview

Coffee Vendor is a **single Android application with two role-based experiences** (Customer and Vendor), backed by a local Room database (offline cache) and a remote Supabase (PostgreSQL) backend as the source of truth, synchronized over REST and kept live via a WebSocket connection.

| Aspect | Description |
|---|---|
| Application type | Native Android, single-activity, Compose-based |
| User roles | Customer, Vendor |
| Local persistence | Room (SQLite), DB version 6 |
| Remote persistence | Supabase (PostgreSQL) via REST |
| Real-time channel | OkHttp WebSocket (foreground service) |
| Auth | Custom JWT (HMAC-SHA256) + optional biometric unlock |
| Push notifications | Firebase Cloud Messaging |

---

## 3. Architectural Style

The system follows **MVVM (Model-View-ViewModel)** on the client, with a **repository pattern** mediating between local (Room) and remote (Supabase) data sources, and **remote-first, cache-fallback** synchronization.

```mermaid
flowchart TB
    subgraph Presentation["Presentation Layer (Jetpack Compose)"]
        A1[Auth Screens]
        A2[Customer Screens]
        A3[Vendor Screens]
        A4[Settings Screens]
    end

    subgraph ViewModel["ViewModel Layer (StateFlow)"]
        V1[Auth/Order ViewModels]
    end

    subgraph Domain["Repository / Domain Layer"]
        R1[SupabaseRepository]
        J1[JwtManager]
        B1[BiometricHelper]
    end

    subgraph DataLocal["Local Data Source"]
        L1[(Room DB v6)]
    end

    subgraph DataRemote["Remote Data Source"]
        S1[SupabaseClient - OkHttp REST]
        W1[OrderWebSocketService]
        F1[FCMService]
    end

    subgraph Backend["Supabase Backend (PostgreSQL)"]
        DB1[(users)]
        DB2[(beverages)]
        DB3[(orders)]
    end

    Presentation --> ViewModel --> Domain
    Domain --> L1
    Domain --> S1
    S1 --> DB1 & DB2 & DB3
    W1 <-.->|real-time updates| DB3
    F1 -.->|push notification| Presentation
    J1 --> S1
    B1 --> A1
```

---

## 4. Component View

### 4.1 Presentation Layer (`ui/`)
| Module | Responsibility |
|---|---|
| `auth/LoginScreen`, `SignUpScreen` | Credential + biometric login, customer registration, role-based routing |
| `dashboard/DashboardScreen` | Customer's order list with live status badges |
| `beverages/BeveragePickerScreen` | Beverage catalog grid, sugar-preference filter |
| `orderconfig/OrderConfigScreen` | Delivery location, time, recurrence, instructions; order placement |
| `settings/UserSettingsScreen` | Profile, favorites, biometric toggle, logout |
| `vendor/VendorDashboardScreen` | Order queue management: accept / reject / deliver |
| `vendor/BeverageManageScreen` | Beverage CRUD for vendor |

### 4.2 Application / Domain Layer
| Module | Responsibility |
|---|---|
| `di/AppModule` | Hilt DI bindings for DB, DAOs, Repository |
| `data/remote/SupabaseRepository` | Central business logic: auth, CRUD, sync orchestration |
| `data/remote/SupabaseClient` | Raw OkHttp REST client to Supabase, attaches JWT header |
| `util/JwtManager` | Token generation, validation, refresh (HMAC-SHA256) |
| `util/BiometricHelper` | Wraps AndroidX `BiometricPrompt` |

### 4.3 Data Layer
| Module | Responsibility |
|---|---|
| `data/local/CoffeeDatabase` | Room DB (v6), migration chain v1→v6 |
| `data/local/Daos` / `UserDao` | DAO interfaces for beverages, orders, users |
| `data/local/Entities` / `UserEntity` | Room entities + domain-model mappers |
| `data/model/*` | Domain models: `Beverage`, `Order`, `User`, `Boardroom`, `CreateOrderRequest` |

### 4.4 Background / System Services
| Module | Responsibility |
|---|---|
| `service/OrderWebSocketService` | Foreground service; holds wake lock; maintains live WebSocket for order status push |
| `service/FCMService` | Receives Firebase push notifications for order updates |
| `receiver/BootReceiver` | Restarts the WebSocket service after device reboot |

---

## 5. Key Workflows

### 5.1 Authentication Flow

```mermaid
sequenceDiagram
    actor U as User
    participant UI as Login/SignUp UI
    participant Repo as SupabaseRepository
    participant JWT as JwtManager
    participant SB as Supabase (users table)
    participant Room as Room DB

    U->>UI: Enter credentials (or biometric)
    UI->>Repo: login(userId, password)
    Repo->>SB: Validate credentials
    SB-->>Repo: User record + role
    Repo->>JWT: generate access token (30d) + refresh token (7d)
    JWT-->>Repo: signed tokens
    Repo->>SB: persist tokens
    Repo->>Room: cache user + tokens
    Repo-->>UI: success + role
    UI->>UI: Route to Dashboard (Customer) or VendorDashboard (Vendor)
```

### 5.2 Order Placement & Status Update Flow

```mermaid
sequenceDiagram
    actor C as Customer
    participant OC as OrderConfigScreen
    participant Repo as SupabaseRepository
    participant SB as Supabase (orders)
    participant Room as Room DB
    participant WS as OrderWebSocketService
    actor V as Vendor

    C->>OC: Select beverage, location, time, recurrence
    OC->>Repo: placeOrder(CreateOrderRequest)
    Repo->>SB: INSERT order (status = RECEIVED)
    SB-->>Repo: ack
    Repo->>Room: cache order locally
    Repo-->>OC: order confirmed
    OC-->>C: shown on Dashboard

    Note over WS,V: Vendor dashboard subscribed via WebSocket
    V->>Repo: acceptOrder() / rejectOrder() / deliverOrder()
    Repo->>SB: UPDATE order.status
    SB-->>WS: status change event
    WS-->>C: push update (RECEIVED → PREPARING → OUT_FOR_DELIVERY → SERVED)
```

### 5.3 Data Synchronization Strategy
- **Remote-first:** every write attempts Supabase first.
- **Local fallback:** on failure, the operation is served/queued from Room as an offline cache.
- **Cache refresh:** on successful remote write, Room is updated to mirror Supabase.
- **App startup sync:** beverages and orders are pulled from Supabase to refresh the local cache.

---

## 6. Data Design

### 6.1 Logical Entities

```mermaid
erDiagram
    USERS ||--o{ ORDERS : places
    BEVERAGES ||--o{ ORDERS : "ordered as"

    USERS {
        string user_id PK
        string seat_number PK
        string username
        string emp_id
        string mobile_number
        string password
        string role
        string photo_uri
        string favorite_beverages
        bool is_biometric_enabled
        bool is_logged_in
        string access_token
        string refresh_token
        datetime access_token_expiry
        datetime refresh_token_expiry
    }

    BEVERAGES {
        string beverage_id PK
        string name
        string category
        bool has_sugar_option
        bool is_available
    }

    ORDERS {
        string order_id PK
        string user_id FK
        string beverage_id FK
        int quantity
        string location_type
        string time_slot
        string recurrence_type
        string special_instructions
        string status
    }
```

### 6.2 Storage Model
| Store | Role |
|---|---|
| Room (`coffee_vendor_db`, v6) | Offline cache / local source, 3 tables: `users`, `beverages`, `orders` |
| Supabase (PostgreSQL) | System of record, accessed via REST, RLS currently open ("allow all" — demo mode) |

> **Note:** The `users` table uses a **composite primary key** of `(user_id, seat_number)` rather than `user_id` alone.

### 6.3 Migration History
v1→v2 (add `users`) · v2→v3 (add `userId` to `orders`) · v3→v4 (add `role` to `users`, seed vendor account) · v4→v5 (add JWT token columns) · v5→v6 (composite PK on `users`: `user_id` + `seat_number`)

---

## 7. Integration & Communication

| Channel | Protocol | Purpose |
|---|---|---|
| Supabase REST API | HTTPS (OkHttp) | Auth, CRUD for users/beverages/orders |
| OrderWebSocketService | WebSocket over OkHttp, foreground service + wake lock | Real-time order status push to customers/vendors |
| Firebase Cloud Messaging | Push | Background order-status alerts when app is not foregrounded |
| BootReceiver | Android system broadcast | Restarts WebSocket service after device reboot |

---

## 8. Security Architecture

| Concern | Implementation | Note |
|---|---|---|
| Authentication | Custom JWT, HMAC-SHA256, access (30d) + refresh (7d) tokens | Token validated before every API call; auto-refreshed |
| Biometric unlock | AndroidX `BiometricPrompt`, optional per-user toggle | Convenience layer over password login |
| Transport security | HTTPS enforced via Android network security config | — |
| Secrets | JWT signing secret and Supabase anon key embedded in app source (`JwtManager.kt`, `SupabaseClient.kt`) | ⚠️ Known risk — acceptable for demo, not production-hardened |
| Row Level Security | Supabase RLS set to "allow all" | ⚠️ Demo-only; must be scoped by role before production use |
| Role-based access | Enforced in app logic (Customer vs Vendor screen sets and repository calls) | Not enforced at DB layer currently |

### 8.1 Recommended Hardening (Out of Current Scope, Noted for Future Work)
- Move JWT secret and Supabase keys to a secure backend/config service.
- Enforce RLS policies per role at the Supabase layer.
- Add server-side validation of role claims rather than trusting client-asserted role.

---

## 9. Deployment View

```mermaid
flowchart LR
    subgraph Device["Android Device"]
        App[Coffee Vendor App]
        RoomDB[(Room SQLite)]
        App --> RoomDB
    end

    subgraph Cloud["Supabase Cloud"]
        PG[(PostgreSQL)]
        REST[REST API]
        RT[Realtime/WS Endpoint]
        REST --> PG
    end

    subgraph GoogleCloud["Google / Firebase"]
        FCM[Firebase Cloud Messaging]
    end

    App -- HTTPS REST --> REST
    App -- WebSocket --> RT
    FCM -- Push --> App
```

- **Debug build:** ~54 MB (Compose + Room + OkHttp + Coil + Biometric + Firebase)
- **Release build:** ~25 MB (R8 minified, resources shrunk)
- **Min requirements:** JDK 17, Android SDK 34, Kotlin 1.9.20

---

## 10. Non-Functional Considerations

| Category | Approach |
|---|---|
| Availability | Offline-capable via Room cache; app remains usable if Supabase is briefly unreachable |
| Real-time responsiveness | Foreground WebSocket service + wake lock keeps status updates near-instant while app is open |
| Resilience | Boot receiver restarts background connectivity after device restart |
| Performance | Local Room queries back most UI reads; remote calls are async via ViewModel/StateFlow |
| Maintainability | Clear MVVM + repository separation; Hilt-managed DI |

---

## 11. Traceability to Codebase

| HLD Component | Source Location |
|---|---|
| Presentation Layer | `ui/**` |
| ViewModel Layer | `ui/orderconfig/OrderConfigViewModel.kt` (and screen-local state) |
| Repository / Domain | `data/remote/SupabaseRepository.kt`, `util/JwtManager.kt`, `util/BiometricHelper.kt` |
| Local Data Source | `data/local/**` |
| Remote Data Source | `data/remote/SupabaseClient.kt` |
| Background Services | `service/OrderWebSocketService.kt`, `service/FCMService.kt`, `receiver/BootReceiver.kt` |
| DI | `di/AppModule.kt` |

---

## 12. Open Items / Risks (Carried from Security Policy)

- Embedded secrets (JWT key, Supabase anon key) in client source.
- Supabase RLS currently unrestricted — role enforcement is client-side only.
- No versioned/documented public API contract beyond internal REST calls (would need an LLD/API spec for external integration).

---

*Generated from project README, Developer Guide, Architecture notes, and Security Policy for Coffee Vendor v1.11.0.*
