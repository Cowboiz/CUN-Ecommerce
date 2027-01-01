# Project Overview

CUN is a long-term, multi-vendor e-commerce marketplace that starts with Fashion & Lifestyle: customers buy products from several shops in one checkout, sellers
manage catalog, stock and fulfilment, and administrators run the platform. It is also a portfolio project for
practising production-style Java backend engineering.

## Goals

| Kind | Goal |
|---|---|
| Business | Working buy, sell and operate journeys with reliable stock, order and payment data |
| Engineering | Maintainable, tested, secure modular monolith that can be deployed |
| Learning | Practical Java, Spring, database, security, testing and DevOps experience ([LEARNING_GUIDE.md](LEARNING_GUIDE.md)) |

## The hard problems

The interesting engineering is in a few places, and effort should go there:

1. Two customers buying the last unit at the same moment.
2. A customer pressing "Place order" twice, or a network retry.
3. A payment notification that arrives late, twice, forged, or while the order is expiring.
4. Splitting one checkout across shops while keeping totals and commission exact.
5. Making sure one seller can never see or change another seller's data.

## Current state

M0 (architecture and planning) was closed by the owner on 2026-12-24, M1 (foundation) on 2026-12-26, M2 (accounts) on 2027-01-01. Accounts, sessions, addresses and the audit trail
are implemented. Shops, products, stock, orders and payment are **designed or planned**. The payment gateway will be a sandbox; the project must not be
described as processing real money.

## Document map

| Question | Source of truth |
|---|---|
| What must it do? | [REQUIREMENTS.md](REQUIREMENTS.md), [REQUIREMENTS_TRACEABILITY.md](REQUIREMENTS_TRACEABILITY.md) |
| How is it built? | [ARCHITECTURE.md](ARCHITECTURE.md), [diagrams/](diagrams/) |
| Why this way? | [adr/](adr/README.md) |
| Which versions? | [TECH_STACK.md](TECH_STACK.md) |
| How do checkout and payment stay correct? | [CHECKOUT_AND_PAYMENT.md](CHECKOUT_AND_PAYMENT.md) |
| When is a product public? | [PRODUCT_MODERATION.md](PRODUCT_MODERATION.md) |
| How does it look and behave? | [UI_UX_GUIDELINES.md](UI_UX_GUIDELINES.md), [DESIGN_SYSTEM.md](DESIGN_SYSTEM.md) |
| Which screens and journeys? | [SCREEN_INVENTORY.md](SCREEN_INVENTORY.md), [USER_JOURNEYS.md](USER_JOURNEYS.md) |
| Data, API, security | [DATABASE_DESIGN.md](DATABASE_DESIGN.md), [API_CONTRACT.md](API_CONTRACT.md), [SECURITY.md](SECURITY.md) |
| How do I set up my computer? | [DEVELOPMENT_ENVIRONMENT.md](DEVELOPMENT_ENVIRONMENT.md) |
| How do I run the local database, the backend, the frontend? | [infrastructure/README.md](../infrastructure/README.md), [backend/README.md](../backend/README.md), [frontend/README.md](../frontend/README.md) |
| How do we work and test? | [DEVELOPMENT_WORKFLOW.md](DEVELOPMENT_WORKFLOW.md), [TESTING_STRATEGY.md](TESTING_STRATEGY.md) |
| Which vulnerabilities are accepted for now? | [VULNERABILITY_EXCEPTIONS.md](VULNERABILITY_EXCEPTIONS.md) |
| What comes next? | [ROADMAP.md](ROADMAP.md) (plan), [TASKS.md](TASKS.md) (status), [M3_PLAN.md](M3_PLAN.md) (current milestone, accepted design) with its [decisions](M3_DECISIONS.md), [M2_PLAN.md](M2_PLAN.md) (accounts) |
| How was M2 proven? | [M2_COMPLETION_REPORT.md](M2_COMPLETION_REPORT.md) |
| How is it proven that personal data stays where it belongs? | [M2_PRIVACY_VERIFICATION.md](M2_PRIVACY_VERIFICATION.md) |
| How was M1 built, and what was checked at its end? | [M1_PLAN.md](M1_PLAN.md), [M1_COMPLETION_REPORT.md](M1_COMPLETION_REPORT.md) |
| What is uncertain? | [RISK_REGISTER.md](RISK_REGISTER.md) |
