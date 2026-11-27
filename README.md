# Care ML Workbench

An internal ML app for a speech-documentation product in elderly care. Nurses dictate care notes; a
speech model transcribes them; a tagger pulls out structured care information (vital signs,
medication, wounds, pain…). This workbench is where the ML team and clinical annotators turn
de-identified transcripts into training data, train and compare models, and try them — without
ever putting protected health information (PHI) at risk.

It covers the whole loop: **HIPAA/GDPR ingest → de-identification → labelling → review →
versioned datasets → training on Kubernetes → evaluation → playground**, with fine-grained
authorisation, a tamper-evident audit log, and per-region data residency.

Version 2 adds what makes an in-house annotation tool good enough that nobody asks for a vendor again:
**task types as data** (a new kind of labelling work is one registration, rendered without new UI),
**ML-issue triage** (nurse corrections become de-identified reports that route the failing cases to
the front of the queue), **US training behind a BAA**, and an **annotation lab** that measures all of
it against a generic labelling tool on the same simulated weeks.

![Annotation lab: held-out results for five ways of running annotation](docs/screenshots/lab.png)

All data in this repository is synthetic. No real person's information is used anywhere.

## What it does

| Area | What happens |
|---|---|
| **Ingest** (Kotlin ETL) | Validates customer exports, rejects tenants in the wrong region (US data needs a signed BAA), detects PHI (names from the record and from context, birth dates, insurance numbers, phone, e-mail, address, room, ages ≥ 90), replaces it with consistent surrogates and per-resident date shifts, checks for leaks, seals the original with AES-256-GCM envelope encryption, queues tasks and writes an audit event. |
| **Annotate** | Correct the transcript, then select words and press 1–0 to label. Replaced identifiers stay highlighted even while typing. Labels follow their words through edits. The current model's predictions appear as dashed suggestions (`A` accepts them). The server refuses any submission that puts PHI back. |
| **Review** | 15% of transcripts are annotated twice. Disagreements go to a reviewer, who compares both versions side by side and saves the one that goes into training. |
| **Explore** | Filter by status, facility, label or text. People with an explicit `phi_viewer` grant can view the original record after giving a reason; every view is audited. |
| **Datasets** | Frozen, versioned snapshots with a SHA-256 manifest. Residents are split into train/dev/test by pseudonym, so nobody appears in two splits. |
| **Training** | Starts an isolated Kubernetes Job (no network, read-only root, non-root, 1 h deadline). Metrics come back through the termination message; the result is registered as a new model version. |
| **Evaluation** | Speech models compared by WER with a 95% paired bootstrap interval and per-facility slices; the tagger scored per label with exact-match precision/recall and its errors shown. |
| **Playground** | Try a model on your own sentence. Text that looks like PHI is refused before it reaches the model. |
| **Task types** | Labelling work as data: care entities, transcript correction, dictation intent, model preference and ML-issue triage are registered types with their own checks and agreement measure. The UI renders choice types from the spec alone. |
| **Issue triage** | Nurse corrections become de-identified issue reports (reports with PHI are refused), cluster by error and term, rank by severity and spread, and route matching items to the front of the queue. An optional Claude summary is checked against the cluster's facts. |
| **US training** | A snapshot trains only where every tenant may be processed: US tenants need a signed BAA and the US runner, and a snapshot never mixes EU and US data. |
| **Audit log** | Hash-chained events (ingest, PHI views, grants, datasets, training), verified on every read. PostgreSQL rejects updates and deletes. |

## Annotation lab: what does the workbench buy?

The lab runs twelve simulated weeks of annotation five ways, on the same dictations, the same
annotators and the same luck. Two annotators work four hours a day; 800 new dictations arrive each
day, more than they can label. From week 6, nurses start using new anticoagulants, a new wound type and
oxygen saturation. The tagger really trains (an averaged perceptron with the served tagger's features
and weight layout) and is scored on held-out gold after every retrain.

