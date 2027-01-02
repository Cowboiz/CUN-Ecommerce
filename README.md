# CUN E-commerce

A multi-vendor marketplace, starting with Fashion & Lifestyle, designed for Spring Boot, React and PostgreSQL.

> **Status: M0 (architecture and planning), M1 (foundation) and M2 (accounts) are complete, M2 with [open limits](docs/M2_COMPLETION_REPORT.md#23-decision); M3 (sellers and catalog) has an accepted design, and its first task is in progress.** The repository contains design
> documents, the backend with accounts, sessions and an audit trail, and the frontend with the pages for them. Everything runs
> in containers with one command. People can register, log in, reset and change their password, and manage their profile and addresses. There is no shop yet.

## Planned highlights

- Modular monolith with automatically verified module boundaries
- Stock reservation designed to prevent overselling
- One checkout split across several shops, protected against duplicate requests
- Sandbox payment confirmed only by signed server-to-server messages
- Reviewed products, with categories that can grow beyond fashion

These are design goals, not finished features.

## Start here

1. [Project overview and document map](docs/PROJECT_OVERVIEW.md)
2. [Requirements](docs/REQUIREMENTS.md) and [open questions](docs/RISK_REGISTER.md)
3. [Architecture](docs/ARCHITECTURE.md) and [decisions](docs/adr/README.md)
4. [Checkout and payment](docs/CHECKOUT_AND_PAYMENT.md)
5. [UI/UX direction](docs/UI_UX_GUIDELINES.md) and [design system](docs/DESIGN_SYSTEM.md)
6. [Roadmap](docs/ROADMAP.md), [task status](docs/TASKS.md) and [M1 report](docs/M1_COMPLETION_REPORT.md)

[![CI](https://github.com/Cowboiz/CUN-Ecommerce/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Cowboiz/CUN-Ecommerce/actions/workflows/ci.yml)

To only **try** CUN you need Docker: PowerShell 7: [initialise your copy and start the complete system](infrastructure/README.md#first-start), then open <http://localhost:8088>.

To work on it, follow [Development environment](docs/DEVELOPMENT_ENVIRONMENT.md); then [initialise your copy and start the database](infrastructure/README.md#first-start) and
[build and run the backend](backend/README.md) and the [frontend](frontend/README.md). Contributors and AI agents follow
[AGENTS.md](AGENTS.md).
