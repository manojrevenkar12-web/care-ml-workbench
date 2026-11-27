// One colour per design, from the theme tokens in styles.css; the workbench keeps the accent.
export const SERIES: Record<string, string> = {
  "generic-tool": "var(--series-generic)",
  "model-autoaccept": "var(--series-auto)",
  workbench: "var(--series-workbench)",
  "workbench-fifo": "var(--series-fifo)",
  "workbench-no-triage": "var(--series-notriage)",
};

export const SHORT: Record<string, string> = {
  "generic-tool": "Generic tool",
  "model-autoaccept": "Model alone",
  workbench: "Workbench",
  "workbench-fifo": "Workbench, FIFO queue",
  "workbench-no-triage": "Workbench, no triage",
};

export const colorOf = (name: string) => SERIES[name] ?? "var(--faint)";
export const shortOf = (name: string) => SHORT[name] ?? name;