| Design | What changes |
|---|---|
| Generic labelling tool | No model in the loop, first in first out, 15% random double annotation, no knowledge of PHI placeholders, weekly export and a week's lag before training |
| Model alone | Like the workbench, but predictions above a confidence margin go to training without a person |
| **Workbench** | Model suggestions, uncertainty-ordered queue, nurse-reported errors routed first, review targeted at confident disagreements, PHI rules, retraining every two days |
| Ablation: FIFO queue | The workbench without active learning |
| Ablation: no triage | The workbench without issue routing |

<!-- lab:begin (generated by the lab's heldout command; do not edit) -->
Held-out run: 5 seeds × 12 weeks, 2 annotators × 4 h a day, 800 new dictations a day, new vocabulary from week 6. Mean ± sd across seeds.

| Metric | Generic labelling tool: no model in the loop, weekly export | Model alone: confident predictions skip people | Workbench: suggestions, uncertainty queue, issue triage, targeted review | Ablation: workbench with a first-in-first-out queue | Ablation: workbench without issue triage |
|---|---:|---:|---:|---:|---:|
| Tagger F1 on held-out gold, end of period | 0.976 ± 0.004 | 0.983 ± 0.001 | 0.984 ± 0.001 | 0.984 ± 0.002 | 0.984 ± 0.001 |
| Recall on the new vocabulary, end of period | 0.98 ± 0.01 | 0.99 ± 0.01 | 1.00 ± 0.00 | 1.00 ± 0.00 | 1.00 ± 0.00 |
| Working days until new-vocabulary recall ≥ 0.8 | 19.0 ± 0.0 | 12.8 ± 1.1 | 1.6 ± 0.9 | 8.8 ± 1.1 | 1.6 ± 0.9 |
| Annotator hours until F1 ≥ 0.9 | 326 ± 71 | 287 ± 0 | 208 ± 0 | 230 ± 55 | 208 ± 0 |
| Label errors in training data per 100 entities | 12.5 ± 0.2 | 1.8 ± 0.1 | 2.2 ± 0.1 | 1.3 ± 0.1 | 2.2 ± 0.1 |
| Names typed over placeholders that reached training | 65.0 ± 10.7 | 0.0 ± 0.0 | 0.0 ± 0.0 | 0.0 ± 0.0 | 0.0 ± 0.0 |
| Submissions refused by the PHI rules | 0.0 ± 0.0 | 172.8 ± 10.5 | 171.2 ± 11.4 | 181.8 ± 9.4 | 171.2 ± 11.4 |
| Items labelled because nurses reported an error | 0 ± 0 | 0 ± 0 | 0 ± 0 | 561 ± 76 | 0 ± 0 |
| Items labelled per annotator hour | 23.3 ± 0.0 | 48.8 ± 0.1 | 46.3 ± 0.1 | 51.8 ± 0.2 | 46.3 ± 0.1 |
| Items labelled by people | 11,111 ± 15 | 23,370 ± 64 | 22,173 ± 65 | 24,792 ± 97 | 22,173 ± 65 |
| Items accepted without a person | 0 ± 0 | 6,980 ± 7 | 0 ± 0 | 0 ± 0 | 0 ± 0 |
| Annotation cost per training item (€) | 1.29 ± 0.00 | 0.47 ± 0.00 | 0.65 ± 0.00 | 0.58 ± 0.00 | 0.65 ± 0.00 |

Workbench vs generic tool, per seed on average: new vocabulary learned in 1.6 days vs 19.0 days, 2.2 vs 12.5 label errors per 100 entities, 0 vs 65 names in training data, F1 0.984 vs 0.976.
<!-- lab:end -->

What the numbers say (held-out seeds 101–105):

- **The fast loop is the biggest win.** After the new drugs appear, the workbench learns them in
  about 1.6 working days. The generic tool needs 19: its labels reach training only after a weekly
  export and a week's lag. The model-alone design takes 12.8, because confident pre-drift
  predictions crowd out the items that matter.
- **Suggestions double throughput, but anchoring is real.** People label about 46 items an hour from
  suggestions, against 23 from scratch, and leave 2.2 label errors per 100 entities against 12.5.
  The uncertainty queue picks harder items (negated findings, new words), where a wrong suggestion
  is kept more often. That is why the FIFO ablation has fewer label errors (1.3) but learns the new
  vocabulary far later (8.8 days).
- **The PHI rules matter more than any model.** In a tool that does not know the placeholders, an
  average of 65 names per seed reached training data. In every workbench design, the real
  `AnnotationRules` refused about 170 such submissions and none got through.
- **Triage added nothing on top of the uncertainty queue here.** By the time two nurses had reported
  the same error, the queue had already chosen those items, so the full workbench routed none and
  matches its no-triage ablation exactly. With a FIFO queue, triage routed 561 items. It is built
  for errors the model is confident about, which this world does not contain. This is a null
  result, not a win.
- **End-of-period F1 hardly separates the designs** (0.976–0.984). Speed, label quality and leaks
  do. The ceiling comes from negated findings the small tagger cannot see.

## Architecture

```mermaid
flowchart LR
  subgraph Region["One AWS region per jurisdiction (eu-central-1 · us-east-1)"]
    S3[(S3 inbox<br/>KMS)] --> ETL[Kotlin ETL<br/>CronJob]
    ETL --> PG[(RDS PostgreSQL<br/>items · sealed PHI · tasks · audit)]
    Web[React SPA<br/>nginx] --> API[Ktor API]
    API --> PG
    API --> FGA[OpenFGA]
    API -- creates Job --> K8s[Kubernetes API]
    K8s --> Train[Trainer Job<br/>no egress]
    API --- EFS[(EFS · de-identified<br/>datasets & models)]
    Train --- EFS
    API -. OTLP .-> LGTM[Grafana LGTM]
  end
  IdP[Company IdP<br/>OIDC + PKCE] --> Web
```

- **`backend/core`** — the domain, framework-free Kotlin: PHI detection and de-identification,
  vault, audit chain, authorisation model, annotation rules and agreement, datasets, evaluation,
  the tagger's inference, training state machine, Kubernetes runner, stores (in-memory and
  PostgreSQL).
