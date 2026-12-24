# ADR-0001: License and Monorepo Structure

- **Status:** Accepted
- **Date:** 2026-12-24

## Context

The spec left the open-source license to be chosen before implementation and proposed a monorepo containing macOS, Android, Wear OS, protocol schemas, docs, and scripts.

## Decision

- Use the **MIT License** (matching common permissive tooling in this space, including `tejasnafde/macremote`).
- Use a **single monorepo** with shared `protocol/schemas/`, `macos/`, `android/` (housing `:shared-protocol`, `:app`, and `:wear` so Gradle shares protocol code cleanly without duplication), `docs/`, and `scripts/`.

## Consequences

- Contributors and the user can keep Mac, Android, Wear OS, and Protocol v1 in sync atomically.
- Permissive license allows personal, educational, and commercial forks without copyleft overhead.
