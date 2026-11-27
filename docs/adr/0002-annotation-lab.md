# 2. An annotation lab with held-out seeds

Status: accepted

## Context
"Is in-house tooling worth it?" is usually argued from opinion. The lab measures it on a
simulated stream of dictations where the gold is known.

## Decision
- A simulated world: dictations from five facilities with speech-recognition typos, a long tail of
  drugs, negated findings (not labelled by guideline, hard for a one-word-window tagger), and new
  vocabulary from week 6.
- Simulated annotators with their own speed and error rates, faster with suggestions but prone to
  keep a wrong one (anchoring), and occasionally typing a name over a placeholder.
- Five designs on the same world and the same luck: a generic tool (no model in the loop, weekly
  export), the model alone (confident predictions skip people), the workbench, and two ablations.
- The tagger really trains (an averaged perceptron with the served tagger's features and weight
  layout) and is scored on held-out gold.
- Tuning happens on dev seeds 1–3. Held-out seeds 101–105 run once behind `backend/lab/heldout.lock`.

## Consequences
Every number in the README and on the Annotation lab page is generated and checked in CI. The lab
says nothing about real annotators or real dictations; its assumptions are listed in `LabConfig`.
