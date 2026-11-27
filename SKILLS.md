# SKILLS.md — repeatable tasks

## Add a task type
1. Choice task: add a `TaskTypeSpec` (unique `id@version`, unique hotkeys) and register a
   `ChoiceTaskType` in `TaskTypeRegistry.BUILT_IN`. Other answers: implement `TaskType`.
2. Validation must call the PHI rules (`AnnotationRules` or `checkNote`).
3. Add a case to `TaskTypesTest` and the API test's expected key list.
4. Run the lab's `check` so `frontend/public/lab/task-types.json` is regenerated (`dev` writes it).

## Change a lab assumption
1. Change `LabConfig` defaults or `backend/lab/lab.properties`.
2. Run `lab dev`, compare `reports/lab-dev.md`.
3. Held-out runs again only with `--force --reason=<ADR>` and a new ADR.

## Triage a cluster of nurse-reported errors
1. Read the cluster in the triage output: kind, label, term, reports, facilities.
2. Routed items are already at the front of the annotation queue; check they reach a dataset.
3. Retrain, then compare the cluster's term on the Evaluation page before closing it.

## Run training on US data
1. The tenant needs `baaSigned = true` and the snapshot only US tenants.
2. Start the job in the US deployment; `TrainingResidency` refuses anything else.
