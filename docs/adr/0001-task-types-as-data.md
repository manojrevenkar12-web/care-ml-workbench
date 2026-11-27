# 1. Task types are data, not screens

Status: accepted

## Context
The annotation tool started with one task (transcript correction plus entity spans). The ML team
needs more kinds of labelling work: dictation intent, model comparisons, triage of reported
errors. Building a screen per type is what makes in-house tools fall behind vendors.

## Decision
- A task type is a `TaskTypeSpec` (answer kind, choices with hotkeys, agreement measure, double
  annotation rate) plus validation, registered under a unique `id@version`.
- The API serves the registry at `/api/task-types`; the UI renders every single-choice type from
  its spec with one generic component.
- Every type's validation includes the PHI rules; free-text notes are checked like transcripts.
- A registered version never changes; a changed type is a new version.

## Consequences
New choice types need no frontend work. Span and transcript types still use the transcript editor.
