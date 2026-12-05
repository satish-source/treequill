-- ============================================================================
-- Treequill Seed Data: 30 Species + Milestone Badges
-- Safe to run repeatedly (idempotent via ON CONFLICT DO UPDATE).
-- Note: CO2 kg/year figures are rough species-group estimate ranges only;
--       verified regional values are flagged in docs/CONTENT_REVIEW_CHECKLIST.md.
-- ============================================================================

INSERT INTO public.species (
  slug, common_name, scientific_name, family, region, climate_zones,
  avg_co2_kg_low, avg_co2_kg_high, is_custom, is_verified
) VALUES
  ('neem-tree-planting-guide', 'Neem', 'Azadirachta indica', 'Meliaceae', 'South Asia', ARRAY['Tropical', 'Subtropical', 'Semi-arid'], 10.0, 22.0, false, true),
  ('mango-tree-planting-guide', 'Mango', 'Mangifera indica', 'Anacardiaceae', 'South & Southeast Asia', ARRAY['Tropical', 'Subtropical'], 10.0, 20.0, false, true),
  ('banyan-tree-planting-guide', 'Banyan', 'Ficus benghalensis', 'Moraceae', 'South Asia', ARRAY['Tropical', 'Subtropical'], 14.0, 28.0, false, true),
  ('peepal-tree-planting-guide', 'Peepal (Sacred Fig)', 'Ficus religiosa', 'Moraceae', 'South Asia', ARRAY['Tropical', 'Subtropical'], 12.0, 25.0, false, true),
  ('moringa-tree-planting-guide', 'Moringa (Drumstick)', 'Moringa oleifera', 'Moringaceae', 'South Asia & East Africa', ARRAY['Tropical', 'Semi-arid'], 5.0, 12.0, false, true),
  ('teak-tree-planting-guide', 'Teak', 'Tectona grandis', 'Lamiaceae', 'South & Southeast Asia', ARRAY['Tropical'], 12.0, 24.0, false, true),
  ('amla-tree-planting-guide', 'Amla (Indian Gooseberry)', 'Phyllanthus emblica', 'Phyllanthaceae', 'South Asia', ARRAY['Tropical', 'Subtropical'], 7.0, 15.0, false, true),
  ('jamun-tree-planting-guide', 'Jamun (Java Plum)', 'Syzygium cumini', 'Myrtaceae', 'South & Southeast Asia', ARRAY['Tropical', 'Subtropical'], 10.0, 21.0, false, true),
  ('tamarind-tree-planting-guide', 'Tamarind', 'Tamarindus indica', 'Fabaceae', 'Tropical Africa & South Asia', ARRAY['Tropical', 'Semi-arid'], 11.0, 22.0, false, true),
  ('coconut-palm-planting-guide', 'Coconut Palm', 'Cocos nucifera', 'Arecaceae', 'Coastal Tropics', ARRAY['Tropical Coastal'], 8.0, 18.0, false, true),
  ('mangrove-tree-planting-guide', 'Red Mangrove', 'Rhizophora mangle', 'Rhizophoraceae', 'Tropical & Subtropical Coasts', ARRAY['Tropical Coastal'], 10.0, 24.0, false, true),
  ('baobab-tree-planting-guide', 'African Baobab', 'Adansonia digitata', 'Malvaceae', 'Sub-Saharan Africa', ARRAY['Semi-arid', 'Savanna'], 12.0, 26.0, false, true),
  ('acacia-tree-planting-guide', 'Umbrella Thorn Acacia', 'Vachellia tortilis', 'Fabaceae', 'Africa & Middle East', ARRAY['Arid', 'Semi-arid'], 6.0, 14.0, false, true),
  ('shea-tree-planting-guide', 'Shea Tree', 'Vitellaria paradoxa', 'Sapotaceae', 'West & Central Africa', ARRAY['Savanna', 'Semi-arid'], 8.0, 17.0, false, true),
  ('olive-tree-planting-guide', 'Olive', 'Olea europaea', 'Oleaceae', 'Mediterranean', ARRAY['Mediterranean', 'Warm Temperate'], 6.0, 14.0, false, true),
  ('date-palm-planting-guide', 'Date Palm', 'Phoenix dactylifera', 'Arecaceae', 'North Africa & Middle East', ARRAY['Arid', 'Subtropical'], 7.0, 15.0, false, true),
  ('eucalyptus-tree-planting-guide', 'Blue Gum Eucalyptus', 'Eucalyptus globulus', 'Myrtaceae', 'Australia & Temperate Zones', ARRAY['Temperate', 'Mediterranean'], 12.0, 25.0, false, true),
  ('jacaranda-tree-planting-guide', 'Blue Jacaranda', 'Jacaranda mimosifolia', 'Bignoniaceae', 'South America & Subtropics', ARRAY['Subtropical', 'Warm Temperate'], 8.0, 17.0, false, true),
  ('guava-tree-planting-guide', 'Guava', 'Psidium guajava', 'Myrtaceae', 'Americas & Tropics', ARRAY['Tropical', 'Subtropical'], 5.0, 12.0, false, true),
  ('avocado-tree-planting-guide', 'Avocado', 'Persea americana', 'Lauraceae', 'Central America & Subtropics', ARRAY['Subtropical', 'Warm Temperate'], 8.0, 18.0, false, true),
  ('oak-tree-planting-guide', 'White Oak', 'Quercus alba', 'Fagaceae', 'North America & Europe', ARRAY['Temperate'], 10.0, 22.0, false, true),
  ('maple-tree-planting-guide', 'Sugar Maple', 'Acer saccharum', 'Sapindaceae', 'North America', ARRAY['Temperate', 'Continental'], 9.0, 20.0, false, true),
  ('pine-tree-planting-guide', 'Scots Pine', 'Pinus sylvestris', 'Pinaceae', 'Eurasia & Temperate North', ARRAY['Temperate', 'Boreal'], 8.0, 18.0, false, true),
  ('birch-tree-planting-guide', 'Silver Birch', 'Betula pendula', 'Betulaceae', 'Europe & Northern Asia', ARRAY['Temperate', 'Cool Temperate'], 6.0, 15.0, false, true),
  ('willow-tree-planting-guide', 'Weeping Willow', 'Salix babylonica', 'Salicaceae', 'Temperate & Riparian', ARRAY['Temperate'], 9.0, 19.0, false, true),
  ('cedar-tree-planting-guide', 'Deodar Cedar', 'Cedrus deodara', 'Pinaceae', 'Himalayas & Temperate', ARRAY['Mountain Temperate'], 11.0, 23.0, false, true),
  ('redwood-tree-planting-guide', 'Coast Redwood', 'Sequoia sempervirens', 'Cupressaceae', 'Pacific Coast', ARRAY['Temperate Coastal'], 15.0, 32.0, false, true),
  ('apple-tree-planting-guide', 'Apple', 'Malus domestica', 'Rosaceae', 'Temperate Worldwide', ARRAY['Temperate'], 5.0, 12.0, false, true),
  ('walnut-tree-planting-guide', 'Black Walnut', 'Juglans nigra', 'Juglandaceae', 'North America & Europe', ARRAY['Temperate'], 10.0, 21.0, false, true),
  ('cherry-blossom-planting-guide', 'Yoshino Cherry', 'Prunus × yedoensis', 'Rosaceae', 'East Asia & Temperate', ARRAY['Temperate'], 5.0, 13.0, false, true)
ON CONFLICT (slug) DO UPDATE SET
  common_name = EXCLUDED.common_name,
  scientific_name = EXCLUDED.scientific_name,
  family = EXCLUDED.family,
  region = EXCLUDED.region,
  climate_zones = EXCLUDED.climate_zones,
  avg_co2_kg_low = EXCLUDED.avg_co2_kg_low,
  avg_co2_kg_high = EXCLUDED.avg_co2_kg_high;

INSERT INTO public.badges (code, name, description, threshold) VALUES
  ('first_root', 'First Root', 'Logged your very first tree in Treequill.', 1),
  ('ten_strong', 'Ten Trees Strong', 'Recorded 10 trees across your planting sites.', 10),
  ('twenty_five_grove', 'Small Grove', 'Reached 25 recorded trees.', 25),
  ('hundred_canopy', 'Century Canopy', 'Logged 100 trees and followed their progress.', 100),
  ('species_steward', 'Species Steward', 'Planted 5 or more distinct tree species.', 5)
ON CONFLICT (code) DO UPDATE SET
  name = EXCLUDED.name,
  description = EXCLUDED.description,
  threshold = EXCLUDED.threshold;