- **`backend/api`** — Ktor 3: JWT auth against the IdP's JWKS (a dev-only HS256 token endpoint is
  refused in production), OpenFGA checks, status pages that never echo PHI, call IDs, JSON logs
  without bodies, Prometheus metrics, OpenTelemetry agent in the image.
- **`backend/etl`** — the ingest CLI that runs as a CronJob.
- **`trainer`** — Python: hashed features + multinomial logistic regression, exported as base64
  float32 and served from Kotlin. A parity fixture proves both sides compute identical features
  and predictions.
- **`frontend`** — React 19 + TypeScript, TanStack Query, React Router. Self-hosted fonts (no
  requests to Google from a health-data app), strict CSP.
- **`fga/model.fga`** — the authorisation model. Admins inherit reviewer and annotator rights;
  `phi_viewer` is an explicit grant *and* requires tenant membership — admins do not get PHI
  implicitly.
- **`deploy/`** — Kustomize (EU/US overlays), Terraform (EKS, RDS, KMS, EFS, S3, IRSA), and the
  compose stack's Grafana dashboard and alert rules.

## Measured on the demo data

The demo seed generates 900 synthetic records for three tenants, then a simulated annotation team
works through the north project. Numbers below are from that run and from CI.

| | |
|---|---|
| Ingest | 600 records accepted, 300 quarantined (US tenant without BAA), 2,437 PHI spans replaced, 0 leaks after de-identification |
| Annotator agreement (34 double-annotated) | entity F1 0.84 exact / 0.88 overlap, token Cohen's κ 0.87 |
| Speech models (255 reviewed transcripts) | WER 10.8% → 4.5%, difference −6.3 pts, 95% CI −7.5 to −5.1; the weakest facility improves most (17.4% → 3.8%) |
| Entity tagger (test split: 21 transcripts, 95 entities) | F1 0.897, precision 0.879, recall 0.916; trains in under 2 s |
| Tests | 46 core (16 for task types, triage, US training and the lab), 12 API/integration (PostgreSQL and OpenFGA via Testcontainers; 98 authorisation checks agree between the local evaluator and the real OpenFGA server), 4 trainer, 17 frontend unit/component, 6 end-to-end in a browser against the real API |

