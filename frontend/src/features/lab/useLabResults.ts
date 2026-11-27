import { useQuery } from "@tanstack/react-query";
import type { LabResults } from "./types";

export class NoResults extends Error {}

/** The held-out results are a static file written by the lab; no API call, no token. */
export function useLabResults() {
  return useQuery<LabResults>({
    queryKey: ["lab-results"],
    queryFn: async () => {
      const res = await fetch("/lab/results.json");
      if (res.status === 404) throw new NoResults("No held-out results yet.");
      if (!res.ok) throw new Error(`Could not load the lab results (${res.status}).`);
      return (await res.json()) as LabResults;
    },
    staleTime: Infinity,
  });
}
