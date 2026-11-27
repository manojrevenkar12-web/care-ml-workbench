# 4. Training on US data: BAA, US runner, one region per snapshot

Status: accepted

## Decision
`TrainingResidency.check` runs when a job is created and before the runner submits it: every
tenant in the snapshot needs a residency policy, a snapshot never mixes EU and US tenants, and US
tenants need a signed BAA and the US runner.

## Consequences
US training is unblocked for tenants with a BAA without any path where EU and US data meet.
