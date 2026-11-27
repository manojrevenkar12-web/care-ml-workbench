import { motion, useReducedMotion } from "motion/react";
import { useId, useMemo, useState } from "react";
import { colorOf, shortOf } from "./series";
import type { DesignResult } from "./types";

const W = 720;
const H = 260;
const PAD = { top: 16, right: 150, bottom: 30, left: 44 };

interface Props {
  title: string;
  designs: DesignResult[];
  /** index into each daily tuple: 1 = F1, 2 = new-vocabulary recall */
  field: 1 | 2;
  markerDay?: number;
  markerLabel?: string;
  target?: number;
  format: (v: number) => string;
}

/**
 * One measure per working day for every design, with the drift marked and a hover readout.
 * Direct labels at the line ends carry identity; colour is never the only cue.
 */
export function LineChart({ title, designs, field, markerDay, markerLabel, target, format }: Props) {
  const reduce = useReducedMotion();
  const clip = useId();
  const [hover, setHover] = useState<number | null>(null);
  const days = designs[0]?.daily.length ?? 0;
  const values = designs.flatMap((d) => d.daily.map((p) => p[field]));
  const hi = 1;
  const min = Math.min(...values, target ?? 1);
  // ticks on round values: the smallest step that gives at most six of them, axis starting on a tick
  const step = [0.05, 0.1, 0.2, 0.25].find((st) => (hi - min) / st <= 5) ?? 0.5;
  const lo = Math.max(0, Math.round(Math.floor(min / step) * step * 100) / 100);
  const x = (d: number) => PAD.left + (d / Math.max(1, days - 1)) * (W - PAD.left - PAD.right);
  const y = (v: number) => PAD.top + (1 - (v - lo) / (hi - lo)) * (H - PAD.top - PAD.bottom);
  const ticks = useMemo(() => {
    const out: number[] = [];
    for (let v = lo; v <= hi + 1e-9; v += step) out.push(Math.round(v * 100) / 100);
    return out;
  }, [lo, step]);
  // the workbench is drawn last so an identical ablation never hides it
  const drawOrder = [...designs].sort((a, b) => Number(a.name === "workbench") - Number(b.name === "workbench"));

  // direct labels: spread apart so they never overlap
  const ends = designs.map((d) => ({ name: d.name, y: y(d.daily[days - 1]?.[field] ?? lo) })).sort((a, b) => a.y - b.y);
  for (let i = 1; i < ends.length; i++) if (ends[i].y - ends[i - 1].y < 15) ends[i].y = ends[i - 1].y + 15;

  const onMove = (e: React.MouseEvent<SVGRectElement>) => {
    const box = e.currentTarget.getBoundingClientRect();
    const px = ((e.clientX - box.left) / box.width) * (W - PAD.left - PAD.right);
    setHover(Math.max(0, Math.min(days - 1, Math.round((px / (W - PAD.left - PAD.right)) * (days - 1)))));
  };

  return (
    <figure className="chart">
      <figcaption>{title}</figcaption>
      <svg viewBox={`0 0 ${W} ${H}`} role="img" aria-label={title}>
        <defs><clipPath id={clip}><rect x={PAD.left} y={0} width={W - PAD.left - PAD.right} height={H} /></clipPath></defs>
        {ticks.map((t) => (
          <g key={t}>
            <line className="grid" x1={PAD.left} x2={W - PAD.right} y1={y(t)} y2={y(t)} />
            <text className="tick" x={PAD.left - 8} y={y(t) + 4} textAnchor="end">{format(t)}</text>
          </g>
        ))}
        {Array.from({ length: Math.floor(days / 5) + 1 }, (_, w) => w * 5).filter((d) => d < days).map((d) => (
          <text key={d} className="tick" x={x(d)} y={H - 8} textAnchor="middle">{d === 0 ? "week 1" : `${d / 5 + 1}`}</text>
        ))}
        {target !== undefined && <line className="target" x1={PAD.left} x2={W - PAD.right} y1={y(target)} y2={y(target)} />}
        {markerDay !== undefined && (
          <g className="marker">
            <line x1={x(markerDay)} x2={x(markerDay)} y1={PAD.top} y2={H - PAD.bottom} />
            <text x={x(markerDay) + 6} y={H - PAD.bottom - 8}>{markerLabel}</text>
          </g>
        )}
        <g clipPath={`url(#${clip})`}>
          {drawOrder.map((d, i) => {
            const path = d.daily.map((p, k) => `${k ? "L" : "M"}${x(p[0]).toFixed(1)},${y(p[field]).toFixed(1)}`).join("");
            return (
              <motion.path
                key={d.name}
                d={path}
                fill="none"
                stroke={colorOf(d.name)}
                strokeWidth={d.name === "workbench" ? 2.5 : 2}
                strokeLinejoin="round"
                initial={reduce ? false : { pathLength: 0 }}
                animate={{ pathLength: 1 }}
                transition={{ duration: 0.7, delay: 0.06 * i, ease: [0.2, 0, 0, 1] }}
              />
            );
          })}
        </g>
        {ends.map((e) => (
          <g key={e.name}>
            <circle cx={W - PAD.right + 6} cy={e.y} r={3.5} fill={colorOf(e.name)} />
            <text className="end-label" x={W - PAD.right + 14} y={e.y + 4}>{shortOf(e.name)}</text>
          </g>
        ))}
        {hover !== null && (
          <g className="hover">
            <line x1={x(hover)} x2={x(hover)} y1={PAD.top} y2={H - PAD.bottom} />
            {designs.map((d) => <circle key={d.name} cx={x(hover)} cy={y(d.daily[hover][field])} r={4} fill={colorOf(d.name)} />)}
          </g>
        )}
        <rect className="hit" x={PAD.left} y={PAD.top} width={W - PAD.left - PAD.right} height={H - PAD.top - PAD.bottom}
          onMouseMove={onMove} onMouseLeave={() => setHover(null)} />
      </svg>
      <div className="readout" aria-live="polite">
        {hover === null ? <span className="muted small">Hover the chart for each design's value on a day.</span> : (
          <>
            <span className="small muted">Week {Math.floor(hover / 5) + 1}, day {(hover % 5) + 1}</span>
            {designs.map((d) => (
              <span key={d.name} className="readout-item"><i style={{ background: colorOf(d.name) }} />{shortOf(d.name)} <b className="num">{format(d.daily[hover][field])}</b></span>
            ))}
          </>
        )}
      </div>
    </figure>
  );
}
