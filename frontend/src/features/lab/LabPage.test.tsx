import { screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { mockApi, renderWithClient } from "../../test-utils";
import { LabPage } from "./LabPage";
import type { LabResults } from "./types";

const stat = (mean: number | null) => ({ mean, sd: 0, n: mean === null ? 0 : 3, of: 3 });
const daily = (f1: number, drift: number): [number, number, number, number][] => Array.from({ length: 10 }, (_, d) => [d, f1, drift, d * 8]);
const results: LabResults = {
  run: "heldout", seeds: [101, 102, 103],
  config: { weeks: 2, daysPerWeek: 5, driftWeek: 1, itemsPerDay: 800, annotators: 2, hoursPerAnnotatorPerDay: 4, hourlyCostEur: 30, targetF1: 0.9, driftRecallTarget: 0.8 },
  designs: [
    { name: "generic-tool", label: "Generic", metrics: { daysToDriftRecovery: stat(18), trainingErrorsPer100: stat(12.4), phiLeaksInTraining: stat(80), hoursToTargetF1: stat(350) }, daily: daily(0.9, 0.5) },
    { name: "workbench", label: "Workbench", metrics: { daysToDriftRecovery: stat(2), trainingErrorsPer100: stat(2.1), phiLeaksInTraining: stat(0), hoursToTargetF1: stat(110) }, daily: daily(0.97, 0.95) },
  ],
  metrics: [{ key: "daysToDriftRecovery", title: "Working days until new-vocabulary recall ≥ 0.80", digits: 1, lowerIsBetter: true }],
};

afterEach(() => vi.unstubAllGlobals());

describe("LabPage", () => {
  it("shows the headline comparison, both charts and the table", async () => {
    mockApi({ "GET /lab/results.json": () => ({ json: results }) });
    renderWithClient(<LabPage />);
    expect(await screen.findByText("Working days to learn the new vocabulary")).toBeInTheDocument();
    expect(screen.getByText("2.0", { selector: "b" })).toBeInTheDocument();
    expect(screen.getByText("18.0", { selector: "b" })).toBeInTheDocument();
    expect(screen.getByRole("img", { name: /Recall on the new vocabulary/ })).toBeInTheDocument();
    expect(screen.getByRole("img", { name: /Tagger F1/ })).toBeInTheDocument();
    // the best value in the table is marked
    expect(document.querySelector("td.best")?.textContent).toBe("2.0");
  });

  it("explains how to produce the data when there are no results yet", async () => {
    mockApi({});
    renderWithClient(<LabPage />);
    expect(await screen.findByText("No held-out results yet")).toBeInTheDocument();
  });

  it("offers a retry when loading fails", async () => {
    mockApi({ "GET /lab/results.json": () => ({ status: 500, json: {} }) });
    renderWithClient(<LabPage />);
    expect(await screen.findByRole("alert")).toHaveTextContent("Could not load the lab results (500)");
    expect(screen.getByRole("button", { name: "Try again" })).toBeInTheDocument();
  });
});
