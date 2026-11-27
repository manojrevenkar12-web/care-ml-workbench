import { useQuery } from "@tanstack/react-query";
import { motion, useReducedMotion } from "motion/react";
import { useState } from "react";
import { ErrorNote, PageHead, pct } from "../../components/ui";
import { api } from "../../lib/api";
import type { TaskTypeSpec } from "../../lib/types";
import { ChoiceTask } from "./ChoiceTask";

/** What each type's preview shows: de-identified sample input, like the queue would serve it. */
const SAMPLE: Record<string, { a: string; b?: string }> = {
  "dictation-intent": { a: "Bei Frau [NAME]: Apixaban 5 mg morgens gegeben. Trinkmenge 1200 ml." },
  "model-preference": { a: "A: Bei Frau [NAME]: Metamizol 500 mg verabreicht.", b: "B: Bei Frau [NAME]: Metamizon 500 mg verreicht." },
  "ml-issue": { a: "App output: Ramipril 5 mg [MEDICATION] · nurse correction: Ulcus cruris am Unterschenkel links [WOUND] was missing" },
};

const AGREEMENT: Record<TaskTypeSpec["agreement"], string> = {
  SPAN_F1: "span F1", ONE_MINUS_WER: "1 − WER", COHENS_KAPPA: "Cohen's κ",
};

/** The task-type registry: every kind of labelling work the workbench serves, and a live preview of choice types. */
export function TaskTypesPage() {
  const reduce = useReducedMotion();
  const q = useQuery({ queryKey: ["task-types"], queryFn: api.taskTypes });
  const [selected, setSelected] = useState<string | null>(null);
  const [answered, setAnswered] = useState<string | null>(null);

  return (
    <>
      <PageHead title="Task types" intro="Labelling work is data, not screens: each type declares its answer, its checks and its agreement measure, and choice types render here without new UI code." />
      {q.isPending && <div className="type-grid" aria-busy="true">{[0, 1, 2].map((i) => <div key={i} className="panel skeleton type-skel" />)}</div>}
      {q.error && <div className="stack"><ErrorNote error={q.error} /><button className="btn" onClick={() => q.refetch()}>Try again</button></div>}
      {q.data && q.data.length === 0 && <div className="empty"><h2>No task types registered</h2></div>}
      {q.data && q.data.length > 0 && (() => {
        const spec = q.data.find((s) => s.key === selected) ?? q.data.find((s) => s.answer === "SINGLE_CHOICE") ?? q.data[0];
        const sample = SAMPLE[spec.id];
        return (
          <div className="type-layout">
            <ul className="type-list" aria-label="Registered task types">
              {q.data.map((s) => (
                <li key={s.key}>
                  <button className={`type-card${s.key === spec.key ? " on" : ""}`} onClick={() => { setSelected(s.key); setAnswered(null); }}>
                    <span className="mono small muted">{s.key}</span>
                    <b>{s.title}</b>
                    <span className="small muted">{s.answer === "SINGLE_CHOICE" ? `${s.choices.length} choices` : s.answer === "SPANS" ? "transcript + entity spans" : "transcript"} · agreement {AGREEMENT[s.agreement]} · {pct(s.doubleAnnotationRate, 0)} double-annotated</span>
                  </button>
                </li>
              ))}
            </ul>
            <motion.section key={spec.key} className="panel panel-pad stack" initial={reduce ? false : { opacity: 0, x: 6 }} animate={{ opacity: 1, x: 0 }} transition={{ duration: 0.2, ease: [0.2, 0, 0, 1] }}>
              <div><h2>{spec.title}</h2><p className="muted">{spec.instructions}</p></div>
              {spec.answer === "SINGLE_CHOICE" ? (
                <>
                  {sample && <div className="sample">{sample.a}{sample.b && <><br />{sample.b}</>}</div>}
                  <ChoiceTask spec={spec} onAnswer={(c) => setAnswered(c)} />
                  {answered && <div className="note" role="status">Preview only: “{spec.choices.find((c) => c.key === answered)?.title}” would be checked by the server's rules for {spec.key} and stored with the item.</div>}
                </>
              ) : (
                <p className="muted">This type uses the transcript editor on the Annotate page; its checks keep every placeholder and refuse anything that looks like PHI.</p>
              )}
            </motion.section>
          </div>
        );
      })()}
    </>
  );
}
