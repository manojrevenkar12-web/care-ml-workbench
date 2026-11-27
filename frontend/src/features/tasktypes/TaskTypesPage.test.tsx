import { fireEvent, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { mockApi, renderWithClient } from "../../test-utils";
import type { TaskTypeSpec } from "../../lib/types";
import { TaskTypesPage } from "./TaskTypesPage";

const types: TaskTypeSpec[] = [
  { key: "care-entities@1", id: "care-entities", version: 1, title: "Care entities", instructions: "Mark care information.", answer: "SPANS", agreement: "SPAN_F1", doubleAnnotationRate: 0.15, allowsNote: false, choices: [] },
  { key: "ml-issue@1", id: "ml-issue", version: 1, title: "ML issue triage", instructions: "What went wrong?", answer: "SINGLE_CHOICE", agreement: "COHENS_KAPPA", doubleAnnotationRate: 0.1, allowsNote: true,
    choices: [{ key: "missed_entity", title: "Tagger missed care information", hotkey: "2" }, { key: "wrong_label", title: "Tagger used the wrong label", hotkey: "3" }] },
];

afterEach(() => vi.unstubAllGlobals());

describe("TaskTypesPage", () => {
  it("lists the registry and renders a choice type from its spec, hotkeys included", async () => {
    mockApi({ "GET /api/task-types": () => ({ json: types }) });
    renderWithClient(<TaskTypesPage />);
    expect(await screen.findByText("ML issue triage", { selector: "h2" })).toBeInTheDocument();
    expect(screen.getByText("care-entities@1")).toBeInTheDocument();
    fireEvent.keyDown(window, { key: "3" });
    expect(screen.getByRole("radio", { name: /wrong label/ })).toHaveAttribute("aria-checked", "true");
    fireEvent.click(screen.getByRole("button", { name: /Submit/ }));
    expect(screen.getByRole("status")).toHaveTextContent("would be checked by the server's rules for ml-issue@1");
    expect(screen.getByLabelText(/Note for the ML team/)).toBeInTheDocument();
  });

  it("shows an error with a retry when the registry cannot be loaded", async () => {
    mockApi({ "GET /api/task-types": () => ({ status: 500, json: { error: "boom", message: "registry unavailable" } }) });
    renderWithClient(<TaskTypesPage />);
    expect(await screen.findByRole("alert")).toHaveTextContent("registry unavailable");
    expect(screen.getByRole("button", { name: "Try again" })).toBeInTheDocument();
  });
});
