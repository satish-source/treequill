import type { PlantingRecordRow } from './supabase';

function escapeCsvCell(value: unknown): string {
  const raw = value === null || value === undefined ? '' : String(value);
  // Mitigate spreadsheet formula injection when opened in Excel/Sheets
  const safe = /^[=+\-@\t\r]/.test(raw) ? `'${raw}` : raw;
  if (/[",\n\r]/.test(safe)) {
    return `"${safe.replace(/"/g, '""')}"`;
  }
  return safe;
}

export function buildPlantingsCsv(records: PlantingRecordRow[]): string {
  const headers = [
    'ID',
    'Species',
    'Trees Count',
    'Condition',
    'Purpose',
    'Protection Guard',
    'Site Status',
    'Replanted From ID',
    'Planting Date',
    'Latitude',
    'Longitude',
    'Location',
    'Visibility',
    'Notes',
    'Created At'
  ];

  const rows = records.map((r) => [
    r.id,
    r.species?.common_name ?? r.custom_species_name ?? 'Other',
    r.trees_count,
    r.condition,
    r.purpose,
    r.protection_type ?? 'none',
    r.site_status ?? 'active',
    r.replanted_from_id ?? '',
    r.planting_date,
    r.latitude,
    r.longitude,
    r.location_name ?? '',
    r.is_public ? 'Public' : 'Private',
    r.notes ?? '',
    r.created_at
  ]);

  return [headers, ...rows].map((row) => row.map(escapeCsvCell).join(',')).join('\r\n');
}

export function triggerFileDownload(filename: string, content: string, mimeType: string): void {
  const blob = new Blob([content], { type: mimeType });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = filename;
  document.body.appendChild(link);
  link.click();
  document.body.removeChild(link);
  URL.revokeObjectURL(url);
}
