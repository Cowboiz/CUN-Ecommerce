# Architecture Diagrams

The design direction is accepted. Implemented so far: the backend skeleton with the two technical modules of section 3, and a frontend skeleton without shop screens.

## 1. System context

```mermaid
flowchart LR
    guest([Guest]) -->|Browses| cun
    customer([Customer]) -->|Buys and tracks orders| cun
    seller([Seller]) -->|Manages shop and orders| cun
    admin([Admin]) -->|Operates the platform| cun
    cun[CUN Marketplace] -->|Redirects customer to pay| vnpay[VNPay sandbox]
    vnpay -->|Signed payment result| cun
    cun -->|Asks for missing results| vnpay
    cun -->|Password reset email| smtp[SMTP server]
```

## 2. Containers

```mermaid
flowchart TB
    browser[Browser: React SPA] -->|HTTPS| nginx[nginx: static files and reverse proxy]
    nginx -->|"/api, HTTP on internal network"| api[Backend: Spring Boot]
    api -->|JDBC| db[(PostgreSQL)]
    api -->|Read and write| images[(Image volume)]
    browser -->|Redirect| vnpay[VNPay sandbox]
    vnpay -->|IPN over HTTPS| nginx
    api -->|Query result, HTTPS| vnpay
    api -->|SMTP| mail[Mail server, Mailpit in development]
```

## 3. Backend modules

**Designed.** An arrow means "depends on". `common` and `config` are left out. No module of this diagram exists in code yet.

```mermaid
flowchart TB
    settlement --> order
    settlement --> seller
    order --> cart
    order --> payment
    order --> inventory
    order --> catalog
    order --> seller
    order --> identity
    cart --> catalog
    cart --> inventory
    inventory --> catalog
    catalog --> seller
    catalog --> identity
    seller --> identity
    identity --> audit
    seller --> audit
    catalog --> audit
    payment --> audit
    order --> audit
```

**Implemented**, checked by the build ([how](../ARCHITECTURE.md#checked-by-the-build)):

```mermaid
flowchart LR
    config --> common
```

## 4. Request lifecycle

```mermaid
sequenceDiagram
    participant B as Browser
    participant N as nginx
    participant S as Security filters
    participant C as Controller
    participant A as Application service
    participant D as Domain
    participant P as PostgreSQL
    B->>N: Request with session cookie and CSRF header
    N->>S: Forward unchanged
    S->>P: Load session
    alt Not authenticated, no role or bad CSRF token
        S-->>B: 401 or 403 problem response
    else Allowed
        S->>C: Continue
        C->>C: Validate request DTO
        C->>A: Call one use case
        A->>P: Begin, load data limited to the owner
        A->>D: Apply business rule
        D-->>A: New state or domain error
        A->>P: Save and commit
        A-->>C: Result
        C-->>B: Response DTO or problem response
    end
```

## 5. Deployment

```mermaid
flowchart TB
    user([Users]) -->|HTTPS 443| nginx
    vnpay[VNPay sandbox] -->|IPN 443| nginx
    subgraph host[Single Linux host, Docker Compose]
        nginx[nginx container] --> backend[Backend container]
        backend --> db[(PostgreSQL container)]
        backend --- images[(Images volume)]
        db --- data[(Database volume)]
        backup[Daily backup job] --> db
        backup --> images
    end
    backup --> offsite[(Backup copy outside the host)]
    ci[GitHub Actions] -->|Publish tested image| registry[(Container registry)]
    registry -->|Pull chosen version| host
```
