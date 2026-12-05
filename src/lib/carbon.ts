import type { PlantCondition } from './supabase';

const STAGE_FACTORS: Record<PlantCondition, number> = {
  seed: 0.05,
  seedling: 0.15,
  sapling: 0.35,
  young_tree: 0.75,
  mature_tree: 1.0,
  old_growth: 1.0
};

export interface Co2EstimateRange {
  lowKgPerYear: number;
  highKgPerYear: number;
  disclaimer: string;
}

/**
 * Calculates a non-certified annual CO2 sequestration estimate range
 * weighted by growth stage so young seedlings are never overstated as mature trees.
 */
export function estimateAnnualCo2Range(
  treesCount: number,
  condition: PlantCondition,
  speciesLowKg = 5,
  speciesHighKg = 15
): Co2EstimateRange {
  const factor = STAGE_FACTORS[condition] ?? 0.25;
  const lowKgPerYear = Math.round(treesCount * speciesLowKg * factor * 10) / 10;
  const highKgPerYear = Math.round(treesCount * speciesHighKg * factor * 10) / 10;

  return {
    lowKgPerYear,
    highKgPerYear,
    disclaimer:
      'Estimated annual range weighted by plant stage and species group. Not a verified carbon offset.'
  };
}
