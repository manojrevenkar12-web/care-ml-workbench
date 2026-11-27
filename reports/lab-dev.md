Dev run: 3 seeds × 12 weeks, 2 annotators × 4 h a day, 800 new dictations a day, new vocabulary from week 6. Mean ± sd across seeds.

| Metric | Generic labelling tool: no model in the loop, weekly export | Model alone: confident predictions skip people | Workbench: suggestions, uncertainty queue, issue triage, targeted review | Ablation: workbench with a first-in-first-out queue | Ablation: workbench without issue triage |
|---|---:|---:|---:|---:|---:|
| Tagger F1 on held-out gold, end of period | 0.976 ± 0.004 | 0.982 ± 0.001 | 0.985 ± 0.002 | 0.983 ± 0.003 | 0.986 ± 0.003 |
| Recall on the new vocabulary, end of period | 0.98 ± 0.01 | 0.99 ± 0.00 | 1.00 ± 0.00 | 0.99 ± 0.01 | 1.00 ± 0.00 |
| Working days until new-vocabulary recall ≥ 0.8 | 19.0 ± 0.0 | 12.0 ± 0.0 | 1.3 ± 1.2 | 8.0 ± 2.0 | 2.0 ± 2.0 |
| Annotator hours until F1 ≥ 0.9 | 279 ± 138 | 250 ± 65 | 176 ± 55 | 261 ± 33 | 208 ± 0 |
| Label errors in training data per 100 entities | 12.6 ± 0.2 | 1.8 ± 0.1 | 2.2 ± 0.1 | 1.3 ± 0.2 | 2.2 ± 0.1 |
| Names typed over placeholders that reached training | 73.0 ± 8.2 | 0.0 ± 0.0 | 0.0 ± 0.0 | 0.0 ± 0.0 | 0.0 ± 0.0 |
| Submissions refused by the PHI rules | 0.0 ± 0.0 | 182.3 ± 21.2 | 162.7 ± 8.1 | 167.3 ± 6.7 | 176.7 ± 11.7 |
| Items labelled because nurses reported an error | 0 ± 0 | 0 ± 0 | 165 ± 269 | 775 ± 240 | 0 ± 0 |
| Items labelled per annotator hour | 23.2 ± 0.0 | 48.7 ± 0.1 | 46.3 ± 0.0 | 52.0 ± 0.1 | 46.3 ± 0.0 |
| Items labelled by people | 11,084 ± 23 | 23,354 ± 29 | 22,189 ± 19 | 24,895 ± 48 | 22,193 ± 17 |
| Items accepted without a person | 0 ± 0 | 6,976 ± 6 | 0 ± 0 | 0 ± 0 | 0 ± 0 |
| Annotation cost per training item (€) | 1.29 ± 0.00 | 0.47 ± 0.00 | 0.65 ± 0.00 | 0.58 ± 0.00 | 0.65 ± 0.00 |

Workbench vs generic tool, per seed on average: new vocabulary learned in 1.3 days vs 19.0 days, 2.2 vs 12.6 label errors per 100 entities, 0 vs 73 names in training data, F1 0.985 vs 0.976.