<p>
<img src="docs/screenshots/review.png" width="49%" alt="Review: two annotators' versions side by side" />
<img src="docs/screenshots/evaluate.png" width="49%" alt="Evaluation: WER with bootstrap interval and per-label scores" />
</p>

## Run it

```bash
docker compose up --build
# web      http://localhost:8081   (pick a demo person: anna annotates, rita reviews, dora may view PHI, olivia administers)
# Grafana  http://localhost:3000   (dashboard "Care ML Workbench — service", alert rules provisioned)
```

Without Docker:

```bash
cd backend && gradle :api:run   # with DEV_AUTH=true SEED_DEMO=true TRAINER_MODE=local
cd frontend && npm ci && npm run dev
```

The annotation lab (dev seeds for tuning; held-out seeds once, behind `backend/lab/heldout.lock`):

```bash
gradle -p backend :lab:run --args=dev       # writes reports/lab-dev.{json,md}
gradle -p backend :lab:run --args=heldout   # once: reports/lab-heldout.*, the README block, the dashboard data
gradle -p backend :lab:run --args=check     # CI: lock hash, README block and dashboard data agree
```

Tests: `gradle build` in `backend/` (needs Docker for Testcontainers), `pytest trainer/tests`,
`npm test` and `npx playwright test` in `frontend/`.

## How PHI is kept out of places it shouldn't be

1. Residency is checked before anything is stored; a tenant's records only enter its own region,
   and US tenants need a signed BAA.
2. Everything people and models see is de-identified. Surrogates are deterministic per tenant
   (HMAC), never equal any real name in the record, and dates move by a per-resident offset so
   intervals stay true.
3. After de-identification the detector runs again; a hit quarantines the record instead of
   storing it.
4. The original is sealed with a per-record data key (AES-256-GCM, tenant and record bound as
   associated data). Opening it needs the `phi_viewer` grant, tenant membership and a written
   reason, and it is audited.
5. Annotations, playground input and error messages are checked so PHI cannot come back in
   through the UI.
6. Training pods only see the de-identified dataset volume and have no network.

## Honest limits

- The data is synthetic, generated to look like German care documentation with realistic ASR
  errors. Real dictations are messier; the PHI detector would need evaluation on real,
  consented data before use.
- The tagger is a deliberately small model (hashed features + logistic regression) so the
  focus stays on the platform. It does well on the demo distribution and noticeably worse on
  free text that doesn't look like it.
- The application's envelope keys come from the environment (Secrets Manager via External
  Secrets in the cluster). `KeyProvider` is the seam for an AWS KMS provider; that provider is
  not implemented here.
- Terraform and the Kubernetes manifests are validated in CI (`terraform validate`,
  kubeconform, image builds) but have not been applied to a real AWS account.
- Only one model type is trainable; the Job runner and registry are generic. Task types are generic
  for single-choice work; span and transcript types use the transcript editor.
- The annotation lab is a simulation. Annotator speed, error rates, anchoring on suggestions, typos,
  negations and the drift are assumptions in `LabConfig` and `backend/lab/lab.properties`, not
  measurements of voize's annotators or dictations. It compares workflows; it does not predict a
  real team's numbers. The tagger is small, so its F1 ceiling (negated findings out of its one-word
  window) is a property of the model, not of the workflow.

## License

MIT
