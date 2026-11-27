// Mirrors the lab's results.json (backend/lab/.../Main.kt, resultsJson). Generated, never hand-edited.
export interface Stat { mean: number | null; sd: number | null; n: number; of: number }

export interface DesignResult {
  name: string;
  label: string;
  metrics: Record<string, Stat>;
  /** [working day, held-out F1, new-vocabulary recall, cumulative annotator hours], mean across seeds */
  daily: [number, number, number, number][];
}

export interface MetricInfo { key: string; title: string; digits: number; lowerIsBetter: boolean }

export interface LabResults {
  run: string;
  seeds: number[];
  config: { weeks: number; daysPerWeek: number; driftWeek: number; itemsPerDay: number; annotators: number; hoursPerAnnotatorPerDay: number; hourlyCostEur: number; targetF1: number; driftRecallTarget: number };
  designs: DesignResult[];
  metrics: MetricInfo[];
}
