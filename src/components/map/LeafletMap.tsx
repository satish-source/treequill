import { useEffect, useRef } from 'react';
import L from 'leaflet';
import 'leaflet/dist/leaflet.css';
import Supercluster from 'supercluster';
import type { PlantingRecordRow } from '@/lib/supabase';
import { PROTECTION_LABELS, SITE_STATUS_LABELS } from '@/lib/validation/schemas';

interface MapViewProps {
  records?: PlantingRecordRow[];
  pickerMode?: boolean;
  latitude?: number;
  longitude?: number;
  onPickCoordinates?: (lat: number, lng: number) => void;
  heightClass?: string;
}

function escapeHtml(text: string): string {
  return text
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

export function LeafletMap({
  records = [],
  pickerMode = false,
  latitude = 20.5937,
  longitude = 78.9629,
  onPickCoordinates,
  heightClass = 'h-80'
}: MapViewProps) {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const mapRef = useRef<L.Map | null>(null);
  const layerGroupRef = useRef<L.LayerGroup | null>(null);
  const pickerMarkerRef = useRef<L.Marker | null>(null);

  useEffect(() => {
    if (!containerRef.current || mapRef.current) return;

    const initialCenter: [number, number] = pickerMode
      ? [latitude, longitude]
      : records.length > 0 && records[0]
        ? [records[0].latitude, records[0].longitude]
        : [20.0, 10.0];

    const map = L.map(containerRef.current, {
      center: initialCenter,
      zoom: pickerMode ? 10 : records.length > 0 ? 11 : 2,
      scrollWheelZoom: false
    });

    L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
      attribution: '&copy; OpenStreetMap contributors',
      maxZoom: 19
    }).addTo(map);

    const group = L.layerGroup().addTo(map);
    mapRef.current = map;
    layerGroupRef.current = group;

    const rafId = requestAnimationFrame(() => map.invalidateSize());
    const resizeTimer = window.setTimeout(() => map.invalidateSize(), 180);
    const observer =
      typeof ResizeObserver !== 'undefined'
        ? new ResizeObserver(() => map.invalidateSize())
        : null;
    if (observer && containerRef.current) {
      observer.observe(containerRef.current);
    }

    if (pickerMode && onPickCoordinates) {
      map.on('click', (e: L.LeafletMouseEvent) => {
        const lat = Math.round(e.latlng.lat * 100000) / 100000;
        const lng = Math.round(e.latlng.lng * 100000) / 100000;
        onPickCoordinates(lat, lng);
      });
    }

    return () => {
      cancelAnimationFrame(rafId);
      window.clearTimeout(resizeTimer);
      observer?.disconnect();
      map.remove();
      mapRef.current = null;
      layerGroupRef.current = null;
      pickerMarkerRef.current = null;
    };
  }, [pickerMode]);

  // Keep picker marker synchronized with controlled coordinates
  useEffect(() => {
    const map = mapRef.current;
    if (!map || !pickerMode) return;

    const icon = L.divIcon({
      className: 'treequill-pin',
      html: `<div style="width:20px;height:20px;border-radius:9999px;background:#163020;border:3px solid #74C69D;box-shadow:0 2px 8px rgba(0,0,0,.35);"></div>`,
      iconSize: [20, 20],
      iconAnchor: [10, 10]
    });

    if (!pickerMarkerRef.current) {
      pickerMarkerRef.current = L.marker([latitude, longitude], { icon, draggable: true }).addTo(map);
      pickerMarkerRef.current.on('dragend', () => {
        const pos = pickerMarkerRef.current?.getLatLng();
        if (pos && onPickCoordinates) {
          onPickCoordinates(
            Math.round(pos.lat * 100000) / 100000,
            Math.round(pos.lng * 100000) / 100000
          );
        }
      });
    } else {
      pickerMarkerRef.current.setLatLng([latitude, longitude]);
    }
    map.panTo([latitude, longitude]);
  }, [pickerMode, latitude, longitude, onPickCoordinates]);

  // Render clustered planting markers in overview mode
  useEffect(() => {
    const map = mapRef.current;
    const group = layerGroupRef.current;
    if (!map || !group || pickerMode) return;

    const points = records.map((r) => ({
      type: 'Feature' as const,
      properties: {
        cluster: false,
        recordId: r.id,
        treesCount: r.trees_count,
        speciesName: r.species?.common_name ?? r.custom_species_name ?? 'Tree',
        plantingDate: r.planting_date,
        locationName: r.location_name ?? '',
        protectionType: r.protection_type ?? 'none',
        siteStatus: r.site_status ?? 'active'
      },
      geometry: {
        type: 'Point' as const,
        coordinates: [r.longitude, r.latitude] as [number, number]
      }
    }));

    const index = new Supercluster({
      radius: 56,
      maxZoom: 16,
      map: (props) => ({ treesSum: props.treesCount }),
      reduce: (acc, props) => {
        acc.treesSum += props.treesSum;
      }
    });
    index.load(points);

    const renderClusters = () => {
      group.clearLayers();
      const bounds = map.getBounds();
      const zoom = Math.round(map.getZoom());
      const clusters = index.getClusters(
        [bounds.getWest(), bounds.getSouth(), bounds.getEast(), bounds.getNorth()],
        zoom
      );

      for (const item of clusters) {
        const [lng, lat] = item.geometry.coordinates;
        if (lat === undefined || lng === undefined) continue;
        const props = item.properties as Record<string, unknown>;

        if (props.cluster) {
          const treesSum = Number(props.treesSum || props.point_count || 1);
          const icon = L.divIcon({
            className: 'treequill-cluster',
            html: `<div style="min-width:34px;height:34px;padding:0 8px;border-radius:9999px;background:#163020;color:#FAF9F6;border:2px solid #74C69D;display:flex;align-items:center;justify-content:center;font-weight:700;font-size:12px;">${treesSum}</div>`,
            iconSize: [34, 34],
            iconAnchor: [17, 17]
          });
          const marker = L.marker([lat, lng], { icon }).addTo(group);
          marker.on('click', () => {
            const nextZoom = Math.min(index.getClusterExpansionZoom(Number(item.id)), 17);
            map.setView([lat, lng], nextZoom);
          });
        } else {
          const speciesName = escapeHtml(String(props.speciesName || 'Tree'));
          const treesCount = Number(props.treesCount || 1);
          const plantingDate = escapeHtml(String(props.plantingDate || ''));
          const locationName = escapeHtml(String(props.locationName || ''));
          const guardKey = String(props.protectionType || 'none');
          const guardLabel = escapeHtml(PROTECTION_LABELS[guardKey] || guardKey);
          const siteStatusKey = String(props.siteStatus || 'active');
          const siteStatusLabel = escapeHtml(SITE_STATUS_LABELS[siteStatusKey] || siteStatusKey);
          const markerColor = siteStatusKey === 'active' ? '#2E6F40' : '#9C5A3C';

          const icon = L.divIcon({
            className: 'treequill-marker',
            html: `<div style="width:14px;height:14px;border-radius:9999px;background:${markerColor};border:2px solid #FAF9F6;box-shadow:0 1px 4px rgba(0,0,0,.3);"></div>`,
            iconSize: [14, 14],
            iconAnchor: [7, 7]
          });

          const popupHtml = `
            <div style="font-family:sans-serif;font-size:13px;line-height:1.4;">
              <strong>${speciesName}</strong> (${treesCount} tree${treesCount === 1 ? '' : 's'})<br/>
              ${locationName ? `<span>${locationName}</span><br/>` : ''}
              <span style="color:#4b584f;">Planted: ${plantingDate}</span><br/>
              <span style="color:#4b584f;">Guard: ${guardLabel}</span>
              ${siteStatusKey !== 'active' ? `<br/><span style="color:#9C5A3C;font-weight:600;">Status: ${siteStatusLabel}</span>` : ''}
            </div>`;
          L.marker([lat, lng], { icon }).bindPopup(popupHtml).addTo(group);
        }
      }
    };

    renderClusters();
    map.on('moveend zoomend', renderClusters);

    if (records.length === 1 && records[0]) {
      map.setView([records[0].latitude, records[0].longitude], 11);
    } else if (records.length > 1 && records[0]) {
      const latLngs = records.map((r) => [r.latitude, r.longitude] as [number, number]);
      const bounds = L.latLngBounds(latLngs);
      if (bounds.getSouthWest().equals(bounds.getNorthEast())) {
        map.setView([records[0].latitude, records[0].longitude], 12);
      } else {
        map.fitBounds(bounds, { padding: [36, 36], maxZoom: 12 });
      }
    }

    return () => {
      map.off('moveend zoomend', renderClusters);
    };
  }, [records, pickerMode]);

  return (
    <div
      ref={containerRef}
      className={`relative isolate z-0 w-full rounded-xl border border-[var(--border-color)] overflow-hidden bg-[var(--bg-subtle)] ${heightClass}`}
      aria-label={pickerMode ? 'Interactive map coordinate picker' : 'Map of recorded tree plantings'}
    />
  );
}
