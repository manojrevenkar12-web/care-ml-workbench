# AGENTS.md

Instructions for anyone, person or coding agent, changing this repository.

## Invariants (a change that breaks one is wrong, whatever the tests say)

1. **No PHI where it does not belong.** People and models only see de-identified text. Every
   task type's validation includes the PHI rules; issue reports and notes are checked too.
2. **Residency before anything else.** EU data is processed in the EU deployment, US data in the
   US one and only with a signed BAA. A training snapshot never mixes regions
   (`TrainingResidency`).
3. **The model drafts, people decide.** Suggestions are pre-labels a person confirms. Nothing a
   model produces enters a training set without a person, except in the lab's deliberately
   named `model-autoaccept` design, which exists to measure what that costs.
4. **Task types are data.** A new kind of labelling work is a registration in
   `workbench.tasks.TaskTypeRegistry`; the UI renders choice types from the spec. Keys
   (`id@version`) and hotkeys are unique; never change a registered version in place.
5. **The audit chain is append-only** and verified on every read.
6. **Numbers are generated.** `reports/lab-*.{json,md}`, the README block between the lab markers
   and `frontend/public/lab/*.json` are written by the lab and checked in CI. Never edit them by hand.
7. **Held-out seeds run once.** Tune the lab on `seeds.dev`. `lab heldout` refuses a second run
   unless `--force --reason=<ADR>`, and the lock records it.
8. **Settings, not constants.** Lab assumptions live in `LabConfig` and `backend/lab/lab.properties`;
   unknown keys are refused.

## Commands

| What | Command |
|---|---|
| Backend build and tests | `gradle -p backend build` (needs Docker for Testcontainers) |
| Lab on dev seeds | `gradle -p backend :lab:run --args=dev` |
| Lab held-out (once) | `gradle -p backend :lab:run --args=heldout` |
| Check generated numbers | `gradle -p backend :lab:run --args=check` |
| Frontend | `cd frontend && npm ci && npm run typecheck && npm test && npm run build` |
| Trainer | `cd trainer && pytest -q tests` |

## Conventions

- Kotlin core is framework-free (JDK + kotlinx-serialization only); Ktor stays in `backend/api`.
- Frontend: feature folders under `src/features/<feature>`, theme tokens in `src/styles.css`
  (no raw colours or sizes in components), every screen handles loading, error with retry, and empty.
- Decisions that change behaviour get an ADR in `docs/adr`.
