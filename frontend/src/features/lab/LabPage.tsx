import { motion, useReducedMotion } from "motion/react";
import { PageHead } from "../../components/ui";
import { LineChart } from "./LineChart";
import { colorOf, shortOf } from "./series";
import type { LabResults, Stat } from "./types";
import { NoResults, useLabResults } from "./useLabResults";

const fmt = (s: Stat | undefined, digits: number) => {
  if (!s || s.mean === null) return "never";
  const v = s.mean.toLocaleString("en-GB", { minimumFractionDigits: digits, maximumFractionDigits: digits });
  return s.n < s.of ? `${v} (${s.n} of ${s.of})` : v;
};

/** The annotation lab's held-out results: what each way of running annotation bought, on the same simulated weeks. */
export function LabPage() {
  const q = useLabResults();
  return (
    <>
      <PageHead
        title="Annotation lab"
        intro="Five ways to run annotation on the same simulated twelve weeks: the same dictations, annotators and luck. Midway, nurses start using new drugs and a new wound type. Numbers are the held-out seeds, run once."
      />
      {q.isPending && <LabSkeleton />}
      {q.error instanceof NoResults && (
        <div className="empty"><h2>No held-out results yet</h2><p className="muted">Run the lab once: <code>gradle -p backend :lab:run --args=heldout</code>. It writes this page's data.</p></div>
      )}
      {q.error && !(q.error instanceof NoResults) && (
        <div className="note error" role="alert">
          {q.error.message} <button className="btn quiet" onClick={() => q.refetch()}>Try again</button>
        </div>
      )}
      {q.data && <LabBody data={q.data} />}
    </>
  );
}

function LabSkeleton() {
  return (
    <div className="stack" aria-busy="true" aria-label="Loading the lab results">
      <div className="tiles">{[0, 1, 2, 3].map((i) => <div key={i} className="tile skeleton" />)}</div>
      <div className="panel skeleton" style={{ height: "var(--chart-h)" }} />
    </div>
  );
}

function LabBody({ data }: { data: LabResults }) {
  const reduce = useReducedMotion();
  const wb = data.designs.find((d) => d.name === "workbench");
  const gen = data.designs.find((d) => d.name === "generic-tool");
  if (!wb || !gen || data.designs.length === 0) {
    return <div className="empty"><h2>The results file has no workbench or generic-tool run</h2></div>;
  }
  const driftDay = data.config.driftWeek * data.config.daysPerWeek;
  const tile = (key: string, title: string, digits: number, unit = "") => ({ key, title, digits, unit });
  const tiles = [
    tile("daysToDriftRecovery", "Working days to learn the new vocabulary", 1),
    tile("trainingErrorsPer100", "Label errors per 100 entities in training data", 1),
    tile("phiLeaksInTraining", "Names typed over placeholders that reached training", 0),
    tile("hoursToTargetF1", `Annotator hours until F1 ≥ ${data.config.targetF1}`, 0, " h"),
  ];
  return (
    <div className="stack lab">
      <motion.div className="tiles" initial={reduce ? false : "hidden"} animate="show" variants={{ show: { transition: { staggerChildren: 0.05 } } }}>
        {tiles.map((t) => (
          <motion.div key={t.key} className="tile" variants={{ hidden: { opacity: 0, y: 8 }, show: { opacity: 1, y: 0, transition: { duration: 0.25, ease: [0.2, 0, 0, 1] } } }}>
            <span className="k">{t.title}</span>
            <span className="v num"><b style={{ color: colorOf("workbench") }}>{fmt(wb.metrics[t.key], t.digits)}{t.unit}</b><span className="vs"> vs </span><b style={{ color: colorOf("generic-tool") }}>{fmt(gen.metrics[t.key], t.digits)}{t.unit}</b></span>
            <span className="h">Workbench vs generic labelling tool</span>
          </motion.div>
        ))}
      </motion.div>

      <div className="panel panel-pad">
        <LineChart title="Recall on the new vocabulary, by working day" designs={data.designs} field={2} markerDay={driftDay}
          markerLabel="new drugs appear" target={data.config.driftRecallTarget} format={(v) => v.toFixed(2)} />
      </div>
      <div className="panel panel-pad">
        <LineChart title="Tagger F1 on held-out gold, by working day" designs={data.designs} field={1} markerDay={driftDay}
          markerLabel="new drugs appear" target={data.config.targetF1} format={(v) => v.toFixed(2)} />
      </div>

      <div className="panel">
        <table className="table">
          <thead>
            <tr><th>Metric</th>{data.designs.map((d) => <th key={d.name} className="r"><span className="swatch" style={{ background: colorOf(d.name) }} />{shortOf(d.name)}</th>)}</tr>
          </thead>
          <tbody>
            {data.metrics.map((m) => {
              const vals = data.designs.map((d) => d.metrics[m.key]?.mean).filter((v): v is number => v !== null && v !== undefined);
              const best = vals.length ? (m.lowerIsBetter ? Math.min(...vals) : Math.max(...vals)) : null;
              return (
                <tr key={m.key}>
                  <td>{m.title}</td>
                  {data.designs.map((d) => {
                    const s = d.metrics[m.key];
                    return <td key={d.name} className={`r${s?.mean === best && best !== null ? " best" : ""}`}>{fmt(s, m.digits)}</td>;
                  })}
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
      <p className="muted small">
        Simulated: {data.config.weeks} weeks, {data.config.annotators} annotators × {data.config.hoursPerAnnotatorPerDay} h a day, {data.config.itemsPerDay} new dictations a day,
        seeds {data.seeds.join(", ")}. Annotators, typos, negations and the drift are assumptions written down in <code>backend/lab/lab.properties</code> and <code>LabConfig</code>.
      </p>
    </div>
  );
}
