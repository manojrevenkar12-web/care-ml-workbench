# 3. Nurse-reported errors route items to the front of the queue

Status: accepted

## Context
Active learning picks items the model is unsure about. It does not pick items the model is sure
about and wrong on, and it does not know which errors hurt nurses.

## Decision
- A nurse's correction becomes a de-identified issue report; reports with PHI are refused.
- Reports cluster by kind, label and number-normalised term; clusters rank by frequency × clinical
  severity (medication and dosage highest) × spread across facilities.
- Clusters with two or more reports in the last ten days route up to 25 matching unlabelled items
  each to the front of the queue.
- A language model may write the cluster summary; it decides nothing, and a summary with a number
  or term the cluster does not hold is replaced by the template.

## Consequences
The lab's `workbench-no-triage` ablation shows what triage adds on top of uncertainty sampling.
