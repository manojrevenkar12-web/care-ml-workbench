import { AnimatePresence, motion, useReducedMotion } from "motion/react";
import { useEffect, useState } from "react";
import type { TaskTypeSpec } from "../../lib/types";

/**
 * The generic renderer for any single-choice task type: choices with their hotkeys, an optional
 * note, and nothing type-specific. A new choice type in the Kotlin registry appears here unchanged.
 */
export function ChoiceTask({ spec, onAnswer }: { spec: TaskTypeSpec; onAnswer: (choice: string, note?: string) => void }) {
  const reduce = useReducedMotion();
  const [choice, setChoice] = useState<string | null>(null);
  const [note, setNote] = useState("");

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.target as HTMLElement)?.tagName === "TEXTAREA") return;
      const c = spec.choices.find((x) => x.hotkey === e.key);
      if (c) setChoice(c.key);
      if (e.key === "Enter" && choice) onAnswer(choice, note || undefined);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [spec, choice, note, onAnswer]);

  return (
    <div className="stack">
      <div className="choices" role="radiogroup" aria-label={spec.title}>
        {spec.choices.map((c) => (
          <button key={c.key} role="radio" aria-checked={choice === c.key} className={`choice${choice === c.key ? " on" : ""}`} onClick={() => setChoice(c.key)}>
            <kbd>{c.hotkey}</kbd><span>{c.title}</span>
          </button>
        ))}
      </div>
      {spec.allowsNote && (
        <label className="field">
          <span>Note for the ML team (no names, dates or numbers that identify anyone)</span>
          <textarea rows={2} maxLength={500} value={note} onChange={(e) => setNote(e.target.value)} />
        </label>
      )}
      <div className="row">
        <button className="btn primary" disabled={!choice} onClick={() => choice && onAnswer(choice, note || undefined)}>Submit <kbd>↵</kbd></button>
        <AnimatePresence>
          {choice && (
            <motion.span className="muted small" initial={reduce ? false : { opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }} transition={{ duration: 0.15 }}>
              {spec.choices.find((c) => c.key === choice)?.title}
            </motion.span>
          )}
        </AnimatePresence>
      </div>
    </div>
  );
}
