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
